#!/usr/bin/env bash
# Arenita: navegador liviano para agentes (Chromium del sistema + Playwright-core).
#
# Idea: NO instalar el paquete "playwright" completo, que descarga Chromium +
# Firefox + WebKit (cientos de MB). Se instala solo "playwright-core" (la
# librería, sin navegadores) y se apunta al Chromium que ya trae el entorno
# Linux de Arenita. Para navegar a la vista se sigue usando el navegador
# integrado de Arenita (WebView + MCP); esto es para automatizar y probar
# páginas en modo headless desde la terminal: capturas, clics, formularios.
#
# Uso (en la terminal de Arenita):
#   bash arenita-browser.sh instalar   # Chromium + Node + playwright-core
#   bash arenita-browser.sh estado     # qué hay instalado y cuánto ocupa
#   bash arenita-browser.sh prueba [url]  # abre la página y guarda captura
#   bash arenita-browser.sh config     # datos para usarlo en tu código
#   bash arenita-browser.sh visor [url] # navegador real por WebSocket para el visor del chat
set -uo pipefail

DIR="${ARENITA_BROWSER_DIR:-$HOME/arenita-browser}"
KEEP_CONFIGS="-o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold"
# Misma clave fijada que usa la app para Chromium en Ubuntu (xtradeb/apps):
# el Chromium de Ubuntu es un snap y no corre en chroot/teléfono.
XTRADEB_KEY_FINGERPRINT="5301FA4FD93244FBC6F6149982BB6851C64F6880"

say() { printf '%s\n' "$*"; }
die() { printf 'Error: %s\n' "$*" >&2; exit 1; }

# Dónde vive el módulo del visor en vivo (repo, bin de la app o copia en ~).
viewer_source() {
  local self_dir src
  self_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" 2>/dev/null && pwd)"
  for src in "$self_dir/arenita-browser-viewer.mjs" "$self_dir/arenita-browser-viewer" \
             "$HOME/arenita-browser-viewer.mjs" "$HOME/arenita-browser/arenita-browser-viewer.mjs"; do
    if [ -n "$src" ] && [ -f "$src" ]; then printf '%s\n' "$src"; return 0; fi
  done
  return 1
}

chromium_bin() {
  local c
  for c in "${CHROMIUM_PATH:-}" chromium chromium-browser google-chrome google-chrome-stable chrome; do
    [ -n "$c" ] || continue
    if command -v "$c" >/dev/null 2>&1; then command -v "$c"; return 0; fi
    [ -x "$c" ] && { printf '%s\n' "$c"; return 0; }
  done
  return 1
}

es_termux() { [ -n "${PREFIX:-}" ] && command -v pkg >/dev/null 2>&1; }
es_ubuntu() { [ -r /etc/os-release ] && grep -qi '^ID=ubuntu' /etc/os-release; }
soy_root() { [ "$(id -u 2>/dev/null || echo 1)" = "0" ]; }
sudo_si_hace_falta() { if soy_root; then "$@"; else sudo "$@"; fi; }

instalar_chromium() {
  if chromium_bin >/dev/null; then say "Chromium ya está: $(chromium_bin)"; return 0; fi
  if es_termux; then
    # Mismo camino que usa Arenita para el escritorio X11: Chromium vive en tur-repo.
    say "Instalando Chromium desde tur-repo (sin escritorio completo)…"
    apt-get update && apt-get install -y $KEEP_CONFIGS tur-repo && apt-get update \
      && apt-get install -y $KEEP_CONFIGS chromium \
      || die "no se pudo instalar Chromium con pkg/apt. Revisá el registro de arriba."
  elif es_ubuntu; then
    say "Instalando Chromium .deb de xtradeb/apps (el de Ubuntu es snap y no corre aquí)…"
    local codename
    codename="$(. /etc/os-release && printf '%s' "${VERSION_CODENAME:-}")"
    [ -n "$codename" ] || die "no pude leer VERSION_CODENAME de /etc/os-release"
    sudo_si_hace_falta bash -c "
      set -e
      export DEBIAN_FRONTEND=noninteractive
      command -v curl >/dev/null || { apt-get update && apt-get install -y --no-install-recommends ca-certificates curl; }
      mkdir -p /etc/apt/keyrings
      curl -fsSL --retry 3 'https://keyserver.ubuntu.com/pks/lookup?op=get&options=mr&search=0x$XTRADEB_KEY_FINGERPRINT' -o /etc/apt/keyrings/xtradeb.asc.part
      mv -f /etc/apt/keyrings/xtradeb.asc.part /etc/apt/keyrings/xtradeb.asc
      chmod 644 /etc/apt/keyrings/xtradeb.asc
      echo 'deb [signed-by=/etc/apt/keyrings/xtradeb.asc] https://ppa.launchpadcontent.net/xtradeb/apps/ubuntu $codename main' > /etc/apt/sources.list.d/xtradeb-apps.list
      printf 'Package: chromium* firefox*\nPin: release o=LP-PPA-xtradeb-apps\nPin-Priority: 1001\n' > /etc/apt/preferences.d/arenita-xtradeb
      apt-get update && apt-get install -y --no-install-recommends $KEEP_CONFIGS chromium
    " || die "no se pudo instalar Chromium en Ubuntu. Revisá el registro de arriba."
  else
    die "no reconozco este entorno. Instalá Chromium con tu gestor de paquetes y volvé a correr: bash arenita-browser.sh instalar"
  fi
  chromium_bin >/dev/null || die "Chromium se instaló pero no aparece en el PATH"
}

instalar_node() {
  if command -v node >/dev/null 2>&1 && command -v npm >/dev/null 2>&1; then
    say "Node ya está: $(node --version)"
    return 0
  fi
  if es_termux; then
    say "Instalando Node LTS…"
    pkg install -y nodejs-lts npm || die "no se pudo instalar Node con pkg"
  elif command -v apt-get >/dev/null 2>&1; then
    say "Instalando Node con apt…"
    sudo_si_hace_falta bash -c "export DEBIAN_FRONTEND=noninteractive; apt-get update && apt-get install -y --no-install-recommends nodejs npm" \
      || die "no se pudo instalar Node con apt"
  else
    die "instalá Node.js 18+ y volvé a intentarlo"
  fi
}

# Escribe el proyecto chiquito (sin descargar nada): helper + prueba.
preparar() {
  mkdir -p "$DIR"
  [ -f "$DIR/package.json" ] || cat > "$DIR/package.json" <<'JSON'
{
  "name": "arenita-browser",
  "private": true,
  "type": "module",
  "description": "Chromium del sistema + playwright-core para agentes de Arenita (sin descargar navegadores)"
}
JSON
  cat > "$DIR/arenita-browser.mjs" <<'JS'
// Helper liviano: playwright-core + el Chromium del sistema de Arenita.
// No descarga navegadores. Uso:
//   import { abrirNavegador } from "./arenita-browser.mjs";
//   const { browser, page } = await abrirNavegador();
//   await page.goto("https://example.com");
//   await browser.close();
import { chromium } from "playwright-core";
import { execFileSync } from "node:child_process";

export function rutaChromium() {
  if (process.env.CHROMIUM_PATH) return process.env.CHROMIUM_PATH;
  for (const nombre of ["chromium", "chromium-browser", "google-chrome", "google-chrome-stable", "chrome"]) {
    try {
      const ruta = execFileSync("sh", ["-c", `command -v ${nombre}`], { encoding: "utf8" }).trim();
      if (ruta) return ruta;
    } catch { /* sigue probando */ }
  }
  throw new Error("No encontré Chromium. Corré: bash arenita-browser.sh instalar");
}

export async function abrirNavegador(opciones = {}) {
  const browser = await chromium.launch({
    executablePath: rutaChromium(),
    headless: opciones.headless !== false,
    args: [
      "--no-sandbox",            // en el teléfono no hay sandbox de Chromium
      "--disable-dev-shm-usage", // /dev/shm chiquito en Android
      "--disable-gpu",
      "--disable-extensions",
      "--disable-background-networking",
      "--no-first-run",
      "--mute-audio",
    ],
  });
  const context = await browser.newContext({
    // Pantalla de teléfono por defecto: así se prueba como lo ve Lenner.
    viewport: opciones.viewport || { width: 412, height: 915 },
    isMobile: true,
    hasTouch: true,
    deviceScaleFactor: 2,
    locale: "es-NI",
    userAgent: opciones.userAgent,
  });
  // Modo ligero (ARENITA_BROWSER_LIGERO=1): no bajar video/audio ni fuentes
  // pesadas. Útil para leer texto y estructura gastando pocos datos.
  if (process.env.ARENITA_BROWSER_LIGERO === "1") {
    await context.route("**/*", (route) => {
      const tipo = route.request().resourceType();
      if (tipo === "media" || tipo === "font") return route.abort();
      return route.continue();
    });
  }
  const page = await context.newPage();
  return { browser, context, page };
}
JS
  cat > "$DIR/prueba.mjs" <<'JS'
// Prueba real: abre una página, lee el título y guarda captura de teléfono.
import { abrirNavegador } from "./arenita-browser.mjs";
import { fileURLToPath } from "node:url";
import path from "node:path";

const url = process.argv[2] || "data:text/html,<title>Arenita</title><h1 style='font-family:sans-serif'>Arenita: Chromium + Playwright OK</h1>";
const captura = path.join(path.dirname(fileURLToPath(import.meta.url)), "captura.png");
const { browser, page } = await abrirNavegador();
try {
  await page.goto(url, { waitUntil: "domcontentloaded", timeout: 45000 });
  const titulo = await page.title();
  await page.screenshot({ path: captura });
  console.log(`OK titulo="${titulo}" captura=${captura}`);
} finally {
  await browser.close();
}
JS
  say "Proyecto listo en $DIR"
  local vsrc
  if vsrc="$(viewer_source)" && [ "$vsrc" != "$DIR/arenita-browser-viewer.mjs" ]; then
    cp -f "$vsrc" "$DIR/arenita-browser-viewer.mjs"
  fi
}

instalar() {
  instalar_node
  instalar_chromium
  preparar
  say "Instalando solo playwright-core (sin descargar navegadores)…"
  ( cd "$DIR" && PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD=1 npm install --no-audit --no-fund playwright-core@latest ) \
    || die "falló npm install playwright-core"
  say ""
  estado
  say ""
  say "Probalo con:  bash arenita-browser.sh prueba"
}

estado() {
  say "== Navegador liviano de Arenita =="
  if command -v node >/dev/null 2>&1; then say "Node:        $(node --version) ($(command -v node))"; else say "Node:        NO instalado"; fi
  local bin; bin="$(chromium_bin || true)"
  if [ -n "$bin" ]; then say "Chromium:    $bin ($("$bin" --version 2>/dev/null | head -1))"; else say "Chromium:    NO instalado"; fi
  if [ -d "$DIR/node_modules/playwright-core" ]; then
    local v; v="$(node -p "require('$DIR/node_modules/playwright-core/package.json').version" 2>/dev/null || echo '?')"
    say "Playwright:  playwright-core $v (sin navegadores descargados)"
  else
    say "Playwright:  NO instalado (bash arenita-browser.sh instalar)"
  fi
  [ -d "$DIR" ] && say "Ocupa:       $(du -sh "$DIR" 2>/dev/null | cut -f1) en $DIR"
  say "Visible:     para navegar a la vista usá el navegador integrado de Arenita; esto es headless para agentes."
  say "Visor vivo:  bash arenita-browser.sh visor [url]  (WebSocket + Chromium real para el visor del chat)"
}

prueba() {
  [ -d "$DIR/node_modules/playwright-core" ] || die "primero: bash arenita-browser.sh instalar"
  ( cd "$DIR" && node prueba.mjs "${1:-}" )
}

# Visor en vivo: Chromium real + WebSocket (el agente/la app se conectan para ver la página en el chat).
visor() {
  [ -d "$DIR/node_modules/playwright-core" ] || die "primero: bash arenita-browser.sh instalar"
  local vsrc
  if vsrc="$(viewer_source)" && [ "$vsrc" != "$DIR/arenita-browser-viewer.mjs" ]; then
    cp -f "$vsrc" "$DIR/arenita-browser-viewer.mjs"
  fi
  [ -f "$DIR/arenita-browser-viewer.mjs" ] || die "falta arenita-browser-viewer.mjs; corré: bash arenita-browser.sh preparar"
  ( cd "$DIR" && node arenita-browser-viewer.mjs "$@" )
}

config() {
  local bin; bin="$(chromium_bin || echo chromium)"
  cat <<EOF
CHROMIUM_PATH=$bin
Proyecto: $DIR
En tu código (Node):
  import { abrirNavegador } from "$DIR/arenita-browser.mjs";
  const { browser, page } = await abrirNavegador();
  await page.goto("https://example.com");
  await page.screenshot({ path: "captura.png" });
  await browser.close();
Modo ligero (menos datos):  ARENITA_BROWSER_LIGERO=1 node tu-script.mjs
Visor en vivo (WebSocket + pantalla real para el visor del chat):
  bash arenita-browser.sh visor [url] [--port 8765] [--host 127.0.0.1]
  import { startViewerSidecar } from "$DIR/arenita-browser-viewer.mjs";
  const visor = await startViewerSidecar({ url: "https://example.com", port: 8765 });
  await visor.click(120, 340); await visor.type("hola"); await visor.scroll(0, 400);
  await visor.navigate("https://example.org"); await visor.stop();
No instales el paquete "playwright" completo: descarga 3 navegadores.
EOF
}

case "${1:-ayuda}" in
  instalar|install) instalar ;;
  preparar) preparar ;;
  estado|status) estado ;;
  prueba|test) shift; prueba "${1:-}" ;;
  visor|viewer|vivo) shift; visor "$@" ;;
  config) config ;;
  *) say "Uso: bash arenita-browser.sh instalar|estado|prueba [url]|visor [url]|config" ;;
esac
