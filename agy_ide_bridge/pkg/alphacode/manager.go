package alphacode

import (
	"context"
	"encoding/json"
	"net/http"
	"os/exec"
	"runtime"
	"strings"
	"sync"
	"time"
)

type Manager struct {
	HomeDir      string
	WorkspaceDir string
	BinPath      string

	jobMu sync.Mutex
	job   *installJob
}

func NewManager(homeDir, workspaceDir, binPath string) *Manager {
	binPath = strings.TrimSpace(binPath)
	if binPath == "~" || strings.HasPrefix(binPath, "~/") {
		// lazy: avoid importing filepath again? we did in install.go; keep simple
		binPath = strings.Replace(binPath, "~", homeDir, 1)
	}
	return &Manager{HomeDir: homeDir, WorkspaceDir: workspaceDir, BinPath: binPath}
}

func (m *Manager) Status() map[string]interface{} {
	resp := map[string]interface{}{
		"success":        true,
		"platform":       runtime.GOOS + "/" + runtime.GOARCH,
		"pinned_version": pinnedVersion,
		"install_dir":    m.installDir(),
	}
	bin, err := m.ResolveBinary()
	if err != nil {
		resp["installed"] = false
		resp["error"] = err.Error()
	} else {
		resp["installed"] = true
		resp["binary"] = bin
		resp["version"] = m.Version(bin)
		resp["custom_bin"] = m.BinPath != ""
	}
	m.jobMu.Lock()
	if m.job != nil {
		resp["job"] = m.job.snapshot()
	}
	m.jobMu.Unlock()
	return resp
}

func (m *Manager) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	path := strings.TrimPrefix(r.URL.Path, "/api/alphacode")
	switch {
	case path == "/status" && r.Method == http.MethodGet:
		writeJSON(w, http.StatusOK, m.Status())
	case path == "/start" && r.Method == http.MethodPost:
		// no daemon to start; AlphaCode runs as an interactive terminal command
		writeJSON(w, http.StatusOK, map[string]interface{}{"success": true, "message": "AlphaCode runs in the terminal"})
	case path == "/stop" && r.Method == http.MethodPost:
		writeJSON(w, http.StatusOK, map[string]interface{}{"success": true})
	case path == "/cli/job" && (r.Method == http.MethodGet || r.Method == http.MethodPost):
		m.jobMu.Lock()
		var job interface{}
		if m.job != nil {
			job = m.job.snapshot()
		}
		m.jobMu.Unlock()
		writeJSON(w, http.StatusOK, map[string]interface{}{"success": true, "job": job})
	case path == "/cli/install" && r.Method == http.MethodPost:
		snap, _ := m.startJob("install", m.install)
		writeJSON(w, http.StatusOK, map[string]interface{}{"success": true, "job": snap})
	case path == "/cli/update" && r.Method == http.MethodPost:
		snap, _ := m.startJob("update", m.update)
		writeJSON(w, http.StatusOK, map[string]interface{}{"success": true, "job": snap})
	case path == "/cli/remove" && r.Method == http.MethodPost:
		snap, _ := m.startJob("remove", m.remove)
		writeJSON(w, http.StatusOK, map[string]interface{}{"success": true, "job": snap})
	case path == "/launch" && r.Method == http.MethodPost:
		// returns the command to run in terminal (no PTY managed by bridge)
		bin, err := m.ResolveBinary()
		if err != nil {
			writeJSON(w, http.StatusOK, map[string]interface{}{"success": false, "error": err.Error(), "not_installed": true})
			return
		}
		writeJSON(w, http.StatusOK, map[string]interface{}{"success": true, "command": bin, "version": m.Version(bin)})
	default:
		writeJSON(w, http.StatusNotFound, map[string]interface{}{"success": false, "error": "unknown alphacode endpoint"})
	}
}

func writeJSON(w http.ResponseWriter, status int, v interface{}) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(v)
}

// helper to allow building even if cliutil is absent in some envs; not used now.
var _ = exec.CommandContext
var _ = context.Background
var _ = time.Second
