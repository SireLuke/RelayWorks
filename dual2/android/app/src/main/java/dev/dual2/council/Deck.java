package dev.dual2.council;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.view.inputmethod.*;
import android.webkit.*;
import android.widget.*;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;
import java.util.*;
import org.json.*;

public class Deck extends Activity {
    static final String[] NAMES={"ChatGPT","Claude","Meta AI","GitHub"};
    static final String[] HOME={"https://chatgpt.com/","https://claude.ai/","https://www.meta.ai/","https://github.com/"};
    static final String[] COMPASS={"N","E","S","W"};
    final WebView[] views=new WebView[4];
    final LinearLayout[] cards=new LinearLayout[4];
    final Button[] headers=new Button[4], tabs=new Button[4], hinges=new Button[4];
    final boolean[] folded=new boolean[4];
    final boolean[] lastFold=new boolean[4];
    String lastMode="";
    final String[] shared=new String[4];
    final int[] accents={0xff94d524,0xff70b92e,0xffadd04c,0xff509b58};
    final int[] generations=new int[4];
    FrameLayout stage;
    Wheel wheel;
    Button hub, modeButton, agentButton;
    EditText address;
    LinearLayout root;
    int active;
    String layout;
    Relay relay; Sharing sharing; Button relayButton; String bridgeError;
    Bridge bridge;
    Uploads uploads;
    boolean initialized;
    int dp(float v){return Math.round(getResources().getDisplayMetrics().density*v);}
    int shade(int color,float scale){return Color.rgb((int)(Color.red(color)*scale),(int)(Color.green(color)*scale),(int)(Color.blue(color)*scale));}
    void metal(Button b,int accent,boolean selected){
        int c=selected?accent:0xff61705f;
        GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{c,shade(c,.63f),shade(c,.30f),shade(c,.47f)});
        g.setCornerRadius(dp(5));g.setStroke(dp(1),shade(c,.87f));b.setBackgroundTintList(null);b.setBackground(g);b.setTextColor(-1);
    }
    Button button(String label,Runnable action){Button b=new Button(this);b.setText(label);b.setTextSize(12);b.setAllCaps(false);b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(0);b.setMinimumHeight(0);b.setPadding(dp(4),0,dp(4),0);b.setSingleLine();b.setOnClickListener(v->action.run());metal(b,accents[0],false);return b;}
    LinearLayout strip(int height){LinearLayout r=new LinearLayout(this);root.addView(r,-1,dp(height));return r;}
    void flex(LinearLayout row,View v){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-1,1);p.setMargins(dp(1),dp(2),dp(1),dp(2));row.addView(v,p);}
    void say(String text){Toast.makeText(this,text,Toast.LENGTH_SHORT).show();}
    @Override public void onCreate(Bundle b){
        super.onCreate(b); relay=new Relay(this);sharing=new Sharing(this); uploads=new Uploads(this,b==null?0:b.getInt("upload-sequence"));
        getWindow().setStatusBarColor(0xff111b12);
        root=new LinearLayout(this);root.setOrientation(1);root.setPadding(dp(4),0,dp(4),0);root.setBackgroundColor(0xff141c16);setContentView(root);
        if(!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)){
            TextView msg=new TextView(this);msg.setPadding(dp(18),dp(24),dp(18),0);msg.setText("Dual² needs a WebView provider with separate browser profiles. Update Android System WebView or Chrome, then reopen the app.");root.addView(msg);return;
        }
        active=Math.max(0,Math.min(3,getPreferences(0).getInt("active",0)));layout=getPreferences(0).getString("mode","Blades");
        LinearLayout top=strip(46);TextView logo=new TextView(this);logo.setText(" DUAL²");logo.setTextSize(24);logo.setTypeface(Typeface.DEFAULT,Typeface.BOLD);logo.setTextColor(accents[0]);logo.setGravity(Gravity.CENTER_VERTICAL);logo.setTextSize(18);top.addView(logo,dp(65),-1);
        modeButton=button(layout,()->new AlertDialog.Builder(this).setTitle("Layout").setItems(new String[]{"Blades","Quad","Council","Focus"},(d,n)->{layout=new String[]{"Blades","Quad","Council","Focus"}[n];render();}).show());flex(top,modeButton);
        agentButton=button("AI desk",this::agentDialog);flex(top,agentButton);relayButton=button("Relay",relay::menu);flex(top,relayButton);relayButton.setOnLongClickListener(v->{relay.stop();disconnect();say("Global relay stop");return true;});
        LinearLayout nav=strip(45);nav.addView(button("‹",()->{if(views[active].canGoBack())views[active].goBack();}),dp(38),-1);
        address=new EditText(this);address.setSingleLine();address.setTextSize(13);address.setSelectAllOnFocus(true);address.setHint("HTTPS address");address.setContentDescription("Active blade address");
        address.setInputType(17);address.setImeOptions(EditorInfo.IME_ACTION_GO);flex(nav,address);address.setOnEditorActionListener((v,action,event)->{if(action==EditorInfo.IME_ACTION_GO){go();return true;}return false;});nav.addView(button("Go",this::go),dp(42),-1);
        LinearLayout seats=strip(40);
        stage=new FrameLayout(this);root.addView(stage,new LinearLayout.LayoutParams(-1,0,1));wheel=new Wheel();stage.addView(wheel,new FrameLayout.LayoutParams(-1,-1));
        for(int i=0;i<4;i++){final int n=i;accents[i]=getPreferences(0).getInt("color"+i,accents[i]);folded[i]=getPreferences(0).getBoolean("fold"+i,false);
            tabs[i]=button(NAMES[i],()->select(n));tabs[i].setOnLongClickListener(v->{seatOptions(n);return true;});flex(seats,tabs[i]);
            cards[i]=new LinearLayout(this);cards[i].setOrientation(1);cards[i].setPadding(dp(1),dp(1),dp(1),dp(1));stage.addView(cards[i]);
            headers[i]=button(COMPASS[i]+"  "+NAMES[i],()->select(n));cards[i].addView(headers[i],-1,dp(24));
            WebView w=views[i]=new WebView(this);WebViewCompat.setProfile(w,"dual2-seat-"+(i+1));
            w.getSettings().setJavaScriptEnabled(true);w.getSettings().setDomStorageEnabled(true);w.getSettings().setAllowFileAccess(false);w.getSettings().setAllowContentAccess(false);w.getSettings().setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
            w.setWebChromeClient(uploads.client(n));
            w.setWebViewClient(new WebViewClient(){
                @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest req){return !valid(req.getUrl().toString());}
                @Override public void onPageStarted(WebView v,String url,android.graphics.Bitmap icon){uploads.cancel(n);generations[n]++;shared[n]=null;updateStatus();}
                @Override public void doUpdateVisitedHistory(WebView v,String url,boolean reload){if(shared[n]!=null&&!shared[n].equals(url)){shared[n]=null;generations[n]++;}if(n==active&&!address.hasFocus())address.setText(url);}
                @Override public void onPageFinished(WebView v,String url){if(valid(url)){getPreferences(0).edit().putString("url"+n,url).apply();if(active==n&&!address.hasFocus())address.setText(url);}}
            });
            cards[i].addView(w,new LinearLayout.LayoutParams(-1,0,1));String url=getPreferences(0).getString("url"+i,HOME[i]);w.loadUrl(valid(url)?url:HOME[i]);
        }
        for(int i=0;i<4;i++){final int n=i;hinges[i]=button("−",()->{folded[n]=!folded[n];render();});stage.addView(hinges[i]);}
        hub=button("⊕",()->{boolean all=true;for(boolean f:folded)all&=f;Arrays.fill(folded,!all);render();});hub.setContentDescription("Fold or unroll the whole council");stage.addView(hub);
        stage.addOnLayoutChangeListener((v,l,t,r,bt,ol,ot,or,ob)->{if(r-l!=or-ol||bt-t!=ob-ot)stage.post(this::render);});
        initialized=true;render();
    }
    static boolean valid(String value){if(value==null)return false;Uri u=Uri.parse(value);return "https".equalsIgnoreCase(u.getScheme())&&u.getHost()!=null&&!u.getHost().isEmpty()&&u.getUserInfo()==null;}
    void go(){String s=address.getText().toString().trim();if(!s.contains(":"))s="https://"+s;if(!valid(s)){say("Enter an HTTPS address");return;}((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(address.getWindowToken(),0);views[active].requestFocus();navigate(active,s);}
    void navigate(int i,String url){uploads.cancel(i);shared[i]=null;generations[i]++;views[i].loadUrl(url);updateStatus();}
    void select(int i){active=i;folded[i]=false;views[i].requestFocus();render();String url=views[i].getUrl();address.setText(url==null?HOME[i]:url);}
    void place(View v,int x,int y,int w,int h){FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(Math.max(1,w),Math.max(1,h));p.leftMargin=x;p.topMargin=y;v.setLayoutParams(p);}
    void render(){
        if(!initialized)return;
        boolean council=layout.equals("Council"),quad=layout.equals("Quad");
        int w=stage.getWidth(),h=stage.getHeight(),cx=w/2,cy=h/2,g=dp(3),ring=Math.min(dp(47),w/6),band=h/6;
        boolean all=true;for(boolean f:folded)all&=f;
        hub.setText(all?"+":"−");hub.setVisibility(council?View.VISIBLE:View.GONE);place(hub,cx-dp(19),cy-dp(19),dp(38),dp(38));metal(hub,accents[active],true);((GradientDrawable)hub.getBackground()).setCornerRadius(dp(30));
        SharedPreferences.Editor edit=getPreferences(0).edit().putString("mode",layout).putInt("active",active);
        for(int i=0;i<4;i++){int x=0,y=0,width=w,height=h;
            if(quad){
                if(w<dp(520)&&h>w){x=0;y=i*h/4;width=w;height=(i+1)*h/4-y;}
                else{x=(i%2)*w/2;y=(i/2)*h/2;width=((i%2)+1)*w/2-x;height=((i/2)+1)*h/2-y;}
            }
            if(council){if(i%2==0){width=w*2/3;x=(w-width)/2;height=cy-band-g;y=i==0?0:cy+band+g;}else{width=cx-ring;height=band*2;y=cy-band;x=i==1?cx+ring:0;}}
            boolean show=council?!folded[i]:quad||i==active;
            place(cards[i],x+g,y+g,width-2*g,height-2*g);cards[i].setBackgroundColor(shade(accents[i],.55f));
            headers[i].setVisibility(council||(quad&&h>=dp(360))?View.VISIBLE:View.GONE);metal(headers[i],accents[i],i==active);metal(tabs[i],accents[i],i==active);
            int handle=dp(30);double a=(i-1)*Math.PI/2+Math.PI/4;
            int hx=folded[i]?cx+(int)(dp(29)*Math.cos(a)):new int[]{x+width-g,x+g,x+g,x+width-g}[i];
            int hy=folded[i]?cy+(int)(dp(29)*Math.sin(a)):new int[]{y+height-g,y+height-g,y+g,y+g}[i];
            hinges[i].setVisibility(council?View.VISIBLE:View.GONE);hinges[i].setText(folded[i]?COMPASS[i]:"−");hinges[i].setContentDescription((folded[i]?"Unroll ":"Fold ")+NAMES[i]);metal(hinges[i],accents[i],true);((GradientDrawable)hinges[i].getBackground()).setCornerRadius(dp(24));place(hinges[i],Math.max(0,Math.min(w-handle,hx-handle/2)),Math.max(0,Math.min(h-handle,hy-handle/2)),handle,handle);
            final LinearLayout card=cards[i];final int seat=i;
            if(council && "Council".equals(lastMode) && folded[i]!=lastFold[i]){
                card.animate().cancel();
                card.setVisibility(View.VISIBLE);
                float dx=cx-(x+width/2f),dy=cy-(y+height/2f);
                if(!folded[i]){card.setTranslationX(dx);card.setTranslationY(dy);card.setScaleX(.06f);card.setScaleY(.06f);card.setAlpha(.2f);}
                card.animate().translationX(folded[i]?dx:0).translationY(folded[i]?dy:0)
                    .scaleX(folded[i]?.06f:1f).scaleY(folded[i]?.06f:1f).alpha(folded[i]?.2f:1f).setDuration(240)
                    .withEndAction(()->{if(layout.equals("Council")&&folded[seat])card.setVisibility(View.INVISIBLE);}).start();
            }else if(!council||!lastMode.equals(layout)||!folded[i]){
                card.animate().cancel();card.setScaleX(1);card.setScaleY(1);card.setAlpha(1);card.setTranslationX(0);card.setTranslationY(0);card.setVisibility(show?View.VISIBLE:View.INVISIBLE);
            }else if(folded[i]){card.setVisibility(View.INVISIBLE);}
            lastFold[i]=folded[i];edit.putBoolean("fold"+i,folded[i]);
        }
        lastMode=layout;edit.apply();wheel.invalidate();modeButton.setText(layout+" ▾");String url=views[active].getUrl();if(!address.hasFocus())address.setText(url==null?HOME[active]:url);updateStatus();
    }
    class Wheel extends View{
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        Wheel(){super(Deck.this);}
        protected void onDraw(Canvas c){if(!"Council".equals(layout))return;float x=getWidth()/2f,y=getHeight()/2f;
            for(int i=0;i<4;i++){float rx=folded[i]?dp(39):x-2,ry=folded[i]?dp(39):y-2;
                paint.setColor(accents[i]);paint.setAlpha(folded[i]?160:70);c.drawArc(new RectF(x-rx,y-ry,x+rx,y+ry),225+i*90,88,true,paint);}
        }
    }
    void seatOptions(int i){new AlertDialog.Builder(this).setTitle(NAMES[i]).setItems(new String[]{"Change color","Open in browser","Reload","Forward","Save palette","Apply saved palette","Dual² Share","Theme presets"},(d,k)->{
        if(k==0){EditText e=new EditText(this);e.setSingleLine(true);e.setText(String.format(Locale.ROOT,"#%06X",accents[i]&0xffffff));new AlertDialog.Builder(this).setTitle("Blade color").setView(e).setPositiveButton("Save",(v,b)->{String s=e.getText().toString().trim();if(s.matches("#[0-9a-fA-F]{6}")){accents[i]=Color.parseColor(s);getPreferences(0).edit().putInt("color"+i,accents[i]).apply();render();}else say("Use #RRGGBB");}).setNegativeButton("Cancel",null).show();}
        if(k==1&&valid(views[i].getUrl()))try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(views[i].getUrl())));}catch(ActivityNotFoundException ex){say("No external browser");}
        if(k==2)views[i].reload();
        if(k==3&&views[i].canGoForward())views[i].goForward();
        if(k==4||k==5)palette(k==4);if(k==6)sharing.menu(i);if(k==7)themes();}).show();}
    void themes(){
        final int[][] colors={{0xff94d524,0xff70b92e,0xffadd04c,0xff509b58},{0xffcfdbca,0xffa2d640,0xffe2e8e0,0xff8d9b88},{0xff49439c,0xff8858bd,0xff3ab9c9,0xff7363be},{0xff555d63,0xff434b50,0xff727e83,0xff545c5d}};
        new AlertDialog.Builder(this).setTitle("Blade palette").setItems(new String[]{"OG Xbox","360 Blades","Quantum","Obsidian"},(d,k)->{
            SharedPreferences.Editor e=getPreferences(0).edit();for(int i=0;i<4;i++){accents[i]=colors[k][i];e.putInt("color"+i,accents[i]);}e.apply();render();
        }).show();
    }
    void palette(boolean save){
        SharedPreferences prefs=getSharedPreferences("palettes",0);
        if(save){
            EditText name=new EditText(this);name.setSingleLine();name.setHint("Palette name");
            new AlertDialog.Builder(this).setTitle("Save four blade colors").setView(name).setNegativeButton("Cancel",null).setPositiveButton("Save",(d,k)->{
                String key=name.getText().toString().trim();
                if(key.isEmpty()||key.length()>48){say("Use a name of 1–48 characters");return;}
                JSONArray colors=new JSONArray();for(int c:accents)colors.put(c);
                Runnable store=()->prefs.edit().putString(key,colors.toString()).apply();
                if(prefs.contains(key))new AlertDialog.Builder(this).setMessage("Replace "+key+"?").setPositiveButton("Replace",(v,b)->store.run()).setNegativeButton("Cancel",null).show();else store.run();
            }).show();
        }else{
            String[] keys=prefs.getAll().keySet().toArray(new String[0]);Arrays.sort(keys);
            if(keys.length==0){say("Save a palette first");return;}
            new AlertDialog.Builder(this).setTitle("Apply palette").setItems(keys,(d,k)->{
                try{JSONArray colors=new JSONArray(prefs.getString(keys[k],"[]"));SharedPreferences.Editor tx=getPreferences(0).edit();
                    for(int i=0;i<4;i++){accents[i]=colors.getInt(i);tx.putInt("color"+i,accents[i]);}tx.apply();render();
                }catch(JSONException ignored){say("Palette unavailable");}
            }).show();
        }
    }
    String readiness(){return bridgeError!=null?"Error":bridge==null?"Offline":bridge.readiness();}
    void updateStatus(){if(agentButton!=null){String r=readiness();agentButton.setText(r.equals("Offline")?"AI desk":r.equals("Connection generated")?"Generated":r.equals("Transport connected")?"Connected":r);agentButton.setContentDescription("AI desk: "+r);}
        if(relayButton!=null){int p=relay.pending();relayButton.setText(p==0?"Relay":"Relay ("+p+")");relayButton.setContentDescription("Council Relay. Hold for global stop.");}
    }
    void disconnect(){Bridge old=bridge;bridge=null;if(old!=null)relay.stop();Arrays.fill(shared,null);updateStatus();if(old!=null)new Thread(old::stop).start();}
    void enableBridge() throws java.io.IOException {bridgeError=null;Bridge fresh=new Bridge(this);fresh.start(5000,false);bridge=fresh;updateStatus();}
    void agentDialog(){
        if(bridge==null){new AlertDialog.Builder(this).setTitle("Local AI council").setMessage("Connect a local agent to operate four seats. Page text is shared only for pages you select. Access lasts until Disconnect or the deck closes.")
            .setPositiveButton("Enable",(d,k)->{try{enableBridge();agentDialog();}catch(Exception e){disconnect();bridgeError="Startup failed";updateStatus();say("Could not start local bridge");}}).setNegativeButton("Cancel",null).show();return;}
        String[] names=new String[4];boolean[] selected=new boolean[4];for(int i=0;i<4;i++){String u=views[i].getUrl();names[i]=NAMES[i]+" · "+(valid(u)?Uri.parse(u).getHost():"loading");selected[i]=u!=null&&u.equals(shared[i]);}
        new AlertDialog.Builder(this).setTitle(readiness()+" · Share pages").setMultiChoiceItems(names,selected,(d,i,allow)->{String u=views[i].getUrl();generations[i]++;shared[i]=allow&&valid(u)?u:null;})
            .setPositiveButton("Copy connection",(d,k)->{if(bridge!=null){android.content.ClipboardManager clip=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);ClipData data=ClipData.newPlainText("Dual² local agent",bridge.connection());android.os.PersistableBundle extra=new android.os.PersistableBundle();extra.putBoolean("android.content.extra.IS_SENSITIVE",true);data.getDescription().setExtras(extra);clip.setPrimaryClip(data);say("Local agent connection copied");}})
            .setNeutralButton("Disconnect",(d,k)->disconnect()).setNegativeButton("Done",null).show();
    }

    final Handler statusClock=new Handler(Looper.getMainLooper());
    final Runnable refreshConnection=new Runnable(){public void run(){updateStatus();statusClock.postDelayed(this,5000);}};
    @Override protected void onResume(){super.onResume();statusClock.post(refreshConnection);}
    @Override protected void onPause(){statusClock.removeCallbacks(refreshConnection);super.onPause();}
    @Override public void onActionModeStarted(ActionMode mode){
        super.onActionModeStarted(mode);
        if(!initialized||address.hasFocus())return;
        int index=active;
        for(int n=0;n<4;n++)if(views[n].hasFocus()){index=n;break;}
        final int source=index;
        mode.getMenu().add("Dual² Relay").setOnMenuItemClickListener(item->{relay.capture(source,true,t->{mode.finish();relay.edit(source,t,null,false);});return true;});
        mode.getMenu().add("Dual² Share").setOnMenuItemClickListener(item->{relay.capture(source,true,t->{mode.finish();sharing.preview(source,t,false);});return true;});
    }
    @Override public void onBackPressed(){if(initialized&&views[active].canGoBack())views[active].goBack();else super.onBackPressed();}
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);out.putInt("upload-sequence",uploads.sequence());}
    @Override protected void onActivityResult(int code,int result,Intent data){if(!sharing.result(code,result,data)&&!uploads.result(code,result,data))super.onActivityResult(code,result,data);}
    @Override protected void onDestroy(){uploads.cancel(-1);relay.stop();disconnect();for(WebView w:views)if(w!=null){((ViewGroup)w.getParent()).removeView(w);w.destroy();}super.onDestroy();}
}




