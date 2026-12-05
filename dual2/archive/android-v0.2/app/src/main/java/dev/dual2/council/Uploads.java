package dev.dual2.council;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.webkit.MimeTypeMap;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import java.util.LinkedHashSet;
import java.util.Locale;

/** One system document request, bound to its originating page and callback. */
final class Uploads {
    final Deck host;
    private ValueCallback<Uri[]> pending;
    private int owner=-1, request=-1, next;
    private String page;
    private boolean multiple;

    Uploads(Deck host,int sequence){this.host=host;next=sequence;}
    int sequence(){return next;}

    WebChromeClient client(final int seat){
        return new WebChromeClient(){
            @Override public boolean onShowFileChooser(WebView w,ValueCallback<Uri[]> result,FileChooserParams params){
                if(pending!=null || !Deck.valid(w.getUrl()) ||
                  (params.getMode()!=FileChooserParams.MODE_OPEN && params.getMode()!=FileChooserParams.MODE_OPEN_MULTIPLE)){
                    result.onReceiveValue(null);return true;
                }
                owner=seat;pending=result;page=w.getUrl();multiple=params.getMode()==FileChooserParams.MODE_OPEN_MULTIPLE;
                request=0x2000+(next++ & 0x3fff);
                Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE);
                LinkedHashSet<String> types=new LinkedHashSet<>();
                for(String entry:params.getAcceptTypes())if(entry!=null)for(String item:entry.split(",")){
                    String type=item.trim().toLowerCase(Locale.ROOT);
                    if(type.startsWith("."))type=MimeTypeMap.getSingleton().getMimeTypeFromExtension(type.substring(1));
                    if(type!=null && type.matches("[a-z0-9*.+-]+/[a-z0-9*.+-]+"))types.add(type);
                }
                pick.setType(types.size()==1?types.iterator().next():"*/*");
                if(types.size()>1)pick.putExtra(Intent.EXTRA_MIME_TYPES,types.toArray(new String[0]));
                pick.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,multiple);
                try{host.startActivityForResult(pick,request);}
                catch(android.content.ActivityNotFoundException e){finish(null);host.say("No document picker is available");}
                return true;
            }
        };
    }
    void cancel(int seat){if(pending!=null&&(seat==-1||seat==owner))finish(null);}
    boolean result(int code,int status,Intent data){
        if(code!=request||pending==null)return false;
        LinkedHashSet<Uri> files=new LinkedHashSet<>();
        if(status==Activity.RESULT_OK && data!=null && page.equals(host.views[owner].getUrl())){
            ClipData clip=data.getClipData();
            if(clip!=null){for(int i=0;i<clip.getItemCount();i++){add(files,clip.getItemAt(i).getUri());if(!multiple&&!files.isEmpty())break;}}
            else add(files,data.getData());
        }
        finish(files.isEmpty()?null:files.toArray(new Uri[0]));return true;
    }
    private void add(LinkedHashSet<Uri> files,Uri uri){
        if(uri!=null && "content".equals(uri.getScheme()) && uri.getAuthority()!=null &&
          host.checkUriPermission(uri,android.os.Process.myPid(),android.os.Process.myUid(),Intent.FLAG_GRANT_READ_URI_PERMISSION)==android.content.pm.PackageManager.PERMISSION_GRANTED)
            files.add(uri);
    }
    private void finish(Uri[] files){
        ValueCallback<Uri[]> callback=pending;pending=null;owner=-1;request=-1;page=null;callback.onReceiveValue(files);
    }
}
