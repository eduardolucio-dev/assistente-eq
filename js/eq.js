/* Assistente de EQ: ouve o microfone e sugere ajustes no canal, no retorno (AUX) e no EQ gráfico do PA */
{
const $=s=>document.querySelector(s);
const PROF={
  vozM:{n:'Voz masculina',c:'#1d4f9c',lc:true,t:[[31,-30],[63,-16],[125,-4],[250,0],[500,0],[1000,-1],[2000,0],[4000,-2],[8000,-8],[16000,-16]]},
  vozF:{n:'Voz feminina',c:'#d9467a',lc:true,t:[[31,-32],[63,-22],[125,-10],[250,-2],[500,0],[1000,0],[2000,0],[4000,-2],[8000,-7],[16000,-15]]},
  coral:{n:'Coral / grupo vocal',c:'#7a4fd6',lc:true,t:[[31,-30],[63,-18],[125,-6],[250,-1],[500,0],[1000,0],[2000,0],[4000,-2],[8000,-7],[16000,-14]]},
  pregacao:{n:'Pregação (fala)',c:'#3f9b35',lc:true,t:[[31,-34],[63,-22],[125,-8],[250,-2],[500,0],[1000,0],[2000,1],[4000,-1],[8000,-9],[16000,-20]]},
  violao:{n:'Violão',c:'#c98a10',lc:true,t:[[31,-26],[63,-14],[125,-3],[250,0],[500,-2],[1000,-2],[2000,-2],[4000,-3],[8000,-7],[16000,-14]]},
  guitarra:{n:'Guitarra',c:'#e0632a',lc:true,t:[[31,-28],[63,-16],[125,-5],[250,0],[500,0],[1000,0],[2000,-1],[4000,-5],[8000,-14],[16000,-24]]},
  teclado:{n:'Teclado / órgão',c:'#16a3b8',lc:false,t:[[31,-14],[63,-5],[125,-1],[250,0],[500,-1],[1000,-2],[2000,-3],[4000,-5],[8000,-9],[16000,-16]]},
  baixo:{n:'Baixo',c:'#2a6fdb',lc:false,t:[[31,-4],[63,2],[125,2],[250,0],[500,-4],[1000,-7],[2000,-10],[4000,-15],[8000,-22],[16000,-30]]},
  bumbo:{n:'Bumbo / bateria',c:'#8a5a2b',lc:false,t:[[31,-2],[63,4],[125,1],[250,-4],[500,-9],[1000,-9],[2000,-6],[4000,-6],[8000,-13],[16000,-22]]},
  retorno:{n:'Retorno de palco',hide:true,lc:false,t:[[31,-22],[63,-10],[125,-4],[250,0],[500,0],[1000,0],[2000,1],[4000,0],[8000,-6],[16000,-14]]},
  pa:{n:'PA da igreja',hide:true,lc:false,t:[[31,-6],[63,2],[125,2],[250,0],[500,-1],[1000,-2],[2000,-3],[4000,-5],[8000,-8],[16000,-13]]}
};
const AUXC=['#e0632a','#3f9b35','#2a6fdb','#7a4fd6'];
let prof='vozM';
try{prof=localStorage.getItem('eqprof')||prof}catch(e){}
if(!PROF[prof]||PROF[prof].hide)prof='vozM';
let canalProf=prof,mode='canal';
const esc=v=>String(v).replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const B=[];for(let k=-16;k<=12;k++)B.push(1000*2**(k/3));
const nice=f=>f<1000?Math.round(f/(f<200?5:10))*(f<200?5:10)+' Hz':(Math.round(f/100)/10).toString().replace('.',',')+' kHz';
const clamp=(v,a,b)=>Math.max(a,Math.min(b,v));
const RC=['#ff7a3d','#f2b705','#2fbf7f','#3d9df2','#9a6bff'];
const RN=['Grave','Médio','Presença','Agudo','Brilho'];
const ri=f=>f<200?0:f<1000?1:f<4000?2:f<9000?3:4;
const rc=f=>RC[ri(f)];
function target(f){const t=PROF[prof].t;if(f<=t[0][0])return t[0][1];for(let i=1;i<t.length;i++)if(f<=t[i][0]){const a=t[i-1],b=t[i],u=Math.log2(f/a[0])/Math.log2(b[0]/a[0]);return a[1]+(b[1]-a[1])*u}return t[t.length-1][1]}

function knobSVG(v,min,max,cap,ticks,log,ghost){
  const A=x=>-135+270*clamp(log?Math.log(x/min)/Math.log(max/min):(x-min)/(max-min),0,1);
  const ang=A(v);
  const gh=ghost==null||ghost===v?'':`<g style="transform-origin:50px 50px;transform:rotate(${A(ghost)}deg)"><rect x="46.5" y="1" width="7" height="17" rx="3.5" fill="#e3b23c"/></g>`;
  let tk='';for(let i=0;i<=10;i++){const a=(-135+27*i-90)*Math.PI/180;tk+=`<line x1="${50+40*Math.cos(a)}" y1="${50+40*Math.sin(a)}" x2="${50+46*Math.cos(a)}" y2="${50+46*Math.sin(a)}" stroke="currentColor" opacity=".55" stroke-width="${i%5?1.2:2.4}"/>`}
  const arcA=a=>(a-90)*Math.PI/180,ar=36,z=A(log?min*Math.sqrt(max/min):(min+max)/2),p0=[50+ar*Math.cos(arcA(z)),50+ar*Math.sin(arcA(z))],p1=[50+ar*Math.cos(arcA(ang)),50+ar*Math.sin(arcA(ang))];
  const arc=log||ticks[0]==='0'?'':`<path d="M${p0[0]} ${p0[1]}A${ar} ${ar} 0 0 ${ang>z?1:0} ${p1[0]} ${p1[1]}" fill="none" stroke="${cap}" stroke-width="4" stroke-linecap="round"/>`;
  return `${gh}${tk}<text x="9" y="99" fill="currentColor" opacity=".7" font-size="10">${ticks[0]}</text><text x="91" y="99" fill="currentColor" opacity=".7" font-size="10" text-anchor="end">${ticks[1]}</text>
  <circle cx="50" cy="52" r="33" fill="#0c0d10"/><circle cx="50" cy="50" r="32" fill="#1b1d22" stroke="#2c2e36" stroke-width="2"/>${arc}
  <g class="knob-p" style="transform-origin:50px 50px;transform:rotate(${ang}deg)"><circle cx="50" cy="50" r="20" fill="${cap}"/><circle cx="50" cy="50" r="8" fill="#1b1d22"/><rect x="47.5" y="17" width="5" height="31" rx="2.5" fill="#1b1d22"/></g>`;
}
const knob=(id,...a)=>{$(id).innerHTML=knobSVG(...a)};
const fmt=g=>(g>0?'+':g<0?'−':'')+Math.abs(g)+' dB';
function setStrip(r){
  knob('#kH',r.high,-15,15,RC[4],['−15','+15']);
  knob('#kL',r.low,-15,15,RC[0],['−15','+15']);
  knob('#kM',r.mid,-15,15,rc(r.freq),['−15','+15']);
  knob('#kF',r.freq,100,8000,rc(r.freq),['100','8k'],true);
  const col=(id,g)=>{$(id).textContent=fmt(g);$(id).style.color=g<0?'var(--cut)':g>0?'var(--boost)':''};
  col('#vH',r.high);col('#vM',r.mid);col('#vL',r.low);
  $('#vF').textContent=r.mid?nice(r.freq):'MID em 0';$('#vF').style.color=r.mid?rc(r.freq):'';
  $('#lcb').classList.toggle('on',r.lc);$('#lcv').textContent=r.lc?'Ligar':'Desligado';
  $('#pname').textContent=PROF[prof].n;
}
function region(f,excess){
  if(f<60)return excess?'ronco, sub demais':'falta peso no sub';
  if(f<160)return excess?'grave pesado, “boomy”':'som magro, sem corpo';
  if(f<450)return excess?'embolado, abafado':'som oco, sem calor';
  if(f<1100)return excess?'som de caixa, nasal':'sem corpo nos médios';
  if(f<3200)return excess?'ardido, agressivo':'sem presença, lá atrás';
  if(f<7000)return excess?'estridente, cansa o ouvido':'sem clareza, palavra difícil de entender';
  return excess?'chiado, sibilância':'sem brilho, sem ar';
}
function analyse(L){
  const dev=B.map((f,i)=>L[i]-target(f));
  const refI=B.map((f,i)=>i).filter(i=>B[i]>=200&&B[i]<=2600);
  const ref=refI.reduce((s,i)=>s+dev[i],0)/refI.length;
  const d=dev.map(v=>v-ref);
  const avg=(a,b)=>{const ix=B.map((f,i)=>i).filter(i=>B[i]>=a&&B[i]<=b);return ix.reduce((s,i)=>s+d[i],0)/ix.length};
  const lc=PROF[prof].lc&&avg(24,66)>-3;
  let low=Math.round(clamp(-(lc?avg(95,130):avg(60,130)),-12,12));if(Math.abs(low)<2)low=0;
  let high=Math.round(clamp(-avg(7900,16500)*1.15,-12,12));if(Math.abs(high)<2)high=0;
  const res=d.map((v,i)=>{const f=B[i];return v+low/(1+(f/80)**2)+high/(1+(12000/f)**2)});
  let best=-1,bv=0;
  for(let i=1;i<B.length-1;i++){const f=B[i];if(f<95||f>8500)continue;const s=(res[i-1]+2*res[i]+res[i+1])/4;if(Math.abs(s)>Math.abs(bv)){bv=s;best=i}}
  let mid=Math.round(clamp(-bv,-15,12));if(Math.abs(mid)<2)mid=0;
  return {d,avg,lc,low,high,mid,freq:best<0?1000:clamp(B[best],100,8000)};
}
const K={cut:'var(--cut)',boost:'var(--boost)',alert:'var(--warn)',ok:'var(--verde)'};
function showTips(t){
  const f=t[0];const now=$('#now');now.style.setProperty('--k',K[f.c]||K.ok);
  now.innerHTML=`<div class="tag">${f.c==='alert'?'Atenção agora':f.c==='ok'?'Tudo certo':'Faça isto agora'}</div><h2>${esc(f.b)}</h2><p>${esc(f.p)}</p><p class="s">${esc(f.s)}</p>`;
  const rest=t.slice(1);
  $('#tips').innerHTML=rest.length?rest.map(x=>`<li style="--k:${K[x.c]||'var(--mute)'}"><b>${esc(x.b)}</b><p>${esc(x.p)}<span>${esc(x.s)}</span></p></li>`).join(''):'<li><p>Nada mais por enquanto.<span>Ouça de novo depois da mudança.</span></p></li>';
  return t;
}
function canalTips(r,fb){
  const t=[];
  if(fb)t.push({c:'alert',b:'Microfonia em '+nice(fb),p:`Gire FREQ para ${nice(fb)} e MID para −10 dB.`,s:'Ou baixe o AUX do retorno, ou afaste o microfone da caixa.'});
  if(r.lc)t.push({c:'cut',b:'Ligue o LOW CUT',p:'Aperte o botão LOW CUT (75 Hz) do canal.',s:'Tira ronco, pancada no pedestal e vento sem mudar o timbre.'});
  if(r.mid)t.push({c:r.mid<0?'cut':'boost',b:`MID ${fmt(r.mid)} em ${nice(r.freq)}`,p:`Gire FREQ para ${nice(r.freq)} e depois MID para ${fmt(r.mid)}.`,s:(r.mid<0?'Sobrando: ':'Faltando: ')+region(r.freq,r.mid<0)+'.'});
  if(r.low)t.push({c:r.low<0?'cut':'boost',b:`LOW ${fmt(r.low)}`,p:`${r.low<0?'Baixe':'Suba'} o LOW (80 Hz) para ${fmt(r.low)}.`,s:region(90,r.low<0)+'.'});
  if(r.high)t.push({c:r.high<0?'cut':'boost',b:`HIGH ${fmt(r.high)}`,p:`${r.high<0?'Baixe':'Suba'} o HIGH (12 kHz) para ${fmt(r.high)}.`,s:region(11000,r.high<0)+'.'});
  if(!t.length)t.push({c:'ok',b:'Som equilibrado',p:'Nada fora do lugar para esta fonte. Deixe o EQ como está.',s:'Se ainda não agrada, troque a fonte no passo 2 ou confie no ouvido.'});
  return showTips(t);
}

// ---------- PA: EQ gráfico de 9 bandas ----------
const GB=[63,125,250,500,1000,2000,4000,8000,16000];
const GL=['63','125','250','500','1k','2k','4k','8k','16k'];
let geqSug=GB.map(()=>0);
function drawGeq(){
  $('#geq').innerHTML=GB.map((f,i)=>{const v=geqSug[i],y=50-v/12*45;return `<div class="sl"><b style="color:${v<0?'var(--cut)':v>0?'var(--boost)':'inherit'}">${v?fmt(v).replace(' dB',''):'0'}</b><div class="tr"><div class="th" style="top:50%"></div>${v?`<div class="gh" style="top:${y}%"></div>`:''}</div><small style="color:${rc(f)}">${GL[i]}</small></div>`}).join('');
}
function paTips(r,fb){
  const t=[];
  geqSug=GB.map(f=>{const v=-r.avg(f/1.41,f*1.41);const g=Math.round(clamp(v,-9,6));return Math.abs(g)<3?0:g});
  if(fb){const i=GB.reduce((b,f,j)=>Math.abs(Math.log2(f/fb))<Math.abs(Math.log2(GB[b]/fb))?j:b,0);geqSug[i]=Math.min(geqSug[i],-6);
    t.push({c:'alert',b:'Microfonia em '+nice(fb),p:`Abaixe a banda de ${GL[i]} do EQ gráfico para −6.`,s:'Se continuar, baixe o fader do microfone que está mais perto da caixa.'})}
  const order=GB.map((f,i)=>i).filter(i=>geqSug[i]).sort((a,b)=>Math.abs(geqSug[b])-Math.abs(geqSug[a]));
  for(const i of order.slice(0,4)){const v=geqSug[i];t.push({c:v<0?'cut':'boost',b:`${GL[i]} Hz ${fmt(v)}`,p:`${v<0?'Abaixe':'Suba'} o fader de ${GL[i]} do EQ gráfico para ${fmt(v)}.`,s:(v<0?'Sobrando: ':'Faltando: ')+region(GB[i],v<0)+'.'})}
  if(!t.length)t.push({c:'ok',b:'PA equilibrado',p:'O som da igreja está dentro do esperado. Deixe o EQ gráfico como está.',s:'Confira de novo com a igreja cheia: gente absorve grave e agudo.'});
  t.push({c:'',b:'Lembrete',p:'O botão EQ IN precisa estar ligado (LED aceso) para o EQ gráfico funcionar.',s:'Ajuste o PA uma vez com calma e depois mexa só nos canais.'});
  drawGeq();return showTips(t);
}

// ---------- Retorno (AUX) ----------
const TYPES={voz:'Voz',violao:'Violão',guitarra:'Guitarra',teclado:'Teclado',baixo:'Baixo',bateria:'Bateria / bumbo',outro:'Outro'};
let MON={aux:0,names:['Retorno púlpito','Retorno louvor','Retorno músicos','Retorno coral'],danger:[[],[],[],[]],ch:[
  {n:'1 Púlpito',t:'voz',p:[6,3,2,2]},{n:'2 Sem fio 1',t:'voz',p:[5,6,3,3]},{n:'3 Sem fio 2',t:'voz',p:[4,6,3,3]},
  {n:'4 Violão',t:'violao',p:[2,5,5,3]},{n:'5 Teclado',t:'teclado',p:[2,4,5,3]},{n:'6 Baixo',t:'baixo',p:[1,2,4,2]}]};
try{const m=JSON.parse(localStorage.getItem('eqmon2')||'null');if(m&&Array.isArray(m.ch))MON=m}catch(e){}
const saveMon=()=>{try{localStorage.setItem('eqmon2',JSON.stringify(MON))}catch(e){}};
let sug={};
function chipsFill(){
  $('#srcChips').innerHTML=Object.entries(PROF).filter(([k,p])=>!p.hide).map(([k,p])=>`<button class="chip" style="--c:${p.c}" data-p="${k}" aria-pressed="${k===canalProf}">${p.n}</button>`).join('');
  $('#auxChips').innerHTML=MON.names.map((n,i)=>`<button class="chip" style="--c:${AUXC[i]}" data-a="${i}" aria-pressed="${i===MON.aux}">AUX ${i+1} · ${esc(n)}</button>`).join('');
}
function drawAux(){
  const a=MON.aux,col=AUXC[a];$('#auxTitle').textContent='AUX '+(a+1);$('#auxTitle').style.color=col;
  if(document.activeElement!==$('#auxName'))$('#auxName').value=MON.names[a];
  $('#chs').innerHTML=MON.ch.map((c,i)=>{const sg=sug[i]||0,p=c.p[a];return `<div class="ch" data-i="${i}"><svg viewBox="0 0 100 100" aria-label="AUX posição ${p} de 10">${knobSVG(p,0,10,col,['0','+15'],false,sg?clamp(p+sg,0,10):null)}</svg>
  <div><input class="tx cn" value="${esc(c.n)}" aria-label="Nome do canal"><select class="tx ct" aria-label="Tipo">${Object.entries(TYPES).map(([k,v])=>`<option value="${k}"${k===c.t?' selected':''}>${v}</option>`).join('')}</select></div>
  <div class="pm"><button data-d="-1" aria-label="Baixar">−</button><button data-d="1" aria-label="Subir">+</button><span class="sg" style="color:${sg<0?'var(--cut)':'var(--boost)'}">${sg?(sg>0?'subir ':'baixar ')+Math.abs(sg):''}</span><button class="del">remover</button></div></div>`}).join('');
  const d=MON.danger[a];$('#danger').innerHTML=d.length?d.map((f,i)=>`<button data-k="${i}" aria-label="Apagar ${nice(f)}">${nice(f)} ×</button>`).join(''):'Nenhuma ainda. Aparecem aqui quando o app ouvir microfonia.';
}
const byType=ts=>MON.ch.map((c,i)=>ts.includes(c.t)?i:-1).filter(i=>i>=0);
const names=ix=>ix.map(i=>MON.ch[i].n).join(', ');
const mk=n=>n+' marca'+(n>1?'s':'');
function auxTips(r,fb){
  const t=[],avg=r.avg;sug={};const add=(ix,v)=>ix.forEach(i=>{sug[i]=clamp((sug[i]||0)+v,-3,3)});
  const aux='AUX '+(MON.aux+1);
  if(fb){const v=byType(['voz']);add(v,-2);const dz=MON.danger[MON.aux];if(!dz.some(f=>Math.abs(Math.log2(f/fb))<1/6)){dz.push(Math.round(fb));dz.sort((a,b)=>a-b);saveMon()}
    t.push({c:'alert',b:'Microfonia em '+nice(fb),p:`Baixe o ${aux} ${v.length?'de '+names(v):'do canal com microfone'} 2 marcas.`,s:`Se precisar de volume, corte no canal: FREQ ${nice(fb)}, MID −8 dB. A caixa de retorno deve ficar virada para a parte de trás do microfone.`})}
  const low=avg(60,200),mud=avg(200,500),pres=avg(1200,4500),hi=avg(6000,16000);
  if(low>3){const ix=byType(['baixo','bateria','teclado']);const n=low>7?2:1;add(ix,-n);t.push({c:'cut',b:'Grave demais',p:ix.length?`Baixe o ${aux} de ${names(ix)}: ${mk(n)}.`:'Ligue o LOW CUT nos canais de voz e violão.',s:'Grave sobrando no retorno embola tudo e esconde a voz.'})}
  if(mud>3&&low<=3){const ix=byType(['violao','teclado','guitarra']);add(ix,-1);t.push({c:'cut',b:'Embolado',p:ix.length?`Baixe o ${aux} de ${names(ix)}: 1 marca.`:'Corte no canal: FREQ 300 Hz, MID −4 dB.',s:'Sobra entre 200 e 500 Hz no retorno.'})}
  if(pres<-3){const ix=byType(['voz']);const n=pres<-6?2:1;add(ix,n);t.push({c:'boost',b:'Voz sem presença',p:ix.length?`Suba o ${aux} de ${names(ix)}: ${mk(n)}.`:'Suba a voz neste AUX.',s:'Falta 1–4 kHz: quem canta não se ouve e acaba forçando a voz.'})}
  else if(pres>4){const ix=byType(['guitarra','bateria']);add(ix,-1);t.push({c:'cut',b:'Ardido',p:ix.length?`Baixe o ${aux} de ${names(ix)}: 1 marca.`:'Baixe um pouco o master deste AUX.',s:'Muito 1–4 kHz cansa e aumenta o risco de microfonia.'})}
  if(hi>5){const ix=byType(['bateria','guitarra']);if(ix.length){add(ix,-1);t.push({c:'cut',b:'Chiado',p:`Baixe o ${aux} de ${names(ix)}: 1 marca.`,s:'Agudo demais no retorno.'})}}
  if(!t.length)t.push({c:'ok',b:aux+' equilibrado',p:'Se pedirem “mais eu”, suba só o canal da pessoa 1 marca.',s:'Mexer em vários canais de uma vez dificulta achar o problema.'});
  t.push({c:'',b:'Lembrete',p:'O EQ do canal também muda o retorno.',s:'Um corte de microfonia no MID vale para o PA e para o retorno.'});
  drawAux();return showTips(t);
}

// chart
const cv=$('#cv');let last=null,live=null;
function draw(){
  const W=cv.clientWidth,H=cv.clientHeight,dpr=devicePixelRatio||1;if(!W)return;
  cv.width=W*dpr;cv.height=H*dpr;const g=cv.getContext('2d');g.scale(dpr,dpr);g.clearRect(0,0,W,H);
  const cs=getComputedStyle(cv),ink=cs.color,mute=getComputedStyle(document.querySelector('.lead')).color;
  const L0=36,R0=W-8,X=f=>L0+(R0-L0)*Math.log(f/22)/Math.log(18000/22);
  const top=28,bot=H-22,mid=(top+bot)/2,sc=(bot-top)/2/15;
  const edges=[22,200,1000,4000,9000,18000];
  g.font='600 13px Barlow,Roboto,sans-serif';
  for(let i=0;i<5;i++){const a=X(edges[i]),b=X(edges[i+1]);g.fillStyle=RC[i]+'18';g.fillRect(a,top,b-a,bot-top);g.fillStyle=RC[i];g.fillRect(a,top-6,b-a-2,4);g.textAlign='center';if(b-a>44)g.fillText(RN[i],(a+b)/2,top-12)}
  g.font='13px Barlow,Roboto,sans-serif';g.fillStyle=mute;g.lineWidth=1;
  for(const v of [-12,-6,0,6,12]){const y=mid-v*sc;g.strokeStyle=mute;g.globalAlpha=v?.25:.7;g.beginPath();g.moveTo(L0,y);g.lineTo(R0,y);g.stroke();g.globalAlpha=1;g.textAlign='right';g.fillText((v>0?'+':'')+v,L0-6,y+4)}
  const fl=W<520?[50,200,1000,5000]:[31,63,125,250,500,1000,2000,4000,8000,16000];
  g.textAlign='center';for(const f of fl)g.fillText(f>=1000?f/1000+'k':f,X(f),H-5);
  if(last){const bw=Math.max(3,(R0-L0)/B.length*0.66);last.d.forEach((v,i)=>{const x=X(B[i]),h=clamp(v,-15,15)*sc,c=rc(B[i]);g.fillStyle=c;g.globalAlpha=Math.abs(v)<2?.4:1;
    if(v>=0)g.fillRect(x-bw/2,mid-h,bw,Math.max(1,h));else{g.globalAlpha*=.3;g.fillRect(x-bw/2,mid,bw,-h);g.globalAlpha=1;g.strokeStyle=c;g.lineWidth=1.5;g.strokeRect(x-bw/2+.75,mid,bw-1.5,-h)}g.globalAlpha=1})}
  if(live){g.strokeStyle=ink;g.globalAlpha=.7;g.lineWidth=1.6;g.beginPath();live.forEach((v,i)=>{const x=X(B[i]),y=clamp(mid-v*sc,top,bot);i?g.lineTo(x,y):g.moveTo(x,y)});g.stroke();g.globalAlpha=1}
}
const ro=new ResizeObserver(draw);ro.observe(cv);

function render(L,fb){
  last=analyse(L);let t;
  if(mode==='aux')t=auxTips(last,fb);else if(mode==='pa')t=paTips(last,fb);else{setStrip(last);t=canalTips(last,fb)}
  const big=last.d.slice(3,-2).reduce((a,v,i)=>Math.abs(v)>Math.abs(a.v)?{v,i:i+3}:a,{v:0,i:0});
  $('#headline').textContent=fb?`Microfonia em ${nice(fb)}`:Math.abs(big.v)<3?'Equilibrado para '+PROF[prof].n.toLowerCase():`${big.v>0?'Sobra':'Falta'} em ${nice(B[big.i])}: ${region(B[big.i],big.v>0)}`;
  draw();return t;
}
function sampleFor(){return B.map(f=>target(f)+(mode==='aux'?5/(1+(f/150)**2)-7*Math.exp(-((Math.log2(f/2500))**2)/0.8):mode==='pa'?7*Math.exp(-((Math.log2(f/180))**2)/0.6)+5*Math.exp(-((Math.log2(f/3000))**2)/0.4):6*Math.exp(-((Math.log2(f/280))**2)/0.5)-7/(1+(9000/f)**3)+4/(1+(f/45)**4)))}
function idle(){
  $('#status').textContent={aux:'Exemplo: retorno com grave sobrando e voz sem presença. Toque em Ouvir com o celular na frente da caixa de retorno.',pa:'Exemplo: igreja com grave embolado e agudo ardido. Toque em Ouvir no meio dos bancos.',canal:'Exemplo: voz embolada e sem brilho. Toque em Ouvir para analisar o seu som.'}[mode];
  render(sampleFor(),0);
}
function setMode(m){
  mode=m;document.querySelectorAll('[data-m]').forEach(b=>b.setAttribute('aria-pressed',b.dataset.m===m));
  $('#srcChips').hidden=m!=='canal';$('#auxChips').hidden=m!=='aux';$('#paHint').hidden=m!=='pa';
  $('#stripCard').hidden=m!=='canal';$('#auxPanel').hidden=m!=='aux';$('#geqCard').hidden=m!=='pa';
  $('#q2').textContent={canal:'Qual fonte está tocando?',aux:'Qual retorno você está ajustando?',pa:'Onde ficar com o celular'}[m];
  prof=m==='aux'?'retorno':m==='pa'?'pa':canalProf;acc=null;accN=0;if(!running)idle();
}

// audio
let accN=0,ctx,an,src,stream,el,acc=null,frozen=false,fbHist=[],lastSpoken='',lastSpeakT=0,speaking=false,tipsNow=[],running=false,lastR=0;
function bandsFrom(arr,sr,n,power){const hz=sr/n;return B.map(f=>{const a=Math.floor(f*2**(-1/6)/hz),b=Math.max(a+1,Math.ceil(f*2**(1/6)/hz));let s=0;for(let i=a;i<b;i++)s+=power?arr[i]:10**(arr[i]/10);return 10*Math.log10(s+1e-20)})}
function setPill(txt,cls){const p=$('#pill');p.textContent=txt;p.className='pill '+(cls||'')}
const nativeTTS=()=>window.AndroidApp&&AndroidApp.canSpeak&&AndroidApp.canSpeak();
function loop(){
  if(!running)return;requestAnimationFrame(loop);
  const n=an.fftSize,fd=new Float32Array(n/2);an.getFloatFrequencyData(fd);
  const td=new Float32Array(n);an.getFloatTimeDomainData(td);
  let pk=0,rms=0;for(const v of td){pk=Math.max(pk,Math.abs(v));rms+=v*v}rms=Math.sqrt(rms/n);
  const db=20*Math.log10(rms+1e-9);$('#go').style.setProperty('--lv',clamp((db+60)/60*100,0,100).toFixed(1));
  const quiet=db<-58;
  if(nativeTTS())speaking=AndroidApp.speaking();
  if(!acc)acc=new Float32Array(n/2);
  if(!frozen&&!speaking&&!quiet){const a=0.012;for(let i=0;i<fd.length;i++){const p=10**(fd[i]/10);acc[i]=accN?acc[i]*(1-a)+p*a:p}accN++}
  const hz=ctx.sampleRate/n;let mi=0,mv=-999;for(let i=Math.floor(150/hz);i<Math.floor(9000/hz);i++)if(fd[i]>mv){mv=fd[i];mi=i}
  const w=Math.round(mi*0.12)+4,nb=[];for(let i=mi-w;i<=mi+w;i++)if(Math.abs(i-mi)>2&&fd[i]!==undefined)nb.push(fd[i]);nb.sort((a,b)=>a-b);
  const prom=mv-(nb[nb.length>>1]??mv);
  fbHist.push(prom>22&&!quiet?mi:-1);if(fbHist.length>45)fbHist.shift();
  const fb=fbHist.filter(v=>v>0&&Math.abs(v-mi)<=2).length>38?mi*hz:0;
  live=bandsFrom(fd,ctx.sampleRate,n,false).map((v,i)=>v-target(B[i]));{const r=B.map((f,i)=>i).filter(i=>B[i]>=200&&B[i]<=2600);const m=r.reduce((s,i)=>s+live[i],0)/r.length;live=live.map(v=>v-m)}
  const now=performance.now();
  if(now-lastR>700){lastR=now;
    setPill(frozen?'Congelado':quiet?'Sem sinal':'Ouvindo',frozen?'frz':quiet?'':'live');
    $('#status').textContent=frozen?'Leitura parada. Toque em Congelar de novo para continuar.':quiet?'Sem sinal suficiente.':'A leitura é a média dos últimos segundos.'+(pk>0.98?' O microfone do celular está saturando: afaste-o da caixa.':'');
    if(accN<20){last=null;showTips([{c:'alert',b:'Ouvindo...',p:'Deixe o som tocar por alguns segundos.',s:'Aproxime o celular da caixa se nada mudar.'}]);$('#headline').textContent='Esperando som...';draw()}
    else if(!frozen||fb)tipsNow=render(bandsFrom(acc,ctx.sampleRate,n,true),fb);else draw();
    say(tipsNow,now);
  }else draw();
}
function say(t,now){
  if($('#speak').getAttribute('aria-pressed')!=='true'||speaking)return;
  const top=t[0];if(!top)return;const txt=top.p.replace(/−/g,'menos ').replace(/\+/g,'mais ').replace(/kHz/g,'quilo-hertz').replace(/Hz/g,'hertz').replace(/dB/g,'decibéis');
  if(txt===lastSpoken&&now-lastSpeakT<30000)return;if(now-lastSpeakT<8000)return;
  lastSpoken=txt;lastSpeakT=now;
  if(nativeTTS()){AndroidApp.speak(txt);return}
  if(!window.speechSynthesis)return;
  try{const u=new SpeechSynthesisUtterance(txt);u.lang='pt-BR';u.rate=1.05;speaking=true;u.onend=u.onerror=()=>{speaking=false};speechSynthesis.speak(u)}catch(e){speaking=false}
}
function setup(){ctx=ctx||new (window.AudioContext||window.webkitAudioContext)();an=ctx.createAnalyser();an.fftSize=8192;an.smoothingTimeConstant=0.5;acc=null;accN=0;fbHist=[]}
function setRun(on){running=on;$('#go').classList.toggle('on',on);$('#goTxt').textContent=on?'Parar':'Ouvir';$('#go').setAttribute('aria-label',on?'Parar':'Ouvir microfone');if(!on){$('#go').style.setProperty('--lv',0);setPill('Parado')}}
function stop(){setRun(false);try{src&&src.disconnect()}catch(e){}if(stream)stream.getTracks().forEach(t=>t.stop());if(el)el.pause();stream=null}
$('#go').addEventListener('click',async()=>{
  if(running){stop();$('#status').textContent='Parado. A última leitura continua na tela.';return}
  try{
    stream=await navigator.mediaDevices.getUserMedia({audio:{echoCancellation:false,noiseSuppression:false,autoGainControl:false}});
    setup();await ctx.resume();src=ctx.createMediaStreamSource(stream);src.connect(an);setRun(true);loop();
  }catch(e){setPill('Microfone bloqueado');$('#status').textContent='O microfone não abriu. No app, permita o microfone nas configurações do Android. No navegador, use o link HTTPS do app.'}
});
$('#file').addEventListener('change',async e=>{
  const f=e.target.files[0];if(!f)return;stop();setup();await ctx.resume();
  el=new Audio(URL.createObjectURL(f));el.loop=true;src=ctx.createMediaElementSource(el);src.connect(an);an.connect(ctx.destination);
  try{await el.play();setRun(true);loop()}catch(err){$('#status').textContent='Não consegui tocar esse arquivo.'}
});
$('#freeze').addEventListener('click',()=>{frozen=!frozen;$('#freeze').setAttribute('aria-pressed',frozen)});
$('#speak').addEventListener('click',()=>{const on=$('#speak').getAttribute('aria-pressed')!=='true';$('#speak').setAttribute('aria-pressed',on)});
document.querySelectorAll('[data-m]').forEach(b=>b.addEventListener('click',()=>setMode(b.dataset.m)));
$('#srcChips').addEventListener('click',e=>{const b=e.target.closest('[data-p]');if(!b)return;prof=canalProf=b.dataset.p;try{localStorage.setItem('eqprof',prof)}catch(x){}chipsFill();acc=null;accN=0;if(!running)idle()});
$('#auxChips').addEventListener('click',e=>{const b=e.target.closest('[data-a]');if(!b)return;MON.aux=+b.dataset.a;saveMon();sug={};acc=null;accN=0;chipsFill();if(!running)idle();else drawAux()});
$('#auxName').addEventListener('input',e=>{MON.names[MON.aux]=e.target.value;saveMon();chipsFill()});
$('#chs').addEventListener('click',e=>{const row=e.target.closest('.ch');if(!row)return;const i=+row.dataset.i;
  if(e.target.dataset.d){MON.ch[i].p[MON.aux]=clamp(MON.ch[i].p[MON.aux]+(+e.target.dataset.d),0,10);delete sug[i];saveMon();drawAux()}
  else if(e.target.classList.contains('del')){MON.ch.splice(i,1);sug={};saveMon();drawAux()}});
$('#chs').addEventListener('change',e=>{const row=e.target.closest('.ch');if(!row)return;const c=MON.ch[+row.dataset.i];if(e.target.classList.contains('ct'))c.t=e.target.value;if(e.target.classList.contains('cn'))c.n=e.target.value;saveMon()});
$('#addCh').addEventListener('click',()=>{MON.ch.push({n:'Canal '+(MON.ch.length+1),t:'voz',p:[0,0,0,0]});saveMon();drawAux()});
$('#applyS').addEventListener('click',()=>{for(const i in sug)MON.ch[i].p[MON.aux]=clamp(MON.ch[i].p[MON.aux]+sug[i],0,10);sug={};saveMon();drawAux()});
$('#danger').addEventListener('click',e=>{const k=e.target.dataset.k;if(k==null)return;MON.danger[MON.aux].splice(+k,1);saveMon();drawAux()});
chipsFill();drawAux();drawGeq();idle();
window.EQ={setMode};
}
