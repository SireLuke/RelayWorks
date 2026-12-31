use super::*;
use serde::{Deserialize, Serialize};
use std::collections::BTreeMap;

#[derive(Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all="PascalCase")]
pub struct Blade { pub name:String, pub url:String, pub color:String }
#[derive(Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all="PascalCase")]
pub struct Workspace { #[serde(default)] pub folded:[bool;4], pub blades:[Blade;4], pub active:usize, pub mode:String, pub palettes:BTreeMap<String,[String;4]> }
pub fn color(s:&str)->bool {s.len()==7 && s.starts_with('#') && s[1..].bytes().all(|c|c.is_ascii_hexdigit())}
pub fn address(s:&str)->Result<Url,String>{
    let text=s.trim();if text.is_empty(){return Err("Enter an address".into());}
    let url=Url::parse(text).or_else(|_|Url::parse(&format!("https://{text}"))).map_err(|_|"Invalid address")?;
    if !matches!(url.scheme(),"http"|"https") || !url.has_host() || !url.username().is_empty() || url.password().is_some(){return Err("Enter an HTTP or HTTPS address".into());}
    Ok(url)
}
impl Workspace {
    pub fn load(root:&Path,fixture:bool)->Self {
        let local=root.join("workspace.json"); let mut files=vec![local,root.join("workspace.bak")];
        if !fixture { if let Some(parent)=root.parent(){files.push(parent.join("Dual2Blade/workspace.json"));}}
        for file in files{
            if let Ok(bytes)=fs::read(file){if let Ok(mut w)=serde_json::from_slice::<Self>(bytes.strip_prefix(&[239,187,191]).unwrap_or(&bytes)){
                if w.mode=="Focus"{w.mode="Council".into();}
                if w.active<4 && matches!(w.mode.as_str(),"Quad"|"Blades"|"Council") && w.blades.iter().all(|b|color(&b.color)&&address(&b.url).is_ok()) && w.palettes.values().flatten().all(|c|color(c)){return w;}
            }}
        }
        let colors=["#94D524","#70B92E","#ADD04C","#509B58"].map(String::from);
        Self{folded:[false;4],blades:std::array::from_fn(|i|Blade{name:NAMES[i].into(),url:HOMES[i].into(),color:colors[i].clone()}),active:0,mode:"Quad".into(),palettes:BTreeMap::from([("Reactor".into(),colors)])}
    }
}

#[derive(Clone,Copy,Serialize)]
pub struct Slot {pub x:i32,pub y:i32,pub w:i32,pub h:i32,pub folded:bool}
pub fn slots(w:i32,h:i32,mode:&str,active:usize)->[Option<Slot>;4]{
    let width=(w-20).max(160);let height=(h-134).max(64);let top=108;let gap=5;let rail=40;
    let mut left=10;
    std::array::from_fn(|i|{
        let mut r=Slot{x:10,y:top,w:width,h:height,folded:false};
        match mode {
            "Quad"=>{let a=(width-gap)/2;let b=(height-gap)/2;
                if i%2==0 {r.w=a;}else{r.x+=a+gap;r.w=width-a-gap;}
                if i<2 {r.h=b;}else{r.y+=b+gap;r.h=height-b-gap;}
            }
            "Council"=>{
                // Opposite seats share one axis. The middle band leaves space for four spokes.
                let cx=width/2; let cy=height/2;
                let side_half_height=(height*17/100).max(45);
                let hub_clearance=(width/12).clamp(58,110);
                let vertical_gap=10;
                let cap_width=width*62/100;
                let cap_left=(width-cap_width)/2;
                let (x,y,w,h)=match i{
                    0=>(cap_left,0,cap_width,cy-side_half_height-vertical_gap),
                    1=>(cx+hub_clearance,cy-side_half_height,width-cx-hub_clearance,2*side_half_height),
                    2=>(cap_left,cy+side_half_height+vertical_gap,cap_width,height-cy-side_half_height-vertical_gap),
                    _=>(0,cy-side_half_height,cx-hub_clearance,2*side_half_height)
                };r.x+=x;r.y+=y;r.w=w;r.h=h;
            }
            "Blades"=>{r.folded=i!=active;r.x=left;r.w=if r.folded{rail}else{width-3*(rail+gap)};left+=r.w+gap;}
            _ if i!=active=>return None,
            _=>{}
        };Some(r)
    })
}
impl Deck {
    pub fn sync(&mut self,app:&AppHandle)->Result<(),String>{
        self.ws.active=self.active;self.ws.mode=self.layout.clone();
        for i in 0..4{
            if let Some(v)=app.get_webview(&format!("blade{}",i+1)){if let Ok(u)=v.url(){if matches!(u.scheme(),"https"|"http"){self.ws.blades[i].url=u.into();}}}
        }
        if self.saved.as_ref()!=Some(&self.ws){
            let path=self.root.join("workspace.json");let tmp=self.root.join("workspace.tmp");
            fs::write(&tmp,serde_json::to_vec_pretty(&self.ws).unwrap()).map_err(|e|e.to_string())?;
            if path.exists(){fs::copy(&path,self.root.join("workspace.bak")).map_err(|e|e.to_string())?;}
            fs::rename(tmp,path).map_err(|e|e.to_string())?;self.saved=Some(self.ws.clone());
        }
        Ok(())
    }
}
#[tauri::command]
pub fn deck_ui(webview:tauri::Webview,app:AppHandle,op:String,arg:Value)->Result<Value,String>{
    if webview.label()!="shell"{return Err("Local shell only".into());}
    let state=app.try_state::<Mutex<Deck>>().ok_or("Starting deck")?;let mut d=state.lock().map_err(|_|"Deck unavailable")?;
    let idx=d.active;let view=app.get_webview(&format!("blade{}",idx+1)).ok_or("Missing blade")?;
    let value=arg.as_str().unwrap_or("");
    match op.as_str(){
        "state"=>{
            if d.pilot.as_mut().is_some_and(|pilot|pilot.expire(idx)){
                d.arrange(&app).map_err(|e|e.to_string())?;
            }
            if d.reveal.iter().flatten().any(|t|std::time::Instant::now()>=*t){
                for deadline in &mut d.reveal{if deadline.is_some_and(|t|std::time::Instant::now()>=t){*deadline=None;}}
                d.arrange(&app).map_err(|e|e.to_string())?;
            }

            if let (Some(w),Some(h))=(arg["w"].as_i64(),arg["h"].as_i64()){
                let dims=(w.clamp(1,32000) as i32,h.clamp(1,32000) as i32);
                if d.viewport!=Some(dims){d.viewport=Some(dims);d.arrange(&app).map_err(|e|e.to_string())?;}
            }
        },
        "select"=>{let selected=arg.as_u64().filter(|i|*i<4).ok_or("Invalid blade")? as usize;d.set_active(selected);d.ws.folded[selected]=false;},
        "mode"=>{if !matches!(value,"Quad"|"Blades"|"Council"){return Err("Invalid layout".into());}d.layout=value.into();},
        "go"=>{
            let target=arg["blade"].as_u64().filter(|i|*i<4).ok_or("Invalid address target")? as usize;
            let dest=address(arg["url"].as_str().unwrap_or(""))?;
            app.get_webview(&format!("blade{}",target+1)).ok_or("Missing blade")?.navigate(dest).map_err(|e|e.to_string())?;
            d.set_active(target);
        },
        "back"|"forward"=>view.eval(if op=="back"{"history.back()"}else{"history.forward()"}).map_err(|e|e.to_string())?,
        "reload"=>view.reload().map_err(|e|e.to_string())?,
        "petals"=>{
            let next:[bool;4]=serde_json::from_value(arg.clone()).map_err(|_|"Invalid petals")?;
            for i in 0..4{
                if d.ws.folded[i] && !next[i]{d.reveal[i]=Some(std::time::Instant::now()+std::time::Duration::from_millis(300));}
                if next[i]{d.reveal[i]=None;}
            }
            d.ws.folded=next;
        },
        "palette-editor"=>d.editing=arg.as_bool().ok_or("Invalid editor state")?,
        "apply"=>{let colors:[String;4]=serde_json::from_value(arg["colors"].clone()).map_err(|_|"Invalid colors")?;
            if !colors.iter().all(|c|color(c)){return Err("Invalid color".into());}
            let name=arg["palette"].as_str().unwrap_or("").trim();if name.chars().count()>48{return Err("Palette name too long".into());}
            for i in 0..4{d.ws.blades[i].color=colors[i].clone();}
            if let Some(names)=arg["names"].as_array(){for (i,n) in names.iter().take(4).enumerate(){if let Some(s)=n.as_str(){let s=s.trim();if !s.is_empty(){d.ws.blades[i].name=s.chars().take(48).collect();}}}}
            if !name.is_empty(){d.ws.palettes.insert(name.into(),colors);}d.editing=false;
        },
        "external"=>{let url=view.url().map_err(|e|e.to_string())?;address(url.as_str())?;
            if value=="default"{
                std::process::Command::new("rundll32.exe").arg("url.dll,FileProtocolHandler").arg(url.as_str()).spawn().map_err(|e|e.to_string())?;
            }else{
                let rel=match value{"edge"=>"Microsoft/Edge/Application/msedge.exe","chrome"=>"Google/Chrome/Application/chrome.exe",_=>return Err("Unknown browser".into())};
                let exe=["PROGRAMFILES(X86)","PROGRAMFILES","LOCALAPPDATA"].iter().filter_map(env::var_os).map(PathBuf::from).map(|base|base.join(rel)).find(|p|p.is_file()).ok_or("Browser installation not found")?;
                std::process::Command::new(exe).arg("--new-window").arg(url.as_str()).spawn().map_err(|e|e.to_string())?;
            }
        },
        "bridge"=>{d.toggle(&app,arg.as_bool().ok_or("Invalid bridge state")?).map_err(|e|e.to_string())?;},
        "contextlens-close"=>{if let Some(pilot)=d.pilot.as_mut(){pilot.invalidate();}},
        "test-result" if d.ui_test || d.pilot.as_ref().is_some_and(|pilot|pilot.test)=>{
            fs::write(d.root.join("ui-result.json"),arg.to_string()).map_err(|e|e.to_string())?;return Ok(Value::Null);
        }
        _=>return Err("Unknown control".into())
    }
    if op!="state"{d.arrange(&app).map_err(|e|e.to_string())?;}
    d.sync(&app)?;
    let win=app.get_window("deck").unwrap();let sz=win.inner_size().map_err(|e|e.to_string())?.to_logical::<f64>(win.scale_factor().map_err(|e|e.to_string())?);
    let (cw,ch)=d.viewport.unwrap_or((sz.width.round() as i32,sz.height.round() as i32));
    Ok(json!({"workspace":d.ws,"slots":slots(cw,ch,&d.layout,d.active),"bridge":d.token.is_some(),"used":d.used,"test":d.ui_test,
        "contextLens":d.pilot.is_some(),"contextLensOpen":d.pilot.as_ref().is_some_and(|pilot|pilot.is_open(d.active)),
        "contextLensTest":d.pilot.as_ref().is_some_and(|pilot|pilot.test)}))
}

