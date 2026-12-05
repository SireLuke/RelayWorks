package dev.dual2.council;

import fi.iki.elonen.NanoHTTPD;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.concurrent.*;
import android.util.Base64;
import org.json.*;

final class Bridge extends NanoHTTPD {
    final Deck deck;
    final String secret;
    boolean used,paired,confirmed,probed;String challenge;
    long lastContact;
    String readiness(){if(!paired)return "Connection generated";if(android.os.SystemClock.elapsedRealtime()-lastContact>60000){confirmed=false;probed=false;}
        if(!confirmed)return "Client paired";return probed&&deck.relay.enabled?"Relay ready":"Transport connected";}

    Bridge(Deck d){super("127.0.0.1",0);deck=d;byte[] b=new byte[32];new SecureRandom().nextBytes(b);secret=Base64.encodeToString(b,Base64.NO_WRAP|Base64.URL_SAFE|Base64.NO_PADDING);}
    String connection(){return "{\"endpoint\":\"http://127.0.0.1:"+getListeningPort()+"/v1\",\"token\":\""+secret+"\"}";}
    static final class Reply{
        final Response.Status status;final String body;
        Reply(Response.Status s,JSONObject obj){status=s;body=obj.toString();}
    }
    static JSONObject obj(Object... fields){
        JSONObject j=new JSONObject();try{for(int i=0;i<fields.length;i+=2)j.put((String)fields[i],fields[i+1]);}catch(JSONException e){throw new IllegalArgumentException(e);}return j;
    }
    static Reply reject(Response.Status s,String why){return new Reply(s,obj("error",why));}
    static Reply ok(JSONObject j){return new Reply(Response.Status.OK,j);}
    Response response(Reply r){Response out=newFixedLengthResponse(r.status,"application/json; charset=utf-8",r.body);out.addHeader("Cache-Control","no-store");return out;}
    boolean matches(String auth){return auth!=null&&MessageDigest.isEqual(("Bearer "+secret).getBytes(StandardCharsets.UTF_8),auth.getBytes(StandardCharsets.UTF_8));}
    @Override public Response serve(IHTTPSession req){
        if(req.getMethod()!=Method.POST||!"/v1".equals(req.getUri())||req.getHeaders().containsKey("origin")||!("127.0.0.1:"+getListeningPort()).equals(req.getHeaders().get("host")))return response(reject(Response.Status.FORBIDDEN,"Local agent POST required"));
        if(!matches(req.getHeaders().get("authorization")))return response(reject(Response.Status.UNAUTHORIZED,"Token required"));
        try{
            int len=Integer.parseInt(req.getHeaders().get("content-length"));if(len<2||len>8192||req.getHeaders().containsKey("transfer-encoding"))throw new IOException();
            byte[] bytes=new byte[len];new DataInputStream(req.getInputStream()).readFully(bytes);JSONObject cmd=new JSONObject(new String(bytes,StandardCharsets.UTF_8));
            CompletableFuture<Reply> ticket=new CompletableFuture<>();
            deck.runOnUiThread(()->{if(ticket.isDone())return;if(deck.bridge!=this){ticket.complete(reject(Response.Status.FORBIDDEN,"Disconnected"));return;}
                try{dispatch(cmd,ticket);}catch(Exception e){ticket.complete(reject(Response.Status.BAD_REQUEST,"Invalid operation or arguments"));}});
            try{return response(ticket.get(6,TimeUnit.SECONDS));}catch(TimeoutException e){ticket.cancel(false);return response(reject(Response.Status.SERVICE_UNAVAILABLE,"Deck busy; refresh state"));}
        }catch(Exception e){return response(reject(Response.Status.BAD_REQUEST,"Expected bounded JSON body"));}
    }
    void audit(String op,int seat)throws IOException{
        try(FileOutputStream out=deck.openFileOutput("agent-actions.jsonl",android.content.Context.MODE_APPEND)){
            out.write((obj("time_ms",System.currentTimeMillis(),"action",op,"blade",seat).toString()+"\n").getBytes(StandardCharsets.UTF_8));}
    }
    JSONObject state(){
        JSONArray seats=new JSONArray();for(int i=0;i<4;i++){String u=deck.views[i].getUrl();seats.put(obj("blade",i+1,"name",Deck.NAMES[i],"url",u==null?"":u,"title",deck.views[i].getTitle(),"folded",deck.folded[i],"text_shared",u!=null&&u.equals(deck.shared[i])));}
        return obj("connection_state",readiness(),"active_blade",deck.active+1,"layout",deck.layout,"blades",seats);
    }
    void dispatch(JSONObject cmd,CompletableFuture<Reply> ticket)throws Exception{
        readiness();lastContact=android.os.SystemClock.elapsedRealtime();String op=cmd.getString("action");
        int n=cmd.optInt("blade",0);
        switch(op){
            case "pair_client":paired=true;confirmed=false;probed=false;challenge=Relay.id();ticket.complete(ok(obj("challenge",challenge,"state","Client paired")));break;
            case "confirm_transport":if(challenge==null||!challenge.equals(cmd.optString("challenge")))throw new JSONException("challenge");challenge=null;confirmed=true;lastContact=android.os.SystemClock.elapsedRealtime();ticket.complete(ok(obj("state",readiness())));break;
            case "relay_probe":if(!confirmed||!deck.relay.enabled)throw new JSONException("Enable native relay and pair client");probed=true;ticket.complete(ok(obj("state",readiness(),"pending",deck.relay.pending())));break;
            case "send_message":case "relay_message":case "collect_response":case "council_broadcast":case "council_status":
                if(!confirmed&&!op.equals("council_status"))throw new JSONException("Confirm transport first");
                audit(op,0);ticket.complete(ok(deck.relay.tool(op,cmd)));break;
            case "get_state":audit(op,0);ticket.complete(ok(state()));break;
            case "read_council":audit(op,0);readCouncil(ticket);break;
            case "set_layout":{
                String layout=cmd.getString("layout");if(!layout.equals("Quad")&&!layout.equals("Blades")&&!layout.equals("Council")&&!layout.equals("Focus"))throw new JSONException("layout");
                audit(op,0);deck.layout=layout;deck.render();ticket.complete(ok(obj("ok",true)));break;}
            case "activate_blade":case "navigate":case "open_in_blade":{
                if(n<1||n>4)throw new JSONException("blade");
                String url=cmd.optString("url");if(!op.equals("activate_blade")&&!Deck.valid(url))throw new JSONException("url");
                audit(op,n);if(!op.equals("activate_blade"))deck.navigate(n-1,url);if(!op.equals("navigate"))deck.select(n-1);
                ticket.complete(ok(obj("ok",true)));break;}
            default:throw new JSONException("action");
        }
        used=true;deck.updateStatus();
    }
    void readCouncil(CompletableFuture<Reply> ticket){
        final int[] versions=deck.generations.clone();final String[] urls=deck.shared.clone(),texts=new String[4];final int[] remaining={0};
        for(int i=0;i<4;i++)if(urls[i]!=null&&urls[i].equals(deck.views[i].getUrl()))remaining[0]++;
        Runnable finish=()->{
            if(deck.bridge!=this){ticket.complete(reject(Response.Status.FORBIDDEN,"Disconnected"));return;}
            JSONArray rows=new JSONArray();
            for(int i=0;i<4;i++){
                String current=deck.views[i].getUrl();
                boolean permitted=urls[i]!=null&&urls[i].equals(current)&&urls[i].equals(deck.shared[i])&&versions[i]==deck.generations[i];
                JSONObject row=obj("blade",i+1,"name",Deck.NAMES[i],"url",current==null?"":current,"status",permitted?(texts[i]==null?"unavailable":"shared"):"not_shared");
                if(permitted&&texts[i]!=null)try{row.put("text",texts[i]);}catch(JSONException ignored){}
                rows.put(row);
            }
            ticket.complete(ok(obj("blades",rows,"max_characters_per_page",3000)));
        };
        if(remaining[0]==0){finish.run();return;}
        for(int i=0;i<4;i++){
            final int n=i;if(urls[i]==null||!urls[i].equals(deck.views[i].getUrl()))continue;
            String script="(()=>({url:location.href,text:(document.body?.innerText||'').slice(0,3000)}))()";
            deck.views[i].evaluateJavascript(script,raw->{
                try{JSONObject data=new JSONObject(raw);if(urls[n].equals(data.optString("url")))texts[n]=data.getString("text");}catch(Exception ignored){}
                if(--remaining[0]==0)finish.run();
            });
        }
    }
}
