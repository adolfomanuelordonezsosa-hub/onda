// Puente seguro entre la ventana de Onda y la computadora (solo lectura de música y videos).
const { contextBridge, ipcRenderer } = require('electron');

contextBridge.exposeInMainWorld('ondaDesktop', {
  scan: (opts) => ipcRenderer.invoke('onda:scan', opts),
  tags: (filePath) => ipcRenderer.invoke('onda:tags', filePath),
  pickFolder: () => ipcRenderer.invoke('onda:pickFolder')
});
