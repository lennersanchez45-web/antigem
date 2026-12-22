package alphacode

import (
	"archive/tar"
	"compress/gzip"
	"context"
	"crypto/sha256"
	"encoding/hex"
	"errors"
	"fmt"
	"io"
	"net/http"
	"os"
	"os/exec"
	"path/filepath"
	"runtime"
	"strings"
	"sync"
	"time"
)

const (
	repo          = "dragonked2/alphacode"
	pinnedVersion = "v1.1.50"
	maxBinarySize = 512 << 20
)

type installJob struct {
	mu       sync.Mutex
	Kind     string
	Running  bool
	ExitCode *int
	Log      strings.Builder
	Started  time.Time
}

func (j *installJob) logf(format string, a ...interface{}) {
	j.mu.Lock()
	defer j.mu.Unlock()
	fmt.Fprintf(&j.Log, format+"\n", a...)
	if j.Log.Len() > 256<<10 {
		s := j.Log.String()
		j.Log.Reset()
		j.Log.WriteString("…\n" + s[len(s)-128<<10:])
	}
}

func (j *installJob) snapshot() map[string]interface{} {
	j.mu.Lock()
	defer j.mu.Unlock()
	return map[string]interface{}{"kind": j.Kind, "running": j.Running, "exit_code": j.ExitCode, "log": j.Log.String(), "started": j.Started}
}

func (m *Manager) startJob(kind string, fn func(context.Context, *installJob) error) (map[string]interface{}, error) {
	m.jobMu.Lock()
	if m.job != nil && m.job.Running {
		s := m.job.snapshot()
		m.jobMu.Unlock()
		return s, nil
	}
	j := &installJob{Kind: kind, Running: true, Started: time.Now()}
	m.job = j
	m.jobMu.Unlock()
	go func() {
		err := fn(context.Background(), j)
		code := 0
		if err != nil {
			j.logf("Error: %v", err)
			code = 1
		}
		j.mu.Lock()
		j.Running = false
		j.ExitCode = &code
		j.mu.Unlock()
	}()
	return j.snapshot(), nil
}

func (m *Manager) installDir() string {
	return filepath.Join(m.HomeDir, ".local", "share", "alphacode")
}

func (m *Manager) installedBin() string {
	return filepath.Join(m.installDir(), "alphacode")
}

func (m *Manager) install(ctx context.Context, j *installJob) error {
	asset, err := assetName()
	if err != nil {
		return err
	}
	if err := os.MkdirAll(m.installDir(), 0o755); err != nil {
		return err
	}
	url := fmt.Sprintf("https://github.com/%s/releases/download/%s/%s", repo, pinnedVersion, asset)
	sumURL := fmt.Sprintf("https://github.com/%s/releases/download/%s/%s.sha256", repo, pinnedVersion, asset)
	j.logf("Downloading AlphaCode %s (%s)", pinnedVersion, asset)
	tmp := filepath.Join(m.installDir(), ".tmp-download")
	if err := downloadToFile(ctx, url, tmp, maxBinarySize+64<<20); err != nil {
		return err
	}
	defer os.Remove(tmp)
	// verify sha256 when available
	if sum, err := fetchText(ctx, sumURL); err == nil {
		want := strings.Fields(strings.TrimSpace(sum))
		if len(want) > 0 {
			got, err := fileSHA256(tmp)
			if err != nil {
				return err
			}
			if !strings.EqualFold(got, want[0]) {
				return fmt.Errorf("sha256 mismatch: got %s want %s", got, want[0])
			}
			j.logf("Checksum OK (%s)", got[:12])
		}
	} else {
		j.logf("Checksum file not available, skipping verification: %v", err)
	}
	binTmp := filepath.Join(m.installDir(), ".alphacode.tmp")
	if err := extractBinary(tmp, binTmp); err != nil {
		return err
	}
	if err := os.Chmod(binTmp, 0o755); err != nil {
		return err
	}
	// quick sanity check
	cmd := exec.CommandContext(ctx, binTmp, "--version")
	cmd.Env = os.Environ()
	out, _ := cmd.CombinedOutput()
	if len(out) > 0 {
		j.logf("%s", strings.TrimSpace(string(out)))
	}
	if err := os.Rename(binTmp, m.installedBin()); err != nil {
		return err
	}
	j.logf("Installed AlphaCode %s to %s", pinnedVersion, m.installedBin())
	return nil
}

func (m *Manager) update(ctx context.Context, j *installJob) error {
	return m.install(ctx, j)
}

func (m *Manager) remove(ctx context.Context, j *installJob) error {
	_ = ctx
	if err := os.RemoveAll(m.installDir()); err != nil {
		return err
	}
	j.logf("Removed AlphaCode files from %s", m.installDir())
	return nil
}

func assetName() (string, error) {
	osName := runtime.GOOS
	arch := runtime.GOARCH
	if osName != "linux" {
		return "", fmt.Errorf("AlphaCode install from the app is supported on Linux only (got %s/%s)", osName, arch)
	}
	switch arch {
	case "amd64":
		return "alphacode-linux-x86_64.tar.gz", nil
	case "arm64":
		return "alphacode-linux-arm64.tar.gz", nil
	default:
		return "", fmt.Errorf("AlphaCode has no Linux build for %s", arch)
	}
}

func downloadToFile(ctx context.Context, url, dst string, max int64) error {
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, url, nil)
	if err != nil {
		return err
	}
	resp, err := (&http.Client{Timeout: 10 * time.Minute}).Do(req)
	if err != nil {
		return err
	}
	defer resp.Body.Close()
	if resp.StatusCode != 200 {
		b, _ := io.ReadAll(io.LimitReader(resp.Body, 4096))
		return fmt.Errorf("download failed: HTTP %d: %s", resp.StatusCode, strings.TrimSpace(string(b)))
	}
	f, err := os.Create(dst)
	if err != nil {
		return err
	}
	defer f.Close()
	n, err := io.Copy(f, io.LimitReader(resp.Body, max+1))
	if err != nil {
		return err
	}
	if n > max {
		return errors.New("download is too large")
	}
	return f.Close()
}

func fetchText(ctx context.Context, url string) (string, error) {
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, url, nil)
	if err != nil {
		return "", err
	}
	resp, err := (&http.Client{Timeout: 30 * time.Second}).Do(req)
	if err != nil {
		return "", err
	}
	defer resp.Body.Close()
	if resp.StatusCode != 200 {
		return "", fmt.Errorf("HTTP %d", resp.StatusCode)
	}
	b, err := io.ReadAll(io.LimitReader(resp.Body, 64<<10))
	return string(b), err
}

func fileSHA256(path string) (string, error) {
	f, err := os.Open(path)
	if err != nil {
		return "", err
	}
	defer f.Close()
	h := sha256.New()
	if _, err := io.Copy(h, f); err != nil {
		return "", err
	}
	return hex.EncodeToString(h.Sum(nil)), nil
}

func extractBinary(archivePath, dst string) error {
	f, err := os.Open(archivePath)
	if err != nil {
		return err
	}
	defer f.Close()
	gr, err := gzip.NewReader(f)
	if err != nil {
		return fmt.Errorf("open archive: %w", err)
	}
	defer gr.Close()
	tr := tar.NewReader(gr)
	for {
		h, err := tr.Next()
		if errors.Is(err, io.EOF) {
			break
		}
		if err != nil {
			return err
		}
		name := filepath.Base(h.Name)
		if h.Typeflag != tar.TypeReg {
			continue
		}
		if name != "alphacode" && name != "alphacode-linux-x86_64" && name != "alphacode-linux-arm64" {
			// accept the first executable-looking regular file as fallback
			if !strings.Contains(strings.ToLower(name), "alphacode") {
				continue
			}
		}
		out, err := os.OpenFile(dst, os.O_CREATE|os.O_TRUNC|os.O_WRONLY, 0o755)
		if err != nil {
			return err
		}
		n, copyErr := io.Copy(out, io.LimitReader(tr, maxBinarySize+1))
		closeErr := out.Close()
		if copyErr != nil {
			return copyErr
		}
		if closeErr != nil {
			return closeErr
		}
		if n > maxBinarySize {
			return errors.New("extracted binary is too large")
		}
		return nil
	}
	return errors.New("alphacode binary not found in archive")
}

// ResolveBinary finds the alphacode executable: flag, $ALPHACODE_BIN, PATH, then app install.
func (m *Manager) ResolveBinary() (string, error) {
	candidates := []string{}
	if m.BinPath != "" {
		candidates = append(candidates, m.BinPath)
	}
	if env := os.Getenv("ALPHACODE_BIN"); env != "" {
		candidates = append(candidates, env)
	}
	if p, err := exec.LookPath("alphacode"); err == nil {
		candidates = append(candidates, p)
	}
	candidates = append(candidates,
		filepath.Join(m.HomeDir, ".local", "bin", "alphacode"),
		m.installedBin(),
	)
	for _, c := range candidates {
		if c == "" {
			continue
		}
		if !strings.Contains(c, "/") {
			if p, err := exec.LookPath(c); err == nil {
				return p, nil
			}
			continue
		}
		if fi, err := os.Stat(c); err == nil && !fi.IsDir() {
			return c, nil
		}
	}
	return "", fmt.Errorf("alphacode not found (install it from the app, or pass --alphacode-bin)")
}

func (m *Manager) Version(bin string) string {
	if bin == "" {
		return ""
	}
	ctx, cancel := context.WithTimeout(context.Background(), 15*time.Second)
	defer cancel()
	cmd := exec.CommandContext(ctx, bin, "--version")
	out, err := cmd.Output()
	if err != nil {
		return ""
	}
	v := strings.TrimSpace(string(out))
	if i := strings.IndexByte(v, '\n'); i >= 0 {
		v = strings.TrimSpace(v[:i])
	}
	return v
}
