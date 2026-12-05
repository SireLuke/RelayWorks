async function runChecks(){
  const pause=ms=>new Promise(r=>setTimeout(r,ms));
  async function until(f,label){for(let i=0;i<90;i++){if(f())return;await pause(70);}throw Error(label);}
  const check=(v,label)=>{if(!v)throw Error(label);};
  const rect=i=>panels[i].getBoundingClientRect(),mid=r=>[r.x+r.width/2,r.y+r.height/2];
  const verified=[];
  try{
    const origin=new URL(model.workspace.Blades[0].Url).origin;
    check(origin.startsWith("http://127.0.0.1:"),"fixture origin");
    for(const mode of ["Blades","Quad","Council"]){
      document.querySelector('[data-mode="'+mode+'"]').click();await until(()=>model.workspace.Mode===mode,mode);
      for(let i=0;i<4;i++){
        tabs[i].click();await until(()=>model.workspace.Active===i,"header select");
        for(let a=0;a<4;a++)for(let b=a+1;b<4;b++){const l=rect(a),r=rect(b);check(l.right<=r.left||r.right<=l.left||l.bottom<=r.top||r.bottom<=l.top,"overlap");}
        check(rect(i).top>=$("#nav").getBoundingClientRect().bottom && rect(i).bottom<=innerHeight,"address clearance");
        if(mode==="Blades")for(let j=0;j<4;j++){
          check(j===i?rect(j).width>200:Math.abs(rect(j).width-40)<.1,"rail width");
          if(j)check(Math.abs(rect(j).left-rect(j-1).right-5)<.1,"rail gap");
        }
      }
    }
    verified.push("all layouts and active headers; 40px rails and 5px blade gaps");
    const [x,y]=mid($("#hub").getBoundingClientRect());
    for(const i of [0,2])check(Math.abs(mid(rect(i))[0]-x)<1.1,"vertical seat alignment");
    for(const i of [1,3])check(Math.abs(mid(rect(i))[1]-y)<1.1,"horizontal seat alignment");
    $("#hub").click();await until(()=>model.workspace.Folded.every(Boolean),"fold all");await pause(450);
    for(let i=0;i<4;i++){
      check(panels[i].style.visibility==="hidden","folded content hidden");
      const [hx,hy]=mid(hinges[i].getBoundingClientRect());check(Math.abs(Math.hypot(hx-x,hy-y)-39)<1,"hinge overlaps hub");
      hinges[i].click();await until(()=>!model.workspace.Folded[i],"open single petal");await pause(400);
      hinges[i].click();await until(()=>model.workspace.Folded[i],"close single petal");await pause(350);
    }
    $("#hub").click();await until(()=>model.workspace.Folded.every(f=>!f),"unroll all");await pause(450);
    verified.push("radial axes, four overlapping center hinges, individual fold/unroll and whole-wheel fold/unroll");
    tabs[0].click();await until(()=>model.workspace.Active===0,"address target");
    const a=$("#address");a.focus();a.value=origin+"/from-address";$("#nav").requestSubmit();
    await until(()=>model.workspace.Blades[0].Url===origin+"/from-address"&&a.value===origin+"/from-address","submit address");
    tabs[2].click();await until(()=>model.workspace.Active===2&&a.value===origin+"/blade/3","address follows selection");
    $("#palette").click();await until(()=>$("#editor").open,"palette dialog");
    $("#colors .swatch input[type=color]").value="#87ab12";$("#palname").value="Fixture";$("#settings").requestSubmit();
    await until(()=>!$("#editor").open&&model.workspace.Palettes.Fixture?.[0]==="#87ab12","saved palette");
    verified.push("address navigation and selected blade URL, custom named palette");
    await rpc("test-result",{result:"PASS",verified});
  }catch(e){await rpc("test-result",{result:"FAIL",error:String(e),mode:model.workspace.Mode,active:model.workspace.Active,urls:model.workspace.Blades.map(b=>b.Url),bar:$("#address").value});}
}
