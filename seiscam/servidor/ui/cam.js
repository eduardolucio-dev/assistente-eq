const n = location.pathname.split('/').pop(), c = document.getElementById('c'), x = c.getContext('2d', { alpha: false, desynchronized: true });
if (new URLSearchParams(location.search).get('fundo') === 'transparente') document.documentElement.style.background = document.body.style.background = 'transparent';
new Player(n === 'programa' ? 0 : +n, {
  audio: new URLSearchParams(location.search).get('audio') !== '0',
  quadro(f) { if (c.width !== f.displayWidth || c.height !== f.displayHeight) { c.width = f.displayWidth; c.height = f.displayHeight; } x.drawImage(f, 0, 0); },
  sinal(on) { c.classList.toggle('off', !on); }
});
