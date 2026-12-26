// Recebe H.264 (Annex B) e PCM por WebSocket e desenha com WebCodecs. Usado no painel e no OBS.
class Player {
  constructor(cam, { audio = false, quadro, sinal } = {}) {
    Object.assign(this, { cam, audio, quadro, sinal, fim: false, temSinal: false, volume: 0 });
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
        d.configure({ codec: c, optimizeForLatency: true });
      }
    }
    if (!this.dec) return;
    // Aba parada por um tempo: descarta o atraso e retoma no próximo quadro-chave.
    if (this.dec.decodeQueueSize > 12 && !chave) { this.pulando = true; }
    if (chave) this.pulando = false;
    if (this.pulando) return;
    try { this.dec.decode(new EncodedVideoChunk({ type: chave ? 'key' : 'delta', timestamp: pts, data: dados })); }
    catch { this.largar(); }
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
