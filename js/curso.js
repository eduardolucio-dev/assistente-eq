/* Curso de sonorização e mixagem: 8 módulos com aulas e teste */
{
const $=s=>document.querySelector(s);
const C=[
{t:'1. O que é o som',c:'#1d4f9c',s:'Frequência, volume e as faixas que você vai ouvir e ajustar',L:[
 ['Vibração e frequência',`<p>Som é ar vibrando. A quantidade de vibrações por segundo é a <b>frequência</b>, medida em hertz (Hz). Poucas vibrações dão sons graves; muitas dão sons agudos.</p>
 <p>O ouvido humano escuta mais ou menos de 20 Hz a 20.000 Hz (20 kHz). A voz falada fica concentrada entre 100 Hz e 4 kHz, e é nessa região que mora a compreensão das palavras.</p>
 <span class="key">Para o culto, a faixa mais importante é 1 a 4 kHz: é ela que faz a Palavra ser entendida no fundo da igreja.</span>`],
 ['As faixas na prática',`<div class="scroll"><table class="t"><tr><th>Faixa</th><th>Hz</th><th>Se sobra</th><th>Se falta</th></tr>
 <tr><td>Sub / grave</td><td>20–200</td><td>Ronco, “boomy”, embola</td><td>Som magro</td></tr>
 <tr><td>Médio-grave</td><td>200–500</td><td>Abafado, embolado</td><td>Oco, frio</td></tr>
 <tr><td>Médio</td><td>500–1k</td><td>Nasal, “caixa”</td><td>Sem corpo</td></tr>
 <tr><td>Presença</td><td>1k–4k</td><td>Ardido, cansa</td><td>Sem clareza</td></tr>
 <tr><td>Agudo / brilho</td><td>4k–16k</td><td>Chiado, “s” forte</td><td>Sem brilho</td></tr></table></div>
 <p>Essas mesmas cores e nomes aparecem no gráfico do Assistente.</p>`],
 ['Volume e decibéis',`<p>O volume é medido em <b>decibéis (dB)</b>. A escala não é linear: +6 dB já parece bem mais alto, e +10 dB soa como o dobro do volume.</p>
 <p>Na mesa, “dB” aparece nos faders e no EQ. No ambiente, mede-se com um decibelímetro (há aplicativos de celular). Referência para templo: pregação entre 75 e 82 dB, louvor entre 85 e 92 dB, medido no meio da igreja.</p>
 <span class="key">Volume alto não é sinônimo de som bom. Ninguém deve sair do culto com o ouvido zumbindo.</span>`]],
Q:[['Qual faixa é a mais importante para entender as palavras?',['20–200 Hz','1–4 kHz','10–16 kHz'],1,'A presença (1 a 4 kHz) carrega as consoantes, que dão a compreensão.'],
 ['Som “embolado, abafado” costuma ser sobra em…',['200–500 Hz','4–8 kHz','12 kHz'],0,'O médio-grave acumula em ambientes com eco e deixa tudo abafado.'],
 ['Quanto a mais de volume soa como “o dobro”?',['+1 dB','+3 dB','+10 dB'],2,'Cerca de +10 dB é percebido como o dobro do volume.']]},
{t:'2. O caminho do sinal',c:'#3f9b35',s:'Do microfone até a caixa, e como ajustar o ganho',L:[
 ['A cadeia',`<p>Todo som segue o mesmo caminho na nossa mesa:</p><ol><li>Microfone ou instrumento</li><li>Cabo até a entrada do canal (XLR ou P10)</li><li><b>GAIN</b>: amplifica a entrada</li><li>LOW CUT e <b>EQ</b> do canal</li><li><b>AUX</b> (retornos) e <b>FX</b> (efeitos)</li><li><b>Fader</b> do canal</li><li>SUB e/ou <b>MAIN</b></li><li>EQ gráfico e faders MAIN</li><li>Amplificador ou caixa ativa</li></ol>
 <span class="key">Quando algo não soa, siga esse caminho em ordem até achar onde o som parou.</span>`],
 ['Ganho (gain staging)',`<p>Ajustar o ganho é a coisa mais importante que o operador faz. Com o ganho certo, o som fica limpo e você tem folga antes da microfonia.</p>
 <ol><li>Fader abaixado, EQ em 0.</li><li>SOLO no canal e fone no ouvido.</li><li>Peça a pessoa para falar ou cantar no volume mais forte do culto.</li><li>Gire o GAIN até o medidor ficar perto do 0, sem acender CLIP.</li><li>Tire o SOLO e suba o fader.</li></ol>
 <span class="key">Faça a passagem de som com cada microfone antes do culto. Cada pessoa tem uma voz diferente.</span>`],
 ['Faders perto do 0',`<p>Depois do ganho certo, os faders dos canais trabalham perto da marca 0. Se um canal precisa ficar com o fader quase no topo, falta ganho; se fica quase no fim, sobra ganho.</p><p>O MAIN também fica perto do 0. O volume geral da igreja se ajusta nos amplificadores uma vez e não se mexe mais.</p>`]],
Q:[['O que se ajusta primeiro num canal?',['O fader','O GAIN','O EQ'],1,'O ganho define a qualidade do sinal; EQ e fader vêm depois.'],
 ['O LED CLIP do canal acendeu. O que fazer?',['Subir o fader','Baixar o GAIN','Ligar o phantom'],1,'CLIP indica sinal forte demais na entrada.'],
 ['Para ouvir só um canal no fone sem mudar o som da igreja, use…',['MUTE','SOLO','PAN'],1,'O SOLO manda o canal só para o fone e o medidor.']]},
{t:'3. Microfones e cabos',c:'#e3b23c',s:'Tipos, phantom, sem fio e posição correta',L:[
 ['Dinâmico × condensador',`<p><b>Dinâmico</b> (o “de mão” comum, como os do púlpito e do louvor): resistente, capta mais o que está perto, bom contra microfonia. Não precisa de energia.</p>
 <p><b>Condensador</b> (de coral, gooseneck de púlpito, alguns de instrumento): mais sensível e detalhado, capta mais longe e o ambiente. Precisa do <b>phantom +48V</b>.</p>
 <span class="key">Phantom ligado e desligado sempre com o MAIN abaixado.</span>`],
 ['Sem fio',`<ul><li>Troque ou carregue as pilhas antes de todo culto. Pilha fraca dá chiado, falhas e perda de agudo.</li><li>Cada microfone deve estar na frequência do seu receptor e longe de outros aparelhos sem fio.</li><li>Ligue o receptor antes, o microfone depois. No fim, desligue o microfone primeiro.</li><li>Deixe as antenas dos receptores visíveis e sem nada na frente.</li></ul>`],
 ['Posição e técnica',`<ul><li>Distância de 2 a 5 dedos da boca. Longe demais obriga a subir o ganho e traz microfonia.</li><li>Fale ou cante <b>para dentro</b> do microfone, não por cima dele.</li><li>Não cubra a grade com a mão: muda o som e causa microfonia.</li><li>Nunca aponte o microfone para a caixa de som.</li></ul>
 <p>Cabos: enrole “em oito” (por cima e por baixo), sem dobrar como fio de telefone. Cabo com mau contato causa estalos e ruído.</p>`]],
Q:[['Qual microfone precisa de phantom +48V?',['Dinâmico de mão','Condensador','Sem fio'],1,'Condensadores precisam de energia, e o phantom fornece.'],
 ['Voz chiando e perdendo agudo no sem fio. Primeiro passo?',['Subir o HIGH','Trocar a pilha','Ligar LOW CUT'],1,'Pilha fraca é a causa mais comum.'],
 ['Distância recomendada do microfone de mão para a boca:',['2 a 5 dedos','30 cm','Encostado'],0,'Perto o bastante para não precisar de muito ganho.']]},
{t:'4. Equalização',c:'#d9467a',s:'Cortar antes de aumentar e achar o problema',L:[
 ['Princípios',`<ul><li><b>Corte antes de aumentar.</b> Tirar o que sobra soa mais natural e dá mais folga contra microfonia.</li><li>Mude pouco: 3 a 6 dB já é bastante.</li><li>Ligue o LOW CUT em vozes, coral, violão e pregação.</li><li>Equalize com o som tocando no contexto, não com o canal sozinho em SOLO.</li></ul>`],
 ['Achar a frequência com o MID',`<ol><li>Suba o MID para +12.</li><li>Gire a FREQ devagar de 100 Hz a 8 kHz.</li><li>Onde o defeito ficar mais feio, pare.</li><li>Volte o MID para corte: −3 a −8 dB.</li></ol>
 <p>O Assistente faz esse trabalho ouvindo pelo celular e já diz a FREQ e o MID.</p>`],
 ['Ponto de partida por fonte',`<div class="scroll"><table class="t"><tr><th>Fonte</th><th>LOW CUT</th><th>Ajuste comum</th></tr>
 <tr><td>Pregação</td><td>Ligado</td><td>MID −3 em 250–300 Hz; HIGH 0 a +2</td></tr>
 <tr><td>Voz masculina</td><td>Ligado</td><td>MID −3 em 250 Hz; HIGH +2</td></tr>
 <tr><td>Voz feminina</td><td>Ligado</td><td>MID −3 em 400 Hz; LOW −2</td></tr>
 <tr><td>Coral</td><td>Ligado</td><td>LOW −3; MID −3 em 300 Hz</td></tr>
 <tr><td>Violão</td><td>Ligado</td><td>MID −4 em 200–250 Hz; HIGH +2</td></tr>
 <tr><td>Teclado</td><td>Opcional</td><td>Geralmente tudo em 0</td></tr>
 <tr><td>Baixo</td><td>Desligado</td><td>MID −3 em 250 Hz</td></tr></table></div>
 <p>São pontos de partida. Quem decide é o ouvido, no lugar onde a igreja senta.</p>`]],
Q:[['Qual a regra de ouro do EQ?',['Aumentar tudo um pouco','Cortar antes de aumentar','Deixar o HIGH no máximo'],1,'Cortar o que sobra é mais natural e evita microfonia.'],
 ['Para achar a frequência de um defeito com o MID, você…',['Corta e gira FREQ','Aumenta muito e gira FREQ','Gira só o LOW'],1,'Com o MID alto o defeito fica evidente; depois corte.'],
 ['O LOW CUT deve ficar desligado em…',['Pregação','Baixo','Coral'],1,'O baixo precisa dos graves abaixo de 75 Hz.']]},
{t:'5. Retorno de palco',c:'#16a3b8',s:'Mixagens AUX para quem está à frente',L:[
 ['Para que serve',`<p>O retorno deixa quem canta, toca ou prega ouvir a si mesmo e aos outros. Sem retorno bom, as pessoas cantam fora do tom e pedem “mais volume” sem parar.</p><p>Na nossa mesa há 4 retornos: AUX 1 a 4. Cada um tem seu master (knob azul com etiqueta) e cada canal tem 4 knobs AUX.</p>`],
 ['Montando a mixagem',`<ol><li>Master AUX perto do meio.</li><li>Pergunte o que a pessoa precisa: normalmente a própria voz e uma referência (teclado ou violão).</li><li>Suba só o necessário. Retorno com tudo vira bagunça e briga com o PA.</li><li>Anote as posições no mapa do Assistente.</li></ol>
 <span class="key">“Mais eu” é a melhor resposta: suba a voz da pessoa, em vez de baixar os outros.</span>`],
 ['Posição das caixas',`<p>Microfones de mão captam menos por trás. Coloque a caixa de retorno <b>de frente para a pessoa</b>, ou seja, na direção da parte de trás do microfone. Assim a caixa “entra” pouco no microfone e a microfonia demora mais.</p>`]],
Q:[['Onde a caixa de retorno deve apontar em relação ao microfone de mão?',['Para a grade do microfone','Para a parte de trás do microfone','Para o teto'],1,'A parte de trás do microfone é a que menos capta.'],
 ['Quantos retornos independentes a nossa mesa tem?',['2','4','8'],1,'AUX 1 a 4.'],
 ['Microfonia no retorno: ação mais rápida?',['Baixar um pouco o master daquele AUX','Subir o MAIN','Ligar o EQ IN'],0,'Baixar o master resolve na hora; depois investigue.']]},
{t:'6. Microfonia',c:'#e0632a',s:'Por que acontece, como evitar e como tirar',L:[
 ['A causa',`<p>Microfonia é um círculo: a caixa toca, o microfone capta, a mesa amplifica, a caixa toca mais alto… até apitar numa frequência. Aparece mais quando:</p><ul><li>o microfone está longe da boca (exige muito ganho);</li><li>a caixa aponta para o microfone;</li><li>há muitos microfones abertos sem uso;</li><li>o retorno está alto demais.</li></ul>`],
 ['Prevenção',`<ul><li>Microfone perto da boca e ganho correto.</li><li>MUTE e fader abaixado em microfone fora de uso.</li><li>Caixas do PA à frente dos microfones, nunca atrás.</li><li>Ring-out do EQ gráfico antes do culto (veja a receita no Manual).</li></ul>`],
 ['Quando apita no culto',`<ol><li>Abaixe rápido o fader de quem está mais perto da caixa, ou o master do AUX se for retorno.</li><li>Ligue o Assistente: ele mostra a frequência.</li><li>Corte essa frequência no MID do canal ou na banda do EQ gráfico.</li><li>Volte o fader com calma.</li></ol>`]],
Q:[['O que mais aumenta o risco de microfonia?',['Microfone perto da boca','Muitos microfones abertos sem uso','LOW CUT ligado'],1,'Cada microfone aberto soma captação das caixas.'],
 ['Primeira ação quando começa a apitar:',['Abaixar o fader do microfone envolvido','Subir o HIGH','Desligar a mesa'],0,'Tire o ganho do circuito primeiro, depois corrija.'],
 ['Ring-out serve para…',['Achar e cortar no EQ as frequências que apitam','Aumentar o grave','Ligar o phantom'],0,'É feito antes do culto, no EQ gráfico.']]},
{t:'7. Efeitos',c:'#7a4fd6',s:'Reverb e delay com moderação',L:[
 ['Reverb e delay',`<p><b>Reverb</b> simula um ambiente (sala, salão, capela) e deixa a voz mais “cheia”. <b>Delay</b> é eco: repete o som depois de um tempo.</p><p>Nosso processador tem os dois. O número do programa aparece no display; a lista está impressa ao lado.</p>`],
 ['Como usar na mesa',`<ol><li>Escolha o programa: 01 HALL, 03 PLATE ou 39 CHAPEL para vozes.</li><li>Knob FX do master por volta do meio; fader FX (amarelo) em −10.</li><li>Suba o knob FX (laranja) só nos canais de voz do louvor.</li><li>Ajuste o total pelo fader FX.</li></ol>`],
 ['Menos é mais',`<p>Templos já têm eco natural. Reverb demais faz a palavra embolar. Bom teste: se você percebe o efeito claramente, está alto. Ele deve “sumir” quando é tirado, não chamar a atenção quando está.</p>
 <span class="key">Na pregação e nos avisos: efeito desligado. A Palavra precisa ser entendida.</span>`]],
Q:[['Qual efeito é mais indicado para voz no louvor?',['LONG DELAY','HALL ou PLATE','REVERSE'],1,'Reverbs suaves são os mais naturais para voz.'],
 ['Na pregação, o reverb deve ficar…',['Alto','Desligado','No máximo do PARAMETER'],1,'Reverb atrapalha a compreensão da fala.'],
 ['O controle mais rápido para tirar o efeito de tudo é…',['O fader FX (amarelo)','O GAIN','O PAN'],0,'O fader FX controla o retorno do efeito no PA.']]},
{t:'8. Mixagem no culto',c:'#12346b',s:'Prioridades, postura e rotina do operador',L:[
 ['Prioridades',`<ol><li><b>A Palavra entendida</b>: pregação, leitura, oração e avisos claros em todos os bancos.</li><li>Vozes do louvor à frente dos instrumentos.</li><li>Instrumentos acompanhando, sem cobrir as vozes.</li><li>Volume confortável para crianças e idosos.</li></ol>`],
 ['Durante o culto',`<ul><li>Fique atento à ordem do culto: abra o microfone <b>antes</b> da pessoa falar e feche depois.</li><li>Movimentos lentos e um fader de cada vez.</li><li>Ande pela igreja (ou peça a alguém) para ouvir como está no fundo.</li><li>Não converse nem use o celular para outra coisa: o operador também está no culto, servindo.</li></ul>`],
 ['Rotina',`<p><b>Antes</b>: chegue cedo, ligue na ordem certa, pilhas, passagem de som, ring-out se mudou algo, retornos.</p><p><b>Depois</b>: abaixe o MAIN, desligue na ordem (amplificadores primeiro), guarde microfones e pilhas, anote problemas para resolver.</p>
 <span class="key">Som bem feito é aquele que ninguém percebe: a igreja só ouve o culto.</span>`]],
Q:[['Qual é a prioridade número 1 do som no culto?',['Graves fortes','A Palavra ser entendida','Muito reverb'],1,'Tudo serve à clareza da Palavra.'],
 ['Quando abrir o microfone de quem vai falar?',['Logo antes de falar','Depois que começou a falar','Deixar todos abertos sempre'],0,'Abrir antes evita perder o começo; fechar depois evita ruído e microfonia.'],
 ['Ao desligar o equipamento, o que se desliga primeiro?',['A mesa','Os amplificadores/caixas','Os microfones sem fio'],1,'Amplificador primeiro evita o estalo nas caixas.']]}
];
let P={};try{P=JSON.parse(localStorage.getItem('curso')||'{}')}catch(e){}
const save=()=>{try{localStorage.setItem('curso',JSON.stringify(P))}catch(e){}window.dispatchEvent(new Event('curso'))};
const st=i=>P[i]||(P[i]={l:[],q:null});
const done=i=>{const s=P[i];return s&&s.q!=null&&s.q>=2};
function home(){
  $('#cursoHome').hidden=false;$('#cursoLesson').hidden=true;
  $('#mods').innerHTML=C.map((m,i)=>{const s=P[i]||{l:[]};const tag=done(i)?'Concluído ✓':s.l&&s.l.length?`${s.l.length} de ${m.L.length} aulas`:'Começar';return `<button class="mod" data-mod="${i}" style="--c:${m.c}"><b>${m.t}</b><span>${m.s}</span><span class="st">${tag}</span></button>`}).join('');
}
function open(i,l){
  const m=C[i],s=st(i);l=l??Math.min(s.l.length,m.L.length);
  $('#cursoHome').hidden=true;const box=$('#cursoLesson');box.hidden=false;
  const tabs=m.L.map((x,j)=>`<button data-l="${j}" aria-pressed="${j===l}" class="${s.l.includes(j)?'done':''}">${j+1}. ${x[0]}</button>`).join('')+`<button data-l="${m.L.length}" aria-pressed="${l===m.L.length}" class="${done(i)?'done':''}">Teste</button>`;
  let body;
  if(l<m.L.length){if(!s.l.includes(l)){s.l.push(l);save()}
    body=`<h3>${m.L[l][0]}</h3>${m.L[l][1]}<div class="abtn"><button class="btn pri" data-l="${l+1}">${l+1<m.L.length?'Próxima aula':'Fazer o teste'}</button></div>`}
  else body=`<h3>Teste do módulo</h3><p class="lead">Acerte pelo menos 2 de 3 para concluir.</p><div class="quiz">${m.Q.map((q,k)=>`<div class="q" data-q="${k}"><p>${k+1}. ${q[0]}</p><div class="opts">${q[1].map((o,n)=>`<button data-o="${n}">${o}</button>`).join('')}</div><div class="why" hidden>${q[3]}</div></div>`).join('')}</div><p id="qres" class="lead"></p>`;
  box.innerHTML=`<div class="lesson"><button class="btn" data-back>← Módulos</button><h2 class="t" style="margin-top:12px;font-size:30px">${m.t}</h2><div class="ltabs">${tabs}</div>${body}</div>`;
  box.dataset.cm=i;box.dataset.ans='';scrollTo({top:0});
}
$('#v-curso').addEventListener('click',e=>{
  const md=e.target.closest('[data-mod]');if(md){open(+md.dataset.mod);return}
  if(e.target.closest('[data-back]')){home();return}
  const box=$("#cursoLesson"),i=+box.dataset.cm;
  const lb=e.target.closest('[data-l]');if(lb){open(i,+lb.dataset.l);return}
  const ob=e.target.closest('[data-o]');if(ob){const q=ob.closest('[data-q]');if(q.dataset.done)return;q.dataset.done=1;const k=+q.dataset.q,right=C[i].Q[k][2];
    q.querySelectorAll('[data-o]').forEach(b=>{const n=+b.dataset.o;if(n===right)b.classList.add('right');else if(b===ob)b.classList.add('wrong')});q.querySelector('.why').hidden=false;
    box.dataset.ans+=(+ob.dataset.o===right?'1':'0');
    if(box.dataset.ans.length===C[i].Q.length){const sc=[...box.dataset.ans].filter(x=>x==='1').length;const s=st(i);s.q=Math.max(s.q??0,sc);save();
      $('#qres').innerHTML=sc>=2?`<b style="color:var(--verde)">${sc} de 3. Módulo concluído!</b> ${i+1<C.length?`<button class="btn ok" data-mod="${i+1}">Próximo módulo</button>`:'Você terminou o curso. Glória a Deus!'}`:`<b style="color:var(--cut)">${sc} de 3.</b> Releia as aulas e tente de novo. <button class="btn" data-l="${C[i].L.length}">Refazer</button>`}}
});
window.CURSO={home,progress:()=>({done:C.filter((m,i)=>done(i)).length,total:C.length,next:C.findIndex((m,i)=>!done(i))}),open,titles:C.map(m=>m.t)};
home();
}
