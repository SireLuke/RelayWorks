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

async function runContextLensChecks() {
  const pause = ms => new Promise(resolve => setTimeout(resolve, ms));
  const verified = [];
  function check(condition, message) {
    if (!condition) throw Error(message);
  }
  async function waitFor(condition, message) {
    for (let i = 0; i < 60; i++) {
      if (condition()) return;
      await pause(60);
    }
    throw Error(message);
  }
  async function rejected(fragment) {
    let error;
    try { await window.__TAURI_INTERNALS__.invoke("explain_selection"); }
    catch (failure) { error = String(failure); }
    check(error?.includes(fragment), "Expected refusal: " + fragment + "; got " + error);
    check(!contextDialog.open && !contextResults.textContent, "Refusal left content displayed");
  }
  try {
    await pause(650);
    const initialUrls = model.workspace.Blades.map(blade => blade.Url);
    check(!explainButton.hidden && !contextDialog.open, "Pilot is opt-in");
    explainButton.click();
    await waitFor(() => contextDialog.open, "Explain button did not open: " + $("#note").textContent);
    check($("#contextlens-selection").textContent.endsWith("Leech lattice"), "Only first fixture selection");
    check(contextResults.textContent.includes("contextlens:0.2.1:leech"), "Offline curated evidence ID");
    check(initialUrls.every((url, i) => url === model.workspace.Blades[i].Url), "Explain navigated a blade");
    const label = contextDialog.querySelector(".contextlens-opacity span");
    const box = label.getBoundingClientRect();
    const style = getComputedStyle(label);
    check(style.whiteSpace === "nowrap" && box.height < 1.5 * parseFloat(style.fontSize), "Opacity label wrapped");
    check(opacitySlider.value === "88", "Default opacity changed");
    const archiveAvailable = contextResults.textContent.includes("kiwix:");
    if (archiveAvailable) check(contextResults.textContent.includes("Archive reference"), "Archive classification");
    else check(contextResults.textContent.includes("Offline archive index unavailable"), "Kiwix unavailable fallback");
    verified.push("explicit owned-page capture, no navigation, offline catalog and one-line 88% opacity label");

    await action("select", 1);
    await waitFor(() => !contextDialog.open && !contextResults.textContent && model.workspace.Active === 1, "Old blade result leaked");
    await waitFor(() => explainButton.disabled === false, "Explain action stuck");
    await pause(300);
    explainButton.click();
    await waitFor(() => contextDialog.open, "Second blade did not explain");
    check($("#contextlens-selection").textContent.endsWith("Nat.add_comm"), "Second blade selection missing");
    check(!contextResults.textContent.includes("kiwix:"), "Prior blade archive result leaked");
    const leanAvailable = contextResults.textContent.includes("Checked declaration receipt");
    if (leanAvailable) {
      check(contextResults.textContent.includes("n + m = m + n") && contextResults.textContent.includes("56a005855ea"), "Lean statement or version lost");
    } else check(contextResults.textContent.includes("Declaration index unavailable"), "Lean unavailable fallback");
    verified.push("active blade switch clears prior evidence; declaration provenance or unavailable fallback");
    contextDialog.close();
    await waitFor(() => !model.contextLensOpen && !contextResults.textContent, "Panel close did not clear state");

    await action("select", 2);
    await rejected("Select ordinary page text");
    await action("select", 3);
    await rejected("Select ordinary page text");
    await action("select", 2);
    await action("reload");
    await pause(700);
    await rejected("Select ordinary page text");
    await action("go", { blade: 2, url: new URL("/outside", initialUrls[2]).href });
    await pause(400);
    await rejected("limited to the owned test page");
    verified.push("editable, password, empty and non-owned document refused");
    await action("select", 0);
    const pending = window.__TAURI_INTERNALS__.invoke("explain_selection")
      .then(() => "unexpected success", error => String(error));
    await pause(100);
    await action("select", 1);
    const stale = await pending;
    check(stale.includes("blade or document changed"), "Stale result was not rejected: " + stale);
    check(!contextDialog.open && !contextResults.textContent, "Stale result rendered");
    verified.push("in-flight selection rejected after a blade switch");
    await rpc("test-result", { result: "PASS", verified, archiveAvailable, leanAvailable });
  } catch (error) {
    await rpc("test-result", { result: "FAIL", verified, error: String(error), active: model.workspace.Active });
  }
}
