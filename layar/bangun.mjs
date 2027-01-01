// node bangun.mjs <folder hasil>: layar.html (semuanya di dalamnya, CSP tanpa jaringan) dan panduan.txt untuk Voriella.
import {build} from 'vite';
import {createHash} from 'node:crypto';
import {readFileSync, writeFileSync, mkdirSync} from 'node:fs';
import {teksPanduan, CONTOH} from './panduan.js';
const ke = process.argv[2];
const di = f => new URL(f, import.meta.url);
const r = await build({root: di('.').pathname, logLevel: 'warn', configFile: false, build: {write: false, target: 'chrome111', modulePreload: false, lib: {entry: di('layar.js').pathname, formats: ['iife'], name: 'L'}}, define: {'process.env.NODE_ENV': '"production"'}});
const js = (Array.isArray(r) ? r[0] : r).output[0].code.replace(/<\/script/gi, '<\\/script').replace(/<!--/g, '<\\!--');
const b64 = f => readFileSync(di(f)).toString('base64');
const css = `@font-face{font-family:Figtree;font-weight:300 900;src:url(data:font/ttf;base64,${b64('../app/font/Figtree.ttf')})}
@font-face{font-family:Ikon;src:url(data:font/woff2;base64,${b64('ikon.woff2')})}\n` + readFileSync(di('gaya.css'), 'utf8');
const sidik = createHash('sha256').update(js).digest('base64');
mkdirSync(ke, {recursive: true});
writeFileSync(ke + '/layar.html', `<!doctype html><html lang="id"><head><meta charset="utf-8">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'sha256-${sidik}'; style-src 'unsafe-inline'; font-src data:; base-uri 'none'; form-action 'none'">
<meta name="viewport" content="width=device-width, initial-scale=1"><title>Layar</title><style>${css}</style></head>
<body><main id="layar">Layar ini perlu Android System WebView yang lebih baru. Perbarui lewat Play Store.</main><p id="kabar" role="alert" hidden></p><script>${js}</script></body></html>`);
writeFileSync(ke + '/panduan.txt', teksPanduan());
writeFileSync(new URL('../uji/layar-contoh.json', import.meta.url), JSON.stringify(CONTOH));  // untuk uji/UjiPi.java
