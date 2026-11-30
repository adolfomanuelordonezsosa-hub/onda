// Ajusta el proyecto Android que crea Capacitor:
//  - permisos para leer música/videos y seguir sonando con la pantalla apagada
//  - copia el código nativo de Onda (lector de música y videos del teléfono)
const fs = require('fs');
const path = require('path');

const raiz = path.join(__dirname, '..');
const main = path.join(raiz, 'android', 'app', 'src', 'main');
const manifest = path.join(main, 'AndroidManifest.xml');
if (!fs.existsSync(manifest)) {
  console.error('No encontré ' + manifest + ' (¿corriste "npx cap add android"?)');
  process.exit(1);
}

// 1) Permisos
let xml = fs.readFileSync(manifest, 'utf8');
const permisos = [
  ['android.permission.FOREGROUND_SERVICE', ''],
  ['android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK', ''],
  ['android.permission.WAKE_LOCK', ''],
  ['android.permission.POST_NOTIFICATIONS', ''],
  ['android.permission.READ_MEDIA_AUDIO', ''],
  ['android.permission.READ_MEDIA_VIDEO', ''],
  ['android.permission.READ_EXTERNAL_STORAGE', ' android:maxSdkVersion="32"']
];
let agregados = 0;
for (const [p, extra] of permisos) {
  if (!xml.includes(`"${p}"`)) {
    xml = xml.replace('</manifest>', `    <uses-permission android:name="${p}"${extra} />\n</manifest>`);
    agregados++;
  }
}
fs.writeFileSync(manifest, xml);
console.log('AndroidManifest listo (' + agregados + ' permisos agregados)');

// 2) Código nativo de Onda
const destino = path.join(main, 'java', 'com', 'adolfo', 'onda');
fs.mkdirSync(destino, { recursive: true });
const nativo = path.join(raiz, 'native', 'android');
for (const f of fs.readdirSync(nativo)) {
  if (f.endsWith('.java')) {
    fs.copyFileSync(path.join(nativo, f), path.join(destino, f));
    console.log('Copiado ' + f);
  }
}
