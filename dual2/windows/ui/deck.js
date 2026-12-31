"use strict";
const $=q=>document.querySelector(q);
const rpc=(op,arg=null)=>window.__TAURI_INTERNALS__.invoke("deck_ui",{op,arg});
const panels=[],tabs=[],hinges=[],wedges=[],seats=["North","East","South","West"];
let model,revision=0,refreshing=false,testing=false,noticeExpiry=0;
function status(s){$("#note").textContent=s;noticeExpiry=Date.now()+3500;}
function point(cx,cy,rx,ry,theta){return [cx+rx*Math.cos(theta),cy+ry*Math.sin(theta)];}
function wedge(cx,cy,rx,ry,i){
  const a=(i-1)*Math.PI/2-Math.PI/4+.022,b=a+Math.PI/2-.044;
  return "M "+[cx,cy]+" L "+point(cx,cy,rx,ry,a)+" A "+[rx,ry]+" 0 0 1 "+point(cx,cy,rx,ry,b)+" Z";
}
async function action(op,arg=null){
  const id=++revision;
  try{const data=await rpc(op,arg);if(id===revision)render(data);return true;}
  catch(e){status(String(e));return false;}
}
function fold(i){
  if(!model)return;const f=model.workspace.Folded.slice();f[i]=!f[i];action("petals",f);
}
for(let i=0;i<4;i++){
  const p=document.createElement("section"),t=document.createElement("button");
  t.className="tab";t.innerHTML='<span class="num"></span><span></span>';
  t.onclick=()=>action("select",i);p.append(t);$("#deck").append(p);panels.push(p);tabs.push(t);
  const h=document.createElement("button");h.className="hinge";h.hidden=true;h.onclick=()=>fold(i);$("#hinges").append(h);hinges.push(h);
  const w=document.createElementNS("http://www.w3.org/2000/svg","path");w.onclick=()=>fold(i);$("#wheel").append(w);wedges.push(w);
}
function box(el,x,y,w,h){Object.assign(el.style,{left:x+"px",top:y+"px",width:w+"px",height:h+"px"});}
function render(data){
  const old=model?.workspace,ws=data.workspace,radial=ws.Mode==="Council";
  model=data;
  $("#explain-selection").hidden=!data.contextLens;
  if(!data.contextLensOpen && $("#contextlens").open) window.clearContextLens();
  document.querySelectorAll("[data-mode]").forEach(b=>b.setAttribute("aria-pressed",String(ws.Mode===b.dataset.mode)));
  if(old?.Active!==ws.Active||document.activeElement!==$("#address"))$("#address").value=ws.Blades[ws.Active].Url;
  $("#agent").textContent=data.bridge?"Disconnect":"Enable bridge";$("#agent").classList.toggle("on",data.bridge);
  const hub=$("#hub");hub.hidden=!radial;$("#wheel").style.display=radial?"block":"none";
  let cx=0,cy=0;
  if(radial){
    const [n,e,s,w]=data.slots;cx=(w.x+w.w+e.x)/2;cy=(n.y+n.h+s.y)/2;
    hub.style.left=cx+"px";hub.style.top=cy+"px";hub.style.setProperty("--seat",ws.Blades[ws.Active].Color);
    const label=ws.Folded.every(Boolean)?"Unroll all blades":"Fold all blades";
    hub.title=label;hub.setAttribute("aria-label",label);hub.lastElementChild.textContent=ws.Folded.every(Boolean)?"+":"−";
  }
  data.slots.forEach((r,i)=>{
    const p=panels[i],t=tabs[i],h=hinges[i],w=wedges[i],b=ws.Blades[i];
    p.hidden=!r;h.hidden=!radial;if(!r)return;
    const folded=radial&&ws.Folded[i];
    p.className="pane"+(radial?" petal":"")+(r.folded?" rail":"")+(ws.Active===i?" active":"");
    box(p,r.x,r.y,r.w,r.h);p.style.setProperty("--tint",b.Color);
    t.firstChild.textContent=radial?seats[i][0]:"0"+(i+1);t.lastChild.textContent=b.Name;t.setAttribute("aria-pressed",String(i===ws.Active));
    if(!radial){p.getAnimations().forEach(a=>a.cancel());p.style.visibility="";return;}
    // Each quarter has one shared pivot. Its node travels between the inner
    // page corner and that quarter's overlapping corner on the central wheel.
    const angle=(i-1)*Math.PI/2+Math.PI/4, dock=point(cx,cy,39,39,angle);
    const corners=[[r.x+r.w-10,r.y+r.h+5],[r.x-7,r.y+r.h-10],[r.x+10,r.y-6],[r.x+r.w+7,r.y+10]];
    const xy=folded?dock:corners[i];h.style.left=xy[0]+"px";h.style.top=xy[1]+"px";h.style.setProperty("--seat",b.Color);
    h.textContent=folded?seats[i][0]:"−";h.title=(folded?"Unroll ":"Fold ")+b.Name;h.setAttribute("aria-label",h.title);h.setAttribute("aria-expanded",String(!folded));
    // The center is common to all four sectors. Scaling from it preserves
    // the angular boundaries, from the small pie to the fully extended fan.
    const rx=(innerWidth-22)/2,ry=(data.slots[2].y+data.slots[2].h-data.slots[0].y)/2;
    w.setAttribute("d",wedge(cx,cy,rx,ry,i));w.style.fill=b.Color;w.style.fillOpacity=folded?".42":".17";w.style.stroke=b.Color;
    w.style.transformOrigin=cx+"px "+cy+"px";w.style.transition="transform .30s cubic-bezier(.22,.7,.2,1)";
    w.style.transform=folded?"scale("+Math.min(1,62/rx)+","+Math.min(1,62/ry)+")":"scale(1)";
    const changed=old?.Mode==="Council" && old.Folded[i]!==folded;
    if(changed){
      p.getAnimations().forEach(a=>a.cancel());p.style.visibility="visible";
      const rolled={transform:"translate("+ (cx-r.x-r.w/2)+"px,"+(cy-r.y-r.h/2)+"px) scale(.055) rotate("+([12,-12,12,-12][i])+"deg)",opacity:.2};
      const flat={transform:"none",opacity:1};
      const a=p.animate(folded?[flat,rolled]:[rolled,flat],{duration:matchMedia("(prefers-reduced-motion: reduce)").matches?0:300,easing:"cubic-bezier(.22,.7,.2,1)"});
      a.onfinish=()=>{p.style.visibility=model.workspace.Mode==="Council"&&model.workspace.Folded[i]?"hidden":"visible";};
    }else if(!p.getAnimations().length)p.style.visibility=folded?"hidden":"visible";
  });
  $("#foot").textContent=ws.Blades[ws.Active].Name+"   /   "+ws.Mode+"     ·     "+(data.used?"Agent connected":data.bridge?"Bridge ready":"Bridge off");
  if(Date.now()>noticeExpiry)$("#note").textContent=radial?"Select a header to browse   ·   Click a corner to fold":"Alt + 1–4   select blade     ·     Ctrl + L   address";
}
document.querySelectorAll("[data-mode]").forEach(b=>b.onclick=()=>action("mode",b.dataset.mode));
$("#hub").onclick=()=>action("petals",Array(4).fill(!model.workspace.Folded.every(Boolean)));
for(const op of ["back","forward","reload"])$("#"+op).onclick=()=>action(op);
$("#agent").onclick=()=>action("bridge",!model.bridge);
$("#browser").onchange=e=>{const v=e.target.value;e.target.value="";if(v)action("external",v);};
window.focusAddress=()=>{$("#address").focus();$("#address").select();};
$("#nav").onsubmit=async e=>{e.preventDefault();const a=$("#address");if(await action("go",{blade:model.workspace.Active,url:a.value}))a.blur();};
$("#palette").onclick=async()=>{
  if(!await action("palette-editor",true))return;
  const ws=model.workspace;
  $("#presets").replaceChildren(new Option("Current colors",""),...Object.keys(ws.Palettes).map(k=>new Option(k,k)));
  $("#colors").replaceChildren();
  ws.Blades.forEach((b,i)=>{
    const row=document.createElement("div");row.className="swatch";row.innerHTML='<span></span><input maxlength="48"><input type="color">';
    row.children[0].textContent="0"+(i+1);row.children[1].value=b.Name;row.children[1].ariaLabel="Blade name "+(i+1);row.children[2].value=b.Color;row.children[2].ariaLabel="Blade color "+(i+1);$("#colors").append(row);
  });
  $("#palname").value="";$("#editor").showModal();
};
$("#presets").onchange=e=>{const c=model.workspace.Palettes[e.target.value];if(c)document.querySelectorAll(".swatch").forEach((r,i)=>r.children[2].value=c[i]);};
async function cancelPalette(){$("#editor").close();await action("palette-editor",false);}
$("#cancel").onclick=cancelPalette;$("#editor").oncancel=e=>{e.preventDefault();cancelPalette();};
$("#settings").onsubmit=async e=>{
  e.preventDefault();const rows=Array.from(document.querySelectorAll(".swatch")),palette=$("#palname").value.trim();
  if(palette&&Object.hasOwn(model.workspace.Palettes,palette)&&!confirm("Replace "+palette+"?"))return;
  if(await action("apply",{colors:rows.map(r=>r.children[2].value),names:rows.map(r=>r.children[1].value),palette}))$("#editor").close();
};
async function refresh(){
  if(refreshing)return;refreshing=true;const seq=revision;
  try{const data=await rpc("state",{w:innerWidth,h:innerHeight});if(seq!==revision)return;render(data);
    if(data.test&&!testing&&typeof runChecks==="function"){testing=true;runChecks();}
    if(data.contextLensTest&&!testing&&typeof runContextLensChecks==="function"){testing=true;runContextLensChecks();}
  }catch(e){if(model)status(String(e));}finally{refreshing=false;}
}
setInterval(refresh,220);refresh();

