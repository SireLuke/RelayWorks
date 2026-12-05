package dev.dual2.council;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.webkit.WebView;
import android.widget.EditText;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

final class Sharing {
    static final int SAVE=0x7110;
    final Deck app;
    String export; AlertDialog dialog;
    Sharing(Deck app){this.app=app;}
    void menu(int seat){
        String[] choices={"Copy selected text","Share current page URL","Share or export conversation text","Relay selected text","Inspect page sharing support"};
        new AlertDialog.Builder(app).setTitle("Dual² Share · "+Deck.NAMES[seat]).setItems(choices,(d,k)->{
            if(k==0||k==3)app.relay.capture(seat,true,t->{if(k==3)app.relay.edit(seat,t,null,false);else preview(seat,t,true);});
            if(k==1){
                String url=app.views[seat].getUrl();if(!Deck.valid(url)){app.say("No HTTPS page available");return;}
                String clean=Uri.parse(url).buildUpon().clearQuery().fragment(null).build().toString();
                new AlertDialog.Builder(app).setTitle("Share this page address?").setMessage(clean+"\n\nA private conversation may require the same account. Use the provider’s Share command to publish a share link.")
                .setNegativeButton("Cancel",null).setPositiveButton("Choose app",(v,i)->send(clean)).show();
            }
            if(k==2)app.relay.captureTranscript(seat,t->preview(seat,t,false));
            if(k==4)app.views[seat].evaluateJavascript("JSON.stringify({webShare:typeof navigator.share==='function',clipboard:!!navigator.clipboard,secureContext:window.isSecureContext})",raw->
                new AlertDialog.Builder(app).setTitle("Page capabilities").setMessage(Relay.decode(raw)+"\nAndroid Sharesheet available via Dual² Share.").setPositiveButton("Close",null).show());
        }).show();
    }
    void send(String text){Intent i=new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,text);app.startActivity(Intent.createChooser(i,"Share with"));}
    void preview(int seat,String text,boolean copy){
        EditText box=new EditText(app);box.setText(text);box.setMaxLines(12);
        dialog=new AlertDialog.Builder(app).setTitle(copy?"Review selected text":"Review transcript excerpt").setView(box).setNegativeButton("Cancel",null)
          .setPositiveButton(copy?"Copy":"Choose output",(d,k)->{
              String t=box.getText().toString().trim();try{app.relay.checkText(t);}catch(Exception e){app.say(e.getMessage());return;}
              if(copy){((android.content.ClipboardManager)app.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Dual² selection",t));return;}
              dialog=new AlertDialog.Builder(app).setTitle("Export reviewed text").setItems(new String[]{"Android Sharesheet","TXT","Markdown","JSON"},(v,n)->{
                  if(n==0){send(t);return;}String ext=new String[]{"","txt","md","json"}[n];String name=Deck.NAMES[seat];
                  export=n==3?Bridge.obj("source_blade",name,"timestamp_ms",System.currentTimeMillis(),"text",t).toString():n==2?"# "+name+"\n\n"+t:t;
                  Intent file=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(n==3?"application/json":n==2?"text/markdown":"text/plain").putExtra(Intent.EXTRA_TITLE,"Dual2-"+name+"."+ext);
                  try{app.startActivityForResult(file,SAVE);}catch(ActivityNotFoundException e){export=null;app.say("No document provider");}
              }).show();
          }).show();
    }
    boolean result(int code,int status,Intent data){
        if(code!=SAVE)return false;String body=export;export=null;
        if(status==Activity.RESULT_OK&&body!=null&&data!=null&&data.getData()!=null&&"content".equals(data.getData().getScheme())){
            Uri uri=data.getData();new Thread(()->{try(OutputStream out=app.getContentResolver().openOutputStream(uri,"wt")){
                if(out==null)throw new java.io.IOException();out.write(body.getBytes(StandardCharsets.UTF_8));app.runOnUiThread(()->app.say("Transcript saved"));
            }catch(Exception e){app.runOnUiThread(()->app.say("Export failed"));}}).start();
        }return true;
    }
}

