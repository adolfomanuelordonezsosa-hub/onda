// Onda — app de escritorio (Windows) hecha con Electron.
const { app, BrowserWindow, Menu, shell, session, ipcMain, dialog } = require('electron');
const path = require('path');
const fsp = require('fs/promises');
const { pathToFileURL } = require('url');

// Permite pasar a la siguiente canción sola aunque no hayas tocado la ventana.
app.commandLine.appendSwitch('autoplay-policy', 'no-user-gesture-required');

let win = null;

function crearVentana() {
  win = new BrowserWindow({
    width: 1280,
    height: 820,
    minWidth: 380,
    minHeight: 600,
    title: 'Onda',
    backgroundColor: '#0d0e12',
    icon: path.join(__dirname, '..', 'assets', 'icon.png'),
    autoHideMenuBar: true,
    show: false,
    webPreferences: {
      contextIsolation: true,
      sandbox: true,
      preload: path.join(__dirname, 'preload.js'),
      backgroundThrottling: false // que la música no se corte con la ventana minimizada
    }
  });

  Menu.setApplicationMenu(null);
  win.loadFile(path.join(__dirname, '..', 'www', 'index.html'));
  win.once('ready-to-show', () => win.show());

  // Los enlaces externos se abren en el navegador normal.
  win.webContents.setWindowOpenHandler(({ url }) => {
    shell.openExternal(url);
    return { action: 'deny' };
  });
}

/* ================= Buscar música y videos en la computadora ================= */
const AUDIO = /\.(mp3|m4a|aac|flac|wav|ogg|oga|opus|weba|aiff?|wma|mka)$/i;
const VIDEO = /\.(mp4|m4v|mkv|webm|mov|avi|3gp|wmv|ogv)$/i;
const SALTAR = /^(\$recycle\.bin|system volume information|windows|program files|program files \(x86\)|programdata|appdata|node_modules|recovery|perflogs|msocache|\$windows\.~bt|\$winreagent)$/i;
const NO_MUSICA = /whatsapp|telegram|grabaciones|recordings|notas de voz|voice memos|ringtones|notifications|alarms|sounds\\windows/i;

async function recorrer(dir, re, out, vistos, prof) {
  if (prof > 9 || out.length > 60000) return;
  let ents;
  try { ents = await fsp.readdir(dir, { withFileTypes: true }); } catch { return; }
  for (const e of ents) {
    if (e.name.startsWith('.')) continue;
    const p = path.join(dir, e.name);
    if (e.isDirectory()) {
      if (!SALTAR.test(e.name)) await recorrer(p, re, out, vistos, prof + 1);
    } else if (e.isFile() && re.test(e.name)) {
      const clave = p.toLowerCase();
      if (vistos.has(clave)) continue;
      vistos.add(clave);
      try {
        const st = await fsp.stat(p);
        out.push({ path: p, name: e.name, dir: path.basename(dir), size: st.size, mtime: st.mtimeMs, url: pathToFileURL(p).href });
      } catch {}
    }
  }
}

async function otrasUnidades() {
  if (process.platform !== 'win32') return [];
  const out = [];
  for (const l of 'DEFGHIJKLMNOPQRSTUVWXYZ') {
    try { await fsp.access(l + ':\\'); out.push(l + ':\\'); } catch {}
  }
  return out;
}

ipcMain.handle('onda:scan', async (_e, opts = {}) => {
  const video = opts.kind === 'video';
  const g = (n) => { try { return app.getPath(n); } catch { return null; } };
  const raices = (video ? [g('videos'), g('pictures'), g('downloads'), g('desktop'), g('documents')]
                        : [g('music'), g('downloads'), g('desktop'), g('documents')]).filter(Boolean);
  for (const f of opts.extra || []) raices.push(f);
  for (const u of await otrasUnidades()) raices.push(u);
  const out = [], vistos = new Set();
  for (const r of raices) await recorrer(r, video ? VIDEO : AUDIO, out, vistos, 0);
  return video ? out : out.filter((f) => !NO_MUSICA.test(f.path) && f.size > 300 * 1024);
});

// Lee solo la parte del archivo donde están título, artista, portada y letra.
ipcMain.handle('onda:tags', async (_e, filePath) => {
  if (typeof filePath !== 'string' || !AUDIO.test(filePath)) return null;
  let fh;
  try {
    fh = await fsp.open(filePath, 'r');
    const { size } = await fh.stat();
    const head = Buffer.alloc(Math.min(10, size));
    await fh.read(head, 0, head.length, 0);
    let len = 64 * 1024;
    if (head.slice(0, 3).toString('latin1') === 'ID3') {
      const tag = ((head[6] & 0x7f) << 21) | ((head[7] & 0x7f) << 14) | ((head[8] & 0x7f) << 7) | (head[9] & 0x7f);
      len = tag + 10;
    } else if (head.slice(0, 4).toString('latin1') === 'fLaC') {
      len = 6 * 1024 * 1024;
    }
    len = Math.min(len, size, 12 * 1024 * 1024);
    const buf = Buffer.alloc(len);
    await fh.read(buf, 0, len, 0);
    return new Uint8Array(buf);
  } catch {
    return null;
  } finally {
    if (fh) await fh.close().catch(() => {});
  }
});

ipcMain.handle('onda:pickFolder', async () => {
  const r = await dialog.showOpenDialog(win, { properties: ['openDirectory'] });
  return r.canceled ? null : r.filePaths[0];
});

// Solo una ventana de Onda a la vez.
if (!app.requestSingleInstanceLock()) {
  app.quit();
} else {
  app.on('second-instance', () => {
    if (win) {
      if (win.isMinimized()) win.restore();
      win.focus();
    }
  });

  app.whenReady().then(() => {
    // YouTube exige que su reproductor sepa desde qué app se usa (si no, sale "Error 153").
    session.defaultSession.webRequest.onBeforeSendHeaders(
      { urls: ['https://*.youtube.com/*', 'https://*.youtube-nocookie.com/*', 'https://*.googlevideo.com/*', 'https://*.ytimg.com/*'] },
      (details, callback) => {
        details.requestHeaders['Referer'] = 'https://com.adolfo.onda/';
        callback({ requestHeaders: details.requestHeaders });
      }
    );
    crearVentana();
  });

  app.on('window-all-closed', () => {
    if (process.platform !== 'darwin') app.quit();
  });

  app.on('activate', () => {
    if (BrowserWindow.getAllWindows().length === 0) crearVentana();
  });
}
