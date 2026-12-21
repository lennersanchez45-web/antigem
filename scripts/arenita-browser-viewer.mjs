#!/usr/bin/env node
// Arenita: visor de navegador en vivo para agentes (Playwright-core + Chromium del sistema).
//
// Reutilizable: exporta startViewerSidecar() para que cualquier agente o script abra un navegador real
// (pestañas, URL, carga, errores) y lo transmita por WebSocket (texto JSON con el estado + fotogramas JPEG
// reales del screencast de DevTools) al visor integrado en el chat de Arenita. También se puede usar como
// CLI (node arenita-browser-viewer.mjs [url] [--port 8765]).
//
// No usa dependencias extra: el servidor WebSocket es Node puro y Playwright-core ya vive en ~/arenita-browser.

import http from "node:http";
import { createHash, randomUUID } from "node:crypto";
import { execFileSync } from "node:child_process";
import { fileURLToPath } from "node:url";
import path from "node:path";

const WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";

/** Busca el Chromium del sistema igual que arenita-browser.mjs. */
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

/** Normaliza lo que escribe el agente o el usuario: palabras -> búsqueda, dominio -> https:// */
export function normalizarUrl(texto) {
  const s = String(texto || "").trim();
  if (!s) return "about:blank";
  if (/^(https?|file|data|about):/i.test(s)) return s;
  if (/^(localhost|127\.0\.0\.1|0\.0\.0\.0)(:\d+)?(\/|$)/i.test(s)) return "http://" + s;
  if (/^[\w-]+(\.[\w-]+)+(:\d+)?(\/.*)?$/.test(s)) return "https://" + s;
  return "https://www.google.com/search?q=" + encodeURIComponent(s);
}

function clip(s, n) {
  const t = String(s == null ? "" : s).replace(/\s+/g, " ").trim();
  return t.length > n ? t.slice(0, n - 1) + "…" : t;
}

/**
 * Script de inicio inyectado en cada página: dibuja el cursor real del agente, clics, texto escrito,
 * búsqueda, elemento seleccionado, desplazamiento vertical/horizontal y el rótulo de lo que hace.
 * Nunca intercepta toques (pointer-events: none) y no depende de la app.
 */
function instalarOverlay() {
  if (window.top !== window || window.__arenitaViewer) return;
  // Local al navegador: Playwright serializa esta función y no captura variables del módulo Node.
  const clip = (s, n) => {
    const t = String(s == null ? "" : s).replace(/\s+/g, " ").trim();
    return t.length > n ? t.slice(0, n - 1) + "…" : t;
  };
  let glowTimer = null;
  let labelTimer = null;
  const chipTimers = {};
  let cursor = { x: 0.5, y: 0.5, has: false };

  function ensure() {
    let root = document.getElementById("__arenita-viewer-overlay");
    if (root) return root;
    root = document.createElement("div");
    root.id = "__arenita-viewer-overlay";
    root.setAttribute("aria-hidden", "true");
    root.style.cssText = "position:fixed;inset:0;pointer-events:none;z-index:2147483647;overflow:hidden;font-family:system-ui,-apple-system,'Segoe UI',Roboto,sans-serif;";
    const style = document.createElement("style");
    style.textContent = `
      @keyframes __avRipple { from { transform: translate(-50%,-50%) scale(.35); opacity: .95 } to { transform: translate(-50%,-50%) scale(1.65); opacity: 0 } }
      @keyframes __avPulse { 0%,100% { opacity: .45 } 50% { opacity: 1 } }
    `;
    (document.head || document.documentElement).appendChild(style);
    (document.body || document.documentElement).appendChild(root);
    return root;
  }
  function glow() {
    const root = ensure();
    let frame = root.querySelector("[data-av=frame]");
    if (!frame) {
      frame = document.createElement("div");
      frame.dataset.av = "frame";
      frame.style.cssText = "position:absolute;inset:0;border:2.5px solid rgba(217,119,87,.9);box-shadow:inset 0 0 0 5px rgba(217,119,87,.18);opacity:0;transition:opacity .25s;animation:__avPulse 1.4s ease-in-out infinite;";
      root.appendChild(frame);
    }
    frame.style.opacity = "1";
    clearTimeout(glowTimer);
    glowTimer = setTimeout(() => { frame.style.opacity = "0"; }, 3500);
  }
  function showChip(id, text) {
    const root = ensure();
    let stack = root.querySelector("[data-av=chips]");
    if (!stack) {
      stack = document.createElement("div");
      stack.dataset.av = "chips";
      stack.style.cssText = "position:absolute;left:10px;bottom:10px;display:flex;flex-direction:column;gap:4px;align-items:flex-start;max-width:78vw;";
      root.appendChild(stack);
    }
    let chip = stack.querySelector(`[data-av-chip="${id}"]`);
    if (!chip) {
      chip = document.createElement("div");
      chip.dataset.avChip = id;
      stack.appendChild(chip);
    }
    chip.textContent = text;
    chip.style.cssText = "background:rgba(24,24,24,.92);color:#fff;font-size:12px;font-weight:500;padding:5px 10px;border-radius:999px;max-width:100%;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;box-shadow:0 2px 8px rgba(0,0,0,.25);";
    clearTimeout(chipTimers[id]);
    chipTimers[id] = setTimeout(() => { chip.remove(); }, 5000);
  }
  function setCursor(x, y) {
    const root = ensure();
    let svg = root.querySelector("[data-av=cursor]");
    if (!svg) {
      svg = document.createElementNS("http://www.w3.org/2000/svg", "svg");
      svg.dataset.av = "cursor";
      svg.setAttribute("width", "22");
      svg.setAttribute("height", "22");
      svg.setAttribute("viewBox", "0 0 24 24");
      svg.style.cssText = "position:absolute;left:0;top:0;filter:drop-shadow(0 1px 2px rgba(0,0,0,.35));transition:transform .16s ease-out;will-change:transform;";
      svg.innerHTML = '<path d="M4 2 L4 20 L9 15 L12 22 L15 20.5 L12 14 L19 14 Z" fill="#fff" stroke="#1f1f1f" stroke-width="1.5" stroke-linejoin="round"/>';
      root.appendChild(svg);
    }
    cursor = { x, y, has: true };
    svg.style.transform = `translate(${x}px, ${y}px)`;
    return root;
  }
  const clamp = (v, a, b) => Math.max(a, Math.min(b, v));

  window.__arenitaViewer = {
    pointer(x, y) {
      const root = setCursor(x, y);
      glow();
      const l = root.querySelector("[data-av=label]");
      if (l) placeLabel(root, l);
    },
    click(x, y) {
      const root = setCursor(x, y);
      glow();
      const dot = document.createElement("div");
      dot.style.cssText = `position:absolute;left:${x}px;top:${y}px;width:34px;height:34px;border-radius:50%;border:2px solid #d97757;background:rgba(217,119,87,.22);animation:__avRipple .48s ease-out forwards;`;
      root.appendChild(dot);
      setTimeout(() => dot.remove(), 520);
    },
    typing(text) {
      glow();
      showChip("typing", 'Typing "' + String(text || "").slice(0, 44) + (String(text || "").length > 44 ? "…" : "") + '"');
    },
    typingPassword() {
      glow();
      showChip("typing", "Typing a password");
    },
    searching(query) {
      glow();
      showChip("search", 'Looking for "' + String(query || "").slice(0, 44) + '"');
    },
    select(x, y, w, h, label) {
      if (!(w > 0 && h > 0)) return;
      const root = ensure();
      glow();
      let box = root.querySelector("[data-av=selection]");
      if (!box) {
        box = document.createElement("div");
        box.dataset.av = "selection";
        box.style.cssText = "position:absolute;border:2px solid #2bb3c0;background:rgba(43,179,192,.14);border-radius:6px;box-sizing:border-box;transition:all .12s;";
        root.appendChild(box);
      }
      box.style.left = `${x}px`;
      box.style.top = `${y}px`;
      box.style.width = `${w}px`;
      box.style.height = `${h}px`;
      box.style.display = "block";
      let lab = root.querySelector("[data-av=selectionLabel]");
      if (label) {
        if (!lab) {
          lab = document.createElement("div");
          lab.dataset.av = "selectionLabel";
          root.appendChild(lab);
        }
        lab.textContent = clip(label, 48);
        lab.style.cssText = `position:absolute;left:${clamp(x, 4, Math.max(4, innerWidth - 200))}px;top:${clamp(y + h + 5, 4, Math.max(4, innerHeight - 28))}px;background:rgba(24,24,24,.95);color:#fff;font-size:11px;font-weight:500;padding:3px 8px;border-radius:6px;max-width:70vw;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;display:block;`;
        clearTimeout(chipTimers.selection);
        chipTimers.selection = setTimeout(() => { lab && lab.remove(); box && box.remove(); }, 5500);
      }
    },
    scroll(dx, dy) {
      const root = ensure();
      glow();
      const vertical = Math.abs(dy) > 0.5;
      const dir = vertical ? (dy > 0 ? 1 : -1) : (dx > 0 ? 1 : -1);
      const arrow = document.createElement("div");
      arrow.textContent = vertical ? (dir > 0 ? "↓" : "↑") : (dir > 0 ? "→" : "←");
      const baseX = vertical ? innerWidth - 34 : innerWidth / 2;
      const baseY = vertical ? innerHeight / 2 : innerHeight - 36;
      arrow.style.cssText = `position:absolute;left:${baseX}px;top:${baseY}px;width:34px;height:34px;display:flex;align-items:center;justify-content:center;border-radius:50%;background:rgba(24,24,24,.78);color:#d97757;font-size:20px;font-weight:700;box-sizing:border-box;`;
      root.appendChild(arrow);
      const move = vertical ? `translate(0, ${dir * 46}px)` : `translate(${dir * 46}px, 0)`;
      try {
        const anim = arrow.animate(
          [{ transform: "translate(0, 0)", opacity: 1 }, { transform: move, opacity: 0 }],
          { duration: 700, easing: "ease-out" }
        );
        anim.onfinish = () => arrow.remove();
      } catch { setTimeout(() => arrow.remove(), 700); }
    },
    caption(text) {
      const root = ensure();
      glow();
      let l = root.querySelector("[data-av=label]");
      if (!l) {
        l = document.createElement("div");
        l.dataset.av = "label";
        l.style.cssText = "position:absolute;background:rgba(217,119,87,.96);color:#fff;font-size:12px;font-weight:500;padding:4px 10px;border-radius:999px;max-width:70vw;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;box-shadow:0 2px 8px rgba(0,0,0,.22);";
        root.appendChild(l);
      }
      l.textContent = clip(text, 56);
      l.style.display = "block";
      placeLabel(root, l);
      clearTimeout(labelTimer);
      labelTimer = setTimeout(() => { l.style.display = "none"; }, 6000);
    },
    clear() {
      const root = document.getElementById("__arenita-viewer-overlay");
      if (root) root.innerHTML = "";
    }
  };

  function placeLabel(root, l) {
    const w = l.offsetWidth || 120, h = l.offsetHeight || 24;
    let x, y;
    if (cursor.has) {
      x = cursor.x + 18; y = cursor.y + 22;
      if (x + w > innerWidth - 6) x = cursor.x - w - 6;
      if (y + h > innerHeight - 6) y = cursor.y - h - 6;
    } else {
      x = (innerWidth - w) / 2; y = 10;
    }
    l.style.left = `${clamp(x, 4, Math.max(4, innerWidth - w - 4))}px`;
    l.style.top = `${clamp(y, 4, Math.max(4, innerHeight - h - 4))}px`;
  }
}

// ======================= WebSocket mínimo (RFC 6455) =======================

function wsAccept(key) {
  return createHash("sha1").update(key + WS_GUID).digest("base64");
}

function frameWs(opcode, payload) {
  const len = payload.length;
  let header;
  if (len < 126) {
    header = Buffer.from([0x80 | opcode, len]);
  } else if (len <= 0xffff) {
    header = Buffer.alloc(4);
    header[0] = 0x80 | opcode; header[1] = 126; header.writeUInt16BE(len, 2);
  } else {
    header = Buffer.alloc(10);
    header[0] = 0x80 | opcode; header[1] = 127;
    header.writeUInt32BE(Math.floor(len / 0x100000000), 2);
    header.writeUInt32BE(len >>> 0, 6);
  }
  return Buffer.concat([header, payload]);
}

function attachWsClient(socket, onText) {
  let buf = Buffer.alloc(0);
  let fragments = [];
  let fragmentOpcode = 0;
  let closed = false;

  const sendFrame = (opcode, payload) => {
    if (closed || socket.destroyed) return;
    try { socket.write(frameWs(opcode, payload)); } catch { /* se limpia en close */ }
  };

  socket.on("data", (chunk) => {
    buf = Buffer.concat([buf, chunk]);
    while (true) {
      if (buf.length < 2) return;
      const b0 = buf[0], b1 = buf[1];
      const fin = (b0 & 0x80) !== 0;
      const opcode = b0 & 0x0f;
      const masked = (b1 & 0x80) !== 0;
      let len = b1 & 0x7f;
      let off = 2;
      if (len === 126) {
        if (buf.length < off + 2) return;
        len = buf.readUInt16BE(off); off += 2;
      } else if (len === 127) {
        if (buf.length < off + 8) return;
        const hi = buf.readUInt32BE(off), lo = buf.readUInt32BE(off + 4);
        len = hi * 0x100000000 + lo; off += 8;
      }
      if (len > 4 * 1024 * 1024) { socket.destroy(); return; }
      let mask = null;
      if (masked) {
        if (buf.length < off + 4) return;
        mask = buf.subarray(off, off + 4); off += 4;
      }
      if (buf.length < off + len) return;
      const payload = Buffer.from(buf.subarray(off, off + len));
      buf = buf.subarray(off + len);
      if (mask) for (let i = 0; i < payload.length; i++) payload[i] ^= mask[i & 3];

      if (opcode === 0x8) { // close
        sendFrame(0x8, Buffer.alloc(0));
        closed = true;
        try { socket.end(); } catch { /* ignore */ }
        return;
      }
      if (opcode === 0x9) { sendFrame(0xa, payload); continue; }
      if (opcode === 0xa) continue;
      if (opcode === 0x1 || opcode === 0x2) {
        fragmentOpcode = opcode;
        fragments = fin ? [] : [payload];
        if (fin) {
          if (opcode === 0x1) onText(payload.toString("utf8"));
        } else {
          fragments = [payload];
        }
        continue;
      }
      if (opcode === 0x0) {
        fragments.push(payload);
        if (fin) {
          const whole = Buffer.concat(fragments);
          fragments = [];
          if (fragmentOpcode === 0x1) onText(whole.toString("utf8"));
        }
      }
    }
  });
  return {
    sendText: (text) => sendFrame(0x1, Buffer.from(text, "utf8")),
    sendBinary: (bytes) => sendFrame(0x2, bytes),
    ping: () => sendFrame(0x9, Buffer.alloc(0)),
    close: () => { closed = true; sendFrame(0x8, Buffer.alloc(0)); try { socket.end(); } catch { /* ignore */ } },
    isOpen: () => !closed && !socket.destroyed
  };
}

// ======================= visor reutilizable =======================

/**
 * Arranca un navegador real (Playwright-core + Chromium) y lo comparte por WebSocket con el visor del chat.
 *
 * @param {object} [options]
 * @param {string} [options.url] URL inicial (por defecto about:blank)
 * @param {string} [options.host] interfaz del servidor WebSocket (127.0.0.1)
 * @param {number} [options.port] puerto (8765)
 * @param {number} [options.width] ancho de la página (412)
 * @param {number} [options.height] alto de la página (915)
 * @param {boolean} [options.headless] modo sin ventana (true)
 * @param {string} [options.executablePath] ruta a Chromium (por defecto el del sistema)
 * @param {boolean} [options.isMobile] viewport móvil (true)
 * @param {function} [options.onState] callback con cada estado difundido
 * @param {function} [options.onAction] callback(name, detail) para registrar acciones
 */
export async function startViewerSidecar(options = {}) {
  const { chromium } = await import("playwright-core");
  const host = options.host || "127.0.0.1";
  const port = Number(options.port ?? 8765);
  const width = Number(options.width ?? 412);
  const height = Number(options.height ?? 915);
  const headless = options.headless !== false;
  const isMobile = options.isMobile !== false;
  const log = options.logger || ((...a) => console.log(...a));
  const notifyAction = options.onAction || (() => {});

  const browser = await chromium.launch({
    executablePath: options.executablePath || rutaChromium(),
    headless,
    args: [
      "--no-sandbox",
      "--disable-dev-shm-usage",
      "--disable-gpu",
      "--disable-extensions",
      "--disable-background-networking",
      "--no-first-run",
      "--mute-audio",
    ],
  });
  const context = await browser.newContext({
    viewport: { width, height },
    isMobile,
    hasTouch: isMobile,
    deviceScaleFactor: 1,
    locale: "es-NI",
    userAgent: options.userAgent,
  });
  await context.addInitScript(instalarOverlay);

  /** @type {Map<string, any>} */
  const tabs = new Map();
  const knownPages = new WeakSet();
  let activeTab = null;
  let tabSeq = 0;
  let paused = false;
  let stopped = false;
  let captionText = "";
  let captionAt = 0;
  let waiters = [];
  const clients = new Set();

  function caption(text) {
    if (!text) return;
    captionText = clip(text, 64);
    captionAt = Date.now();
  }

  function publicState() {
    const list = [...tabs.values()].map((t) => ({ id: t.id, title: t.title || t.url || "New Tab", url: t.url || "", active: t === activeTab }));
    const cur = activeTab;
    return {
      type: "state",
      url: cur ? cur.url : "",
      title: cur ? (cur.title || cur.url || "") : "",
      loading: !!(cur && cur.loading),
      progress: cur ? cur.progress : 0,
      error: cur ? (cur.error || "") : "",
      caption: Date.now() - captionAt < 12000 ? captionText : "",
      paused,
      stopped,
      tabs: list,
      activeTabId: cur ? cur.id : ""
    };
  }

  function broadcastText(text) {
    for (const c of [...clients]) if (c.isOpen()) c.sendText(text);
  }

  function broadcastBinary(bytes) {
    for (const c of [...clients]) if (c.isOpen()) c.sendBinary(bytes);
  }

  function broadcastState() {
    if (stopped) return;
    const state = publicState();
    try { options.onState && options.onState(state); } catch { /* ignore */ }
    broadcastText(JSON.stringify(state));
  }

  function overlay(fn, ...args) {
    const page = activeTab && activeTab.page;
    if (!page) return;
    const run = () => page.evaluate(({ fn, args }) => {
      const v = window.__arenitaViewer;
      if (v && typeof v[fn] === "function") v[fn].apply(v, args);
    }, { fn, args }).catch(() => {});
    // no bloquear la acción real si la página está navegando
    Promise.race([run(), new Promise((r) => setTimeout(r, 250))]);
  }

  async function refreshTitle(tab) {
    try {
      const t = await tab.page.title();
      if (t) tab.title = t;
    } catch { /* página cerrada o navegando */ }
  }

  async function startCast(tab) {
    if (!tab || !tab.cdp || tab.casting) return;
    try {
      await tab.cdp.send("Page.startScreencast", {
        format: "jpeg", quality: 70, maxWidth: width, maxHeight: height, everyNthFrame: 1
      });
      tab.casting = true;
    } catch { /* DevTools no disponible */ }
  }

  async function stopCast(tab) {
    if (!tab || !tab.cdp || !tab.casting) return;
    tab.casting = false;
    try { await tab.cdp.send("Page.stopScreencast"); } catch { /* ignore */ }
  }

  async function selectTab(tab) {
    if (activeTab === tab) return;
    const prev = activeTab;
    activeTab = tab;
    if (prev) await stopCast(prev);
    await startCast(tab);
    broadcastState();
  }

  async function attachPage(page) {
    if (knownPages.has(page)) return;
    knownPages.add(page);
    const id = "tab-" + (++tabSeq);
    const tab = {
      id, page, cdp: null, casting: false,
      title: "", url: page.url() || "", loading: false, progress: 0, error: ""
    };
    tabs.set(id, tab);
    page.on("framenavigated", (frame) => {
      try {
        if (frame === page.mainFrame()) {
          tab.url = frame.url();
          broadcastState();
        }
      } catch { /* ignore */ }
    });
    page.on("load", async () => {
      tab.loading = false; tab.progress = 100; tab.error = "";
      await refreshTitle(tab);
      broadcastState();
    });
    page.on("domcontentloaded", () => {
      if (tab.loading) tab.progress = Math.max(tab.progress, 60);
      broadcastState();
    });
    page.on("request", (req) => {
      try {
        if (req.isNavigationRequest() && req.frame() === page.mainFrame()) {
          tab.loading = true; tab.progress = Math.max(tab.progress, 10);
          tab.error = ""; tab.url = req.url();
          caption("Opening " + (() => { try { return new URL(req.url()).host.replace(/^www\./, ""); } catch { return clip(req.url(), 24); } })());
          broadcastState();
        }
      } catch { /* ignore */ }
    });
    page.on("crash", () => {
      tab.loading = false; tab.error = "The page crashed";
      broadcastState();
    });
    page.on("close", () => { handleTabClosed(tab); });
    try {
      tab.cdp = await context.newCDPSession(page);
      await tab.cdp.send("Page.enable");
      tab.cdp.on("Page.screencastFrame", async (ev) => {
        if (activeTab === tab && !paused && !stopped) {
          try { broadcastBinary(Buffer.from(ev.data, "base64")); } catch { /* ignore */ }
        }
        try { await tab.cdp.send("Page.screencastFrameAck", { sessionId: ev.sessionId }); } catch { /* ignore */ }
      });
    } catch { /* sin CDP: la página igual funciona */ }
    await refreshTitle(tab);
    if (!activeTab) {
      activeTab = tab;
      await startCast(tab);
    } else if (activeTab === tab) {
      await startCast(tab);
    }
    broadcastState();
  }

  function handleTabClosed(tab) {
    if (!tabs.has(tab.id)) return;
    tabs.delete(tab.id);
    if (stopped) return;
    if (activeTab === tab) {
      activeTab = null;
      const next = [...tabs.values()].pop();
      if (next) selectTab(next).catch(() => {});
      else openBlankTab("about:blank").catch(() => {});
    }
    broadcastState();
  }

  context.on("page", (p) => { attachPage(p).catch(() => {}); });

  async function openBlankTab(url = "about:blank") {
    const page = await context.newPage();
    await attachPage(page);
    const tab = [...tabs.values()].find((t) => t.page === page);
    if (tab) await selectTab(tab);
    if (url && url !== "about:blank") await navigate(url);
    return page;
  }

  function activePage() {
    return activeTab && activeTab.page;
  }

  function gate() {
    if (stopped) return Promise.reject(new Error("The user stopped the browser in the viewer"));
    if (!paused) return Promise.resolve();
    return new Promise((resolve, reject) => waiters.push({ resolve, reject }));
  }

  function releaseWaiters(fail) {
    const list = waiters;
    waiters = [];
    for (const w of list) {
      if (fail) w.reject(new Error("The user stopped the browser in the viewer"));
      else w.resolve();
    }
  }

  async function navigate(raw, opts = {}) {
    await gate();
    const url = normalizarUrl(raw);
    if (opts.newTab) {
      const page = await openBlankTab("about:blank");
      await selectTab([...tabs.values()].find((t) => t.page === page));
    }
    const tab = activeTab;
    if (!tab) throw new Error("No open tab");
    let host = url;
    try { host = new URL(url).host.replace(/^www\./, ""); } catch { /* ignore */ }
    caption("Opening " + (host || clip(url, 24)));
    overlay("caption", captionText);
    tab.loading = true; tab.progress = 5; tab.error = ""; tab.url = url;
    notifyAction("navigate", url);
    broadcastState();
    try {
      await tab.page.goto(url, { waitUntil: "domcontentloaded", timeout: 45000 });
      tab.loading = false; tab.progress = 100; tab.error = "";
      await refreshTitle(tab);
    } catch (e) {
      tab.loading = false;
      tab.error = String(e && e.message ? e.message : e).split("\n")[0].slice(0, 240);
    }
    broadcastState();
    return tab.url;
  }

  async function goHistory(kind) {
    await gate();
    const tab = activeTab;
    if (!tab) return;
    caption(kind === "back" ? "Going back" : kind === "forward" ? "Going forward" : "Reloading");
    overlay("caption", captionText);
    tab.loading = true; tab.progress = 10; tab.error = "";
    broadcastState();
    try {
      if (kind === "back") await tab.page.goBack({ waitUntil: "domcontentloaded", timeout: 30000 });
      else if (kind === "forward") await tab.page.goForward({ waitUntil: "domcontentloaded", timeout: 30000 });
      else await tab.page.reload({ waitUntil: "domcontentloaded", timeout: 30000 });
    } catch (e) {
      tab.error = String(e && e.message ? e.message : e).split("\n")[0].slice(0, 240);
    }
    tab.loading = false; tab.progress = 100;
    tab.url = tab.page.url();
    await refreshTitle(tab);
    broadcastState();
  }

  async function runAction(name, detail) {
    notifyAction(name, detail);
    broadcastState();
    return true;
  }

  // ---- API reutilizable para cualquier agente ----
  const api = {
    url: "",
    get browser() { return browser; },
    get context() { return context; },
    get page() { return activePage(); },
    get tabs() { return [...tabs.values()]; },
    get activeTabId() { return activeTab ? activeTab.id : ""; },
    get paused() { return paused; },
    get stopped() { return stopped; },
    state: publicState,
    caption(text) { caption(text); overlay("caption", captionText); broadcastState(); },
    async pointer(x, y) { overlay("pointer", x, y); return runAction("pointer", { x, y }); },
    async click(x, y, opts = {}) {
      await gate();
      overlay("pointer", x, y);
      overlay("click", x, y);
      overlay("caption", opts.label || "Clicking");
      caption(opts.label || "Clicking");
      await activePage().mouse.move(x, y);
      await activePage().mouse.down({ button: opts.button || "left" });
      await activePage().mouse.up({ button: opts.button || "left" });
      return runAction("click", { x, y });
    },
    async type(text, opts = {}) {
      await gate();
      overlay(opts.secret ? "typingPassword" : "typing", text);
      caption(opts.label || (opts.secret ? "Typing a password" : `Typing "${clip(text, 24)}"`));
      if (!opts.secret) notifyAction("type", { text: clip(text, 60) });
      await activePage().keyboard.type(String(text), { delay: opts.delay ?? 25 });
      return runAction("type", { secret: !!opts.secret });
    },
    async press(key, opts = {}) {
      await gate();
      overlay("caption", opts.label || `Pressing ${key}`);
      caption(opts.label || `Pressing ${clip(key, 24)}`);
      await activePage().keyboard.press(key);
      return runAction("press", { key });
    },
    async search(query) {
      overlay("searching", query, "Looking for \"" + clip(query, 24) + "\"");
      caption("Looking for \"" + clip(query, 24) + "\"");
      return runAction("search", { query });
    },
    async select(x, y, w, h, label) {
      overlay("select", x, y, w, h, label || "");
      return runAction("select", { x, y, w, h });
    },
    async scroll(dx, dy, label) {
      await gate();
      overlay("pointer", width / 2, height / 2);
      overlay("scroll", dx, dy);
      overlay("caption", label || (dy ? (dy > 0 ? "Scrolling down" : "Scrolling up") : (dx > 0 ? "Scrolling right" : "Scrolling left")));
      caption(label || (dy ? (dy > 0 ? "Scrolling down" : "Scrolling up") : (dx > 0 ? "Scrolling right" : "Scrolling left")));
      await activePage().mouse.wheel(dx || 0, dy || 0);
      return runAction("scroll", { dx, dy });
    },
    navigate(raw, opts) { return navigate(raw, opts); },
    back() { return goHistory("back"); },
    forward() { return goHistory("forward"); },
    reload() { return goHistory("reload"); },
    async newTab(url) { await gate(); await openBlankTab("about:blank"); if (url) await navigate(url); return activeTab ? activeTab.id : ""; },
    async switchTab(id) { const t = tabs.get(id); if (t) await selectTab(t); return !!t; },
    async closeTab(id) {
      const t = tabs.get(id); if (!t) return false;
      await t.page.close().catch(() => {});
      handleTabClosed(t);
      return true;
    },
    async preview({ url, html, title } = {}) {
      await gate();
      if (html != null) {
        const page = await openBlankTab("about:blank");
        const tab = [...tabs.values()].find((t) => t.page === page);
        if (tab) {
          tab.loading = true; tab.progress = 30; tab.error = "";
          try {
            await page.setContent(html, { waitUntil: "domcontentloaded", timeout: 20000 });
            // setContent no siempre corre los init scripts: instalamos el overlay explícitamente.
            await page.evaluate(instalarOverlay).catch(() => {});
            if (title) tab.title = title; else await refreshTitle(tab);
            tab.url = url || "about:preview";
          } catch (e) { tab.error = String(e && e.message ? e.message : e).slice(0, 240); }
          tab.loading = false; tab.progress = 100;
          broadcastState();
        }
      } else if (url) {
        if (title) { const t = activeTab; if (t) t.title = title; }
        await navigate(url);
      }
      return true;
    },
    pause() { paused = true; caption("Paused"); broadcastState(); return true; },
    resume() { paused = false; releaseWaiters(false); caption("Resumed"); broadcastState(); return true; },
    async stop(broadcast = true) {
      if (stopped) return;
      stopped = true;
      releaseWaiters(true);
      for (const tab of tabs.values()) await stopCast(tab);
      if (broadcast) {
        const st = publicState();
        st.stopped = true;
        broadcastText(JSON.stringify(st));
      }
      await new Promise((r) => setTimeout(r, 80));
      await closeAll();
    },
    broadcastState,
    close: async () => { await api.stop(false); }
  };

  // ---- servidor HTTP + WebSocket ----
  const server = http.createServer((req, res) => {
    res.writeHead(200, { "Content-Type": "application/json; charset=utf-8", "Access-Control-Allow-Origin": "*" });
    res.end(JSON.stringify({ name: "arenita-browser-viewer", ws: `ws://${host}:${port}`, state: publicState() }));
  });

  const handleClient = (ws, text) => {
    let msg;
    try { msg = JSON.parse(text); } catch { return; }
    const action = String(msg.action || "");
    if (!action) return;
    if (action === "pause") { api.pause(); return; }
    if (action === "resume") { api.resume(); return; }
    if (action === "stop") { api.stop(true).catch(() => {}); return; }
    if (paused && !["pause", "resume", "stop"].includes(action)) return;
    (async () => {
      try {
        switch (action) {
          case "navigate": await navigate(msg.url || ""); break;
          case "back": await goHistory("back"); break;
          case "forward": await goHistory("forward"); break;
          case "reload": await goHistory("reload"); break;
          case "newTab": await openBlankTab(msg.url || "about:blank"); break;
          case "switchTab": await api.switchTab(String(msg.id || "")); break;
          case "closeTab": await api.closeTab(String(msg.id || "")); break;
          case "preview": await api.preview(msg); break;
          default: break;
        }
      } catch (e) {
        const tab = activeTab;
        if (tab) { tab.error = String(e && e.message ? e.message : e).slice(0, 240); tab.loading = false; }
        caption("Action failed");
        broadcastState();
      }
    })();
  };

  server.on("upgrade", (req, socket) => {
    const key = req.headers["sec-websocket-key"];
    if (!key) { socket.destroy(); return; }
    socket.write(
      "HTTP/1.1 101 Switching Protocols\r\n" +
      "Upgrade: websocket\r\n" +
      "Connection: Upgrade\r\n" +
      `Sec-WebSocket-Accept: ${wsAccept(key)}\r\n\r\n`
    );
    socket.setNoDelay(true);
    const ws = attachWsClient(socket, (text) => handleClient(ws, text));
    clients.add(ws);
    const drop = () => clients.delete(ws);
    socket.on("close", drop);
    socket.on("error", drop);
    socket.on("end", drop);
    ws.sendText(JSON.stringify(publicState()));
  });

  const pingTimer = setInterval(() => {
    for (const c of [...clients]) if (c.isOpen()) c.ping();
  }, 20000);
  if (pingTimer.unref) pingTimer.unref();
  // Latido de estado: mantiene el visor del chat abierto mientras el visor siga vivo.
  const heartbeatTimer = setInterval(() => { if (!stopped) broadcastState(); }, 4000);
  if (heartbeatTimer.unref) heartbeatTimer.unref();

  let closed = false;
  async function closeAll() {
    if (closed) return;
    closed = true;
    clearInterval(pingTimer);
    clearInterval(heartbeatTimer);
    for (const c of [...clients]) { try { c.close(); } catch { /* ignore */ } }
    clients.clear();
    await new Promise((resolve) => { try { server.close(() => resolve()); } catch { resolve(); } setTimeout(resolve, 400); });
    try { await browser.close(); } catch { /* ignore */ }
  }

  await new Promise((resolve, reject) => {
    const onError = (error) => reject(new Error(`No se pudo abrir el WebSocket en ${host}:${port}: ${error && error.message ? error.message : error}`));
    server.once("error", onError);
    server.listen(port, host, () => {
      server.off("error", onError);
      resolve();
    });
  }).catch(async (error) => {
    try { await browser.close(); } catch { /* ignore */ }
    throw error;
  });

  api.url = `ws://${host}:${port}`;

  // primera pestaña
  await openBlankTab("about:blank");
  if (options.url) await navigate(options.url);

  // Después de stop() la API queda cerrada; close()/stop() cierran navegador y servidor.
  const originalStop = api.stop;
  api.stop = async (broadcast = true) => {
    await originalStop(broadcast);
    if (options.exitOnStop) process.exit(0);
  };

  log(`Visor de navegador de Arenita listo: ${api.url}`);
  log("En el chat de Arenita: el agente se conecta a esa URL (o abrí una vista previa desde la app).");
  return api;
}

// ======================= CLI =======================

async function main() {
  const args = process.argv.slice(2);
  let url = "";
  let port = Number(process.env.ARENITA_VIEWER_PORT || 8765);
  let host = process.env.ARENITA_VIEWER_HOST || "127.0.0.1";
  let width = 412, height = 915;
  let headless = !args.includes("--headed") && !args.includes("--visible");
  for (let i = 0; i < args.length; i++) {
    const a = args[i];
    if (a === "--port") port = Number(args[++i] || port);
    else if (a === "--host") host = args[++i] || host;
    else if (a === "--width") width = Number(args[++i] || width);
    else if (a === "--height") height = Number(args[++i] || height);
    else if (a === "--executable") process.env.CHROMIUM_PATH = args[++i] || process.env.CHROMIUM_PATH;
    else if (a === "--help" || a === "-h") {
      console.log("Uso: node arenita-browser-viewer.mjs [url] [--port 8765] [--host 127.0.0.1] [--width 412 --height 915] [--headed]");
      return;
    } else if (!a.startsWith("--") && !url) url = a;
  }
  const viewer = await startViewerSidecar({ url, port, host, width, height, headless, exitOnStop: true });
  const shutdown = () => { viewer.stop(false).finally(() => process.exit(0)); };
  process.on("SIGINT", shutdown);
  process.on("SIGTERM", shutdown);
}

const invokedDirectly = process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url);
if (invokedDirectly) {
  main().catch((e) => {
    console.error("No se pudo iniciar el visor de navegador:", e && e.message ? e.message : e);
    process.exit(1);
  });
}
