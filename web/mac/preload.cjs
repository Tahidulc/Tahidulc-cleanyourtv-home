// The little the page may ask of the Mac app: which platform it is (for the title bar's room), the mini player, and
// a reminder's notification (a click on one comes back with its id).
const { contextBridge, ipcRenderer } = require("electron");

contextBridge.exposeInMainWorld("homefieldDesktop", {
  platform: process.platform,
  setMini: (on) => ipcRenderer.invoke("homefield:mini", !!on),
  notify: (n) => ipcRenderer.invoke("homefield:notify", { id: String(n?.id ?? ""), title: String(n?.title ?? ""), body: String(n?.body ?? "") }),
  onNotificationClick: (fn) => {
    if (typeof fn !== "function") return;
    ipcRenderer.on("homefield:notification-click", (_e, id) => fn(String(id)));
  },
});
