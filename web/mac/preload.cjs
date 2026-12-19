// The little the page may ask of the Mac app: which platform it is (for the title bar's room), and the mini player.
const { contextBridge, ipcRenderer } = require("electron");

contextBridge.exposeInMainWorld("homefieldDesktop", {
  platform: process.platform,
  setMini: (on) => ipcRenderer.invoke("homefield:mini", !!on),
});
