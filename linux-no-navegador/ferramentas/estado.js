// uso: node estado.js <pasta publicada> <saida>. Liga a máquina, aquece os programas mais usados e grava o estado.
const {chromium} = require('playwright'), http = require('http'), fs = require('fs'), path = require('path');
const [raiz, saida] = process.argv.slice(2);
fs.rmSync(saida, {force: true});
const srv = http.createServer((q, r) => {
  const f = path.join(raiz, decodeURIComponent(q.url.split('?')[0]).replace(/\/$/, '/index.html'));
  if (q.method === 'POST') { const w = fs.createWriteStream(saida, {flags: 'a'}); q.pipe(w); w.on('finish', () => r.end('ok')); return; }
  fs.readFile(f, (e, d) => { r.writeHead(e ? 404 : 200, {'content-type': f.endsWith('.html') ? 'text/html' : f.endsWith('.wasm') ? 'application/wasm' : 'application/octet-stream'}); r.end(d); });
}).listen(0, async () => {
  const b = await chromium.launch(), p = await b.newPage({timezoneId: 'America/Sao_Paulo'});
  await p.goto(`http://localhost:${srv.address().port}/#frio`);
  const t = Date.now(); await p.waitForFunction(() => maquinaLinux.pronta, null, {timeout: 90000}); console.log('inicialização completa:', Date.now() - t, 'ms');
  const raiz = c => p.evaluate(c => maquinaLinux.vm.serial0_send(c + '\n'), c);
  await raiz("cd /home/usuario; su -m usuario -c 'tcc -run ola.c; python3 primos.py' >/dev/null 2>&1; DISPLAY=:0 HOME=/home/usuario timeout 5 su -m usuario -c pcmanfm; pkill pcmanfm; DISPLAY=:0 HOME=/home/usuario timeout 4 su -m usuario -c leafpad; pkill leafpad; cd; sync; clear");
  await p.waitForTimeout(20000);
  await p.evaluate(async () => { const v = maquinaLinux.vm; await v.stop(); const e = await v.save_state(), n = 16 << 20;
    for (let i = 0; i < e.byteLength; i += n) await fetch('/estado', {method: 'POST', body: e.slice(i, i + n)}); });
  await b.close(); srv.close();
});
