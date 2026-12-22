package alphacode

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func TestManagerEndpoints(t *testing.T) {
	home := t.TempDir()
	binDir := filepath.Join(home, ".local", "share", "alphacode")
	if err := os.MkdirAll(binDir, 0o755); err != nil {
		t.Fatal(err)
	}
	bin := filepath.Join(binDir, "alphacode")
	if err := os.WriteFile(bin, []byte("#!/bin/sh\necho v1.1.50\n"), 0o755); err != nil {
		t.Fatal(err)
	}
	m := NewManager(home, home, "")

	call := func(method, path string) map[string]interface{} {
		req := httptest.NewRequest(method, path, nil)
		w := httptest.NewRecorder()
		m.ServeHTTP(w, req)
		if w.Code != http.StatusOK {
			t.Fatalf("%s %s: HTTP %d", method, path, w.Code)
		}
		var out map[string]interface{}
		if err := json.Unmarshal(w.Body.Bytes(), &out); err != nil {
			t.Fatalf("%s %s: bad JSON: %v", method, path, err)
		}
		return out
	}

	status := call(http.MethodGet, "/api/alphacode/status")
	if status["installed"] != true || status["binary"] != bin {
		t.Fatalf("unexpected status: %+v", status)
	}
	launch := call(http.MethodPost, "/api/alphacode/launch")
	if launch["command"] != bin || launch["not_installed"] != nil {
		t.Fatalf("unexpected launch: %+v", launch)
	}
	job := call(http.MethodPost, "/api/alphacode/cli/job")
	if job["success"] != true {
		t.Fatalf("unexpected job: %+v", job)
	}
	start := call(http.MethodPost, "/api/alphacode/start")
	if start["success"] != true {
		t.Fatalf("unexpected start: %+v", start)
	}
}

func TestManagerNotInstalled(t *testing.T) {
	home := t.TempDir()
	t.Setenv("ALPHACODE_BIN", "")
	t.Setenv("PATH", "")
	m := NewManager(home, home, "")
	launch := callJSON(t, m, http.MethodPost, "/api/alphacode/launch")
	if launch["not_installed"] != true || launch["success"] != false {
		t.Fatalf("unexpected launch: %+v", launch)
	}
	status := callJSON(t, m, http.MethodGet, "/api/alphacode/status")
	if status["installed"] != false {
		t.Fatalf("unexpected status: %+v", status)
	}
}

func callJSON(t *testing.T, m *Manager, method, path string) map[string]interface{} {
	t.Helper()
	req := httptest.NewRequest(method, path, nil)
	w := httptest.NewRecorder()
	m.ServeHTTP(w, req)
	if w.Code != http.StatusOK {
		t.Fatalf("%s %s: HTTP %d", method, path, w.Code)
	}
	var out map[string]interface{}
	if err := json.Unmarshal(w.Body.Bytes(), &out); err != nil {
		t.Fatalf("bad JSON: %v", err)
	}
	return out
}

func TestAssetName(t *testing.T) {
	name, err := assetName()
	if err != nil && !strings.Contains(err.Error(), "Linux only") {
		t.Fatalf("unexpected error: %v", err)
	}
	if err == nil && !strings.HasPrefix(name, "alphacode-linux-") {
		t.Fatalf("unexpected asset: %s", name)
	}
}
