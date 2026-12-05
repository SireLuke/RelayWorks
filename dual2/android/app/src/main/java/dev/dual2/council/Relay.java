package dev.dual2.council;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.SystemClock;
import android.webkit.WebView;
import android.widget.*;
import org.json.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.function.Consumer;

/** UI-thread relay. A proposal is inert until the local confirmation is accepted. */
final class Relay {
    final Deck app;
    boolean enabled;
    long epoch;
    final LinkedHashMap<String,Message> book=new LinkedHashMap<>();
    final ArrayDeque<Long> requests=new ArrayDeque<>();
    final HashMap<String,Long> recent=new HashMap<>();
    Relay(Deck app){this.app=app;}
    static String id(){return UUID.randomUUID().toString();}
    static final class Message {
        final String id=id(),thread,parent,text;
        final int source,dest;
        final long time=System.currentTimeMillis(),epoch;
        final String url,sourceHost;
        final int generation;
        String status="pending",auth="awaiting user"; Bridge releasedTo;
        Message(String t,int s,int d,String chain,String previous,Deck app,long e){
            text=t;source=s;dest=d;thread=chain;parent=previous;epoch=e;
            url=d<0?"":app.views[d].getUrl();generation=d<0?0:app.generations[d];
            sourceHost=s<0?"":host(app.views[s].getUrl());
        }
        JSONObject meta(){return Bridge.obj("message_id",id,"thread_id",thread,"parent_id",parent,"timestamp_ms",time,"source",source<0?"Local agent":Deck.NAMES[source],"source_host",sourceHost,"destination",dest<0?"Local capture":Deck.NAMES[dest],"destination_host",host(url),"delivery_status",status,"authorization",auth);}
    }
    static String host(String u){return u==null?"":String.valueOf(Uri.parse(u).getHost());}
    void stop(){
        enabled=false;epoch++;for(Message m:book.values())m.releasedTo=null;if(app.bridge!=null)app.bridge.probed=false;for(Message m:book.values())if(m.status.equals("pending")||m.status.equals("capture requested")){m.status="stopped";m.auth="revoked";}
        app.updateStatus();
    }
    int pending(){int n=0;for(Message m:book.values())if(m.status.equals("pending")||m.status.equals("capture requested"))n++;return n;}
    JSONObject status(){JSONArray a=new JSONArray();for(Message m:book.values())a.put(m.meta());return Bridge.obj("enabled",enabled,"pending",pending(),"messages",a);}
    void limit(){long now=SystemClock.elapsedRealtime();while(!requests.isEmpty()&&now-requests.peek()>60000)requests.remove();if(requests.size()>=12)throw new IllegalArgumentException("Twelve relay requests per minute");requests.add(now);}
    void checkText(String text){
        if(text.trim().isEmpty()||text.length()>6000)throw new IllegalArgumentException("Use 1–6000 characters");
        if((app.bridge!=null&&text.contains(app.bridge.secret))||text.matches("(?is).*(?:Bearer\\s+[A-Za-z0-9_./+=-]{8,}|-----BEGIN [A-Z ]*PRIVATE KEY|(?:api[_-]?key|access[_-]?token|password|authorization)\\s*[=:]\\s*[^\\s]{4,}|sk-[A-Za-z0-9_-]{16,}).*"))
            throw new IllegalArgumentException("Remove credentials before continuing");
    }
    static String fingerprint(String s){
        try{return android.util.Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)),2);}
        catch(Exception e){throw new IllegalStateException(e);}
    }
    void room(int need){while(book.size()+need>80){String remove=null;for(Message m:book.values())if(!m.status.equals("pending")&&!m.status.equals("inserting")){remove=m.id;break;}if(remove==null)throw new IllegalArgumentException("Review pending requests first");book.remove(remove);}}
    List<Message> propose(String input,int source,Set<Integer> dests,Message parent){
        if(!enabled)throw new IllegalArgumentException("Enable native relay first");String text=input.trim();checkText(text);
        if(dests.isEmpty()||dests.size()>4)throw new IllegalArgumentException("Choose at least one recipient");
        long now=SystemClock.elapsedRealtime();recent.entrySet().removeIf(e->now-e.getValue()>60000);
        String hash=fingerprint(text.replaceAll("\\s+"," "));
        for(int n:dests){
            if(n<0||n>3||n==source||!Deck.valid(app.views[n].getUrl()))throw new IllegalArgumentException("Choose a different, loaded HTTPS blade");
            if(recent.containsKey(n+hash))throw new IllegalArgumentException("Duplicate for this recipient within one minute");
        }
        limit();room(dests.size());String thread=parent==null?id():parent.thread;List<Message> out=new ArrayList<>();
        for(int n:dests){Message m=new Message(text,source,n,thread,parent==null?"":parent.id,app,epoch);book.put(m.id,m);recent.put(n+hash,now);out.add(m);}
        app.updateStatus();return out;
    }
    boolean targetValid(Message m){return enabled&&epoch==m.epoch&&m.dest>=0&&m.url!=null&&m.url.equals(app.views[m.dest].getUrl())&&m.generation==app.generations[m.dest];}
    static String decode(String raw){try{Object v=new JSONTokener(raw).nextValue();return v instanceof String?(String)v:"";}catch(Exception e){return "";}}
    // Only a visible, unambiguous, empty text composer is eligible. Form fields with existing drafts are left intact.
    static final String EDITOR="const visible=e=>e.getClientRects().length&&getComputedStyle(e).visibility!=='hidden';const fields=[...document.querySelectorAll('textarea:not([disabled]):not([readonly]),[contenteditable=true]')].filter(e=>visible(e)&&!e.closest('[aria-hidden=true]')&&!e.matches('[autocomplete*=password]'));const e=fields.includes(document.activeElement)?document.activeElement:(fields.length===1?fields[0]:null);if(!e)return 'choose composer';const val=()=>('value'in e?e.value:e.innerText).trim();";
    void insert(Message m){
        if(!m.status.equals("pending"))return;
        if(!targetValid(m)){m.status="expired";m.auth="invalidated";app.updateStatus();return;}
        m.auth="insert authorized";m.status="inserting";
        String js="(()=>{if(location.href!=="+JSONObject.quote(m.url)+")return 'page changed';"+EDITOR+"if(val())return 'existing draft';const t="+JSONObject.quote(m.text)+";e.focus();if(e.tagName==='TEXTAREA'){Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype,'value').set.call(e,t);e.dispatchEvent(new Event('input',{bubbles:true}));}else{if(!document.execCommand('insertText',false,t))return 'manual insertion required';}return val()===t.trim()?'inserted':'verify draft';})()";
        app.views[m.dest].evaluateJavascript(js,raw->{String s=decode(raw);m.status=s.isEmpty()?"composer unavailable":s;app.updateStatus();app.say(Deck.NAMES[m.dest]+" · "+m.status);});
    }
    void confirmSubmit(Message m){
        dialog=new AlertDialog.Builder(app).setTitle("Submit to "+Deck.NAMES[m.dest]+"?").setMessage(host(m.url)+"\n\n"+m.text).setNegativeButton("Cancel",null).setPositiveButton("Press site Send",(v,n)->submit(m)).show();
    }
    void submit(Message m){
        if(!"inserted".equals(m.status)||!targetValid(m)){app.say("Draft or page changed");return;}
        m.status="requesting submit";m.auth="submit authorized";
        String js="(()=>{if(location.href!=="+JSONObject.quote(m.url)+")return 'page changed';"+EDITOR+"if(val()!=="+JSONObject.quote(m.text)+".trim())return 'draft changed';const scope=e.closest('form')||document;const buttons=[...scope.querySelectorAll('button')].filter(b=>visible(b)&&!b.disabled&&b.getAttribute('aria-disabled')!=='true'&&(/^(send|send message|send prompt)$/i.test((b.getAttribute('aria-label')||b.innerText||'').trim())||b.dataset.testid==='send-button'));if(buttons.length!==1)return 'use site Send';buttons[0].click();return 'submit requested';})()";
        app.views[m.dest].evaluateJavascript(js,r->{m.status=decode(r);if(m.status.isEmpty())m.status="use site Send";app.updateStatus();app.say(Deck.NAMES[m.dest]+" · "+m.status);});
    }
    void capture(int seat,boolean selection,Consumer<String> callback){
        WebView w=app.views[seat];String u=w.getUrl();int g=app.generations[seat];
        if(!Deck.valid(u)){app.say("Open an HTTPS conversation first");return;}
        String js="(()=>{if(location.href!=="+JSONObject.quote(u)+")return '';const s=window.getSelection()?.toString()||'';"+
            (selection?"return s.slice(0,6000);":"const msg=[...document.querySelectorAll('[data-message-author-role=assistant]')].filter(e=>e.getClientRects().length).pop();return (s||msg?.innerText||document.querySelector('main')?.innerText||document.body?.innerText||'').slice(0,6000);")+"})()";
        w.evaluateJavascript(js,raw->{if(g!=app.generations[seat]||!u.equals(w.getUrl())){app.say("Source page changed");return;}String t=decode(raw).trim();if(t.isEmpty())app.say("Select some conversation text first");else callback.accept(t);});
    }
    void captureTranscript(int seat,Consumer<String> next){
        WebView w=app.views[seat];String u=w.getUrl();int generation=app.generations[seat];
        if(!Deck.valid(u)){app.say("Open an HTTPS page");return;}
        w.evaluateJavascript("(()=>{const root=document.querySelector('main')||document.body;return (root?.innerText||'').slice(0,6000);})()",r->{
            if(generation!=app.generations[seat]||!u.equals(w.getUrl())){app.say("Page changed");return;}
            String t=decode(r).trim();if(t.isEmpty())app.say("No rendered text available");else next.accept(t);
        });
    }
    AlertDialog dialog;
    void menu(){
        String[] items={enabled?"Stop all relays":"Enable native relay","Compose or relay text","Collect response","Review messages ("+pending()+" pending)","Share / export","Connection status","Rotate connection token"};
        new AlertDialog.Builder(app).setTitle("Council Relay").setItems(items,(d,k)->{
            int source=app.active;
            if(k==0){if(enabled){stop();app.disconnect();}else{enabled=true;app.updateStatus();}menu();}
            if(k==1)edit(source,"",null,false);
            if(k==2)capture(source,false,t->edit(source,t,null,true));
            if(k==3)history();if(k==4)app.sharing.menu(source);
            if(k==6){if(app.bridge==null){app.say("No existing connection");return;}app.disconnect();try{app.enableBridge();app.say("New token generated. Pair your client again.");}catch(Exception e){app.bridgeError="Startup failed";app.updateStatus();}return;}
            if(k==5)new AlertDialog.Builder(app).setTitle(app.readiness()).setMessage("Native relay: "+(enabled?"enabled":"stopped")+"\nExternal: "+app.readiness()).setPositiveButton("Close",null).show();
        }).show();
    }
    void edit(int seat,String text,Message parent,boolean capture){
        int sourceGeneration=app.generations[seat];String sourceUrl=app.views[seat].getUrl();
        EditText box=new EditText(app);box.setMinLines(3);box.setMaxLines(10);box.setText(text);box.setHint("Enter or paste message");
        dialog=new AlertDialog.Builder(app).setTitle((capture?"Review capture · ":"Message from ")+Deck.NAMES[seat]).setView(box).setNegativeButton("Cancel",null)
          .setNeutralButton(capture?"Save capture":"Capture page",(d,k)->{if(!capture){capture(seat,false,t->edit(seat,t,parent,false));return;}try{if(sourceGeneration!=app.generations[seat]||!Objects.equals(sourceUrl,app.views[seat].getUrl()))throw new IllegalArgumentException("Source page changed");String t=box.getText().toString().trim();checkText(t);storeCapture(seat,t,parent);app.say("Capture saved in this session");}catch(Exception e){app.say(e.getMessage());}})
          .setPositiveButton("Choose recipients",(d,k)->{String t=box.getText().toString().trim();try{if(sourceGeneration!=app.generations[seat]||!Objects.equals(sourceUrl,app.views[seat].getUrl()))throw new IllegalArgumentException("Source page changed");checkText(t);Message p=capture?storeCapture(seat,t,parent):parent;recipients(seat,t,p);}catch(Exception e){app.say(e.getMessage());}}).show();
    }
    Message storeCapture(int seat,String t,Message parent){if(parent!=null&&parent.status.equals("capture requested")){if(!targetValid(parent))throw new IllegalArgumentException("Request expired");parent.status="reviewed";parent.auth="capture authorized";}room(1);Message m=new Message(t,seat,-1,parent==null?id():parent.thread,parent==null?"":parent.id,app,epoch);m.status="captured";m.auth="capture authorized";book.put(m.id,m);return m;}
    void recipients(int seat,String t,Message parent){
        Set<Integer> dests=new LinkedHashSet<>();new AlertDialog.Builder(app).setTitle("Recipients").setMultiChoiceItems(Deck.NAMES,null,(d,i,v)->{if(v)dests.add(i);else dests.remove(i);}).setNegativeButton("Cancel",null)
          .setPositiveButton("Preview",(d,k)->{try{preview(propose(t,seat,dests,parent));}catch(Exception e){app.say(e.getMessage());}}).show();
    }
    String describe(Message m){return m.meta().optString("source")+" → "+(m.dest<0?"Capture":Deck.NAMES[m.dest]+" ("+host(m.url)+")")+" · "+m.status;}
    void preview(List<Message> group){
        StringBuilder s=new StringBuilder();for(Message m:group)s.append(describe(m)).append("\n");
        s.append("\n").append(group.get(0).text);
        dialog=new AlertDialog.Builder(app).setTitle("Authorize exact draft").setMessage(s.toString()).setNegativeButton("Decline",(d,k)->{for(Message m:group){m.status="declined";m.auth="denied";}app.updateStatus();})
        .setPositiveButton("Insert draft",(d,k)->{for(Message m:group)insert(m);}).show();
    }
    void history(){
        List<Message> list=new ArrayList<>(book.values());Collections.reverse(list);String[] labels=new String[list.size()];for(int i=0;i<labels.length;i++)labels[i]=describe(list.get(i));
        if(list.isEmpty()){app.say("No relay messages in this session");return;}
        new AlertDialog.Builder(app).setTitle("Session messages").setItems(labels,(d,i)->details(list.get(i))).show();
    }
    void details(Message m){
        if(m.status.equals("pending")){preview(Collections.singletonList(m));return;}
        if(m.status.equals("capture requested")){if(!targetValid(m)){m.status="expired";return;}capture(m.dest,false,t->{if(targetValid(m))edit(m.dest,t,m,true);});return;}
        AlertDialog.Builder b=new AlertDialog.Builder(app).setTitle(describe(m)).setMessage(m.text+"\n\n"+m.meta().toString()).setNegativeButton("Close",null);
        if(m.dest<0){
            b.setPositiveButton("Relay capture",(d,k)->recipients(m.source,m.text,m));
            if(enabled&&app.bridge!=null&&app.bridge.confirmed){Bridge session=app.bridge;
                b.setNeutralButton("Release to client",(d,k)->{if(enabled&&app.bridge==session&&session.confirmed){m.releasedTo=session;m.auth="client read authorized";app.say("This capture is available to the paired client");}});
            }
        }
        else{b.setNeutralButton("Collect reply",(d,k)->capture(m.dest,false,t->edit(m.dest,t,m,true)));
            if("inserted".equals(m.status))b.setPositiveButton("Review submission",(d,k)->confirmSubmit(m));
            else if("insert authorized".equals(m.auth)&&targetValid(m))b.setPositiveButton("Copy for manual paste",(d,k)->{
                if(!targetValid(m)){app.say("Destination changed");return;}
                ((android.content.ClipboardManager)app.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Approved relay draft",m.text));
                m.status="copied for manual paste";m.auth="clipboard authorized";app.select(m.dest);app.say("Paste into the chosen conversation");
            });}
        b.show();
    }
    JSONObject tool(String op,JSONObject cmd)throws Exception{
        if(op.equals("council_status"))return status();
        if(!enabled)throw new IllegalArgumentException("Relay stopped");
        if(op.equals("collect_response")&&cmd.has("message_id")){
            Message m=book.get(cmd.getString("message_id"));if(m==null||m.releasedTo!=app.bridge||!"captured".equals(m.status)||m.epoch!=epoch)throw new IllegalArgumentException("Release this capture on phone");
            return Bridge.obj("attribution",m.meta(),"text",m.text);
        }
        if(op.equals("collect_response")){int n=cmd.getInt("blade")-1;if(n<0||n>3)throw new IllegalArgumentException("seat");limit();room(1);
            Message m=new Message("",-1,n,id(),"",app,epoch);m.status="capture requested";book.put(m.id,m);app.updateStatus();return m.meta();}
        Message parent=null;String text;int source=-1;
        if(op.equals("relay_message")){parent=book.get(cmd.getString("message_id"));if(parent==null||parent.epoch!=epoch||!parent.status.equals("captured"))throw new IllegalArgumentException("Choose a reviewed capture");text=parent.text;source=parent.source;}
        else text=cmd.getString("text");
        Set<Integer> to=new LinkedHashSet<>();JSONArray targets=cmd.getJSONArray("destinations");for(int i=0;i<targets.length();i++)to.add(targets.getInt(i)-1);
        JSONArray rows=new JSONArray();for(Message m:propose(text,source,to,parent))rows.put(m.meta());return Bridge.obj("messages",rows,"next","Review on phone");
    }
}

