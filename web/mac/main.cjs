// Homefield for macOS (Electron): starts the same local server in-process on a free port on 127.0.0.1, and opens a
// window on it. The mini player (app/src/player/mini.ts) asks over IPC for this same window to become small,
// always on top, on every Space and over full-screen apps, resizable at 16:9 — the same page and the same <video>,
// so the channel never reconnects. Reminders (app/src/live/reminders.ts) come as the Mac's own notifications; a click
// on one brings the window forward and switches channel. The app is unsigned: the first time, right-click it and
// choose Open.
//
// The window's title is the page's (the screen on, or the channel while watching: app/src/shell.ts). Where the window
// was and how big (and whether it filled the screen) is kept in the app's own folder (window.json) and put back at
// the next start, if a screen is still there.

const { app, BrowserWindow, ipcMain, Menu, Notification, screen, shell } = require("electron");
const fs = require("node:fs");
const path = require("node:path");

const isMac = process.platform === "darwin";
let win = null;
let server = null;
let saved = null; // the full window's bounds while the mini player is on

const MIN_W = 900;
const MIN_H = 560;
const placeFile = () => path.join(app.getPath("userData"), "window.json");

/** Where the window was last time, if that place is still on a screen (by at least 120 x 80 px of it). */
function lastPlace() {
  try {
    const p = JSON.parse(fs.readFileSync(placeFile(), "utf8"));
    if (![p.x, p.y, p.width, p.height].every(Number.isFinite)) return null;
    const b = { x: Math.round(p.x), y: Math.round(p.y), width: Math.max(MIN_W, Math.round(p.width)), height: Math.max(MIN_H, Math.round(p.height)) };
    const area = screen.getDisplayMatching(b).workArea;
    const across = Math.min(b.x + b.width, area.x + area.width) - Math.max(b.x, area.x);
    const down = Math.min(b.y + b.height, area.y + area.height) - Math.max(b.y, area.y);
    return across >= 120 && down >= 80 ? { ...b, maximized: p.maximized === true, fullScreen: p.fullScreen === true } : null;
  } catch {
    return null;
  }
}

/** Where the full window is now (its place before the mini player, while that is on). */
function keepPlace() {
  if (!win) return;
  try {
    const p = saved
      ? { ...saved.bounds, maximized: false, fullScreen: saved.fullScreen }
      : { ...win.getNormalBounds(), maximized: win.isMaximized(), fullScreen: win.isFullScreen() };
    fs.writeFileSync(placeFile(), JSON.stringify(p));
  } catch {
    // not kept: the window opens at its usual size next time
  }
}

async function start() {
  const { startServer } = require(path.join(__dirname, "..", "dist", "server", "server", "src", "server.js"));
  server = await startServer({ port: 0, host: "127.0.0.1", quiet: true });
  const place = lastPlace();
  win = new BrowserWindow({
    ...(place ? { x: place.x, y: place.y, width: place.width, height: place.height } : { width: 1440, height: 860 }),
    minWidth: MIN_W,
    minHeight: MIN_H,
    backgroundColor: "#0b0b0f",
    title: "Homefield",
    titleBarStyle: isMac ? "hiddenInset" : "default",
    show: false,
    webPreferences: {
      preload: path.join(__dirname, "preload.cjs"),
      contextIsolation: true,
      sandbox: true,
      nodeIntegration: false,
      // Live TV keeps playing behind other windows and in the mini player.
      backgroundThrottling: false,
    },
  });
  win.once("ready-to-show", () => {
    if (place?.maximized) win.maximize();
    win.show();
    if (place?.fullScreen) win.setFullScreen(true);
  });
  let keepTimer = null;
  const keepSoon = () => {
    clearTimeout(keepTimer);
    keepTimer = setTimeout(keepPlace, 600);
  };
  for (const e of ["resize", "move", "maximize", "unmaximize", "enter-full-screen", "leave-full-screen"]) win.on(e, keepSoon);
  win.on("close", () => {
    clearTimeout(keepTimer);
    keepPlace();
  });
  // Links out of the app open in the browser; the window itself never leaves Homefield.
  win.webContents.setWindowOpenHandler(({ url }) => {
    if (/^https?:/.test(url)) shell.openExternal(url);
    return { action: "deny" };
  });
  win.webContents.on("will-navigate", (e, url) => {
    if (!url.startsWith(server.url)) e.preventDefault();
  });
  win.on("closed", () => (win = null));
  await win.loadURL(server.url);
}

ipcMain.handle("homefield:mini", (_e, on) => {
  if (!win) return;
  if (on && !saved) {
    saved = { bounds: win.getBounds(), fullScreen: win.isFullScreen() };
    if (saved.fullScreen) win.setFullScreen(false);
    const area = screen.getDisplayMatching(saved.bounds).workArea;
    const w = 480;
    const h = 270;
    win.setMinimumSize(256, 144);
    win.setAspectRatio(16 / 9);
    win.setBounds({ x: area.x + area.width - w - 24, y: area.y + area.height - h - 24, width: w, height: h }, true);
    win.setAlwaysOnTop(true, "floating");
    win.setVisibleOnAllWorkspaces(true, { visibleOnFullScreen: true });
    if (isMac) win.setWindowButtonVisibility(false);
    win.setHasShadow(true);
  } else if (!on && saved) {
    win.setAlwaysOnTop(false);
    win.setVisibleOnAllWorkspaces(false);
    win.setAspectRatio(0);
    win.setMinimumSize(MIN_W, MIN_H);
    if (isMac) win.setWindowButtonVisibility(true);
    win.setBounds(saved.bounds, true);
    if (saved.fullScreen) win.setFullScreen(true);
    saved = null;
    win.focus();
  }
});

// A reminder's notification: plain words only (no HTML, no addresses), kept until it is clicked or closed.
const shown = new Set();
ipcMain.handle("homefield:notify", (_e, n) => {
  if (!win || !Notification.isSupported()) return;
  const text = (v, max) => String(v ?? "").replace(/[\u0000-\u001f]/g, " ").slice(0, max);
  const id = text(n && n.id, 400);
  const note = new Notification({ title: text(n && n.title, 120) || "Homefield", body: text(n && n.body, 240), silent: false });
  shown.add(note);
  note.on("click", () => {
    shown.delete(note);
    if (!win) return;
    if (win.isMinimized()) win.restore();
    win.show();
    win.focus();
    win.webContents.send("homefield:notification-click", id);
  });
  note.on("close", () => shown.delete(note));
  note.show();
});

Menu.setApplicationMenu(
  Menu.buildFromTemplate([
    ...(isMac ? [{ role: "appMenu" }] : [{ role: "fileMenu" }]),
    { role: "editMenu" },
    { role: "viewMenu" },
    { role: "windowMenu" },
  ]),
);

app.setName("Homefield");
app.whenReady().then(start);
app.on("window-all-closed", () => app.quit());
app.on("activate", () => {
  if (!win && server) start();
});
app.on("before-quit", () => server && server.close());
