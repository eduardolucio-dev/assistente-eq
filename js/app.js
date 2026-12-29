/* Navegação, checklist do culto e atalhos */
{
const $=s=>document.querySelector(s);
const VIEWS=['inicio','assistente','mesa','curso'];
function route(){
  const h=(location.hash||'#inicio').slice(1),v=VIEWS.includes(h)?h:'inicio';
  VIEWS.forEach(x=>{$('#v-'+x).hidden=x!==v});
  document.querySelectorAll('.tabs a').forEach(a=>{if(a.dataset.t===v)a.setAttribute('aria-current','page');else a.removeAttribute('aria-current')});
  if(v==='curso')CURSO.home();
  scrollTo({top:0});
}
addEventListener('hashchange',route);

const CK=[
 ['Pilhas dos microfones sem fio trocadas ou carregadas','Tenha pilhas reserva na mesa'],
 ['Equipamento ligado na ordem: mesa → sem fio → amplificadores','MAIN abaixado ao ligar'],
 ['Passagem de som em cada microfone','Ganho com SOLO, medidor perto do 0'],
 ['LOW CUT ligado nas vozes e na pregação',''],
 ['Retornos testados com quem vai usar','AUX 1–4 conforme a fita'],
 ['Reverb escolhido e baixo; fader FX pronto para tirar na pregação',''],
 ['Microfones sem uso com MUTE e fader abaixado',''],
 ['Celular do Bluetooth em modo avião','Nenhuma notificação nas caixas'],
 ['Volume conferido no meio da igreja','Pregação 75–82 dB, louvor 85–92 dB']
];
const day=new Date().toLocaleDateString('pt-BR');
let ck={d:day,v:[]};try{const s=JSON.parse(localStorage.getItem('ck')||'null');if(s&&s.d===day)ck=s}catch(e){}
const saveCk=()=>{try{localStorage.setItem('ck',JSON.stringify(ck))}catch(e){}};
function drawCk(){
  $('#checklist').innerHTML=CK.map(([a,b],i)=>`<li><label><input type="checkbox" data-ck="${i}" ${ck.v.includes(i)?'checked':''}><span>${a}${b?`<small>${b}</small>`:''}</span></label></li>`).join('');
  $('#ckCount').textContent=`${ck.v.length} de ${CK.length}`;
}
$('#checklist').addEventListener('change',e=>{const i=+e.target.dataset.ck;ck.v=e.target.checked?[...ck.v,i]:ck.v.filter(x=>x!==i);saveCk();drawCk()});
$('#ckReset').addEventListener('click',()=>{ck.v=[];saveCk();drawCk()});

const SC=[
 ['Microfonia agora','Assistente no modo Canal mostra a frequência','#assistente','canal'],
 ['Ajustar um retorno','Mapa de AUX com sugestões em marcas','#assistente','aux'],
 ['Equalizar o PA da igreja','Sugestão para os 9 faders do EQ gráfico','#assistente','pa'],
 ['Onde fica cada controle','Manual interativo da mesa DBR','#mesa',''],
 ['Receitas: Bluetooth, gravação, reverb...','Passo a passo no fim do Manual','#mesa','']
];
$('#shortcuts').innerHTML=SC.map(([a,b,h,m],i)=>`<li><label style="grid-template-columns:minmax(0,1fr)"><a href="${h}" data-mode="${m}" style="color:inherit;text-decoration:none;display:block"><b>${a}</b><small style="display:block;color:var(--mute)">${b}</small></a></label></li>`).join('');
$('#shortcuts').addEventListener('click',e=>{const a=e.target.closest('[data-mode]');if(a&&a.dataset.mode)EQ.setMode(a.dataset.mode)});

function prog(){const p=CURSO.progress();$('#hProg').style.width=(p.done/p.total*100)+'%';
  $('#hProgTxt').textContent=p.done===p.total?'Curso concluído. Que Deus abençoe o seu serviço!':`${p.done} de ${p.total} módulos concluídos. Próximo: ${CURSO.titles[p.next]}.`}
addEventListener('curso',prog);
drawCk();prog();route();
}
