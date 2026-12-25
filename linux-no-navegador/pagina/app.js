{
const $ = id => document.getElementById(id);
let vm = null, maquina = null, pronta = false, linha = '', aoListar = null, salvando = false, girando = 0;

/* ---------- avisos ---------- */
const estado = t => { $('estado').textContent = t; };
function aviso(t, parte, botao, acao) {
  $('aviso').hidden = t === null;
  if (t === null) return;
  $('msg').textContent = t;
  $('barra').style.visibility = parte == null ? 'hidden' : 'visible';
  $('barra').firstElementChild.style.width = (parte || 0) * 100 + '%';
  $('acao').hidden = !botao;
  if (botao) { $('acao').textContent = botao; $('acao').onclick = acao; }
}
const mb = n => (n / 1048576).toLocaleString('pt-BR', {maximumFractionDigits: 1});
function botoes() {
  for (const id of ['enviar', 'baixar', 'texto', 'salvar']) $(id).disabled = !pronta || salvando;
}

/* ---------- máquina salva (IndexedDB, comprimida) ---------- */
const banco = () => new Promise((ok, no) => {
  const r = indexedDB.open('linux-no-navegador', 1);
  r.onupgradeneeded = () => r.result.createObjectStore('estado');
  r.onsuccess = () => ok(r.result); r.onerror = () => no(r.error);
});
async function guardar(modo, fn) {
  const db = await banco();
  try {
    return await new Promise((ok, no) => {
      const t = db.transaction('estado', modo), r = fn(t.objectStore('estado'));
      t.oncomplete = () => ok(r.result); t.onerror = t.onabort = () => no(t.error);
    });
  } finally { db.close(); }
}
const lerSalva = () => guardar('readonly', s => s.get('maquina')).catch(() => null);
const apagarSalva = () => guardar('readwrite', s => s.delete('maquina')).catch(() => {});

async function salvar() {
  if (!pronta || salvando) return;
  salvando = true; botoes(); estado('Salvando a máquina. Pode levar alguns segundos.');
  try {
    await vm.stop();
    const bruto = await vm.save_state();
    await vm.run();
    const z = await new Response(new Blob([bruto]).stream().pipeThrough(new CompressionStream('gzip'))).blob();
    await guardar('readwrite', s => s.put({id: maquina.id, quando: Date.now(), z}, 'maquina'));
    estado(`Máquina salva neste navegador (${mb(z.size)} MB).`);
  } catch (e) {
    if (vm && !vm.is_running()) vm.run();
    estado(e && e.name === 'QuotaExceededError' ? 'Não salvou: falta espaço neste navegador.' : 'Não salvou: este navegador recusou guardar a máquina.');
  }
  salvando = false; botoes();
}

/* ---------- conversa com o Linux pela segunda porta serial ---------- */
const enc = new TextEncoder();
const pedir = t => vm && vm.serial_send_bytes(1, enc.encode(t + '\n'));
const b64 = bytes => btoa(Array.from(bytes, b => String.fromCharCode(b)).join(''));
const de64 = t => new TextDecoder().decode(Uint8Array.from(atob(t), c => c.charCodeAt(0)));
function recebida(l) {
  if (l === 'pronto' || l === 'ok') ficouPronta();
  else if (l.startsWith('arquivos') && aoListar) { aoListar(de64(l.slice(9))); aoListar = null; }
}
function ficouPronta() {
  if (pronta) return;
  pronta = true; botoes();
  pedir('fuso ' + fuso());
  pedir('hora ' + Math.floor(Date.now() / 1000));
  pedir('teclado ' + $('teclado').value);
  estado('Pronto. Clique na tela e use normalmente.');
}

/* ---------- ligar e desligar ---------- */
function fuso() {
  const m = -new Date().getTimezoneOffset(), a = Math.abs(m), s = m < 0 ? '-' : '+';
  const h = String(a / 60 | 0).padStart(2, '0'), r = a % 60;
  return `<${s}${h}${r ? String(r).padStart(2, '0') : ''}>${m < 0 ? '' : '-'}${a / 60 | 0}${r ? ':' + String(r).padStart(2, '0') : ''}`;
}
// modo 'frio' refaz a inicialização completa; sem ele, a página abre o estado já ligado
async function ligar(modo) {
  if (vm || girando) return;
  const vez = girando = Date.now();
  $('ligar').setAttribute('aria-pressed', 'true');
  aviso('Preparando o computador', 0); estado('Preparando');
  try {
    if (typeof WebAssembly !== 'object') throw new Error('wasm');
    maquina ||= await fetch('maquina.json').then(r => { if (!r.ok) throw new Error('rede'); return r.json(); });
    let salva = await lerSalva(), inicial;
    if (salva && salva.id !== maquina.id) { await apagarSalva(); salva = null; }
    if (salva) {
      aviso('Retomando a máquina salva', null);
      inicial = {buffer: await new Response(salva.z.stream().pipeThrough(new DecompressionStream('gzip'))).arrayBuffer()};
    }
    const pronto = !inicial && modo !== 'frio' && maquina.estado > 0 && !location.hash.includes('frio');
    if (pronto) inicial = {url: 'estado.bin.zst'};
    const total = maquina.inicio + (pronto ? maquina.estado : 0);
    if (girando !== vez) return;
    pronta = false; linha = '';
    const v = vm = new V86({
      wasm_path: 'v86.wasm', memory_size: 256 << 20, vga_memory_size: 16 << 20,
      bios: {url: 'bios.bin'}, vga_bios: {url: 'vgabios.bin'}, bzimage: {url: 'kernel.bin'},
      hda: {url: 'disco/hd.img.zst', async: true, size: maquina.tamanho, fixed_chunk_size: maquina.pedaco, use_parts: true},
      cmdline: 'root=/dev/sda rootfstype=ext4 ro console=ttyS0 console=tty0 mitigations=off random.trust_cpu=on fuso=' + fuso(),
      filesystem: {}, uart1: true, disable_speaker: true, autostart: true, initial_state: inicial,
      screen: {container: $('tela'), use_graphical_text: true},
    });
    const baixados = {};
    v.add_listener('download-progress', e => {
      if (v !== vm || !e.loaded) return;
      baixados[e.file_name] = e.loaded;
      const n = Object.values(baixados).reduce((a, b) => a + b, 0);
      if (!$('aviso').hidden) aviso(`Baixando o sistema: ${mb(n)} de ${mb(total)} MB`, Math.min(1, n / total));
    });
    v.add_listener('download-error', () => { if (v === vm) falhou('Não consegui baixar uma parte do sistema.'); });
    v.add_listener('emulator-started', () => {
      if (v !== vm) return;
      aviso(null); if (!pronta) estado(inicial ? 'Abrindo a área de trabalho' : 'Ligando. A área de trabalho aparece em uns 20 segundos.');
      if (inicial && !pronta) pedir('ping');
    });
    let apaga;
    v.add_listener('ide-read-end', () => { $('luz').classList.add('on'); clearTimeout(apaga); apaga = setTimeout(() => $('luz').classList.remove('on'), 120); });
    v.add_listener('serial1-output-byte', b => {
      if (b === 10) { const l = linha.trim(); linha = ''; recebida(l); } else linha += String.fromCharCode(b);
    });
    const alvo = $('tela'); if (!document.querySelector('dialog[open]')) alvo.focus({preventScroll: true});
  } catch (e) {
    falhou(e.message === 'wasm' ? 'Este navegador não tem WebAssembly, que o computador precisa para funcionar.' : 'Não consegui carregar o computador.');
  }
  if (girando === vez) girando = 0;
}
async function desligar() {
  girando = 0;
  const v = vm; vm = null; pronta = false; botoes();
  $('ligar').setAttribute('aria-pressed', 'false');
  if (v) try { await v.destroy(); } catch {}
  $('tela').innerHTML = '<div></div><canvas></canvas>';
}
async function falhou(t) { await desligar(); aviso(t, null, 'Tentar de novo', () => ligar()); estado('Parado'); }
$('ligar').onclick = async () => {
  if (salvando) return;
  if (vm || girando) { await desligar(); aviso('Computador desligado', null, 'Ligar', () => ligar('frio')); estado('Desligado'); } else ligar('frio');
};

/* ---------- teclado ---------- */
// O emulador não conhece as teclas próprias do ABNT2: o código delas vai direto.
const abnt = {IntlRo: 0x73, NumpadComma: 0x7e};
for (const tipo of ['keydown', 'keyup']) addEventListener(tipo, e => {
  if (document.querySelector('dialog[open]') || e.target.closest?.('button,select,textarea,input')) { e.stopImmediatePropagation(); return; }
  if (abnt[e.code] && vm) { e.preventDefault(); e.stopImmediatePropagation(); vm.keyboard_send_scancodes([abnt[e.code] | (tipo === 'keyup' ? 0x80 : 0)]); }
}, true);

const presas = new Set();
const extras = [['Esc', 1], ['Tab', 15], ['Ctrl', 29, 1], ['Alt', 56, 1], ['←', 0x4b, 0, 1], ['↑', 0x48, 0, 1], ['↓', 0x50, 0, 1], ['→', 0x4d, 0, 1], ['Apagar', 14], ['Enter', 28]];
$('teclas').innerHTML = extras.map(([n], i) => `<button data-i="${i}">${n}</button>`).join('') + ['c', 'd', 'x', 'z'].map((l, i) => `<button data-c="${[46, 32, 45, 44][i]}">Ctrl+${l.toUpperCase()}</button>`).join('');
$('teclas').onclick = e => {
  const b = e.target.closest('button'); if (!b || !vm) return;
  if (b.dataset.c) { const c = +b.dataset.c; vm.keyboard_send_scancodes([29, c, c | 128, 157]); return; }
  const [, c, prende, longa] = extras[b.dataset.i], p = longa ? [0xe0] : [];
  if (prende) {
    const on = !presas.has(b); on ? presas.add(b) : presas.delete(b);
    b.setAttribute('aria-pressed', on); vm.keyboard_send_scancodes([on ? c : c | 128]); return;
  }
  vm.keyboard_send_scancodes([...p, c, ...p, c | 128]);
  for (const x of presas) { vm.keyboard_send_scancodes([extras[x.dataset.i][1] | 128]); x.setAttribute('aria-pressed', false); }
  presas.clear();
};
try { const t = localStorage.getItem('teclado'); if (t) $('teclado').value = t; } catch {}
if (!$('teclado').value) $('teclado').selectedIndex = 0;
$('teclado').onchange = () => { try { localStorage.setItem('teclado', $('teclado').value); } catch {} pedir('teclado ' + $('teclado').value); };

/* ---------- toque: vira mouse absoluto ---------- */
{
  const t = $('tela'); let ini = null, apertado = false, longo;
  const mover = p => { const r = t.getBoundingClientRect(); vm.bus.send('mouse-absolute', [Math.max(0, Math.min(r.width - 1, p.clientX - r.left)), Math.max(0, Math.min(r.height - 1, p.clientY - r.top)), r.width, r.height]); };
  const botao = (e, d) => vm.bus.send('mouse-click', [e, false, d]);
  const trata = f => e => { e.preventDefault(); e.stopPropagation(); if (vm && vm.is_running()) f(e); };
  const op = {passive: false};
  t.addEventListener('touchstart', trata(e => {
    t.focus({preventScroll: true}); const p = e.touches[0]; ini = {x: p.clientX, y: p.clientY, p}; apertado = false; mover(p);
    longo = setTimeout(() => { if (ini) { ini = null; botao(false, true); setTimeout(() => vm && botao(false, false), 60); } }, 550);
  }), op);
  t.addEventListener('touchmove', trata(e => {
    if (!ini) return; const p = e.touches[0];
    if (!apertado && Math.hypot(p.clientX - ini.x, p.clientY - ini.y) < 8) return;
    clearTimeout(longo); if (!apertado) { apertado = true; botao(true, false); } mover(p);
  }), op);
  const fim = trata(() => {
    clearTimeout(longo); if (!ini) return; ini = null;
    if (!apertado) { botao(true, false); setTimeout(() => vm && botao(false, false), 60); } else botao(false, false);
    apertado = false;
  });
  t.addEventListener('touchend', fim, op); t.addEventListener('touchcancel', fim, op);
  t.addEventListener('mousedown', () => t.focus({preventScroll: true}));
}

/* ---------- arquivos ---------- */
async function mandarArquivos(fs) {
  if (!pronta) return;
  let n = 0;
  for (const f of fs) {
    if (f.size > 64 << 20) { estado(`"${f.name}" passa do limite de 64 MB.`); return; }
    await vm.create_file(f.name.replace(/[\/\0]/g, '_'), new Uint8Array(await f.arrayBuffer())); n++;
  }
  if (n) { estado(n === 1 ? `"${fs[0].name}" está na pasta Compartilhada.` : `${n} arquivos na pasta Compartilhada.`); pedir('abrir pcmanfm Compartilhada'); }
}
$('enviar').onclick = () => $('arquivo').click();
$('arquivo').onchange = async e => { const l = [...e.target.files]; e.target.value = ''; await mandarArquivos(l); $('tela').focus(); };
addEventListener('dragover', e => e.preventDefault());
addEventListener('drop', e => { e.preventDefault(); mandarArquivos([...e.dataTransfer.files]); });

let baixador; const usaBaixador = window.claude?.use ? claude.use('downloads').then(d => baixador = d, () => {}) : null;
async function entregar(nome) {
  try {
    const dados = new Blob([await vm.read_file(nome)]);
    if (usaBaixador) {
      await usaBaixador;
      if (!baixador) { $('lista-msg').textContent = 'Esta visualização não permite baixar arquivos.'; return; }
      await baixador.save({filename: nome, data: dados});
    } else {
      const a = document.createElement('a'); a.href = URL.createObjectURL(dados); a.download = nome; document.body.append(a); a.click(); a.remove();
      setTimeout(() => URL.revokeObjectURL(a.href), 60000);
    }
    $('lista-msg').textContent = `"${nome}" entregue.`;
  } catch { $('lista-msg').textContent = `"${nome}" não foi baixado.`; }
}
$('baixar').onclick = () => {
  $('lista').replaceChildren(); $('lista-msg').textContent = 'Lendo a pasta Compartilhada'; $('d-baixar').showModal();
  aoListar = t => {
    const l = t.split('\n').filter(Boolean).map(x => { const i = x.indexOf('\t'); return [+x.slice(0, i), x.slice(i + 1)]; });
    $('lista-msg').textContent = l.length ? 'Arquivos na pasta Compartilhada:' : 'A pasta Compartilhada está vazia. No Linux, salve nela o arquivo que quer baixar.';
    $('lista').replaceChildren(...l.map(([n, nome]) => {
      const li = document.createElement('li'), s = document.createElement('span'), b = document.createElement('button');
      s.textContent = `${nome} (${n < 1048576 ? Math.max(1, Math.round(n / 1024)) + ' KB' : mb(n) + ' MB'})`; b.textContent = 'Baixar'; b.onclick = () => entregar(nome);
      li.append(s, b); return li;
    }));
  };
  pedir('listar');
};

/* ---------- texto, ajuda, tela cheia ---------- */
function digitar(enter) {
  const t = $('campo').value.replace(/\r/g, '') + (enter ? '\n' : ''), c = [...t];
  for (let i = 0; i < c.length; i += 400) pedir('texto ' + b64(enc.encode(c.slice(i, i + 400).join(''))));
  $('campo').value = ''; $('d-texto').close();
}
$('texto').onclick = () => { $('d-texto').showModal(); $('campo').focus(); };
$('mandar').onclick = () => digitar(false); $('mandar-enter').onclick = () => digitar(true);
$('ajuda').onclick = () => $('d-ajuda').showModal();
for (const b of document.querySelectorAll('[data-fecha]')) b.onclick = () => b.closest('dialog').close();
for (const d of document.querySelectorAll('dialog')) d.addEventListener('close', () => { if (!document.querySelector('dialog[open]')) $('tela').focus(); });
$('zerar').onclick = () => { $('d-ajuda').close(); $('d-zerar').showModal(); };
$('zerar-sim').onclick = async () => { $('d-zerar').close(); await desligar(); await apagarSalva(); ligar(); };
$('salvar').onclick = () => { $('tela').focus(); salvar(); };
$('cheia').onclick = async () => { try { document.fullscreenElement ? await document.exitFullscreen() : await document.documentElement.requestFullscreen(); } catch { estado('Este navegador não liberou a tela cheia.'); } $('tela').focus(); };
document.addEventListener('fullscreenchange', () => { $('cheia').textContent = document.fullscreenElement ? 'Sair da tela cheia' : 'Tela cheia'; });
if (!document.documentElement.requestFullscreen) $('cheia').hidden = true;

window.maquinaLinux = {get vm() { return vm; }, get pronta() { return pronta; }};
botoes(); ligar();
}
