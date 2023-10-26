'use strict';
const $=id=>document.getElementById(id);
const value=id=>$(id).value;
const number=id=>Number(value(id));
const text=(id,msg)=>{$(id).textContent=msg};
const rawJSON=new WeakMap();
function usd(n){
  if(n==null)return '—';
  const amount=BigInt(n),abs=amount<0n?-amount:amount;
  return (amount<0n?'-$':'$')+(abs/100n).toLocaleString('en-US')+'.'+String(abs%100n).padStart(2,'0');
}
const pct=(n,k=3)=>Number.isFinite(n)?(100*n).toFixed(k)+'%':'Unavailable';
const visible=(id,show)=>{$(id).hidden=!show};
const el=(tag,content,cls)=>{
  const node=document.createElement(tag);
  if(content!=null)node.textContent=content;
  if(cls)node.className=cls;
  return node;
};
let dark=false;
try{dark=localStorage.dark==='true'}catch{}
function theme(d){
  document.body.classList.toggle('dark',d);
  text('theme',d?'Light mode':'Dark mode');
}
theme(location.hash==='#dark'||(!location.hash&&dark));
$('theme').onclick=()=>{
  const d=!document.body.classList.contains('dark');
  theme(d);
  try{localStorage.dark=String(d)}catch{}
};
let busy=false,statement=null,page=null,historical=true,locked=true;
async function request(path,body){
  const opts=body===undefined?{}:{method:'POST',headers:{'Content-Type':'application/json','X-Lab':'local'},body:JSON.stringify(body)};
  const r=await fetch('/api/'+path,{...opts,cache:'no-store',signal:AbortSignal.timeout(15000)});
  if(!r.ok){
    const error=Error({
      400:body?'Check the activity date, quantity, available cash, lot and price.':'Check the version number.',
      404:'This version was not found. Load the latest statement.',
      409:'The ledger changed. Load the latest version and review the activity before submitting again.'
    }[r.status]||'The local ledger is unavailable.');
    error.status=r.status;
    throw error;
  }
  const raw=await r.text();
  const parsed=JSON.parse(raw,(k,v,context)=>{
    if(typeof v!=='number'||!Number.isInteger(v)||Number.isSafeInteger(v))return v;
    if(['mwr','twr','weight'].includes(k))return v;
    if(!context?.source)throw Error('Browser cannot preserve exact amounts.');
    return BigInt(context.source);
  });
  rawJSON.set(parsed,raw);
  return parsed;
}
function controls(){
  $('fields').disabled=busy||historical||locked;
  for(const id of ['asof','inspect','latest'])$(id).disabled=busy;
  $('older').disabled=busy||page?.nextBefore==null;
  $('newest').disabled=busy||!page||page.events[0]?.version===statement.version-1;
  $('export').disabled=busy||!statement||!page;
  for(const b of $('history').querySelectorAll('button'))b.disabled=busy;
}
function problem(message=''){
  text('error',message);
  visible('error',!!message);
}
async function run(fn){
  if(busy)return;
  busy=true;
  controls();
  text('notice','');
  problem();
  try{await fn()}
  catch(e){
    problem(e.status?e.message:'Could not refresh. The displayed snapshot may be stale. Use Load latest.');
  }finally{busy=false;controls()}
}
function row(id,values){
  const r=$(id).insertRow();
  for(const value of values){
    const cell=r.insertCell();
    if(value instanceof Node)cell.append(value);
    else cell.textContent=value;
  }
}
function metrics(id,pairs){
  $(id).replaceChildren(...pairs.map(([name,value])=>{
    const item=el('div'),term=el('dt',name),amount=el('dd');
    amount.append(el('b',value));
    item.append(term,amount);
    return item;
  }));
}
function allocation(d){
  const assets=[{ticker:'Cash',currency:'USD',value:d.cash,weight:d.nav?Number(d.cash)/Number(d.nav):null},...d.exposures];
  $('allocation').replaceChildren();
  $('exposures').replaceChildren();
  for(const asset of assets){
    const cls=asset.ticker.toLowerCase(),bar=el('span',null,cls),label=el('span');
    label.append(el('span',null,'mark '+cls),asset.ticker+' · '+asset.currency);
    bar.style.width=(asset.weight||0)*100+'%';
    bar.title=asset.ticker+' '+pct(asset.weight,2);
    $('allocation').append(bar);
    row('exposures',[label,asset.shares??'—',usd(asset.basis),usd(asset.value),usd(asset.unrealized),pct(asset.weight,2)]);
  }
}
function lots(){
  const list=statement.lots.filter(l=>!value('symbol')||l.ticker===value('symbol'));
  $('lots').replaceChildren();
  for(const l of list)row('lots',[l.id,l.ticker,l.shares,usd(l.basis),usd(l.value),usd(l.unrealized)]);
  text('empty',list.length?list.length+' open lots · '+usd(list.reduce((sum,l)=>sum+BigInt(l.value),0n))+' shown':
    statement.lots.length?'No open lots for this symbol.':'No open lots in this version.');
}
function activity(){
  $('history').replaceChildren();
  for(const e of page.events){
    const version=e.version+1;
    const button=el('button','V'+version);
    button.setAttribute('aria-label','View statement after event '+version);
    button.setAttribute('aria-current',String(version===statement.version));
    button.onclick=()=>run(async()=>{
      await load(version);
      $('latest').focus({preventScroll:true});
      $('statement').scrollIntoView({block:'start'});
    });
    row('history',[button,e.day,e.side,e.side==='DEPOSIT'?'USD':e.ticker,e.shares||'—',
      e.side==='SPLIT'?'—':e.cents,(e.fx/10000).toFixed(4),e.side==='SELL'?(e.lot||'FIFO'):'—']);
  }
  text('scope','Through V'+statement.version);
  text('history-note',page.events.length?'Newest first · '+page.events.length+' events on this page':'No activity at this version.');
}
function render(d){
  visible('statement',true);
  text('health','Version '+d.version+(historical?' · Read only':''));
  text('stamp',d.day+' · V'+d.version);
  text('mode',historical?'Viewing a fixed snapshot. Load latest to record activity.':'Latest version at refresh · V'+page.head);
  text('helper',historical?'Historical view is read only.':!d.reconciled?'Locked until the differences are resolved.':'Use synthetic amounts and nondecreasing dates.');
  $('asof').value=d.version;
  $('day').value=$('day').min=d.day;
  metrics('summary',[['Net assets',usd(d.nav)],['Cash',usd(d.cash)],['Invested',usd(d.invested)],
    ['Realized',usd(d.realized)],['Unrealized',usd(d.unrealized)],['Dividends',usd(d.dividends)]]);
  metrics('returns',[['Time-weighted',pct(d.twr)],['Money-weighted',pct(d.mwr)]]);
  allocation(d);
  lots();
  text('verdict',d.reconciled?'Reconciled':'Check differences');
  $('verdict').classList.toggle('flag',!d.reconciled);
  const a=d.audit;
  metrics('checks',[['Contributed',usd(d.contributed)],['Open basis',usd(d.basis)],['Total P&L',usd(d.totalPnl)],
    ['Purchases',usd(a.purchases)],['Disposals',usd(a.disposals)],['Disposed basis',usd(a.disposedBasis)]]);
  metrics('differences',[['Cash difference',usd(a.cashDifference)],['Basis difference',usd(a.basisDifference)],['NAV difference',usd(a.navDifference)]]);
  activity();
  preview();
}
async function events(version,before){
  const params=new URLSearchParams({version,limit:20});
  if(before!=null)params.set('before',before);
  return request('events?'+params);
}
async function load(version){
  const d=await request('state'+(version==null?'':'?version='+version));
  const ledger=await events(d.version);
  statement=d;
  page=ledger;
  historical=version!=null||ledger.head!==d.version;
  locked=!d.reconciled;
  render(d);
}
async function navigate(before){
  page=await events(statement.version,before);
  if(page.head!==statement.version&&!historical){historical=true;render(statement)}
  else activity();
}
function preview(){
  const side=value('side'),qty=number('shares'),cents=number('cents');
  const unit=Math.round(cents*Math.round(10000*number('fx'))/10000);
  if(!Number.isSafeInteger(qty)||!Number.isSafeInteger(unit)||qty<0||unit<0||qty>1000000||unit>500000000){text('preview','Check input values.');return}
  const held=statement?.lots.filter(l=>l.ticker===value('ticker')).reduce((sum,l)=>sum+l.shares,0)||0;
  const notes={
    BUY:'Purchase cost · '+usd(qty*unit),
    SELL:'Gross proceeds · '+usd(qty*unit),
    DIVIDEND:'Payment on '+held+' shares · '+(Number.isInteger(unit)?usd(BigInt(unit)*BigInt(held)):'—'),
    DEPOSIT:'External cash · '+usd(unit),
    MARK:'New price per share · '+usd(unit),
    SPLIT:qty+' for 1 · '+held+' shares become '+held*qty
  };
  text('preview',notes[side]);
}
function currency(){
  $('fx').readOnly=value('ticker')==='SUN';
  $('fx').value=$('fx').readOnly?1:1.1;
  $('lot').value=0;
  preview();
}
function configure(){
  const side=value('side'),split=side==='SPLIT',deposit=side==='DEPOSIT',trade=['BUY','SELL'].includes(side);
  visible('specific',side==='SELL');
  text('q',split?'Split factor':'Shares');
  text('unit',deposit?'Deposit (US cents)':split?'No cash':'Cents per share');
  $('ticker').disabled=deposit;
  if(deposit)$('ticker').value='SUN';
  Object.assign($('shares'),{readOnly:!trade&&!split,min:split?2:trade?1:0,max:split?10:1000000,value:split?2:trade?10:0});
  Object.assign($('cents'),{readOnly:split,min:split?0:1,value:split?0:10000});
  if(deposit)currency();
  else{$('lot').value=0;preview()}
}
$('side').onchange=configure;
$('ticker').onchange=currency;
$('entry').oninput=preview;
$('entry').onsubmit=e=>{
  e.preventDefault();
  if(historical||locked||busy)return;
  const body={version:statement.version,day:value('day'),side:value('side'),ticker:value('ticker'),
    shares:number('shares'),cents:number('cents'),fx:Math.round(10000*number('fx')),lot:number('lot')};
  run(async()=>{
    try{await request('events',body)}
    catch(e){
      if(e.status===400)throw e;
      locked=true;
      problem(e.status===409?e.message:'Outcome uncertain. Load latest and inspect the activity ledger before recording again.');
      return;
    }
    locked=true;
    text('notice','Recorded activity.');
    await load();
  });
};
$('lookup').onsubmit=e=>{e.preventDefault();run(()=>load(number('asof')))};
$('latest').onclick=()=>run(()=>load());
$('symbol').onchange=lots;
$('older').onclick=()=>run(()=>navigate(page.nextBefore));
$('newest').onclick=()=>run(()=>navigate());
$('export').onclick=()=>{
  const content='{"units":"USD cents except local event cents and FX scaled by 10000","statement":'+rawJSON.get(statement)+',"activityPage":'+rawJSON.get(page)+'}';
  const a=el('a');
  a.href=URL.createObjectURL(new Blob([content],{type:'application/json'}));
  a.download='lotbook-v'+statement.version+'.json';
  a.click();
  setTimeout(()=>URL.revokeObjectURL(a.href),30000);
};
configure();
run(()=>load());
