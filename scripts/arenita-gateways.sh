#!/usr/bin/env bash
# Arenita — gateways de modelos gratis: FreeLLMAPI + OmniRoute
# Se corre DENTRO del entorno Linux de Arenita (terminal de la app), no en una PC.
#
# Uso:
#   arenita-gateways.sh instalar [omniroute|freellmapi|ambos]
#   arenita-gateways.sh iniciar  [omniroute|freellmapi]
#   arenita-gateways.sh estado
#   arenita-gateways.sh config   # imprime los datos para pegar en Arenita
#   arenita-gateways.sh arena    # conectar Arena API (oficial) a Claude Code/Codex/OpenCode
#   arenita-gateways.sh arena-config
#
# Qué hace cada uno (ver ARENITA-GATEWAYS.md para el análisis completo):
#   OmniRoute   http://127.0.0.1:20128/v1  (panel en /)   npm: omniroute
#   FreeLLMAPI  http://127.0.0.1:3001/v1   (panel en /)   git: tashfeenahmed/freellmapi
# Ambos son servidores Node locales compatibles con OpenAI (y Anthropic/Gemini).
# No dan tokens por sí solos: agrupan las cuotas gratis de TUS cuentas/claves.
set -euo pipefail

OMNI_PORT="${OMNI_PORT:-20128}"
FREE_PORT="${FREE_PORT:-3001}"
LOG_DIR="${HOME}/.arenita-gateways"
FLM_DIR="${FLM_DIR:-${HOME}/freellmapi}"
ARENA_SETUP_URL="${ARENA_SETUP_URL:-https://platform.arena.ai/setup.sh}"
NAV_UA="Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
mkdir -p "$LOG_DIR"

decir() { printf '\n== %s\n' "$*"; }

node_major() {
  if ! command -v node >/dev/null 2>&1; then echo 0; return 0; fi
  local v
  v=$(node --version 2>/dev/null || true)
  v="${v#v}"
  case "${v%%.*}" in
    ''|*[!0-9]*) echo 0 ;;
    *) echo "${v%%.*}" ;;
  esac
}

asegurar_node() {
  if [ "$(node_major)" -ge 22 ]; then
    decir "Node $(node --version) listo"
    return 0
  fi
  decir "Instalando Node 22+ (una sola vez)…"
  if command -v pkg >/dev/null 2>&1; then
    pkg install -y nodejs-lts
    if [ "$(node_major)" -lt 22 ]; then
      decir "nodejs-lts quedó viejo ($(node --version 2>/dev/null || echo ninguno)); instalo Node actual…"
      pkg install -y nodejs
    fi
  elif command -v apt-get >/dev/null 2>&1; then
    apt-get update && apt-get install -y nodejs npm
  else
    echo "No encontré pkg ni apt-get. Instalá Node 22+ a mano y reintentá." >&2
    exit 1
  fi
  if [ "$(node_major)" -lt 22 ]; then
    echo "Node instalado: $(node --version 2>/dev/null || echo ninguno). Se necesita Node 22 o superior." >&2
    exit 1
  fi
}

instalar_omniroute() {
  asegurar_node
  decir "Instalando OmniRoute (npm global)…"
  npm install -g omniroute
  decir "OmniRoute instalado: $(omniroute --version 2>/dev/null || echo ok)"
}

# FreeLLMAPI: el paquete npm 'freellmapi' es SOLO el CLI de configuración de
# agentes; el servidor/dashboard hay que correrlo desde el repo oficial.
freellmapi_instalado() {
  [ -f "$FLM_DIR/server/dist/index.js" ]
}

asegurar_env_freellmapi() {
  local envf="$FLM_DIR/.env" key
  if grep -qE '^ENCRYPTION_KEY=.+' "$envf" 2>/dev/null; then return 0; fi
  key=$(node -e 'console.log(require("crypto").randomBytes(32).toString("hex"))')
  if [ ! -f "$envf" ]; then : > "$envf"; chmod 600 "$envf"; fi
  printf '\nENCRYPTION_KEY=%s\n' "$key" >> "$envf"
  decir "Generé ENCRYPTION_KEY para FreeLLMAPI en $envf"
}

instalar_freellmapi() {
  asegurar_node
  if ! command -v git >/dev/null 2>&1; then
    echo "Falta git. Instalalo con: pkg install -y git" >&2
    exit 1
  fi
  if [ ! -d "$FLM_DIR/.git" ]; then
    decir "Descargando FreeLLMAPI (git clone)…"
    git clone --depth 1 https://github.com/tashfeenahmed/freellmapi.git "$FLM_DIR"
  else
    decir "Actualizando FreeLLMAPI…"
    git -C "$FLM_DIR" pull --ff-only || true
  fi
  decir "Instalando dependencias de FreeLLMAPI (puede tardar varios minutos)…"
  # --include=dev: sin esto npm puede omitir tsc y la compilación falla (código 127).
  ( cd "$FLM_DIR" && npm install --include=dev --no-audit --no-fund --workspace server --workspace shared )
  decir "Compilando FreeLLMAPI…"
  ( cd "$FLM_DIR" && npm run build -w server )
  asegurar_env_freellmapi
  decir "FreeLLMAPI listo para arrancar con: $0 iniciar freellmapi"
}

corriendo() { # puerto -> 0 si responde
  # Sin -f: /v1/models pide clave (401) aunque el servidor esté bien encendido.
  curl -sS -o /dev/null -m 2 "http://127.0.0.1:$1/v1/models" >/dev/null 2>&1
}

# Un solo paso para el botón del chat: instala si falta y enciende.
activar() {
  freellmapi_instalado || instalar_freellmapi
  iniciar freellmapi
  corriendo "$FREE_PORT"
}

iniciar_omniroute() {
  if corriendo "$OMNI_PORT"; then decir "OmniRoute ya corre en :$OMNI_PORT"; return 0; fi
  if ! command -v omniroute >/dev/null 2>&1; then
    echo "OmniRoute no está instalado. Instalalo primero con: $0 instalar omniroute" >&2
    return 1
  fi
  decir "Arrancando OmniRoute en http://127.0.0.1:$OMNI_PORT (panel) …"
  # OmniRoute lee OMNIROUTE_PORT/PORT (por defecto 20128) y HOST para la interfaz.
  PORT="$OMNI_PORT" OMNIROUTE_PORT="$OMNI_PORT" HOST=127.0.0.1 \
    nohup omniroute >"$LOG_DIR/omniroute.log" 2>&1 &
}

iniciar_freellmapi() {
  if corriendo "$FREE_PORT"; then decir "FreeLLMAPI ya corre en :$FREE_PORT"; return 0; fi
  if ! freellmapi_instalado; then
    echo "FreeLLMAPI no está instalado todavía. Usá: $0 instalar freellmapi" >&2
    return 1
  fi
  asegurar_env_freellmapi
  decir "Arrancando FreeLLMAPI en http://127.0.0.1:$FREE_PORT (panel) …"
  # Sin Docker en el teléfono: build de producción directo con Node.
  ( cd "$FLM_DIR" && PORT="$FREE_PORT" HOST=127.0.0.1 \
      nohup node server/dist/index.js >"$LOG_DIR/freellmapi.log" 2>&1 & )
}

iniciar() {
  local puerto log i
  case "${1:-}" in
    omniroute)
      iniciar_omniroute || exit 1
      puerto="$OMNI_PORT"; log="$LOG_DIR/omniroute.log"
      ;;
    freellmapi)
      iniciar_freellmapi || exit 1
      puerto="$FREE_PORT"; log="$LOG_DIR/freellmapi.log"
      ;;
    *) echo "Uso: $0 iniciar [omniroute|freellmapi]" >&2; exit 1 ;;
  esac
  # Espera hasta ~12 s a que el puerto responda.
  for i in 1 2 3 4 5 6; do
    corriendo "$puerto" && break
    sleep 2
  done
  if ! corriendo "$puerto"; then
    decir "No respondió en http://127.0.0.1:$puerto. Últimas líneas de $log:"
    tail -n 15 "$log" 2>/dev/null || true
  fi
  estado
}

estado() {
  decir "Estado"
  if corriendo "$OMNI_PORT"; then echo "  OmniRoute   CORRIENDO  http://127.0.0.1:$OMNI_PORT/v1"
  else echo "  OmniRoute   detenido   (iniciar: $0 iniciar omniroute)"; fi
  if corriendo "$FREE_PORT"; then echo "  FreeLLMAPI  CORRIENDO  http://127.0.0.1:$FREE_PORT/v1"
  else echo "  FreeLLMAPI  detenido   (iniciar: $0 iniciar freellmapi)"; fi
  echo "  Registros: $LOG_DIR/"
}

config() {
  cat <<EOF

== Pegar en Arenita (una sola vez por gateway)

1) OpenCode → Ajustes → OpenCode → Proveedores → Proveedor personalizado:
   Nombre: OmniRoute (gratis)   URL base: http://127.0.0.1:$OMNI_PORT/v1
   Clave:  la del panel de OmniRoute (o "omniroute" si no pide)
   Modelo: auto   (o auto/coding)
   Nombre: FreeLLMAPI (gratis)  URL base: http://127.0.0.1:$FREE_PORT/v1
   Clave:  la clave unificada freellmapi-… del panel → Keys
   Modelo: auto

2) Claude Code (usa el formato Anthropic de ambos gateways):
   ANTHROPIC_BASE_URL=http://127.0.0.1:$OMNI_PORT
   ANTHROPIC_AUTH_TOKEN=<clave del panel>
   o con FreeLLMAPI: npx freellmapi setup-claude --url http://127.0.0.1:$FREE_PORT --api-key <clave unificada>

3) Codex: proveedor personalizado con la misma URL /v1 y modelo auto.

4) Antigravity (agy): NO acepta endpoint personalizado; sigue con tu cuenta
   Google. Los gateways alimentan a OpenCode, Claude Code y Codex.

Antes de chatear: abrí el panel del gateway en el navegador de Arenita,
conectá al menos una cuenta gratis (Groq, Gemini, OpenRouter…) y recién
ahí hay modelos. Sin cuentas conectadas no hay tokens, aunque el video
diga "9.000 millones".
EOF
}

descargar_setup_arena() { # destino -> 0 si bajó un script bash válido
  local tmp="$1" code
  if ! code=$(curl -sSL --connect-timeout 15 -m 60 \
      -A "$NAV_UA" \
      -H "Accept: text/x-shellscript,text/plain,*/*" \
      -o "$tmp" -w '%{http_code}' "$ARENA_SETUP_URL"); then
    code="000"
  fi
  if [ "$code" != "200" ]; then
    echo "No pude descargar $ARENA_SETUP_URL (HTTP ${code})." >&2
    if [ "$code" = "403" ] || [ "$code" = "429" ] || [ "$code" = "503" ]; then
      echo "Arena (Cloudflare/WAF) bloqueó la descarga desde esta conexión." >&2
      echo "Pasa a menudo en datos móviles o IPs compartidas; probá por Wi-Fi" >&2
      echo "o abrí https://platform.arena.ai en el navegador de Arenita." >&2
    fi
    if [ -s "$tmp" ] && grep -qiE 'cloudflare|attention required|has sido bloqueado|access denied' "$tmp"; then
      echo "La respuesta recibida es una página de bloqueo, no el instalador." >&2
    fi
    return 1
  fi
  if ! head -1 "$tmp" | grep -q '^#!'; then
    echo "Lo descargado no parece un script de bash (¿HTML de error?). Primeras líneas:" >&2
    head -5 "$tmp" >&2 || true
    return 1
  fi
  return 0
}

arena() {
  asegurar_node || true
  decir "Conectando Arena API (script oficial de platform.arena.ai)…"
  decir "Se abre el navegador para iniciar sesión con TU cuenta. La clave queda en tu teléfono, nunca en el chat."
  local tmp="$LOG_DIR/arena-setup.sh"
  rm -f "$tmp"
  if ! descargar_setup_arena "$tmp"; then
    echo >&2
    echo "El instalador automático de Arena no se pudo descargar." >&2
    echo "Alternativas:" >&2
    echo "  1) Reintentá conectado a Wi-Fi (las IPs de datos móviles suelen estar bloqueadas)." >&2
    echo "  2) Abrí https://platform.arena.ai en el navegador, iniciá sesión, creá tu clave de API y pegala a mano en tu agente con los datos de abajo." >&2
    arena_config
    exit 1
  fi
  if ! bash "$tmp"; then
    echo "El instalador de Arena terminó con error. Revisá la salida de arriba." >&2
    exit 1
  fi
  arena_config
}

arena_config() {
  cat <<'EOF'

== Arena API en Arenita
Panel de cuenta y claves: https://platform.arena.ai  (documentación en /docs)
OpenCode / Codex (formato OpenAI):
  URL base: https://api.preview.arena.ai/v1
  Clave:    tu clave de Arena (panel platform.arena.ai)
  Modelo:   coding-router-preview  (o el modelo que elijas en su panel)
Claude Code (formato Anthropic):
  ANTHROPIC_BASE_URL=https://api.preview.arena.ai
  ANTHROPIC_AUTH_TOKEN=<tu clave de Arena>
OpenAI SDK / otros:
  OPENAI_BASE_URL=https://api.preview.arena.ai/v1
  OPENAI_API_KEY=<tu clave de Arena>
Notas:
- Si platform.arena.ai muestra "has sido bloqueado" (Cloudflare/WAF), suele
  ser la red/IP (típico en datos móviles). Probá con Wi-Fi u otra conexión.
- Arena API cobra créditos por uso; los créditos gratis de cuenta nueva
  no están garantizados. Revisá tu saldo en platform.arena.ai antes de usar.
EOF
}

case "${1:-}" in
  instalar)
    case "${2:-ambos}" in
      omniroute) instalar_omniroute ;;
      freellmapi) instalar_freellmapi ;;
      ambos) instalar_omniroute; instalar_freellmapi ;;
      *) echo "Uso: $0 instalar [omniroute|freellmapi|ambos]" >&2; exit 1 ;;
    esac
    config
    ;;
  activar) activar ;;
  iniciar) iniciar "${2:-}" ;;
  estado) estado ;;
  config) config ;;
  arena) arena ;;
  arena-config) arena_config ;;
  *) echo "Uso: $0 [instalar|iniciar|estado|config|arena|arena-config]" >&2; exit 1 ;;
esac
