package com.tvcast.app

/** Página exibida no navegador da TV (tela cheia, sem barra de controles). */
const val RECEIVER_HTML = """<!doctype html><html><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>TV Cast</title>
<style>
html,body{margin:0;height:100%;background:#000;overflow:hidden;cursor:none;font-family:sans-serif;color:#fff}
#box{position:fixed;left:50%;top:50%;width:100vw;height:100vh;background:#000;overflow:hidden}
#box video,#box img,#box iframe{width:100%;height:100%;border:0;display:block;object-fit:contain;background:#000}
#idle{position:fixed;inset:0;display:flex;flex-direction:column;align-items:center;justify-content:center;
background:linear-gradient(135deg,#1a1033,#07131a);z-index:5}
#idle h1{font-size:6vh;margin:0 0 2vh}#idle p{font-size:3vh;opacity:.8;margin:.5vh 0}
#go{margin-top:4vh;font-size:3.4vh;padding:1.6vh 5vh;border-radius:5vh;border:0;background:#9c7cff;color:#fff}
#cap{position:fixed;left:0;right:0;bottom:6vh;text-align:center;font-size:4vh;z-index:3;text-shadow:0 0 8px #000;display:none}
</style></head><body>
<div id="box"></div><div id="cap"></div>
<div id="idle"><h1>TV Cast</h1><p id="msg">Conectado ao celular</p><p id="hint">Pressione OK para liberar o v&iacute;deo em tela cheia</p>
<button id="go">OK</button></div>
<script>
var since=-1,st={rot:0,fit:'contain',flip:1,speed:1,loop:false,vol:1,mute:false},kind='',yt=null;
var box=document.getElementById('box'),idle=document.getElementById('idle'),cap=document.getElementById('cap'),go=document.getElementById('go');
function layout(){var r=((st.rot%360)+360)%360,sw=(r==90||r==270);
 box.style.width=sw?'100vh':'100vw';box.style.height=sw?'100vw':'100vh';
 box.style.transform='translate(-50%,-50%) rotate('+r+'deg) scaleX('+st.flip+')';
 var e=box.querySelector('video,img');if(e)e.style.objectFit=st.fit;}
function media(){return box.querySelector('video');}
function rep(end){var m=media(),q='/api/state?p='+(m?m.currentTime:0)+'&d='+(m?m.duration:0)+'&pa='+(m&&m.paused?1:0)+(end?'&end=1':'');
 fetch(q).catch(function(){});}
function clearAll(){box.innerHTML='';kind='';yt=null;cap.style.display='none';}
function showIdle(m){clearAll();idle.style.display='flex';if(m)document.getElementById('msg').textContent=m;}
function play(c){idle.style.display='none';clearAll();kind=c.kind;var el;
 if(c.kind=='image'||c.kind=='mirror'){el=document.createElement('img');el.src=c.url;}
 else{el=document.createElement('video');el.src=c.url;el.autoplay=true;el.playsInline=true;el.loop=st.loop;
  el.playbackRate=st.speed;el.volume=st.vol;el.muted=st.mute;el.onended=function(){rep(1);};
  el.onerror=function(){showIdle('Este formato n\u00e3o abre no navegador da TV');};
  if(c.kind=='audio'){cap.textContent=c.title||'';cap.style.display='block';}}
 box.appendChild(el);layout();
 if(el.play){var p=el.play();if(p&&p.catch)p.catch(function(){});}}
function ytcmd(f,a){if(yt&&yt.contentWindow)yt.contentWindow.postMessage(JSON.stringify({event:'command',func:f,args:a||[]}),'*');}
function exec(c){var m=media();switch(c.type){
 case 'play':play(c);break;
 case 'yt':idle.style.display='none';clearAll();kind='yt';yt=document.createElement('iframe');
  yt.allow='autoplay; fullscreen; encrypted-media';
  yt.src='https://www.youtube.com/embed/'+c.id+'?autoplay=1&controls=0&rel=0&playsinline=1&enablejsapi=1'+(c.list?'&list='+c.list:'');
  box.appendChild(yt);layout();break;
 case 'pause':if(m)m.pause();ytcmd('pauseVideo');break;
 case 'resume':if(m)m.play();ytcmd('playVideo');break;
 case 'seek':if(m){m.currentTime=c.abs!=null?c.abs:Math.max(0,m.currentTime+c.rel);}else ytcmd('seekTo',[c.abs!=null?c.abs:0,true]);break;
 case 'vol':st.vol=c.v;if(m)m.volume=c.v;ytcmd('setVolume',[Math.round(c.v*100)]);break;
 case 'mute':st.mute=c.m;if(m)m.muted=c.m;ytcmd(c.m?'mute':'unMute');break;
 case 'rot':st.rot=c.deg;layout();break;
 case 'flip':st.flip=-st.flip;layout();break;
 case 'fit':st.fit=c.v;layout();break;
 case 'speed':st.speed=c.v;if(m)m.playbackRate=c.v;break;
 case 'loop':st.loop=c.v;if(m)m.loop=c.v;break;
 case 'stop':showIdle('Conectado ao celular');break;
 case 'mirror':idle.style.display='none';clearAll();kind='mirror';var i=document.createElement('img');i.src='/mirror.mjpg';box.appendChild(i);layout();break;
 }}
go.onclick=function(){idle.style.display='none';var d=document.documentElement;
 (d.requestFullscreen||d.webkitRequestFullscreen||function(){}).call(d);
 var m=media();if(m)m.play();};
document.addEventListener('keydown',function(e){if(e.keyCode==13&&idle.style.display!='none')go.onclick();});
go.focus();layout();
if(/TvCastTV/.test(navigator.userAgent)){go.style.display='none';document.getElementById('hint').style.display='none';document.getElementById('msg').textContent='TV conectada ao celular';}
document.addEventListener('keydown',function(e){var m=media(),k=e.keyCode;if(!m)return;
 if(k==179||(k==13&&idle.style.display=='none')){if(m.paused)m.play();else m.pause();}
 else if(k==39||k==417){m.currentTime+=10;}else if(k==37||k==412){m.currentTime-=10;}});
async function loop(){for(;;){try{var r=await fetch('/api/poll?since='+since);var j=await r.json();
 since=j.last;j.cmds.forEach(exec);}catch(e){await new Promise(function(r){setTimeout(r,1500)});}}}
loop();setInterval(function(){rep(0);},1000);
</script></body></html>"""
