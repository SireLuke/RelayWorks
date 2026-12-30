#![windows_subsystem = "windows"]
mod shell;
mod contextlens;
use shell::{slots,Workspace};
use serde_json::{json, Value};
use std::{env, fs::{self, File, OpenOptions}, io::{Read, Write}, path::{Path, PathBuf}, sync::{mpsc, Mutex}, thread, time::{SystemTime, UNIX_EPOCH}};
use tauri::{AppHandle, LogicalPosition, LogicalSize, Manager, WebviewUrl, WindowBuilder, menu::{Menu, MenuItem}, webview::WebviewBuilder};
use tiny_http::{Header, Method, Request, Response, Server};
use url::Url;
use uuid::Uuid;

#[link(name="user32")]
extern "system" { fn GetKeyState(key:i32)->i16; }

type Reply = Result<Value, (u16, &'static str)>;
const NAMES: [&str;4] = ["ChatGPT","Claude","Meta AI","GitHub"];
const HOMES: [&str;4] = ["https://chatgpt.com","https://claude.ai","https://www.meta.ai","https://github.com"];

struct Deck {
    root: PathBuf, endpoint: String, token: Option<String>, used: bool, active: usize, layout: String,
    _lock: File, ws:Workspace,saved:Option<Workspace>,editing:bool,ui_test:bool,viewport:Option<(i32,i32)>,reveal:[Option<std::time::Instant>;4],
    pilot: Option<contextlens::Pilot>,
}
impl Deck {
    fn set_active(&mut self, blade: usize) {
        if self.active != blade {
            self.active = blade;
            if let Some(pilot) = self.pilot.as_mut() { pilot.invalidate(); }
        }
    }
    fn audit(&self, event:&str, blade:Option<usize>, status:u16) -> std::io::Result<()> {
        let row=json!({"unix_ms":SystemTime::now().duration_since(UNIX_EPOCH).unwrap_or_default().as_millis() as u64,"event":event,"blade":blade,"status":status});
        let mut log=OpenOptions::new().create(true).append(true).open(self.root.join("actions.jsonl"))?;
        writeln!(log,"{row}")?;
        log.sync_data()
    }
    fn title(&self, app:&AppHandle) {
        let status=if self.token.is_none() {"Bridge off"} else if self.used {"Agent connected"} else {"Bridge ready"};
        if let Some(w)=app.get_window("deck"){let _=w.set_title(&format!("Dual² · {status} · {} · {}",self.layout,self.ws.blades[self.active].name));}
    }
    fn toggle(&mut self, app:&AppHandle, enable:bool) -> Result<(),Box<dyn std::error::Error>> {
        let credentials=self.root.join("connection.json");
        if enable && self.token.is_none() {
            let key=format!("{}{}",Uuid::new_v4().simple(),Uuid::new_v4().simple());
            self.audit("enable",None,200)?;
            fs::write(&credentials,json!({"endpoint":self.endpoint,"token":key}).to_string())?;
            self.token=Some(key);
        } else if !enable {
            self.token=None;self.used=false;self.title(app);
            if credentials.exists(){fs::remove_file(credentials)?;}
            self.audit("disconnect",None,200)?;
        }
        self.title(app);Ok(())
    }
    fn arrange(&self,app:&AppHandle)->Result<(),tauri::Error>{
        let win=app.get_window("deck").unwrap();
        let size=win.inner_size()?.to_logical::<f64>(win.scale_factor()?);
        let (w,h)=(size.width,size.height);
        if w<10. || h<10. {return Ok(());}
        let shell=app.get_webview("shell").unwrap();shell.set_size(LogicalSize::new(w,h))?;
        let (cw,ch)=self.viewport.unwrap_or((w.round() as i32,h.round() as i32));
        let (sx,sy)=(w/cw as f64,h/ch as f64);
        for (i,slot) in slots(cw,ch,&self.layout,self.active).iter().enumerate() {
            let v=app.get_webview(&format!("blade{}",i+1)).unwrap();
            if let Some(r)=slot {
                if !r.folded && !self.editing && !self.pilot.as_ref().is_some_and(|p| p.is_open(self.active))
                    && !(self.layout=="Council" && (self.ws.folded[i] || self.reveal[i].is_some())){
                    v.set_position(LogicalPosition::new((r.x+2) as f64*sx,(r.y+30) as f64*sy))?;
                    v.set_size(LogicalSize::new((r.w-4) as f64*sx,(r.h-32).max(1) as f64*sy))?;v.show()?;continue;
                }
            }
            v.hide()?;
        }
        self.title(app);Ok(())
    }
    fn dispatch(&mut self, app:&AppHandle, supplied:&str, body:&[u8])->Reply {
        let Some(key)=&self.token else{return Err((403,"bridge disconnected"))};
        if supplied!=format!("Bearer {key}"){return Err((401,"authentication required"));}
        let cmd:Value=serde_json::from_slice(body).map_err(|_|(400,"invalid JSON"))?;
        let action=cmd["action"].as_str().ok_or((400,"missing action"))?;
        let blade=cmd["blade"].as_u64().filter(|i|(1..=4).contains(i)).map(|i|i as usize);
        let required_blade=||blade.ok_or((400,"blade must be 1 through 4"));
        let result=match action {
            "get_state"=>{
                let mut blades=Vec::new();
                for (i,b) in self.ws.blades.iter().enumerate(){let name=&b.name;
                    let url=app.get_webview(&format!("blade{}",i+1)).unwrap().url().map_err(|_|(500,"read URL failed"))?;
                    blades.push(json!({"blade":i+1,"name":name,"url":url.as_str()}));
                }
                json!({"layout":self.layout,"active_blade":self.active+1,"blades":blades})
            },
            "activate_blade"|"set_layout"|"navigate"|"open_in_blade"=>{
                let layout=if action=="set_layout"{Some(cmd["layout"].as_str().filter(|l|matches!(*l,"Quad"|"Blades"|"Council"|"Focus")).ok_or((400,"unknown layout"))?)}else{None};
                let index=if layout.is_none(){Some(required_blade()?)}else{None};
                let dest=if matches!(action,"navigate"|"open_in_blade"){
                    let url=Url::parse(cmd["url"].as_str().unwrap_or("")).map_err(|_|(400,"invalid URL"))?;
                    if !matches!(url.scheme(),"https"|"http")||url.host().is_none()||!url.username().is_empty()||url.password().is_some(){return Err((400,"invalid URL"));}
                    Some(url)
                }else{None};
                self.audit("action_requested",index,202).map_err(|_|(503,"audit unavailable"))?;
                if let Some(n)=index {
                    let view=app.get_webview(&format!("blade{n}")).unwrap();
                    if let Some(url)=dest{view.navigate(url).map_err(|_|(500,"navigation failed"))?;}
                    if action!="navigate"{self.set_active(n-1);self.ws.folded[n-1]=false;self.reveal[n-1]=None;}
                }
                if let Some(l)=layout{self.layout=if l=="Focus"{"Council"}else{l}.into();}
                self.arrange(app).map_err(|_|(500,"layout update failed"))?;
                if matches!(action,"activate_blade"|"open_in_blade"){app.get_webview(&format!("blade{}",self.active+1)).unwrap().set_focus().map_err(|_|(500,"focus failed"))?;}
                json!({"ok":true})
            },
            _=>return Err((400,"unknown action"))
        };
        self.audit(action,blade,200).map_err(|_|(503,"audit unavailable"))?;
        self.used=true;self.title(app);Ok(result)
    }
}
fn respond(req:Request,status:u16,value:Value){
    let _=req.respond(Response::from_string(value.to_string()).with_status_code(status)
        .with_header(Header::from_bytes("Content-Type","application/json").unwrap())
        .with_header(Header::from_bytes("Cache-Control","no-store").unwrap()));
}
fn serve(mut req:Request,app:&AppHandle,host:&str){
    let header=|key:&'static str|req.headers().iter().find(|h|h.field.equiv(key)).map(|h|h.value.as_str().to_owned());
    if req.method()!=&Method::Post || req.url()!="/v1" || header("Host").as_deref()!=Some(host) || header("Origin").is_some(){
        return respond(req,403,json!({"error":"local client POST required"}));
    }
    let auth=header("Authorization").unwrap_or_default();
    if req.body_length().is_none_or(|s|s>8192){return respond(req,413,json!({"error":"bounded Content-Length required"}));}
    let mut body=Vec::new();
    if req.as_reader().take(8193).read_to_end(&mut body).is_err()||body.len()>8192{return respond(req,400,json!({"error":"invalid body"}));}
    let (tx,rx)=mpsc::channel();
    let handle=app.clone();
    // Revocation and authorization are ordered with actual view mutations on the UI thread.
    if app.run_on_main_thread(move||{
        let state=handle.state::<Mutex<Deck>>();let mut deck=state.lock().unwrap();
        let result=deck.dispatch(&handle,&auth,&body);
        if let Err((code,_))=result{let _=deck.audit("rejected",None,code);}
        let _=tx.send(result);
    }).is_err(){return respond(req,503,json!({"error":"deck closed"}));}
    match rx.recv(){Ok(Ok(v))=>respond(req,200,v),Ok(Err((c,e)))=>respond(req,c,json!({"error":e})),Err(_)=>respond(req,503,json!({"error":"deck closed"}))}
}
fn main(){
    let args:Vec<_>=env::args().collect();
    let isolation=args.len()==6 && args[1]=="--isolation";
    let ui_test=args.len()==4 && args[1]=="--ui-test";
    let context_test=args.len()==4 && args[1]=="--contextlens-test";
    let context_pilot=context_test || (args.len()==4 && args[1]=="--contextlens-pilot");
    let fixture=isolation||ui_test||context_pilot||(args.len()==4 && args[1]=="--fixture");
    assert!(fixture||args.len()==1,"usage: dual2-blade [--fixture ROOT PORT | --contextlens-pilot ROOT PORT]");
    let root=if fixture{PathBuf::from(&args[2])}else{Path::new(&env::var_os("LOCALAPPDATA").unwrap()).join("Dual2BladeBridge")};
    let diagnostic=root.clone();
    std::panic::set_hook(Box::new(move |info|{if let Ok(mut f)=OpenOptions::new().create(true).append(true).open(diagnostic.join("startup-error.txt")){let _=writeln!(f,"{info}");}}));
    let port=if fixture{args[3].parse::<u16>().unwrap()}else{0};
    tauri::Builder::default().invoke_handler(tauri::generate_handler![shell::deck_ui, contextlens::explain_selection]).setup(move|app|{
        fs::create_dir_all(&root)?;
        let lock=OpenOptions::new().create(true).write(true).truncate(false).open(root.join("instance.lock"))?;
        lock.try_lock()?;
        if root.join("connection.json").exists(){fs::remove_file(root.join("connection.json"))?;}
        let server=Server::http("127.0.0.1:0").map_err(std::io::Error::other)?;
        let host=server.server_addr().to_ip().unwrap().to_string();
        let ws=Workspace::load(&root,fixture);
        let menu=Menu::new(app)?;
        let keys=tauri::menu::Submenu::new(app,"Deck",true)?;
        for (id,label,key) in [("q","Quad","Alt+Q"),("b","Blades","Alt+B"),("c","Council","Alt+C"),("1","Blade 1","Alt+1"),("2","Blade 2","Alt+2"),("3","Blade 3","Alt+3"),("4","Blade 4","Alt+4"),("address","Address","Ctrl+L")]{
            keys.append(&MenuItem::with_id(app,id,label,true,Some(key))?)?;
        }
        menu.append(&keys)?;
        for (id,label) in [("enable","Enable bridge"),("disconnect","Disconnect")]{
            menu.append(&MenuItem::with_id(app,id,label,true,None::<&str>)?)?;
        }
        let win=WindowBuilder::new(app,"deck").title("Dual² · Starting").menu(menu).inner_size(1100.,720.).min_inner_size(760.,440.).build()?;
        let chrome=WebviewBuilder::new("shell",WebviewUrl::App("index.html".into())).data_directory(root.join("shell"))
            .on_navigation(|u|u.host_str()==Some("tauri.localhost") && u.path()=="/index.html" || u.host_str()==Some("tauri.localhost") && u.path()=="/");
        win.add_child(chrome,LogicalPosition::new(0,0),LogicalSize::new(1100,720))?;
        use std::sync::atomic::{AtomicU64, Ordering};
        let documents: contextlens::Documents = std::sync::Arc::new(std::array::from_fn(|_| AtomicU64::new(0)));
        for i in 0..4{
            let url=if fixture{format!("http://127.0.0.1:{port}/blade/{}",i+1)}else{ws.blades[i].url.clone()};
            let profile=if isolation && args[5]=="shared"{"shared-control".into()}else{format!("profile-{}",i+1)};
            let navigating=documents.clone();
            let loaded=documents.clone();
            let v=WebviewBuilder::new(format!("blade{}",i+1),WebviewUrl::External(url.parse()?))
                .data_directory(root.join(profile)).focused(false)
                .on_navigation(move |u|{
                    if context_pilot {
                        let _=navigating[i].try_update(Ordering::SeqCst,Ordering::SeqCst,|n|Some(n.wrapping_add(2)|1));
                    }
                    matches!(u.scheme(),"http"|"https"|"about") && u.host_str()!=Some("tauri.localhost")
                })
                .on_page_load(move |_, payload|{
                    if context_pilot && payload.event()==tauri::webview::PageLoadEvent::Finished {
                        let _=loaded[i].try_update(Ordering::SeqCst,Ordering::SeqCst,|n|Some(if n==0 {2} else {n.wrapping_add(n&1)}));
                    }
                });
            let child=win.add_child(v,LogicalPosition::new(0,108),LogicalSize::new(400,200))?;
            let handle=app.handle().clone();
            child.with_webview(move |platform|{
                let handler=webview2_com::FocusChangedEventHandler::create(Box::new(move |_,_|{
                    // Layout changes can also give a WebView programmatic focus. Only a pointer press selects its blade here.
                    if unsafe { GetKeyState(1) }>=0 {return Ok(());}
                    if let Some(state)=handle.try_state::<Mutex<Deck>>(){
                        if let Ok(mut d)=state.try_lock(){
                            if d.active!=i && !d.editing{d.set_active(i);d.title(&handle);}
                        }
                    }
                    Ok(())
                }));
                let mut cookie=0;
                unsafe{let _=platform.controller().add_GotFocus(&handler,&mut cookie);}
            })?;
        }
        let pilot=context_pilot.then(||contextlens::Pilot::new(port,documents,context_test));
        let deck=Deck{root,endpoint:format!("http://{host}/v1"),token:None,used:false,active:ws.active,layout:ws.mode.clone(),_lock:lock,ws,saved:None,editing:false,ui_test,viewport:None,reveal:[None;4],pilot};
        deck.arrange(app.handle())?;app.manage(Mutex::new(deck));
        if isolation{let stop=PathBuf::from(&args[4]);let handle=app.handle().clone();thread::spawn(move||{while !stop.exists(){thread::sleep(std::time::Duration::from_millis(100));}handle.exit(0);});}
        let app_handle=app.handle().clone();
        win.on_window_event(move|event|{
            if matches!(event,tauri::WindowEvent::CloseRequested{..}){
                let state=app_handle.state::<Mutex<Deck>>();if let Ok(mut d)=state.try_lock(){let _=d.sync(&app_handle);};
            }
            if matches!(event,tauri::WindowEvent::Resized(_)){
                let state=app_handle.state::<Mutex<Deck>>();
                if let Ok(d)=state.try_lock(){let _=d.arrange(&app_handle);};
            }
        });
        let handle=app.handle().clone();
        thread::spawn(move||for req in server.incoming_requests(){serve(req,&handle,&host)});
        Ok(())
    }).on_menu_event(|app,event|{
        let state=app.state::<Mutex<Deck>>();let mut deck=state.lock().unwrap();
        match event.id().as_ref(){
            "address"=>{let v=app.get_webview("shell").unwrap();let _=v.set_focus();let _=v.eval("window.focusAddress()");return;}
            "enable"|"disconnect"=>{if deck.toggle(app,event.id().as_ref()=="enable").is_err(){let _=app.get_window("deck").unwrap().set_title("Dual² · Bridge settings error");}return;}
            "q"=>deck.layout="Quad".into(),"b"=>deck.layout="Blades".into(),"c"=>deck.layout="Council".into(),
            s=>if let Ok(n)=s.parse::<usize>(){if (1..=4).contains(&n){deck.set_active(n-1);deck.ws.folded[n-1]=false;}}
        }
        let _=deck.arrange(app);
    }).build(tauri::generate_context!()).expect("bridge startup failed").run(|app,event|{
        if matches!(event,tauri::RunEvent::Exit){let state=app.state::<Mutex<Deck>>();let d=state.lock().unwrap();let _=fs::remove_file(d.root.join("connection.json"));}
    });
}

