// Recebe H.264 (Annex B) e PCM por WebSocket e desenha com WebCodecs. Usado no painel e no OBS.
class Player {
  constructor(cam, { audio = false, quadro, sinal, pausar } = {}) {
    Object.assign(this, { cam, audio, quadro, sinal, pausar, fim: false, temSinal: false, volume: 0, folga: Infinity, pediu: 0 });
    // Janela escondida não gasta o computador; ao voltar, retoma num quadro completo.
    document.addEventListener('visibilitychange', () => { if (!document.hidden) this.atrasou(); });
    this.conectar();
  }
  conectar() {
    if (this.fim) return;
    const ws = this.ws = new WebSocket(`ws://${location.host}/ws/video?cam=${this.cam}&audio=${this.audio ? 1 : 0}`);
    ws.binaryType = 'arraybuffer';
    ws.onmessage = e => this.pacote(new Uint8Array(e.data));
    ws.onclose = () => { this.semSinal(); if (!this.fim) setTimeout(() => this.conectar(), 1000); };
  }
  fechar() { this.fim = true; this.ws.close(); this.largar(); this.ac?.close(); }
  largar() { try { this.dec?.close(); } catch {} this.dec = null; this.codec = ''; }
  semSinal() { this.largar(); if (this.temSinal) { this.temSinal = false; this.sinal?.(false); } }
  pacote(b) {
    if (b[0] === 6) return this.semSinal();
    const v = new DataView(b.buffer, b.byteOffset);
    const pts = Number(v.getBigUint64(1)), dados = b.subarray(10);
    if (b[0] === 4) return this.som(dados);
    if (b[0] !== 3) return;
    const chave = (b[9] & 1) === 1;
    if (this.pausar?.()) { this.pulando = true; return; }
    // Fila crescendo na página ou no decodificador: joga fora o que ficou velho em vez de mostrar com atraso.
    const agora = performance.now(), d = agora - pts / 1000;
    if (pts < this.ultimo || d - this.folga > 60000) this.folga = Infinity; // relógio do celular reiniciou
    this.ultimo = pts; this.folga = Math.min(this.folga + .02, d);
    if (!chave && !this.pulando && (d - this.folga > 350 || this.dec?.decodeQueueSize > 5)) this.atrasou();
    if (chave) {
      const c = Player.codecDe(dados);
      if (c && (c !== this.codec || !this.dec)) {
        this.largar(); this.codec = c;
        const d = this.dec = new VideoDecoder({
          output: f => {
            if (d !== this.dec) return f.close();
            if (!this.temSinal) { this.temSinal = true; this.sinal?.(true); }
            this.quadro(f); f.close();
          },
          error: () => { if (d === this.dec) this.largar(); }
        });
        d.configure(this.cfg = { codec: c, optimizeForLatency: true });
      }
    }
    if (!this.dec) return;
    if (chave) { this.pulando = false; if (this.dec.decodeQueueSize > 5) { this.dec.reset(); this.dec.configure(this.cfg); } }
    if (this.pulando) return;
    try { this.dec.decode(new EncodedVideoChunk({ type: chave ? 'key' : 'delta', timestamp: pts, data: dados })); }
    catch { this.largar(); }
  }
  atrasou() {
    this.pulando = true; const t = performance.now();
    if (t - this.pediu > 300 && this.ws.readyState === 1) { this.pediu = t; this.ws.send('chave'); }
  }
  static codecDe(d) {
    for (let i = 0; i + 7 < d.length; i++)
      if (d[i] === 0 && d[i + 1] === 0 && d[i + 2] === 1 && (d[i + 3] & 31) === 7)
        return 'avc1.' + [d[i + 4], d[i + 5], d[i + 6]].map(x => x.toString(16).padStart(2, '0')).join('');
    return '';
  }
  som(d) {
    const n = d.length >> 1; if (!n) return;
    const v = new DataView(d.buffer, d.byteOffset, d.length), f = new Float32Array(n);
    let pico = 0;
    for (let i = 0; i < n; i++) { const a = f[i] = v.getInt16(i * 2, true) / 32768; if (Math.abs(a) > pico) pico = Math.abs(a); }
    this.volume = Math.max(pico, this.volume * .8);
    if (this.mudo) return;
    const ac = this.ac ||= new AudioContext({ sampleRate: 48000, latencyHint: 'interactive' });
    if (ac.state !== 'running') { ac.resume(); return; }
    const buf = ac.createBuffer(1, n, 48000); buf.copyToChannel(f, 0);
    const s = ac.createBufferSource(); s.buffer = buf; s.connect(ac.destination);
    const agora = ac.currentTime;
    if (!this.prox || this.prox < agora || this.prox > agora + .3) this.prox = agora + .06;
    s.start(this.prox); this.prox += n / 48000;
  }
}
