/* Manual interativo da mesa DBR 24 canais (baseado nas fotos da mesa da igreja) */
{
const $=s=>document.querySelector(s);
const M={
fx:{area:'fx',t:'Efeitos DSP (32-bit dual engine)',s:'Display, PROGRAM, PARAMETER, FX TO AUX',c:['#ff9d2e','#f2f2f2','#3d9df2'],w:'Topo da seção master, com o display laranja de 2 dígitos',
 d:[['O que é','Processador de efeitos interno com cerca de 99 programas: reverbs (HALL, ROOM, PLATE, CHAPEL, STAGE), ecos/delays (SHORT, MID, LONG, PINGPONG), ambiências, chorus e outros. A lista impressa ao lado do display mostra o número de cada um.'],
 ['PROGRAM (knob branco do display)','Gira para escolher o número do efeito. Em muitas mesas desse tipo é preciso apertar o knob para confirmar: se o número piscar, aperte.'],
 ['FX (knob laranja à esquerda)','Nível do efeito / envio para o processador. Comece em 0 e suba até o efeito aparecer “por trás” da voz.'],
 ['PARAMETER (knob laranja, MIN–MAX)','Muda o principal ajuste do programa escolhido: tamanho/tempo do reverb ou tempo do delay. Para culto, deixe perto do meio.'],
 ['FX TO AUX 1–4 (knobs azuis)','Mandam o efeito também para cada retorno. Normalmente ficam em 0: músico no palco raramente precisa de reverb no retorno, e o efeito no retorno aumenta o risco de microfonia.'],
 ['TAP','Bate o tempo dos programas de delay: toque no ritmo da música e o eco acompanha. O LED pisca no tempo.']],
 tip:'Para o culto: 01 HALL, 03 PLATE ou 39 CHAPEL com pouco nível nas vozes do louvor. Na pregação, tire o efeito (FX do canal em 0 ou fader FX abaixado): reverb na fala atrapalha a compreensão da Palavra.'},
mp3:{area:'mp3',t:'MP3 / Bluetooth (U-DISK MP3/BT)',s:'Player USB e Bluetooth com EQ',c:['#e5463c','#f2f2f2'],w:'Canto superior direito da seção master',
 d:[['O que é','Um canal estéreo próprio para tocar música de um pendrive (USB) ou do celular pelo Bluetooth.'],
 ['Nível (knob vermelho)','Volume do player antes do fader.'],['HIGH / LOW (knobs brancos)','Agudo e grave da música do player.'],
 ['MP3/BT CONNECT','Botão para parear/conectar o Bluetooth. Depois de apertar, procure o nome da mesa no celular.'],
 ['Fader MP3/BT (preto)','Volume final da música no PA, com os botões MUTE, SOLO, SUB e MAIN acima dele.']],
 tip:'Use para hinos de fundo antes do culto. Deixe o celular em modo avião com Bluetooth ligado: assim nenhuma notificação ou ligação sai nas caixas.'},
geq:{area:'geq',t:'EQ gráfico estéreo de 9 bandas',s:'63 Hz a 16 kHz, ±12 dB, botão EQ IN',c:['#f2f2f2'],w:'Meio da seção master, 9 faders pequenos',
 d:[['O que é','Equalizador para o som geral (normalmente o MAIN, que vai para o PA). Cada fader controla uma faixa: 63, 125, 250, 500, 1k, 2k, 4k, 8k e 16k Hz.'],
 ['EQ IN','Liga o EQ gráfico (LED verde aceso). Desligado, os faders não fazem nada. Use para comparar antes/depois.'],
 ['Para que serve','Ajustar o som à acústica do templo e tirar frequências que dão microfonia. Não é para corrigir um canal só: isso se faz no EQ do canal.'],
 ['Como ajustar','Comece com todos no 0. Abaixe (mais do que suba) só as bandas que sobram, de 3 em 3 dB. O modo “PA · EQ gráfico” do Assistente sugere as posições.']],
 tip:'Templos com muita parede lisa costumam sobrar em 250 Hz (embolado) e 2k–4k (ardido). Faça o ajuste com a igreja vazia e confira com ela cheia.'},
met:{area:'met',t:'Medidor, POWER e PHANTOM +48V',s:'LEDs L/R, energia, phantom global',c:['#2fbf7f','#e5384d'],w:'Coluna da direita da seção master',
 d:[['Medidor L/R','Mostra o nível do MAIN (ou do que estiver em SOLO). O ideal é a música ficar oscilando perto do 0, com picos até +4. Vermelho (CLIP/+16) aceso direto é distorção.'],
 ['POWER','Mesa ligada.'],['PHANTOM +48V (botão vermelho)','Liga 48 volts em todas as entradas XLR ao mesmo tempo. Necessário para microfones condensadores (de coral, de púlpito tipo gooseneck, alguns de instrumento) e direct box ativos.'],
 ['Cuidado com o phantom','Ligue e desligue com o MAIN abaixado, porque dá um estalo forte. Microfones dinâmicos comuns e sem fio não estragam com phantom, mas cabos com defeito podem fazer ruído.']],
 tip:'Se o medidor bate no vermelho e o som não está alto nas caixas, o problema é ganho de mais nos canais, não volume do amplificador.'},
aux:{area:'aux',t:'Masters AUX 1–4 (retornos)',s:'Volume geral de cada retorno',c:['#3d9df2'],w:'Quatro knobs azuis com etiquetas de fita (nomes dos retornos)',
 d:[['O que é','Cada AUX é uma mixagem separada para um lugar: caixa de retorno do púlpito, do louvor, fone dos músicos ou transmissão. Os knobs AUX dos canais decidem o quanto de cada canal vai; o master decide o volume total daquela saída.'],
 ['Saídas','Atrás da mesa: AUX1, AUX2, AUX3 e AUX4. O que está ligado em cada uma deve estar escrito na fita.'],
 ['Pré ou pós fader','Nesse tipo de mesa os AUX costumam ser pré-fader (o retorno não muda quando você mexe no fader do PA). Teste: abaixe o fader de um canal e veja se o retorno muda.'],
 ['Como usar','Comece com o master perto do meio. Monte a mixagem pelos AUX dos canais e use o master só para subir ou descer tudo junto.']],
 tip:'Se der microfonia no retorno, baixe primeiro o master daquele AUX um pouco: resolve na hora. Depois procure com calma qual canal está alto demais.'},
ret:{area:'ret',t:'RETURNS e PHONES/CTRL ROOM',s:'Retorno de efeito externo e fone',c:['#e5463c'],w:'Dois knobs vermelhos abaixo dos masters AUX',
 d:[['RETURNS (0 a +15)','Volume da entrada estéreo RETURNS (atrás da mesa). Serve para um processador de efeitos externo ou para uma fonte estéreo extra.'],
 ['PHONES / CTRL ROOM (0 a MAX)','Volume do fone de ouvido do operador e da saída CTRL ROOM (para monitor de técnica ou gravação).'],
 ['Fone na prática','Ligue um fone na saída PHONES. Aperte SOLO em um canal e você ouve só ele, sem mudar nada para a igreja. Ótimo para achar ruído ou ajustar ganho.']],
 tip:'Abaixe o PHONES antes de pôr o fone: o SOLO costuma vir bem mais alto.'},
ms:{area:'ms',t:'MUTE / SOLO / SUB / MAIN (FX e MP3)',s:'Botões acima dos faders de FX e MP3/BT',c:['#e5463c','#3d9df2','#ff9d2e'],w:'Acima dos faders amarelo (FX) e preto (MP3/BT)',
 d:[['MUTE (vermelho)','Silencia aquele retorno de efeito ou o player.'],['SOLO (azul)','Manda só aquilo para o fone e o medidor.'],
 ['SUB / MAIN','Decide para onde vai: para os subgrupos ou direto para o MAIN. Com os dois apagados, nada sai no PA.']],
 tip:'Se o reverb “sumiu”, confira se o MUTE do FX está aceso ou se o MAIN dele está apagado.'},
sub:{area:'sub',t:'1 SUB TO MAIN 2 (subgrupos)',s:'LEFT / RIGHT de cada subgrupo',c:['#ff9d2e'],w:'Quatro botões laranja entre os faders do FX e dos SUB',
 d:[['O que é um subgrupo','Um “fader que controla vários canais”. Canais com o botão SUB aceso (e MAIN apagado) vão para os subgrupos; o fader SUB controla todos juntos.'],
 ['LEFT / RIGHT','Mandam cada subgrupo para o lado esquerdo e/ou direito do MAIN. Para ouvir o subgrupo no PA, acenda os dois.'],
 ['Saída SUB','O subgrupo também sai pela saída SUB atrás da mesa: dá para mandar só as vozes para uma gravação, por exemplo.']],
 tip:'Exemplo útil: todos os instrumentos no SUB. Durante a oração, um fader só abaixa toda a banda.'},
sol:{area:'sol',t:'SOLO e fone (MIX / SUB)',s:'LED de SOLO e escolha do que vai no fone',c:['#e5384d','#ff9d2e'],w:'Ao lado da saída PHONES',
 d:[['LED SOLO','Acende quando algum SOLO está ativo. Lembre de desligar depois: com SOLO ligado o medidor mostra o canal, não o PA.'],
 ['MIX / SUB','Escolhe se o fone ouve a mixagem principal (MIX) ou os subgrupos (SUB).']],
 tip:'Medidor “estranho”? Veja se o LED SOLO está aceso.'},
fdf:{area:'fdf',t:'Faders FX (amarelo) e MP3/BT (preto)',s:'Volume final do efeito e do player',c:['#f2b705','#333'],w:'Primeiros faders da seção master',
 d:[['Fader FX','Quanto do efeito (reverb/delay) entra no PA. É o controle mais rápido para tirar o reverb na hora da pregação.'],['Fader MP3/BT','Volume da música do pendrive/celular.'],['0 dB','A marca 0 é a posição “normal”. Acima disso é ganho extra.']],
 tip:'Na pregação: fader FX lá embaixo.'},
fds:{area:'fds',t:'Faders SUB 1 e 2 (vermelhos)',s:'Volume dos subgrupos',c:['#e5384d'],w:'Dois faders vermelhos do meio',
 d:[['Função','Volume total dos canais mandados para os subgrupos. Se não usa subgrupos, podem ficar abaixados.'],['Estéreo','SUB 1 e 2 formam um par: mova juntos se os canais tiverem PAN.']],
 tip:'Se um canal some do PA, confira se ele está no SUB com os faders SUB abaixados.'},
fdm:{area:'fdm',t:'Faders MAIN L e R (vermelhos)',s:'Volume geral do PA',c:['#e5384d'],w:'Os dois últimos faders, à direita',
 d:[['Função','Volume final que vai para as caixas da igreja (MAIN OUT). Mova sempre os dois juntos.'],['Posição ideal','Perto do 0. Se precisa deixar muito acima ou muito abaixo, ajuste o ganho dos canais ou o volume dos amplificadores.'],['Liga/desliga','Abaixe totalmente antes de ligar ou desligar amplificadores, phantom ou trocar cabos.']],
 tip:'MAIN sempre no mesmo lugar; quem muda são os canais.'},
canais:{t:'Canais 1 a 24',s:'',w:'Toda a parte esquerda da mesa',d:[['Como é um canal','Cada coluna é um canal: um microfone ou instrumento. De cima para baixo: ganho, filtro, equalizador, envios para retornos e efeitos, e o fader. Toque em “Um canal” acima para ver cada controle.'],['Etiquetas','A fita branca embaixo dos faders diz o que está ligado em cada canal. Mantenha atualizada.']],tip:'Regra de ouro: ganho primeiro, EQ depois, fader por último.'},
conexoes:{t:'Conexões',s:'',w:'Parte de cima/traseira da mesa',d:[['RETURNS L/R','Entrada estéreo de retorno (efeito externo ou fonte extra).'],['CTRL ROOM L/R','Saída para monitor de técnica ou gravação, controlada pelo knob PHONES/CTRL ROOM.'],['FX OUT','Saída do envio de efeitos, para um processador externo.'],['FX FOOTSW','Pedal para ligar/desligar o efeito interno.'],['AUX 1–4','Saídas dos retornos. Nas fotos há cabos em AUX2 e AUX4 e um transmissor sem fio na região do FX OUT/AUX1: confira o que cada um alimenta e anote na fita.'],['SUB','Saídas dos subgrupos.'],['MAIN OUT L/R','Saídas principais para o PA (amplificadores ou caixas ativas).'],['USB','Pendrive com MP3 para o player.']],tip:'Antes de tirar ou pôr cabo: MAIN abaixado e, se for microfone condensador, phantom desligado.'}
};
const CH=[
 {t:'GAIN (ganho)',c:'#e5463c',k:'',s:'Knob vermelho no topo',d:[['O que é','Ajusta o quanto o sinal do microfone ou instrumento é amplificado na entrada. É o controle mais importante do canal.'],['Escala','Linha (+10 a −40) e microfone (+10 a +60). Microfone precisa de bem mais ganho que teclado.'],['Como ajustar','Aperte SOLO no canal, peça para a pessoa cantar/tocar no volume mais forte e gire até o medidor ficar perto do 0. O LED CLIP não pode acender.']],tip:'Ganho baixo + fader alto = chiado. Ganho alto + fader baixo = distorção e microfonia. Os dois no meio é o certo.'},
 {t:'CLIP / PHANTOM ON',c:'#e5384d',k:'sq',s:'LEDs do canal',d:[['CLIP','Acende quando o sinal está forte demais e vai distorcer. Se piscar, baixe o GAIN.'],['PHANTOM ON','Mostra que o phantom +48V está ligado (botão na seção master).']],tip:'CLIP aceso nunca é normal.'},
 {t:'LOW CUT 75 Hz',c:'#3d9df2',k:'sq',s:'Botão azul, 18 dB/oitava',d:[['O que é','Corta tudo abaixo de 75 Hz: ronco, pancada no pedestal, vento, “pum” da respiração.'],['Quando ligar','Em todas as vozes, pregação, violão, coral. Não ligue em baixo e bumbo.']],tip:'Ligar o LOW CUT nas vozes já limpa metade do “embolado” da igreja.'},
 {t:'EQ HIGH 12 kHz',c:'#f2f2f2',k:'',s:'Agudo, ±15 dB',d:[['O que faz','Brilho e “ar” do som.'],['Uso','Suba 2–4 dB numa voz abafada. Baixe se tiver chiado ou “s” forte demais.']],tip:'Microfone sem fio com pilha fraca perde agudo: troque a pilha antes de mexer no EQ.'},
 {t:'EQ MID (com FREQ)',c:'#f2f2f2',k:'',s:'Médio, ±15 dB',d:[['O que faz','Aumenta ou corta a frequência escolhida no knob FREQ logo abaixo.'],['Uso','Quase sempre para cortar: 250–400 Hz tira o embolado, 800 Hz tira o som de “caixa”, 2–4 kHz tira o ardido.']],tip:'Truque para achar o problema: suba MID ao máximo, gire FREQ até o defeito ficar horrível e então volte o MID para corte (−3 a −8).'},
 {t:'FREQ (100 Hz a 8 kHz)',c:'#f2f2f2',k:'',s:'Escolhe onde o MID age',d:[['O que faz','Define a frequência do MID. Sozinho não muda nada: precisa do MID fora do 0.'],['Referência','100–250 grave/corpo · 250–500 embolado · 800–1k nasal · 2–4k presença/inteligibilidade · 5–8k sibilância.']],tip:'O Assistente mostra a FREQ e o MID sugeridos para cada fonte.'},
 {t:'EQ LOW 80 Hz',c:'#f2f2f2',k:'',s:'Grave, ±15 dB',d:[['O que faz','Peso e corpo.'],['Uso','Em vozes geralmente fica em 0 ou um pouco abaixo. Em baixo e bumbo pode subir um pouco se o PA aguentar.']],tip:'Templo com eco: menos grave quase sempre ajuda.'},
 {t:'AUX 1 a 4',c:'#3d9df2',k:'',s:'Knobs azuis, 0 a +15',d:[['O que faz','Quanto deste canal vai para cada retorno (AUX 1, 2, 3, 4).'],['Uso','Cada pessoa pede o que quer ouvir. Suba aos poucos, com o master AUX perto do meio.']],tip:'Use o mapa de retorno do Assistente para anotar a posição de cada knob.'},
 {t:'FX',c:'#ff9d2e',k:'',s:'Knob laranja',d:[['O que faz','Quanto deste canal vai para o processador de efeitos (reverb/delay).'],['Uso','Vozes do louvor: pouco. Pregação e avisos: 0. Instrumentos: geralmente 0.']],tip:'Se o reverb está alto só em uma voz, é o FX daquele canal.'},
 {t:'PAN',c:'#9aa3b2',k:'',s:'Esquerda / direita',d:[['O que faz','Coloca o canal mais à esquerda ou direita do PA.'],['Uso','Na igreja, deixe no centro (meio-dia) para todos os bancos ouvirem igual.']],tip:'Centro sempre, a menos que haja motivo.'},
 {t:'MUTE / SOLO',c:'#e5384d',k:'sq',s:'Botões vermelho e azul',d:[['MUTE','Silencia o canal (PA e normalmente retorno também). Use para microfones que não estão em uso.'],['SOLO','Ouve só o canal no fone e no medidor, sem mudar o som da igreja.']],tip:'Microfone fora de uso: MUTE ligado. Menos microfones abertos = menos microfonia e menos ruído.'},
 {t:'SUB / MAIN',c:'#ff9d2e',k:'sq',s:'Para onde o canal vai',d:[['MAIN','Canal direto no PA.'],['SUB','Canal no subgrupo. Use SUB e apague MAIN para controlar pelo fader SUB.']],tip:'Canal sem som no PA? Veja se MAIN ou SUB está aceso.'},
 {t:'Fader do canal',c:'#f2f2f2',k:'fd',s:'Volume do canal no PA',d:[['O que faz','Volume deste canal na mixagem da igreja.'],['Posição','Trabalhe com os faders perto do 0. Microfone em uso: aberto. Fora de uso: abaixado e com MUTE.']],tip:'Mexa devagar e um de cada vez. O ouvinte não deve perceber o operador.'}
];
const REC=[
 {t:'Ajustar o ganho de um microfone',s:['Fader do canal abaixado, EQ todo em 0.','Aperte SOLO no canal e ponha o fone.','Peça para a pessoa falar/cantar no volume mais forte que vai usar.','Gire o GAIN até o medidor ficar perto do 0, sem acender CLIP.','Desligue o SOLO e suba o fader até o volume certo.']},
 {t:'Pôr reverb só nas vozes do louvor',s:['Escolha 01 HALL, 03 PLATE ou 39 CHAPEL no PROGRAM.','Knob FX laranja do master em ~meio e fader FX (amarelo) em −10.','Suba o knob FX dos canais de voz até ouvir o efeito por trás.','Ajuste o total pelo fader FX.','Na pregação: fader FX lá embaixo.']},
 {t:'Montar o retorno do louvor',s:['Descubra qual AUX vai para a caixa (veja a fita do master).','Master desse AUX perto do meio.','Pergunte o que a pessoa precisa ouvir (geralmente a própria voz e um instrumento de referência).','Suba o AUX desses canais aos poucos.','Se der microfonia, baixe o master AUX um pouco e use o Assistente no modo Retorno.']},
 {t:'Tocar hinos pelo Bluetooth antes do culto',s:['Celular em modo avião, com Bluetooth ligado.','Aperte MP3/BT CONNECT e conecte o celular à mesa.','Fader MP3/BT abaixado; dê play.','Suba o fader devagar até um volume de fundo.','Ao começar o culto, abaixe devagar e dê pause.']},
 {t:'Controlar toda a banda com um fader',s:['Nos canais dos instrumentos: acenda SUB e apague MAIN.','Em “1 SUB TO MAIN 2” acenda LEFT e RIGHT.','Suba os faders SUB 1 e 2 até o 0.','Agora os faders SUB controlam todos os instrumentos juntos.']},
 {t:'Tirar microfonia do PA (ring-out)',s:['Antes do culto, com a igreja vazia: EQ IN ligado, EQ gráfico em 0.','Abra o microfone do púlpito e suba o fader devagar até começar a apitar.','Use o Assistente (modo PA): ele mostra a banda que está apitando.','Abaixe essa banda 3 a 6 dB e repita uma ou duas vezes.','Volte o fader do microfone para o normal: agora há folga antes da microfonia.']},
 {t:'Gravar ou transmitir o culto',s:['Use a saída CTRL ROOM (volume no knob PHONES/CTRL ROOM) ou um AUX livre.','Ligue no gravador, computador ou placa de som.','Com um AUX você monta uma mixagem só para a transmissão, sem depender do PA.','Faça um teste de 1 minuto e ouça antes do culto.']},
 {t:'Achar de onde vem um chiado ou ruído',s:['Ponha o fone e aperte SOLO canal por canal.','O que tiver ruído: confira cabo, pilha do sem fio, GAIN alto demais.','Canal sem uso: fader abaixado e MUTE.','Ruído em todos os canais: veja phantom, cabos de energia e amplificadores.']}
];
let cur='fx';
function detail(o){
  $('#detail').innerHTML=`<h3>${o.t}</h3><p class="where">${o.w||''}</p><dl>${o.d.map(([a,b])=>`<div><dt>${a}</dt><dd>${b}</dd></div>`).join('')}</dl>${o.tip?`<div class="tipbox"><b>Na igreja:</b> ${o.tip}</div>`:''}`;
}
function drawMaster(){
  $('#master').innerHTML=Object.entries(M).filter(([k,o])=>o.area).map(([k,o])=>`<button class="tile" data-k="${k}" style="grid-area:${o.area}" aria-pressed="${k===cur}"><i>${o.c.map(c=>`<em style="--c:${c}"></em>`).join('')}</i><b>${o.t}</b><span>${o.s}</span></button>`).join('');
}
function drawStrip(){
  $('#strip').innerHTML=CH.map((o,i)=>`<button class="ctl" data-c="${i}" aria-pressed="${'c'+i===cur}"><div class="kc ${o.k}" style="--c:${o.c}"></div><div><b>${o.t}</b><span>${o.s}</span></div></button>`).join('');
}
$('.chans').innerHTML='<i></i>'.repeat(24);
document.querySelector('#v-mesa').addEventListener('click',e=>{
  const v=e.target.closest('[data-v]');
  if(v){document.querySelectorAll('[data-v]').forEach(b=>b.setAttribute('aria-pressed',b===v));$('#mapMaster').hidden=v.dataset.v!=='master';$('#mapCanal').hidden=v.dataset.v!=='canal';
    if(v.dataset.v==='canal'){cur='c0';drawStrip();detail(CH[0])}else{cur='fx';drawMaster();detail(M.fx)}return}
  const t=e.target.closest('[data-k]');
  if(t){const k=t.dataset.k;if(k==='canais'){document.querySelector('[data-v=canal]').click();return}cur=k;drawMaster();detail(M[k]);if(innerWidth<860)$('#detail').scrollIntoView({behavior:'smooth',block:'start'});return}
  const c=e.target.closest('[data-c]');
  if(c){cur='c'+c.dataset.c;drawStrip();detail(CH[+c.dataset.c]);if(innerWidth<860)$('#detail').scrollIntoView({behavior:'smooth',block:'start'})}
});
$('#recipes').innerHTML=REC.map(r=>`<details><summary>${r.t}</summary><ol>${r.s.map(x=>`<li>${x}</li>`).join('')}</ol></details>`).join('');
drawMaster();detail(M.fx);
}
