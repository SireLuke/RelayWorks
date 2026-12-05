package dev.dual2.council;

import android.app.*;
import android.content.*;
import android.os.Bundle;
import android.webkit.*;
import androidx.webkit.WebViewCompat;
import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import org.json.*;

/** Runs only on a dedicated test installation. The two phases use one HTTPS origin. */
public class Probe extends Instrumentation {
    Deck deck;
    String phase;
    static final String ORIGIN="https://council-fixture.invalid/";
    @Override public void onCreate(Bundle args){super.onCreate(args);phase=args.getString("phase","write");start();}
    void check(boolean condition,String msg){if(!condition)throw new AssertionError(msg);}
    <T> T ui(Callable<T> c)throws Exception{FutureTask<T> f=new FutureTask<>(c);runOnMainSync(f);return f.get(5,TimeUnit.SECONDS);}
    String eval(int i,String script)throws Exception{CompletableFuture<String> f=new CompletableFuture<>();ui(()->{deck.views[i].evaluateJavascript(script,f::complete);return null;});return f.get(8,TimeUnit.SECONDS);}
    String http(String action, String key)throws Exception{
        try(Socket sock=new Socket("127.0.0.1",deck.bridge.getListeningPort())){
            sock.setSoTimeout(8000);byte[] body=action.getBytes(StandardCharsets.UTF_8);
            String header="POST /v1 HTTP/1.1\r\nHost: 127.0.0.1:"+deck.bridge.getListeningPort()+"\r\nAuthorization: Bearer "+key+"\r\nConnection: close\r\nContent-Type: application/json\r\nContent-Length: "+body.length+"\r\n\r\n";
            sock.getOutputStream().write(header.getBytes(StandardCharsets.US_ASCII));sock.getOutputStream().write(body);
            ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[2048];for(int n;(n=sock.getInputStream().read(buf))!=-1;)out.write(buf,0,n);
            return out.toString("UTF-8");
        }
    }
    JSONObject request(String cmd,String token)throws Exception{String reply=http(cmd,token);check(reply.startsWith("HTTP/1.1 200"),reply);return new JSONObject(reply.substring(reply.indexOf("\r\n\r\n")+4));}
    void tapFile(int seat,String phaseName)throws Exception{
        ui(()->{deck.layout="Blades";deck.select(seat);return null;});waitForIdleSync();Thread.sleep(250);
        int[] pos=ui(()->{int[] xy=new int[2];deck.views[seat].getLocationOnScreen(xy);xy[0]+=deck.views[seat].getWidth()/2;xy[1]+=deck.views[seat].getHeight()/2;return xy;});
        File ack=new File(getTargetContext().getFilesDir(),"picker-ack-"+phaseName);ack.delete();
        mark(phaseName+":"+pos[0]+":"+pos[1]);
        for(int i=0;i<750&&!ack.exists();i++)Thread.sleep(100);
        check(ack.exists(),"picker UI driver timeout: "+phaseName);ack.delete();
    }
    void mark(String name)throws Exception{getTargetContext().openFileOutput("upload-stage",0).close();try(FileOutputStream f=getTargetContext().openFileOutput("upload-stage",0)){f.write(name.getBytes(StandardCharsets.US_ASCII));}}
    void expectText(int seat,String wanted)throws Exception{
        for(int i=0;i<280;i++){if(eval(seat,"window.got").equals("\""+wanted+"\""))return;Thread.sleep(150);}throw new AssertionError("Timed out waiting for "+wanted);
    }
    void uploads()throws Exception{
        tapFile(1,"cancel");
        long deadline=System.currentTimeMillis()+30000;
        while(!deck.hasWindowFocus()&&System.currentTimeMillis()<deadline)Thread.sleep(100);
        Thread.sleep(400);check(eval(1,"f.files.length").equals("0"),"cancel left a file");
        tapFile(1,"single");expectText(1,"alpha");
        for(int i:new int[]{0,2,3})check(eval(i,"f.files.length").equals("0"),"single file leaked to another seat");
        eval(2,"f.multiple=true");tapFile(2,"multiple");expectText(2,"alpha|beta");
        check(eval(0,"f.files.length").equals("0")&&eval(3,"f.files.length").equals("0"),"multi-file leak");
        check(eval(1,"window.got").equals("\"alpha\""),"previous attachment changed");
    }
    static final String FORM="<form onsubmit=\"event.preventDefault();document.querySelector('article').textContent='Seat reply: '+this.querySelector('textarea').value;this.reset();window.deliveries=(window.deliveries||0)+1\"><textarea></textarea><button type=submit aria-label='Send message'>Send</button></form><article data-message-author-role=assistant></article>";
    void awaitStatus(Relay.Message m,String status)throws Exception{for(int i=0;i<80;i++){if(ui(()->m.status).equals(status))return;Thread.sleep(55);}throw new AssertionError("Expected "+status+" got "+ui(()->m.status));}
    Relay.Message collect(int seat,Relay.Message parent)throws Exception{
        CompletableFuture<String> text=new CompletableFuture<>();
        ui(()->{deck.relay.capture(seat,false,text::complete);return null;});
        String result=text.get(4,TimeUnit.SECONDS);
        ui(()->{deck.relay.edit(seat,result,parent,true);deck.relay.dialog.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();return null;}); waitForIdleSync();return ui(()->{Relay.Message last=null;for(Relay.Message m:deck.relay.book.values())if(m.status.equals("captured")&&m.source==seat)last=m;check(last!=null,"capture not saved");return last;});
    }
    Relay.Message deliver(Relay.Message parent,int target)throws Exception{
        Relay r=deck.relay;
        Relay.Message m=ui(()->r.propose(parent.text,parent.source,java.util.Collections.singleton(target),parent).get(0));
        check(eval(target,"document.querySelector('textarea').value").equals("\"\""),"pending mutated composer");
        ui(()->{r.preview(java.util.Collections.singletonList(m));r.dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();return null;});
        awaitStatus(m,"inserted");check(!eval(target,"document.querySelector('textarea').value").equals("\"\""),"draft missing");
        ui(()->{r.confirmSubmit(m);r.dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();return null;});
        awaitStatus(m,"submit requested");return m;
    }
    String relayTests()throws Exception{
        Relay r=deck.relay;ui(()->{r.enabled=true;deck.layout="Quad";deck.render();return null;});
        check(ui(()->deck.cards[0].getWidth()==deck.cards[1].getWidth()&&deck.cards[1].getTop()>=deck.cards[0].getBottom()),"compact quad bounds");
        String capabilities=eval(0,"JSON.stringify({webShare:typeof navigator.share==='function',clipboard:!!navigator.clipboard,secure:window.isSecureContext})");
        eval(0,"document.querySelector('textarea').value='Compare the two fixtures';document.querySelector('button').click()");
        Relay.Message first=collect(0,null);check(first.text.equals("Seat reply: Compare the two fixtures"),"first capture");
        Relay.Message sent=deliver(first,2);check(eval(2,"window.deliveries").equals("1"),"fixture destination did not receive");
        Relay.Message reply=collect(2,sent);check(reply.thread.equals(first.thread)&&reply.parent.equals(sent.id),"broken provenance");
        Relay.Message back=deliver(reply,0);check(eval(0,"window.deliveries").equals("2")&&back.thread.equals(first.thread),"return delivery");
        ui(()->{try{r.propose(reply.text,2,java.util.Collections.singleton(0),reply);throw new AssertionError("duplicate allowed");}catch(IllegalArgumentException good){}
            Relay.Message changed=r.propose("page change",0,java.util.Collections.singleton(1),first).get(0);
            deck.generations[1]++;r.insert(changed);check(changed.status.equals("expired"),"changed page accepted");
            Relay.Message stopped=r.propose("stop test",0,java.util.Collections.singleton(3),first).get(0);
            r.stop();r.insert(stopped);check(stopped.status.equals("stopped"),"stop failed");
            deck.enableBridge();return null;});
        check(ui(deck::readiness).equals("Connection generated"),"false ready");
        String token=deck.bridge.secret,nonce=request("{\"action\":\"pair_client\"}",token).getString("challenge");
        check(ui(deck::readiness).equals("Client paired"),"pair state");
        request(Bridge.obj("action","confirm_transport","challenge",nonce).toString(),token);
        check(ui(deck::readiness).equals("Transport connected"),"transport state");
        ui(()->{r.enabled=true;return null;});request("{\"action\":\"relay_probe\"}",token);
        check(ui(deck::readiness).equals("Relay ready"),"probe state");
        check(!http(Bridge.obj("action","send_message","text",token,"destinations",new JSONArray("[1]")).toString(),token).startsWith("HTTP/1.1 200"),"token in proposal");
        JSONObject multi=request("{\"action\":\"council_broadcast\",\"text\":\"A review only\",\"destinations\":[1,3]}",token);
        check(multi.getJSONArray("messages").length()==2,"broadcast cardinality");
        ui(()->{int refused=0;for(int i=0;i<15;i++){try{r.propose("limit "+i,0,java.util.Collections.singleton(1),null);}catch(IllegalArgumentException e){refused++;}}check(refused>0,"rate limit");deck.disconnect();return null;});
        return "PASS local fixture | 1 send, 2 capture, 3 authorize, 4 receive, 5 collect, 6 authorized return | attribution, duplicate, rate, page binding, stop, token filtering, handshake | "+capabilities;
    }
    void shareTest()throws Exception{
        eval(0,"(()=>{const r=document.createRange();r.selectNodeContents(document.querySelector('main'));getSelection().removeAllRanges();getSelection().addRange(r)})()");
        CompletableFuture<String> selected=new CompletableFuture<>();ui(()->{deck.relay.capture(0,true,selected::complete);return null;});
        check(selected.get(4,TimeUnit.SECONDS).equals("Evidence seat 1"),"selection missing");
        ui(()->{deck.sharing.preview(0,"Evidence seat 1",true);deck.sharing.dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();return null;});waitForIdleSync();
        check(ui(()->((android.content.ClipboardManager)deck.getSystemService(Context.CLIPBOARD_SERVICE)).getPrimaryClip().getItemAt(0).getText().toString()).equals("Evidence seat 1"),"clipboard");
        for(int n=1;n<=3;n++){final int format=n;
            ui(()->{deck.sharing.preview(0,"Evidence seat 1",false);deck.sharing.dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();return null;});waitForIdleSync();
            ui(()->{android.widget.ListView l=deck.sharing.dialog.getListView();l.performItemClick(l.getChildAt(format),format,format);return null;});
            mark("export-"+n);
            long end=System.currentTimeMillis()+40000;
            while(System.currentTimeMillis()<end&&ui(()->deck.sharing.export!=null))Thread.sleep(100);
            check(ui(()->deck.sharing.export==null),"save timeout");
        }
    }
    @Override public void onStart(){
        Bundle result=new Bundle();
        try{
            Context ctx=getTargetContext();
            SharedPreferences.Editor prefs=ctx.getSharedPreferences("Deck",0).edit();for(int i=0;i<4;i++)prefs.putString("url"+i,ORIGIN);prefs.commit();
            Intent intent=new Intent(ctx,Deck.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            deck=(Deck)startActivitySync(intent);check(deck.initialized,"multi-profile provider unavailable");
            ui(()->{for(int i=0;i<4;i++){final int seat=i; WebView view=deck.views[i]; WebViewClient original=view.getWebViewClient();view.stopLoading();
                view.setWebViewClient(new WebViewClient(){
                    public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest req){
                        return new WebResourceResponse("text/html","UTF-8",new ByteArrayInputStream(("<main>Evidence seat "+(seat+1)+"</main>"+(phase.equals("relay")?FORM:"")+(phase.equals("uploads")?"<input id=f type=file accept=text/plain style=\"position:fixed;inset:0;width:100%;height:100%\" onchange=\"Promise.all(Array.from(this.files,f=>f.text())).then(a=>window.got=a.sort().join(\u0027|\u0027))\">":"")).getBytes(StandardCharsets.UTF_8)));
                    }
                    public void onPageStarted(WebView v,String url,android.graphics.Bitmap icon){original.onPageStarted(v,url,icon);}
                    public void onPageFinished(WebView v,String url){original.onPageFinished(v,url);}
                });view.loadUrl(ORIGIN+"seat/"+i);}return null;});
            for(int i=0;i<4;i++){int n=i;boolean loaded=false;for(int j=0;j<35;j++){if(eval(n,"document.body?.innerText").contains("Evidence seat "+(n+1))){loaded=true;break;}Thread.sleep(150);}check(loaded,"local fixture "+i);}
            if(phase.equals("share")){shareTest();result.putString("summary","PASS selection copy and three system export pickers");finish(Activity.RESULT_OK,result);return;}
            if(phase.equals("relay")){result.putString("summary",relayTests());finish(Activity.RESULT_OK,result);return;}
            if(phase.equals("uploads")){uploads();result.putString("summary","PASS uploads | canceled picker, one file and two files read via browser File API; seat boundaries intact");finish(Activity.RESULT_OK,result);return;}
            if(phase.equals("write")){eval(0,"document.cookie='dual2_test=one; Max-Age=86400; Path=/; Secure';");ui(()->{WebViewCompat.getProfile(deck.views[0]).getCookieManager().flush();return null;});}
            for(int i=0;i<4;i++)check(eval(i,"document.cookie").contains("dual2_test=one")==(i==0),"cookie seat "+i);
            for(int i=0;i<4;i++)eval(i,"window.marker="+(40+i));
            ui(()->{for(String layout:new String[]{"Council","Quad","Blades","Council"}){deck.layout=layout;deck.render();}deck.hub.performClick();deck.hub.performClick();deck.enableBridge();return null;});
            for(int i=0;i<4;i++)check(eval(i,"window.marker").equals(""+(40+i)),"recreated page");
            String token=deck.bridge.secret;
            check(http("{\"action\":\"get_state\"}","").startsWith("HTTP/1.1 401"),"missing token");
            check(request("{\"action\":\"get_state\"}",token).getJSONArray("blades").length()==4,"state");
            String read="{\"action\":\"read_council\"}";
            JSONArray closed=request(read,token).getJSONArray("blades");for(int i=0;i<4;i++)check(!closed.getJSONObject(i).has("text"),"default disclosure");
            ui(()->{for(int i=0;i<4;i++)deck.shared[i]=deck.views[i].getUrl();return null;});
            JSONArray rows=request(read,token).getJSONArray("blades");check(rows.getJSONObject(0).has("text"),"fixture response "+rows+"; native/eval "+ui(()->deck.views[0].getUrl())+" "+eval(0,"JSON.stringify({url:location.href,text:document.body.innerText})"));for(int i=0;i<4;i++)check(rows.getJSONObject(i).getString("text").contains("Evidence seat "+(i+1)),"batched read seat "+i);
            if(phase.equals("agent")){ui(()->{deck.relay.enabled=true;return null;});
                try(FileOutputStream f=ctx.openFileOutput("fixture-connection.json",Context.MODE_PRIVATE)){f.write(deck.bridge.connection().getBytes(StandardCharsets.UTF_8));}
                File done=new File(ctx.getFilesDir(),"fixture-done");for(int i=0;i<900&&!done.isFile();i++)Thread.sleep(100);
                check(done.isFile(),"desktop client timeout");done.delete();ctx.deleteFile("fixture-connection.json");
            }
            request("{\"action\":\"activate_blade\",\"blade\":3}",token);check(request("{\"action\":\"get_state\"}",token).getInt("active_blade")==3,"active blade");check(ui(()->deck.address.getText().toString()).endsWith("/seat/2"),"address follows selected seat");
            ui(()->{deck.navigate(2,ORIGIN+"next");return null;});
            check(!request(read,token).getJSONArray("blades").getJSONObject(2).has("text"),"navigation revoked sharing");
            ui(()->{deck.disconnect();deck.enableBridge();return null;});check(http(read,token).startsWith("HTTP/1.1 401"),"stale token");
            result.putString("summary","PASS "+phase+" | four isolated same-origin seats, retained JS, batched read, permission reset, stale token rejected");
            finish(Activity.RESULT_OK,result);
        }catch(Throwable e){result.putString("failure",android.util.Log.getStackTraceString(e));finish(Activity.RESULT_CANCELED,result);}
    }
}








