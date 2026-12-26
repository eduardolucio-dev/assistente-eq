'use strict';
const $ = s => document.querySelector(s), el = (t, a = {}, ...f) => { const e = Object.assign(document.createElement(t), a); e.append(...f); return e; };
let E = null, ws, sel = 0, montado = '';
const tocado = {};                       // controle -> instante do último ajuste local
const enviar = o => ws?.readyState === 1 && ws.send(JSON.stringify(o));
const cmd = (vaga, c) => enviar({ op: 'cmd', vaga, cmd: c });
const cam = n => E?.cams[n - 1];
const S = () => cam(sel)?.estado?.s, C = () => cam(sel)?.estado?.caps;

function aviso(t) { const d = el('div', { textContent: t }); $('#avisos').append(d); setTimeout(() => d.remove(), 6000); }

// ---- ajustes com limite de envio: junta tudo que mudou a cada 40 ms
let fila = {}, filaVaga = 0, timer = 0;
function ajustar(v, rampa) {
  const s = S(); if (!s) return;
  for (const k in v) { s[k] = v[k]; tocado[k] = Date.now(); }
  if (rampa) return cmd(sel, { cmd: 'ajustar', v, rampa });
  if (filaVaga !== sel) despachar();
  filaVaga = sel; Object.assign(fila, v);
  timer ||= setTimeout(despachar, 40);
}
function despachar() { clearTimeout(timer); timer = 0; if (Object.keys(fila).length) cmd(filaVaga, { cmd: 'ajustar', v: fila }); fila = {}; }

// ---- vídeo: um decodificador por câmera, reaproveitado nos monitores
const cPv = $('#cPv').getContext('2d', { alpha: false, desynchronized: true }), cPg = $('#cPg').getContext('2d', { alpha: false, desynchronized: true });
const tiras = [];
function desenhar(ctx, f, lim) {
  const c = ctx.canvas, e = Math.min(1, lim / Math.max(f.displayWidth, f.displayHeight));
  const w = Math.round(f.displayWidth * e), h = Math.round(f.displayHeight * e);
  if (c.width !== w || c.height !== h) { c.width = w; c.height = h; }
  ctx.drawImage(f, 0, 0, w, h);
}
for (let n = 1; n <= 6; n++) {
  const cv = el('canvas', { width: 480, height: 270 }), ctx = cv.getContext('2d', { alpha: false });
  const vz = el('div', { className: 'vazio' }), vu = el('i'), rec = el('span', { className: 'rec', hidden: true }), pe = el('div', { className: 'pe' });
  const tag = el('span', { className: 'tag', textContent: n });
  const d = el('div', { className: 'cam', title: 'Clique: prévia · duplo clique: no ar' },
    el('div', { className: 'tela' }, cv, vz, tag, rec, el('div', { className: 'vu' }, vu)), pe);
  d.onclick = () => previa(n); d.ondblclick = () => enviar({ op: 'cortar', vaga: n });
  $('#tiras').append(d);
  const t = { d, vz, vu, rec, pe, sinal: false, q: 0 };
  t.p = new Player(n, { audio: true, sinal: on => { t.sinal = on; pintar(); },
    pausar: () => document.hidden,
    quadro: f => {
      if (++t.q % 2) desenhar(ctx, f, 480); // miniatura na metade dos quadros: poupa o computador
      if (sel === n) desenhar(cPv, f, 1280);
      if (E?.programa === n) desenhar(cPg, f, 1280);
    } });
  t.p.mudo = true; tiras.push(t);
}
setInterval(() => tiras.forEach(t => { t.vu.style.height = Math.min(100, t.p.volume * 100) + '%'; t.p.volume *= .7; }), 80);
setInterval(() => $('#hora').textContent = new Date().toLocaleTimeString('pt-BR'), 500);

function previa(n) { despachar(); sel = n; enviar({ op: 'previa', vaga: n }); pintar(); }
function cortar() { if (sel) enviar({ op: 'cortar', vaga: sel }); }

// ---- conexão com o servidor
function ligar() {
  ws = new WebSocket(`ws://${location.host}/ws/painel`);
  ws.onmessage = e => {
    const m = JSON.parse(e.data);
    if (m.tipo === 'aviso') return aviso(m.texto);
    const antes = S();
    E = m; if (!sel) sel = m.previa || 1;
    const s = S(); // não deixa o estado antigo do celular "puxar" o controle que está sendo mexido
    if (s && antes) for (const k in tocado) if (Date.now() - tocado[k] < 900 && k in antes) s[k] = antes[k];
    pintar();
  };
  ws.onclose = () => { E = null; $('#ende').textContent = 'Reconectando ao servidor…'; setTimeout(ligar, 1000); };
}

const hms = s => [s / 3600, s / 60 % 60, s % 60].map(x => String(Math.floor(x)).padStart(2, '0')).join(':');
function pintar() {
  if (!E) return;
  $('#ende').replaceChildren('Endereço para o celular: ', el('b', { textContent: E.ips.join('  ou  ') || 'sem rede' }));
  const alguma = E.cams.some(c => c.gravando >= 0);
  $('#bRecAll').classList.toggle('gravando', alguma);
  $('#bRecAll').lastChild.textContent = alguma ? 'Parar gravações' : 'Gravar todas';
  $('#bRecAll').disabled = !E.cams.some(c => c.online);
  E.cams.forEach((c, i) => {
    const t = tiras[i], n = i + 1, st = c.estado || {};
    t.d.classList.toggle('programa', E.programa === n); t.d.classList.toggle('previa', sel === n && E.programa !== n);
    t.vz.hidden = c.online && t.sinal;
    if (!t.vz.hidden) t.vz.replaceChildren(el('span', {}, el('big', { textContent: n }), c.online ? 'Aguardando imagem…' : c.conhecido ? 'Desconectada' : 'Vaga livre'));
    t.rec.hidden = c.gravando < 0; t.rec.textContent = '● ' + hms(Math.max(0, c.gravando));
    const nome = el('b', { textContent: c.nome || 'Câmera ' + n });
    if (!c.online) return t.pe.replaceChildren(nome);
    const fraca = c.estado && c.fps < (st.s?.fps || 30) * .8;
    t.pe.replaceChildren(nome, el('span', { className: fraca ? 'ruim' : '', textContent: `${c.fps} fps` }), el('span', { className: st.atraso > 250 ? 'ruim' : '', title: 'Da câmera do celular até este computador', textContent: st.atraso ? st.atraso + ' ms' : '' }), el('span', { textContent: `${(c.kbps / 1000).toFixed(1)} Mb/s` }),
      el('span', { className: st.bat < 20 && !st.carregando ? 'ruim' : '', textContent: st.bat == null ? '' : (st.carregando ? '⚡' : '') + st.bat + '%' }),
      el('span', { className: st.termico >= 2 ? 'ruim' : '', textContent: st.temp ? Math.round(st.temp) + '°C' : '' }));
  });
  const p = cam(E.programa);
  $('#pgNome').textContent = p ? `${E.programa} · ${p.nome}` : ''; $('#vPg').hidden = !!p && tiras[E.programa - 1].sinal;
  $('#vPg').textContent = p ? 'Sem sinal' : 'Nenhuma câmera no ar';
  $('#pvNome').textContent = sel ? `${sel} · ${cam(sel).nome || 'vaga livre'}` : ''; $('#vPv').hidden = tiras[sel - 1]?.sinal;
  const sa = $('#sAudio');
  if (document.activeElement !== sa) {
    sa.replaceChildren(new Option('Segue o vídeo', 0), ...E.cams.map((c, i) => new Option(`${i + 1} · ${c.nome || 'livre'}`, i + 1)), new Option('Mudo', -1)); sa.value = E.audio;
  }
  $('#pend').replaceChildren(...E.pendentes.map(p => el('div', { className: 'pd' }, el('b', { textContent: p.nome }), el('small', { textContent: `${p.modelo} · ${p.ip}` }), 'quer entrar como câmera',
    el('span', { className: 'flex' }), el('button', { className: 'pri', textContent: 'Aceitar', onclick: () => enviar({ op: 'aprovar', id: p.id }) }),
    el('button', { textContent: 'Recusar', onclick: () => enviar({ op: 'recusar', id: p.id }) }))));
  painel();
}

// ---- painel de controles
const ctl = []; // funções que atualizam cada controle a partir do estado
const fNum = (d, u = '') => v => v.toFixed(d).replace('.', ',') + u;
function linha(rot, ...f) { return el('div', { className: 'ln' }, el('span', { textContent: rot }), ...f); }
function slider(rot, k, min, max, passo, fmt, { log = false, ativo, enviarK } = {}) {
  const P = 1000, ida = v => log ? Math.log(v / min) / Math.log(max / min) * P : (v - min) / (max - min) * P;
  const volta = x => { let v = log ? min * (max / min) ** (x / P) : min + (max - min) * x / P; if (passo) v = Math.round(v / passo) * passo; return Math.min(max, Math.max(min, v)); };
  const i = el('input', { type: 'range', min: 0, max: P }), o = el('output'), l = linha(rot, i, o);
  i.setAttribute('aria-label', rot);
  i.oninput = () => { const v = volta(+i.value); o.textContent = fmt(v); enviarK ? enviarK(v) : ajustar({ [k]: v }); };
  ctl.push(s => { if (document.activeElement !== i || Date.now() - (tocado[k] || 0) > 900) i.value = ida(s[k]); o.textContent = fmt(s[k]); l.classList.toggle('off', !!ativo && !ativo(s)); });
  return l;
}
function seg(rot, k, ops, { ativo, extra } = {}) {
  const bs = ops.map(([v, t]) => el('button', { textContent: t, onclick: () => ajustar({ [k]: v, ...extra?.(v) }) }));
  const l = linha(rot, el('div', { className: 'seg' }, ...bs));
  ctl.push(s => { bs.forEach((b, i) => { const on = s[k] === ops[i][0]; b.classList.toggle('lig', on); b.setAttribute('aria-pressed', on); }); l.classList.toggle('off', !!ativo && !ativo(s)); });
  return l;
}
const simNao = (rot, k, o) => seg(rot, k, [[false, 'Desligado'], [true, 'Ligado']], o);
function titulo(t, zerar) { return el('h3', { textContent: t }, ...(zerar ? [el('button', { textContent: 'Zerar', onclick: () => ajustar(zerar, 300) })] : [])); }

function painel() {
  const a = $('#painel'), c = cam(sel), s = S(), k = C();
  const chave = [sel, c?.online, !!s, s?.lente, k && JSON.stringify(k), E.versao].join('|');
  if (chave !== montado) { montado = chave; ctl.length = 0; a.replaceChildren(...(s && k ? montar(c, s, k) : ajuda(c))); }
  if (s) ctl.forEach(f => f(s));
  const nm = a.querySelector('.tit input'); if (nm && document.activeElement !== nm) nm.value = c.nome;
}
function ajuda(c) {
  const r = [el('div', { className: 'boas' }, el('h2', { textContent: c?.conhecido ? `${c.nome} está desconectada` : 'Conecte um celular' }),
    (() => { const o = el('ol'); ['Instale o SeisCam.apk no celular e abra o app.', 'Deixe o celular na mesma rede Wi‑Fi deste computador. Com cabo USB, ligue a “Ancoragem USB” do Android.',
      'Pronto: ele entra sozinho, sem autorizar nada.'].forEach(t => o.append(el('li', { textContent: t }))); return o; })())];
  if (c?.conhecido && !c.online) r.push(el('button', { textContent: 'Liberar esta vaga', onclick: () => esquecer(c) }));
  return r;
}
function esquecer(c) { if (confirm(`Remover ${c.nome} da câmera ${c.vaga}? Os presets dela serão apagados.`)) enviar({ op: 'esquecer', vaga: c.vaga }); }

function montar(c, s, k) {
  const L = k.lentes.find(l => l.id === s.lente) || k.lentes[0], r = [];
  const add = (...x) => r.push(...x);
  const nome = el('input', { type: 'text', maxLength: 40, value: c.nome }); nome.setAttribute('aria-label', 'Nome da câmera');
  nome.onchange = () => enviar({ op: 'nome', vaga: sel, nome: nome.value }); nome.onkeydown = e => { e.stopPropagation(); if (e.key === 'Enter') nome.blur(); };
  const bR = el('button', { className: 'peq', onclick: () => enviar({ op: 'gravar', vaga: sel, ligar: cam(sel).gravando < 0 }) }, el('i', { className: 'pt' }), 'Gravar');
  ctl.push(() => { const g = cam(sel).gravando >= 0; bR.classList.toggle('gravando', g); bR.lastChild.textContent = g ? 'Parar' : 'Gravar'; });
  add(el('div', { className: 'tit' }, el('span', { className: 'n', textContent: sel }), nome, bR));
  const al = el('div', { className: 'alerta' });
  ctl.push(() => { const e = cam(sel).estado || {}, m = [];
    if (e.erro) m.push(e.erro);
    if (e.termico >= 3) m.push('O celular está muito quente. Baixe a resolução ou os quadros por segundo, tire a capa ou use a tela em economia.');
    if (e.bat < 20 && !e.carregando) m.push(`Bateria em ${e.bat}%. Ligue o carregador.`);
    if (e.redeLenta) m.push('A rede está lenta e a qualidade foi reduzida por enquanto.');
    al.hidden = !m.length; al.textContent = m.join(' '); });
  add(al);

  add(titulo('Enquadramento', { zoom: Math.max(1, L.zMin), dz: 1, px: 0, py: 0 }));
  if (k.lentes.length > 1) {
    const sl = el('select', { onchange: () => ajustar({ lente: sl.value }) }); sl.append(...k.lentes.map(l => new Option(l.nome, l.id)));
    ctl.push(s => { if (document.activeElement !== sl) sl.value = s.lente; }); add(linha('Lente', sl));
  }
  add(slider('Zoom', 'zoom', L.zMin, L.zMax, .01, fNum(2, '×'), { log: true }));
  add(slider('Zoom digital', 'dz', 1, 6, .01, fNum(2, '×'), { log: true }));
  add(el('div', { className: 'ptz' }, joystick(), el('div', { className: 'alav' },
    el('p', { className: 'nota', textContent: 'O joystick move a imagem dentro do zoom digital. Sem zoom digital não há sobra para mover.' }),
    el('div', { className: 'zb' }, zoomBotao('−', -1, L), zoomBotao('+', 1, L)))));
  add(titulo('Posições salvas'));
  add(presets());

  add(titulo('Exposição'));
  if (k.iso) add(seg('Modo', 'exp', [['auto', 'Automática'], ['manual', 'Manual']]));
  if (k.ev && k.ev[1] > k.ev[0]) add(slider('Compensação', 'ev', k.ev[0], k.ev[1], 1, v => (v * k.ev[2] > 0 ? '+' : '') + fNum(1)(v * k.ev[2]), { ativo: s => s.exp !== 'manual' }));
  add(simNao('Travar', 'aeTrava', { ativo: s => s.exp !== 'manual' }));
  if (k.iso) {
    add(slider('ISO', 'iso', k.iso[0], k.iso[1], 1, v => Math.round(v), { log: true, ativo: s => s.exp === 'manual' }));
    add(slider('Obturador', 'obt', Math.max(k.obt[0], 125000), Math.min(k.obt[1], 1e9 / 24), 1000, v => '1/' + Math.round(1e9 / v), { log: true, ativo: s => s.exp === 'manual' }));
  }
  add(seg('Anticintilação', 'cintila', [['auto', 'Auto'], ['60', '60 Hz'], ['50', '50 Hz'], ['off', 'Não']], { ativo: s => s.exp !== 'manual' }));

  add(titulo('Foco'));
  if (k.focoManual) {
    add(seg('Modo', 'foco', [['auto', 'Contínuo'], ['manual', 'Manual']]));
    add(slider('Distância', 'focoPos', 0, 1, .002, v => v < .01 ? 'infinito' : v > .99 ? 'perto' : Math.round(v * 100) + '%', { enviarK: v => ajustar({ foco: 'manual', focoPos: v }) }));
  }
  add(el('p', { className: 'nota', textContent: 'Para focar num ponto, clique nele na prévia. “Contínuo” volta ao automático.' }));

  add(titulo('Cor'));
  { const w = el('select', { onchange: () => ajustar({ wb: w.value }) });
    w.append(...k.wb.map(v => new Option({ auto: 'Automático', incandescente: 'Lâmpada incandescente', fluorescente: 'Lâmpada fluorescente', dia: 'Luz do dia', nublado: 'Nublado', manual: 'Manual' }[v], v)));
    ctl.push(s => { if (document.activeElement !== w) w.value = s.wb; }); add(linha('Branco', w)); }
  if (k.wb.includes('manual')) add(slider('Temperatura', 'wbK', 2300, 9000, 50, v => Math.round(v) + 'K', { enviarK: v => ajustar({ wb: 'manual', wbK: v }) }));
  add(simNao('Travar', 'wbTrava', { ativo: s => s.wb === 'auto' }));
  add(el('h3', { textContent: 'Ajuste de imagem' }, el('button', { textContent: 'Zerar', onclick: () => ajustar({ brilho: 0, contraste: 1, satur: 1, calor: 0 }) })));
  add(slider('Brilho', 'brilho', -.5, .5, .01, v => Math.round(v * 200)), slider('Contraste', 'contraste', .5, 1.5, .01, v => Math.round((v - 1) * 200)),
    slider('Saturação', 'satur', 0, 2, .01, v => Math.round((v - 1) * 100)), slider('Calor', 'calor', -1, 1, .01, v => Math.round(v * 100)));
  if (k.nitidez) add(seg('Nitidez', 'nitidez', [[0, 'Suave'], [1, 'Normal'], [2, 'Alta']]));
  if (k.ruido) add(simNao('Reduzir ruído', 'ruido'));
  add(seg('Girar', 'gira', [[0, '0°'], [90, '90°'], [180, '180°'], [270, '270°']]), simNao('Espelhar', 'espelha'));
  if (k.estab) add(simNao('Estabilização', 'estab'));
  if (k.luz) add(simNao('Lanterna', 'luz'));

  add(titulo('Vídeo'));
  add(seg('Resolução', 'res', k.res.map(v => [v, v === 2160 ? '4K' : v + 'p']), { extra: v => ({ kbps: { 720: 6000, 1080: 12000, 2160: 25000 }[v] }) }));
  add(seg('Quadros/s', 'fps', k.fps.map(v => [v, String(v)])));
  add(slider('Qualidade', 'kbps', 1000, 40000, 250, v => fNum(1)(v / 1000) + ' Mb/s', { log: true }));
  add(seg('Formato', 'vertical', [[false, 'Horizontal'], [true, 'Vertical']]));

  add(titulo('Microfone'));
  add(simNao('Som', 'mic'), slider('Volume', 'ganho', 0, 4, .05, v => Math.round(v * 100) + '%', { ativo: s => s.mic }));

  add(titulo('Celular'));
  add(seg('Tela', 'tela', [['normal', 'Normal'], ['economia', 'Apagada']]));
  const sv = el('select', { onchange: () => { enviar({ op: 'trocar', vaga: sel, para: +sv.value }); previa(+sv.value); } });
  sv.append(...[1, 2, 3, 4, 5, 6].map(n => new Option('Câmera ' + n, n))); sv.value = sel; add(linha('Posição', sv));
  const inf = el('p', { className: 'nota' }); ctl.push(() => { const c = cam(sel); inf.textContent = `${c.modelo} · ${c.ip} · resposta em ${c.rtt} ms`; });
  add(el('div', { className: 'bts' }, el('button', { textContent: 'Qual é este celular?', onclick: () => cmd(sel, { cmd: 'identificar' }) }),
    el('button', { textContent: 'Salvar foto', onclick: foto }), el('button', { textContent: 'Restaurar padrão', onclick: () => confirm('Voltar todos os ajustes desta câmera ao padrão?') && cmd(sel, { cmd: 'padrao' }) }),
    el('button', { textContent: 'Remover câmera', onclick: () => esquecer(cam(sel)) })), inf);
  return r;
}

const lim = (v, a, b) => Math.min(b, Math.max(a, v));
let joyV = null;
function joystick() {
  const j = el('div', { className: 'joy' }), b = el('i'); j.append(b);
  const mover = e => { const r = j.getBoundingClientRect(); let x = (e.clientX - r.left) / r.width * 2 - 1, y = (e.clientY - r.top) / r.height * 2 - 1; const m = Math.hypot(x, y); if (m > .8) { x *= .8 / m; y *= .8 / m; }
    joyV = [x / .8, y / .8]; b.style.transform = `translate(${x * 66}px,${y * 66}px)`; };
  j.onpointerdown = e => { j.setPointerCapture(e.pointerId); mover(e); }; j.onpointermove = e => joyV && mover(e);
  j.onpointerup = j.onpointercancel = () => { joyV = null; b.style.transform = ''; };
  return j;
}
let zoomV = 0;
function zoomBotao(t, dir) {
  const b = el('button', { textContent: t, title: 'Segure para aproximar ou afastar aos poucos' });
  b.onpointerdown = e => { b.setPointerCapture(e.pointerId); zoomV = dir; }; b.onpointerup = b.onpointercancel = () => zoomV = 0;
  return b;
}
// Zoom combinado: usa o da lente até o fim e depois o digital.
function zoomPor(f) {
  const s = S(), k = C(); if (!s) return;
  const L = k.lentes.find(l => l.id === s.lente) || k.lentes[0];
  if (f > 1 && s.zoom < L.zMax - .005 || f < 1 && s.dz <= 1.001) ajustar({ zoom: lim(s.zoom * f, L.zMin, L.zMax) });
  else ajustar({ dz: lim(s.dz * f, 1, 6) });
}
const teclas = new Set();
setInterval(() => {
  const s = S(); if (!s) return;
  let x = joyV?.[0] || 0, y = joyV?.[1] || 0, z = zoomV;
  if (teclas.has('ArrowLeft')) x = -.6; if (teclas.has('ArrowRight')) x = .6; if (teclas.has('ArrowUp')) y = -.6; if (teclas.has('ArrowDown')) y = .6;
  if (teclas.has('+') || teclas.has('=')) z = 1; if (teclas.has('-')) z = -1;
  if (z) zoomPor(1 + z * .018);
  if ((x || y) && s.dz > 1) { const v = .05 / s.dz * 1.4; ajustar({ px: lim(s.px + x * Math.abs(x) * v, -1, 1), py: lim(s.py + y * Math.abs(y) * v, -1, 1) }); }
}, 33);

const doPreset = ['lente', 'zoom', 'dz', 'px', 'py', 'foco', 'focoPos'];
function presets() {
  let salvando = false; const g = el('div', { className: 'pre' }), b = el('button', { className: 'peq', textContent: 'Salvar posição atual…' });
  const t = el('select', { className: 'peq' }); [[0, 'Corte seco'], [600, 'Suave 0,6 s'], [1500, 'Suave 1,5 s'], [3000, 'Lento 3 s'], [6000, 'Lento 6 s']].forEach(([v, x]) => t.append(new Option(x, v)));
  t.value = localStorage.rampa || 1500; t.onchange = () => localStorage.rampa = t.value; t.setAttribute('aria-label', 'Velocidade do movimento');
  const bs = [1, 2, 3, 4, 5, 6].map(n => el('button', { textContent: n, onclick: () => {
    const p = cam(sel).presets?.[n];
    if (salvando) { const s = S(); enviar({ op: 'preset', vaga: sel, id: String(n), cmd: Object.fromEntries(doPreset.map(k => [k, s[k]])) }); modo(false); }
    else if (p) ajustar(p, +t.value || 1); else aviso('Esta posição está vazia. Enquadre a câmera e use “Salvar posição atual”.');
  }, oncontextmenu: e => { e.preventDefault(); enviar({ op: 'preset', vaga: sel, id: String(n), cmd: null }); } }));
  const modo = v => { salvando = v; b.textContent = v ? 'Escolha o número (ou clique aqui para cancelar)' : 'Salvar posição atual…'; b.classList.toggle('lig', v); };
  b.onclick = () => modo(!salvando); g.append(...bs);
  ctl.push(() => bs.forEach((x, i) => { const tem = !!cam(sel).presets?.[i + 1]; x.classList.toggle('tem', tem); x.title = tem ? 'Botão direito apaga' : 'Vazia'; }));
  return el('div', {}, g, el('div', { style: 'display:flex;gap:8px;margin-top:8px' }, b, t));
}
function foto() {
  $('#cPv').toBlob(b => { const a = el('a', { href: URL.createObjectURL(b), download: `SeisCam ${sel} ${new Date().toLocaleString('pt-BR').replace(/[/:,]/g, '-')}.png` }); a.click(); setTimeout(() => URL.revokeObjectURL(a.href), 5000); });
}

// ---- mouse na prévia
{ const c = $('#cPv'); let ini = null;
  const pos = e => { const r = c.getBoundingClientRect(), p = Math.min(r.width / c.width, r.height / c.height), w = c.width * p, h = c.height * p; return [(e.clientX - r.left - (r.width - w) / 2) / w, (e.clientY - r.top - (r.height - h) / 2) / h]; };
  c.onpointerdown = e => { if (e.button || !S()) return; c.setPointerCapture(e.pointerId); const s = S(); ini = { p: pos(e), px: s.px, py: s.py, moveu: false }; };
  c.onpointermove = e => { if (!ini) return; const s = S(); if (!s) return; const [x, y] = pos(e), dx = x - ini.p[0], dy = y - ini.p[1];
    if (Math.hypot(dx, dy) > .015) ini.moveu = true;
    if (ini.moveu && s.dz > 1) { const f = 2 / (s.dz - 1); ajustar({ px: lim(ini.px - dx * f, -1, 1), py: lim(ini.py - dy * f, -1, 1) }); } };
  c.onpointerup = e => { if (!ini) return; const [x, y] = ini.p, m = ini.moveu; ini = null;
    if (m || x < 0 || y < 0 || x > 1 || y > 1) return;
    cmd(sel, { cmd: 'focar', x, y }); const r = c.getBoundingClientRect(), o = $('#mira'); o.style.left = e.clientX - r.left + 'px'; o.style.top = e.clientY - r.top + 'px'; o.classList.remove('on'); void o.offsetWidth; o.classList.add('on'); };
  c.onpointercancel = () => ini = null;
  c.addEventListener('wheel', e => { e.preventDefault(); zoomPor(e.deltaY < 0 ? 1.05 : 1 / 1.05); }, { passive: false });
}
addEventListener('keydown', e => {
  if (e.ctrlKey || e.metaKey || e.altKey || $('#dUsar').open || /^(INPUT|SELECT|TEXTAREA)$/.test(e.target.tagName) && e.target.type !== 'range') return;
  if (e.key >= '1' && e.key <= '6') { previa(+e.key); e.preventDefault(); }
  else if ((e.key === ' ' || e.key === 'Enter') && !e.repeat) { cortar(); e.preventDefault(); }
  else if (e.key.startsWith('Arrow') || '+-='.includes(e.key)) { teclas.add(e.key); e.preventDefault(); }
});
addEventListener('keyup', e => teclas.delete(e.key)); addEventListener('blur', () => teclas.clear());

$('#bCut').onclick = cortar; $('#bPreto').onclick = () => enviar({ op: 'cortar', vaga: 0 });
$('#bGrade').onclick = e => { const g = $('#grade'); g.hidden = !g.hidden; e.target.classList.toggle('lig', !g.hidden); e.target.setAttribute('aria-pressed', !g.hidden); };
$('#sAudio').onchange = e => { enviar({ op: 'audio', para: +e.target.value }); e.target.blur(); };
$('#bRecAll').onclick = () => enviar({ op: 'gravar', ligar: !E.cams.some(c => c.gravando >= 0) });
$('#bPasta').onclick = () => enviar({ op: 'pasta' });
$('#bSeg').onclick = () => {
  const d = $('#dUsar'), t = el('input', { type: 'checkbox', checked: !E.trancado, onchange: () => enviar({ op: 'trancar', ligar: !t.checked }) });
  d.replaceChildren(el('h2', { textContent: 'Segurança' }),
    el('label', { className: 'ln2' }, t, 'Celulares novos entram sozinhos'),
    el('p', { className: 'nota', textContent: 'Depois que os seus celulares já entraram, desligue esta opção: eles continuam conectando sozinhos, e qualquer aparelho desconhecido passa a precisar do seu Aceitar.' }),
    el('h3', { textContent: 'Código deste computador' }), el('p', {}, el('code', { className: 'cod', textContent: E.codigo })),
    el('p', { className: 'nota', textContent: 'O mesmo código aparece no celular, em Conexão. Se for diferente, o celular está ligado a outro computador: toque em “Esquecer computador” no app.' }),
    el('p', { className: 'nota', textContent: 'Vídeo, som e comandos vão criptografados (TLS). Este painel só abre neste computador.' }),
    el('p', { style: 'text-align:right;margin-bottom:0' }, el('button', { textContent: 'Fechar', onclick: () => d.close() })));
  d.showModal();
};
$('#bUsar').onclick = () => {
  const d = $('#dUsar'), url = (r, p) => { const u = `http://127.0.0.1:${location.port}/cam/${p}`; return el('div', { className: 'url' }, r, el('code', { textContent: u }), el('button', { className: 'peq', textContent: 'Copiar', onclick: async e => { await navigator.clipboard.writeText(u); e.target.textContent = 'Copiado'; } })); };
  const inst = el('button', { className: E.instalado ? '' : 'pri', textContent: E.instalado ? 'Reinstalar webcams' : 'Instalar webcams virtuais', disabled: !E.windows, onclick: () => { inst.disabled = true; inst.textContent = 'Aguardando o Windows…'; enviar({ op: 'instalar' }); d.close(); } });
  d.replaceChildren(el('h2', { textContent: 'Usar as câmeras em outros programas' }),
    el('h3', { textContent: '1. Como webcam (Estúdio ICM SL2, OBS, Zoom, Meet…)' }),
    el('p', { className: 'nota', textContent: 'Aparecem como “SeisCam 1” até “SeisCam 6”, mais “SeisCam Programa”, que segue o corte feito aqui. A instalação é feita uma vez e pede permissão de administrador. A webcam leva só a imagem.' }), el('p', {}, inst),
    el('h3', { textContent: '2. Como fonte Navegador no OBS (imagem e som do celular)' }),
    el('p', { className: 'nota', textContent: 'No OBS: Fontes › + › Navegador, cole o endereço, use 1920 × 1080 e marque “Controlar áudio via OBS”.' }),
    ...[1, 2, 3, 4, 5, 6].map(n => url('Câmera ' + n, n)), url('Programa', 'programa'),
    el('p', { style: 'text-align:right;margin-bottom:0' }, el('button', { textContent: 'Fechar', onclick: () => d.close() })));
  d.showModal();
};
ligar();
