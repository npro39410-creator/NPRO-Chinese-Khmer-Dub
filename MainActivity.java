package com.npro.zhkhdub;
import android.app.*;import android.content.*;import android.content.res.*;import android.database.Cursor;import android.graphics.*;
import android.graphics.drawable.*;import android.media.*;import android.net.Uri;import android.os.*;
import android.provider.*;import android.speech.tts.*;import android.speech.*;import android.view.*;import android.widget.*;
import org.json.*;import java.io.*;import java.net.*;import java.nio.charset.StandardCharsets;import java.util.*;

public class MainActivity extends Activity {
 static final int BG=0xFF0B0D14,PANEL=0xFF141924,PANEL2=0xFF1D2230,LINE=0xFF2A3040,RED=0xFFFF3B53,RED2=0xFFE0283E,TXT=0xFFF4F6F8,MUT=0xFF8E9AA8,GREEN=0xFF10B981;
 SharedPreferences prefs; TextView status,readyPill,fileTxt,progressTxt,logTxt,historyTxt,step1,step2,step3;
 EditText zhText,kmText; VideoView video; View playOverlay,coverBox; TextView subOverlay,wmOverlay; FrameLayout videoFrame,videoBox; int videoW=16,videoH=9;
 LinearLayout pisethCard,sreymomCard,overlayBar; TextView overlayHint; View overlayHandle; Switch soundSw,vibrateSw; UpdateManager updateMgr; EditText updateUrlEdit;
 // Live-preview overlay editor: normalized x,y,w,h (exact % of video) shared preview=export.
 static final int OV_COVER=0,OV_SUB=1,OV_WM=2;
 float[][] ovGeom={{.04f,.84f,.92f,.13f},{.04f,.66f,.92f,.16f},{.03f,.025f,.45f,.07f}};
 boolean[] ovVisible={true,false,true}; int ovSelected=-1;
 String ovSubText="សួស្តីបង! នេះជាអក្សររត់ខ្មែរ",ovWmText="ពិភពរឿងភាគថ្មីៗ";
 float ovSubSize=4.5f,ovWmSize=3.5f; int ovSubColor=Color.WHITE,ovWmColor=Color.WHITE,ovCoverColor=0xF2111111;
 boolean doneAlertPlayed=false,errorAlertPlayed=false; Button naturalBtn,balancedBtn,smoothBtn,balancedRenderBtn,qualityBtn; boolean naturalVoice=true; int renderMode=0; Switch sfxSw,coverSw,subSw; ProgressBar bar; Button oneClick,dlBtn;
 Uri videoUri; String videoName=""; boolean sreymom=false,working=false,asrConsent=false;String lastLogMsg="";long lastLogAt=0; volatile boolean cancelFlag=false; File lastOut=null; SpeechRecognizer recognizer;
 TextToSpeech tts; boolean ttsReady=false; Handler handler=new Handler(Looper.getMainLooper());
 int dp(int v){return (int)(v*getResources().getDisplayMetrics().density);}
 GradientDrawable gd(int c,int r,int stroke){GradientDrawable g=new GradientDrawable();g.setColor(c);g.setCornerRadius(dp(r));if(stroke!=0)g.setStroke(dp(1),stroke);return g;}
 GradientDrawable grad(){GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,new int[]{RED,RED2});g.setCornerRadius(dp(18));return g;}
 TextView tv(String s,int sz,int c,boolean b){TextView t=new TextView(this);t.setText(s);t.setTextSize(sz);t.setTextColor(c);if(b)t.setTypeface(Typeface.DEFAULT_BOLD);return t;}
 LinearLayout.LayoutParams lp(int w,int h,int mt,int mb){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(w,h>0?dp(h):h);p.setMargins(0,dp(mt),0,dp(mb));return p;} // h is dp (was raw px: buttons clipped on phone)
 Button bigBtn(String s,boolean red){Button b=new Button(this);b.setText(s);b.setTextSize(17);b.setTypeface(Typeface.DEFAULT_BOLD);b.setTextColor(Color.WHITE);b.setAllCaps(false);b.setGravity(Gravity.CENTER);b.setIncludeFontPadding(false);b.setMinHeight(dp(56));b.setPadding(dp(12),dp(10),dp(12),dp(10));b.setBackground(red?grad():gd(PANEL2,18,LINE));b.setLayoutParams(lp(-1,64,6,6));return b;}
 LinearLayout card(LinearLayout root){LinearLayout c=new LinearLayout(this);c.setOrientation(LinearLayout.VERTICAL);c.setBackground(gd(PANEL,18,LINE));c.setPadding(dp(16),dp(14),dp(16),dp(14));c.setLayoutParams(lp(-1,-2,7,7));root.addView(c);return c;}
 void ui(Runnable r){runOnUiThread(r);}
 void toast(String s){ui(()->Toast.makeText(this,s,Toast.LENGTH_LONG).show());}
 void setReady(String s,int c){ui(()->{readyPill.setText("● "+s);readyPill.setTextColor(c);});}
 synchronized void log(String raw){final String s=shortErr(raw);long now=System.currentTimeMillis();if(s.equals(lastLogMsg)&&now-lastLogAt<4000)return;lastLogMsg=s;lastLogAt=now;ui(()->{if(logTxt==null)return;String old=logTxt.getText().toString();String next=(old+"\n"+s).trim();if(next.length()>6000)next=next.substring(next.length()-6000);logTxt.setText(next);});}
 long lastUiProgressAt=0;int lastUiPct=-1;
 void showProgress(int pct,String msg){long now=System.currentTimeMillis();
  if(pct<100&&pct==lastUiPct&&now-lastUiProgressAt<250)return;
  if(pct<100&&now-lastUiProgressAt<180&&Math.abs(pct-lastUiPct)<2)return;
  lastUiProgressAt=now;lastUiPct=pct;String m=shortErr(msg);
  ui(()->{if(bar!=null)bar.setProgress(pct);if(progressTxt!=null)progressTxt.setText("Progress: "+pct+"%  "+m);if(status!=null)status.setText(m);});}
 void setStep(int n){ui(()->{TextView[] a={step1,step2,step3};for(int i=0;i<3;i++){a[i].setBackground(i<n?gd(GREEN,24,0):i==n?grad():gd(PANEL2,24,LINE));a[i].setTextColor(i<=n?Color.WHITE:MUT);}});}
 static String shortErr(Object e){String m=e==null?"unknown error":String.valueOf(e instanceof Exception?((Exception)e).getMessage():e);
  if(m==null||m.trim().isEmpty())m="unknown error";
  String low=m.toLowerCase(Locale.US);
  if(low.contains("<!doctype")||low.contains("<html")||low.contains("captcha"))return "Translate service blocked (captcha/rate-limit) — retry in a minute bro.";
  m=m.replaceAll("<[^>]+>"," ").replaceAll("\s+"," ").trim();
  if(m.length()>180)m=m.substring(0,177)+"…";return m;}
 void clearError(String msg){ui(()->{if(status!=null)status.setText(msg);});setReady(working?"WORKING":"READY",working?RED:GREEN);}
 void updatePreviewGeometry(){if(videoFrame==null||videoBox==null)return;videoFrame.post(()->{
  int availW=videoFrame.getWidth();if(availW<=0)return;
  int maxH=dp(380);int w=availW;int h=(int)((long)w*videoH/Math.max(1,videoW));
  if(h>maxH){h=maxH;w=(int)((long)h*videoW/Math.max(1,videoH));}
  if(h<dp(150)){h=dp(150);w=Math.min(availW,(int)((long)h*videoW/Math.max(1,videoH)));}
  LinearLayout.LayoutParams fp=(LinearLayout.LayoutParams)videoFrame.getLayoutParams();fp.height=h;videoFrame.setLayoutParams(fp);
  FrameLayout.LayoutParams bp=new FrameLayout.LayoutParams(w,h);bp.gravity=Gravity.CENTER;videoBox.setLayoutParams(bp);
  applyOverlayGeometry(w,h);
 });}


 void loadOverlayPrefs(){
  String[] keys={"cover","sub","wm"};
  float[][] def={{.04f,.84f,.92f,.13f},{.04f,.66f,.92f,.16f},{.03f,.025f,.45f,.07f}};
  for(int i=0;i<3;i++)for(int j=0;j<4;j++)ovGeom[i][j]=prefs.getFloat("ov_"+keys[i]+"_"+j,def[i][j]);
  ovVisible[OV_COVER]=prefs.getBoolean("cover",true);
  ovVisible[OV_SUB]=prefs.getBoolean("subs",false);
  ovVisible[OV_WM]=prefs.getBoolean("ov_wm_on",true);
  ovSubText=prefs.getString("ov_sub_text",ovSubText);ovWmText=prefs.getString("ov_wm_text",ovWmText);
  ovSubSize=prefs.getFloat("ov_sub_size",4.5f);ovWmSize=prefs.getFloat("ov_wm_size",3.5f);
  ovSubColor=prefs.getInt("ov_sub_color",Color.WHITE);ovWmColor=prefs.getInt("ov_wm_color",Color.WHITE);
  ovCoverColor=prefs.getInt("ov_cover_color",0xF2111111);
 }
 void saveOverlayPrefs(){
  String[] keys={"cover","sub","wm"};SharedPreferences.Editor e=prefs.edit();
  for(int i=0;i<3;i++)for(int j=0;j<4;j++)e.putFloat("ov_"+keys[i]+"_"+j,ovGeom[i][j]);
  e.putBoolean("cover",ovVisible[OV_COVER]).putBoolean("subs",ovVisible[OV_SUB]).putBoolean("ov_wm_on",ovVisible[OV_WM])
   .putString("ov_sub_text",ovSubText).putString("ov_wm_text",ovWmText)
   .putFloat("ov_sub_size",ovSubSize).putFloat("ov_wm_size",ovWmSize)
   .putInt("ov_sub_color",ovSubColor).putInt("ov_wm_color",ovWmColor).putInt("ov_cover_color",ovCoverColor).apply();
 }
 View ovView(int i){return i==OV_COVER?coverBox:i==OV_SUB?subOverlay:wmOverlay;}
 String ovName(int i){return i==OV_COVER?"Cover":i==OV_SUB?"Subtitle":"Watermark";}
 void clampOv(int i){
  ovGeom[i][2]=Math.max(.08f,Math.min(1f,ovGeom[i][2]));ovGeom[i][3]=Math.max(.035f,Math.min(1f,ovGeom[i][3]));
  ovGeom[i][0]=Math.max(0,Math.min(1-ovGeom[i][2],ovGeom[i][0]));
  ovGeom[i][1]=Math.max(0,Math.min(1-ovGeom[i][3],ovGeom[i][1]));
 }
 void applyOverlayGeometry(int w,int h){
  if(w<=0||h<=0)return;
  for(int i=0;i<3;i++){View v=ovView(i);if(v==null)continue;clampOv(i);
   FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)v.getLayoutParams();
   p.width=Math.max(1,Math.round(w*ovGeom[i][2]));p.height=Math.max(1,Math.round(h*ovGeom[i][3]));
   p.gravity=Gravity.TOP|Gravity.START;
   p.setMargins(Math.round(w*ovGeom[i][0]),Math.round(h*ovGeom[i][1]),0,0);v.setLayoutParams(p);
   v.setVisibility(ovVisible[i]?View.VISIBLE:View.GONE);
  }
  if(coverBox!=null){GradientDrawable g=new GradientDrawable();g.setColor(ovCoverColor);
   if(ovSelected==OV_COVER)g.setStroke(dp(2),RED);coverBox.setBackground(g);}
  if(subOverlay!=null){subOverlay.setText(ovSubText);subOverlay.setTextColor(ovSubColor);
   subOverlay.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,Math.max(10,h*ovSubSize/100f));
   subOverlay.setBackground(ovSelected==OV_SUB?gd(0x33000000,6,RED):null);}
  if(wmOverlay!=null){wmOverlay.setText(ovWmText);wmOverlay.setTextColor(ovWmColor);
   wmOverlay.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,Math.max(10,h*ovWmSize/100f));
   wmOverlay.setBackground(ovSelected==OV_WM?gd(0x33000000,6,RED):null);}
  if(overlayHandle!=null){
   if(ovSelected>=0&&ovVisible[ovSelected]){
    overlayHandle.setVisibility(View.VISIBLE);
    FrameLayout.LayoutParams hp=(FrameLayout.LayoutParams)overlayHandle.getLayoutParams();
    hp.width=dp(30);hp.height=dp(30);hp.gravity=Gravity.TOP|Gravity.START;
    hp.setMargins(Math.round(w*(ovGeom[ovSelected][0]+ovGeom[ovSelected][2]))-dp(15),
                  Math.round(h*(ovGeom[ovSelected][1]+ovGeom[ovSelected][3]))-dp(15),0,0);
    overlayHandle.setLayoutParams(hp);overlayHandle.bringToFront();
   }else overlayHandle.setVisibility(View.GONE);
  }
  if(overlayBar!=null)overlayBar.setVisibility(View.VISIBLE); // Show all always reachable (hidden overlays)
  if(overlayHint!=null)overlayHint.setText(ovSelected>=0?
   ovName(ovSelected)+" selected — drag move · pinch/corner resize · double-tap edit · long-press menu":
   "Tap cover / subtitle / watermark in preview to edit directly");
 }
 void refreshOverlay(){if(videoBox!=null&&videoBox.getWidth()>0)applyOverlayGeometry(videoBox.getWidth(),videoBox.getHeight());else updatePreviewGeometry();}
 void selectOverlay(int i){ovSelected=i;refreshOverlay();}
 void syncOverlaySwitches(){
  if(coverSw!=null&&coverSw.isChecked()!=ovVisible[OV_COVER])coverSw.setChecked(ovVisible[OV_COVER]);
  if(subSw!=null&&subSw.isChecked()!=ovVisible[OV_SUB])subSw.setChecked(ovVisible[OV_SUB]);
 }
 void setOvVisible(int i,boolean on){ovVisible[i]=on;if(!on&&ovSelected==i)ovSelected=-1;saveOverlayPrefs();syncOverlaySwitches();refreshOverlay();}
 void resetOverlay(int i){
  float[][] def={{.04f,.84f,.92f,.13f},{.04f,.66f,.92f,.16f},{.03f,.025f,.45f,.07f}};
  if(i>=0){ovGeom[i]=def[i].clone();ovVisible[i]=true;
   if(i==OV_SUB){ovSubSize=4.5f;ovSubColor=Color.WHITE;}
   if(i==OV_WM){ovWmSize=3.5f;ovWmColor=Color.WHITE;}
   if(i==OV_COVER)ovCoverColor=0xF2111111;}
  else{for(int k=0;k<3;k++){ovGeom[k]=def[k].clone();ovVisible[k]=true;}
   ovSubSize=4.5f;ovWmSize=3.5f;ovSubColor=Color.WHITE;ovWmColor=Color.WHITE;ovCoverColor=0xF2111111;}
  saveOverlayPrefs();syncOverlaySwitches();refreshOverlay();log("Overlay reset: "+(i>=0?ovName(i):"all"));
 }
 void attachOverlayTouch(View v,int idx){
  final float[] downRaw=new float[2],startGeom=new float[4];
  final float[] pinchDist={0},startSize={0};final long[] downAt={0},lastTap={0};
  final boolean[] moved={false},longFired={false};
  Runnable longPress=()->{if(!moved[0]){longFired[0]=true;showOverlayMenu(idx);}};
  v.setOnTouchListener((view,ev)->{
   if(videoBox==null||videoBox.getWidth()<=0)return true;
   float bw=videoBox.getWidth(),bh=videoBox.getHeight();
   switch(ev.getActionMasked()){
    case MotionEvent.ACTION_DOWN:
     selectOverlay(idx);downRaw[0]=ev.getRawX();downRaw[1]=ev.getRawY();
     System.arraycopy(ovGeom[idx],0,startGeom,0,4);downAt[0]=System.currentTimeMillis();
     moved[0]=false;longFired[0]=false;pinchDist[0]=0;
     startSize[0]=idx==OV_SUB?ovSubSize:ovWmSize;
     handler.postDelayed(longPress,550);return true;
    case MotionEvent.ACTION_POINTER_DOWN:
     if(ev.getPointerCount()>=2){handler.removeCallbacks(longPress);
      pinchDist[0]=(float)Math.hypot(ev.getX(0)-ev.getX(1),ev.getY(0)-ev.getY(1));
      System.arraycopy(ovGeom[idx],0,startGeom,0,4);startSize[0]=idx==OV_SUB?ovSubSize:ovWmSize;moved[0]=true;}
     return true;
    case MotionEvent.ACTION_MOVE:
     if(ev.getPointerCount()>=2&&pinchDist[0]>0){
      float d=(float)Math.hypot(ev.getX(0)-ev.getX(1),ev.getY(0)-ev.getY(1));
      float scale=Math.max(.35f,Math.min(3f,d/pinchDist[0]));
      ovGeom[idx][2]=startGeom[2]*scale;ovGeom[idx][3]=startGeom[3]*scale;clampOv(idx);
      if(idx==OV_SUB)ovSubSize=Math.max(2f,Math.min(10f,startSize[0]*scale));
      if(idx==OV_WM)ovWmSize=Math.max(2f,Math.min(10f,startSize[0]*scale));
      refreshOverlay();return true;
     }
     float dx=ev.getRawX()-downRaw[0],dy=ev.getRawY()-downRaw[1];
     if(Math.hypot(dx,dy)>dp(8)){moved[0]=true;handler.removeCallbacks(longPress);}
     if(moved[0]){ovGeom[idx][0]=startGeom[0]+dx/bw;ovGeom[idx][1]=startGeom[1]+dy/bh;clampOv(idx);refreshOverlay();}
     return true;
    case MotionEvent.ACTION_UP:case MotionEvent.ACTION_CANCEL:
     handler.removeCallbacks(longPress);
     if(ev.getActionMasked()==MotionEvent.ACTION_UP&&!moved[0]&&!longFired[0]){
      long now=System.currentTimeMillis();
      if(now-lastTap[0]<350){lastTap[0]=0;editOverlay(idx);}else lastTap[0]=now;
     }
     saveOverlayPrefs();refreshOverlay();return true;
   }
   return true;
  });
 }
 void attachHandleTouch(){
  final float[] downRaw=new float[2],startGeom=new float[4];final float[] startSize={0};
  overlayHandle.setOnTouchListener((view,ev)->{
   if(ovSelected<0||videoBox==null||videoBox.getWidth()<=0)return true;
   int idx=ovSelected;float bw=videoBox.getWidth(),bh=videoBox.getHeight();
   if(ev.getActionMasked()==MotionEvent.ACTION_DOWN){
    downRaw[0]=ev.getRawX();downRaw[1]=ev.getRawY();System.arraycopy(ovGeom[idx],0,startGeom,0,4);
    startSize[0]=idx==OV_SUB?ovSubSize:ovWmSize;return true;}
   if(ev.getActionMasked()==MotionEvent.ACTION_MOVE){
    ovGeom[idx][2]=startGeom[2]+(ev.getRawX()-downRaw[0])/bw;
    ovGeom[idx][3]=startGeom[3]+(ev.getRawY()-downRaw[1])/bh;clampOv(idx);
    float scale=startGeom[3]>0?ovGeom[idx][3]/startGeom[3]:1;
    if(idx==OV_SUB)ovSubSize=Math.max(2f,Math.min(10f,startSize[0]*scale));
    if(idx==OV_WM)ovWmSize=Math.max(2f,Math.min(10f,startSize[0]*scale));
    refreshOverlay();return true;}
   if(ev.getActionMasked()==MotionEvent.ACTION_UP||ev.getActionMasked()==MotionEvent.ACTION_CANCEL){
    saveOverlayPrefs();refreshOverlay();return true;}
   return true;
  });
 }
 void showOverlayMenu(int idx){
  selectOverlay(idx);
  String[] items={"Edit text / size / color",ovVisible[idx]?"Delete (hide)":"Show","Reset this","Reset all overlays","Done"};
  new AlertDialog.Builder(this).setTitle(ovName(idx)+" — preview edit")
   .setItems(items,(d,w)->{
    if(w==0)editOverlay(idx);else if(w==1)setOvVisible(idx,!ovVisible[idx]);
    else if(w==2)resetOverlay(idx);else if(w==3)resetOverlay(-1);else selectOverlay(-1);
   }).show();
 }
 void editOverlay(int idx){
  selectOverlay(idx);
  LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(dp(18),dp(8),dp(18),dp(4));
  EditText textIn=null;SeekBar sizeBar=null;TextView sizeTxt=null;
  final int[] chosenColor={idx==OV_COVER?ovCoverColor:idx==OV_SUB?ovSubColor:ovWmColor};
  if(idx!=OV_COVER){
   textIn=new EditText(this);textIn.setText(idx==OV_SUB?ovSubText:ovWmText);
   textIn.setHint(idx==OV_SUB?"Subtitle demo text (export uses real Khmer line)":"Watermark text");
   box.addView(textIn);
   sizeTxt=tv("Font size",14,TXT,true);box.addView(sizeTxt);
   sizeBar=new SeekBar(this);sizeBar.setMax(80);
   float cur=idx==OV_SUB?ovSubSize:ovWmSize;sizeBar.setProgress(Math.round((cur-2f)*10));
   final TextView st=sizeTxt;
   sizeBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
    public void onProgressChanged(SeekBar b,int p,boolean u){st.setText("Font size: "+String.format(Locale.US,"%.1f",2+p/10f)+"% of video height");}
    public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}});
   sizeTxt.setText("Font size: "+String.format(Locale.US,"%.1f",cur)+"% of video height");
   box.addView(sizeBar);
  }else{
   box.addView(tv("Cover color / opacity. Drag in preview to move, pinch/corner to resize.",14,TXT,false));
  }
  box.addView(tv("Color",14,TXT,true));
  LinearLayout colors=new LinearLayout(this);colors.setOrientation(LinearLayout.HORIZONTAL);
  int[] cols=idx==OV_COVER?new int[]{0xF2111111,0xCC111111,0xF2FFFFFF,0xF2E0283E}
                         :new int[]{Color.WHITE,0xFFFFD54F,0xFFFF3B53,0xFF4DD0E1,Color.BLACK};
  String[] names=idx==OV_COVER?new String[]{"Black","Soft","White","Red"}:new String[]{"White","Yellow","Red","Cyan","Black"};
  TextView chosen=tv("Selected color saved on Save",12,MUT,false);
  for(int i=0;i<cols.length;i++){final int c=cols[i];Button b=new Button(this);b.setText(names[i]);b.setTextSize(12);
   b.setTextColor(c==Color.WHITE||c==0xF2FFFFFF?Color.BLACK:Color.WHITE);b.setBackground(gd(c,12,LINE));
   LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(48),1);p.setMargins(dp(2),dp(4),dp(2),dp(4));b.setLayoutParams(p);
   b.setOnClickListener(v->{chosenColor[0]=c;chosen.setText("Color: "+((Button)v).getText());});colors.addView(b);}
  box.addView(colors);box.addView(chosen);
  final EditText ft=textIn;final SeekBar fs=sizeBar;
  new AlertDialog.Builder(this).setTitle("Edit "+ovName(idx)).setView(box)
   .setPositiveButton("Save",(d,w)->{
    if(idx==OV_SUB){ovSubText=ft.getText().toString().trim();if(ovSubText.isEmpty())ovSubText="សួស្តីបង!";
     ovSubSize=2+fs.getProgress()/10f;ovSubColor=chosenColor[0];}
    else if(idx==OV_WM){ovWmText=ft.getText().toString().trim();ovWmSize=2+fs.getProgress()/10f;ovWmColor=chosenColor[0];
     if(ovWmText.isEmpty())ovVisible[OV_WM]=false;}
    else ovCoverColor=chosenColor[0];
    saveOverlayPrefs();syncOverlaySwitches();refreshOverlay();log(ovName(idx)+" edited in preview — export uses same % geometry.");
   })
   .setNeutralButton(ovVisible[idx]?"Delete":"Show",(d,w)->setOvVisible(idx,!ovVisible[idx]))
   .setNegativeButton("Cancel",null).show();
 }
 RenderEngine.OverlayConfig overlayConfig(){
  RenderEngine.OverlayConfig c=new RenderEngine.OverlayConfig();
  c.coverX=ovGeom[0][0];c.coverY=ovGeom[0][1];c.coverW=ovGeom[0][2];c.coverH=ovGeom[0][3];
  c.subX=ovGeom[1][0];c.subY=ovGeom[1][1];c.subW=ovGeom[1][2];c.subH=ovGeom[1][3];
  c.wmX=ovGeom[2][0];c.wmY=ovGeom[2][1];c.wmW=ovGeom[2][2];c.wmH=ovGeom[2][3];
  c.coverOn=ovVisible[0];c.subOn=ovVisible[1];c.wmOn=ovVisible[2];
  c.subSizePct=ovSubSize;c.wmSizePct=ovWmSize;c.subColor=ovSubColor;c.wmColor=ovWmColor;c.coverColor=ovCoverColor;
  c.wmText=ovWmText;return c;
 }

 protected void onCreate(Bundle b){super.onCreate(b);prefs=getSharedPreferences("zhkh",MODE_PRIVATE);
  loadOverlayPrefs();
  updateMgr=new UpdateManager(this,prefs,new UpdateManager.Host(){
   public void log(String m){MainActivity.this.log(m);}
   public void toast(String m){MainActivity.this.toast(m);}
   public boolean busy(){return working;}});
  sreymom=prefs.getBoolean("sreymom",false);naturalVoice=prefs.getBoolean("natural_voice",true);renderMode=prefs.getInt("render_mode",0);
  buildUi();
  tts=new TextToSpeech(this,s->{ttsReady=s==TextToSpeech.SUCCESS;if(ttsReady){int r=tts.setLanguage(new Locale("km","KH"));ttsReady=ttsReady&&(r!=TextToSpeech.LANG_MISSING_DATA&&r!=TextToSpeech.LANG_NOT_SUPPORTED);}});
  if(Build.VERSION.SDK_INT>=33)requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},7);
  handler.postDelayed(()->{if(updateMgr!=null)updateMgr.checkOnLaunch();},1500);
 }
 protected void onResume(){super.onResume();if(updateMgr!=null)updateMgr.onResume();}
 public void onConfigurationChanged(Configuration c){super.onConfigurationChanged(c);
  if(zhText!=null)prefs.edit().putString("zh_script",zhText.getText().toString()).putString("km_script",kmText.getText().toString()).putString("log_save",logTxt.getText().toString()).apply();
  buildUi();
 }
 void buildUi(){
  int widthDp=getResources().getConfiguration().screenWidthDp;
  int heightDp=getResources().getConfiguration().screenHeightDp;
  boolean tablet=Math.min(widthDp,heightDp)>=600;
  boolean twoPane=tablet&&widthDp>heightDp&&widthDp>=900;
  LinearLayout shell=new LinearLayout(this);shell.setOrientation(LinearLayout.VERTICAL);shell.setBackgroundColor(BG);
  LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(16),dp(14),dp(twoPane?8:16),dp(120));
  LinearLayout colB=new LinearLayout(this);colB.setOrientation(LinearLayout.VERTICAL);colB.setPadding(dp(twoPane?8:0),dp(twoPane?14:0),dp(twoPane?16:0),dp(twoPane?120:0));
  // header
  LinearLayout head=new LinearLayout(this);head.setOrientation(LinearLayout.HORIZONTAL);head.setGravity(Gravity.CENTER_VERTICAL);
  TextView n=tv("N",28,Color.WHITE,true);n.setGravity(Gravity.CENTER);n.setBackground(grad());n.setLayoutParams(new LinearLayout.LayoutParams(dp(54),dp(54)));head.addView(n);
  LinearLayout ht=new LinearLayout(this);ht.setOrientation(LinearLayout.VERTICAL);ht.setPadding(dp(12),0,0,0);
  ht.addView(tv("NPRO Dub",24,TXT,true));ht.addView(tv("Chinese → Khmer  ·  v3.0 ANDROID FULL",13,MUT,false));
  head.addView(ht,new LinearLayout.LayoutParams(0,-2,1));
  readyPill=tv("● READY",14,GREEN,true);readyPill.setPadding(dp(14),dp(8),dp(14),dp(8));readyPill.setBackground(gd(0xFF0E2A20,24,0xFF14532D));head.addView(readyPill);root.addView(head);
  // steps
  LinearLayout steps=new LinearLayout(this);steps.setOrientation(LinearLayout.HORIZONTAL);steps.setPadding(0,dp(14),0,dp(4));
  step1=tv("1  Import",15,Color.WHITE,true);step2=tv("2  Voice",15,MUT,true);step3=tv("3  Done",15,MUT,true);
  for(TextView s:new TextView[]{step1,step2,step3}){s.setGravity(Gravity.CENTER);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(44),1);p.setMargins(dp(3),0,dp(3),0);s.setLayoutParams(p);steps.addView(s);}
  root.addView(steps);setStep(0);
  // video preview
  FrameLayout vf=new FrameLayout(this);videoFrame=vf;vf.setBackground(gd(0xFF161A26,24,LINE));vf.setLayoutParams(lp(-1,230,10,4));vf.setClipChildren(true);
  videoBox=new FrameLayout(this);videoBox.setBackgroundColor(Color.BLACK);videoBox.setClipChildren(true);
  FrameLayout.LayoutParams bp0=new FrameLayout.LayoutParams(-1,-1);bp0.gravity=Gravity.CENTER;vf.addView(videoBox,bp0);
  video=new VideoView(this);videoBox.addView(video,new FrameLayout.LayoutParams(-1,-1));
  video.setOnPreparedListener(mp->{try{mp.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT);}catch(Exception ignored){}
   if(!video.isPlaying())video.seekTo(Math.min(100,Math.max(0,video.getDuration()-1)));});
  coverBox=new View(this);coverBox.setBackgroundColor(0xCC111111);
  FrameLayout.LayoutParams cp=new FrameLayout.LayoutParams(-1,dp(42));cp.gravity=Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL;cp.setMargins(dp(24),0,dp(24),dp(18));videoBox.addView(coverBox,cp);
  subOverlay=tv(ovSubText,17,ovSubColor,true);subOverlay.setGravity(Gravity.CENTER);subOverlay.setPadding(dp(6),dp(2),dp(6),dp(2));subOverlay.setGravity(Gravity.CENTER);subOverlay.setShadowLayer(6,0,2,Color.BLACK);subOverlay.setMaxLines(2);subOverlay.setEllipsize(android.text.TextUtils.TruncateAt.END);
  FrameLayout.LayoutParams sp=new FrameLayout.LayoutParams(-1,-2);sp.gravity=Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL;sp.setMargins(dp(10),0,dp(10),dp(24));videoBox.addView(subOverlay,sp);
  wmOverlay=tv(ovWmText,15,ovWmColor,true);wmOverlay.setPadding(dp(4),dp(1),dp(4),dp(1));wmOverlay.setSingleLine(true);wmOverlay.setEllipsize(android.text.TextUtils.TruncateAt.END);wmOverlay.setShadowLayer(6,0,2,Color.BLACK);
  FrameLayout.LayoutParams wp0=new FrameLayout.LayoutParams(-2,-2);wp0.gravity=Gravity.TOP|Gravity.START;wp0.setMargins(dp(10),dp(8),0,0);videoBox.addView(wmOverlay,wp0);
  overlayHandle=tv("⤡",16,Color.WHITE,true);((TextView)overlayHandle).setGravity(Gravity.CENTER);
  overlayHandle.setBackground(gd(RED,15,Color.WHITE));overlayHandle.setVisibility(View.GONE);
  FrameLayout.LayoutParams hp0=new FrameLayout.LayoutParams(dp(30),dp(30));hp0.gravity=Gravity.TOP|Gravity.START;
  videoBox.addView(overlayHandle,hp0);attachHandleTouch();
  attachOverlayTouch(coverBox,OV_COVER);attachOverlayTouch(subOverlay,OV_SUB);attachOverlayTouch(wmOverlay,OV_WM);
  playOverlay=tv("▶",34,Color.WHITE,true);((TextView)playOverlay).setGravity(Gravity.CENTER);
  FrameLayout.LayoutParams pp=new FrameLayout.LayoutParams(dp(78),dp(78));pp.gravity=Gravity.CENTER;videoBox.addView(playOverlay,pp);
  vf.addOnLayoutChangeListener((v,l,t,r,bt,ol,ot,or,ob)->{if(r-l!=or-ol)updatePreviewGeometry();});
  playOverlay.setClickable(false);coverBox.bringToFront();subOverlay.bringToFront();wmOverlay.bringToFront();overlayHandle.bringToFront();vf.setOnClickListener(v->{if(videoUri==null){pickVideo();return;}if(video.isPlaying()){video.pause();playOverlay.setVisibility(View.VISIBLE);}else{video.start();playOverlay.setVisibility(View.GONE);}});
  root.addView(vf);
  fileTxt=tv("No video yet — tap IMPORT VIDEO",13,MUT,false);fileTxt.setGravity(Gravity.CENTER);root.addView(fileTxt);
  overlayHint=tv("Tap cover / subtitle / watermark in preview to edit directly",12,MUT,false);
  overlayHint.setGravity(Gravity.CENTER);overlayHint.setPadding(dp(8),dp(6),dp(8),dp(2));root.addView(overlayHint);
  overlayBar=new LinearLayout(this);overlayBar.setOrientation(LinearLayout.HORIZONTAL);overlayBar.setVisibility(View.VISIBLE);
  String[] barNames={"✎ Edit","🗑 Delete","↺ Reset","Show all","✓ Done"};
  for(int i=0;i<barNames.length;i++){final int bi=i;Button bb=new Button(this);bb.setText(barNames[i]);bb.setTextSize(13);
   bb.setTypeface(Typeface.DEFAULT_BOLD);bb.setTextColor(Color.WHITE);bb.setBackground(gd(bi==0?RED:PANEL2,14,LINE));
   LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(50),1);p.setMargins(dp(2),dp(4),dp(2),dp(4));bb.setLayoutParams(p);
   bb.setOnClickListener(v->{if(bi<3&&ovSelected<0)toast("Tap cover / subtitle / watermark in preview first bro");else if(bi==0&&ovSelected>=0)editOverlay(ovSelected);
    else if(bi==1&&ovSelected>=0)setOvVisible(ovSelected,false);
    else if(bi==2&&ovSelected>=0)resetOverlay(ovSelected);
    else if(bi==3){ovVisible[0]=ovVisible[1]=ovVisible[2]=true;saveOverlayPrefs();syncOverlaySwitches();refreshOverlay();}
    else selectOverlay(-1);});
   overlayBar.addView(bb);}
  root.addView(overlayBar);
  TextView kh=tv("ពិភពរឿងភាគថ្មីៗ",19,TXT,true);kh.setGravity(Gravity.CENTER);kh.setPadding(0,dp(10),0,dp(2));root.addView(kh);
  Button imp=bigBtn("+  IMPORT VIDEO",true);imp.setOnClickListener(v->pickVideo());root.addView(imp);
  TextView impSub=tv("Tap to replace or upload MP4",12,MUT,false);impSub.setGravity(Gravity.CENTER);root.addView(impSub);
  // voice
  root.addView(tv("Voice",19,TXT,true));root.addView(tv("Select AI voice talent",13,MUT,false));
  LinearLayout vr=new LinearLayout(this);vr.setOrientation(LinearLayout.HORIZONTAL);vr.setPadding(0,dp(8),0,dp(4));
  pisethCard=voiceCard("Piseth ♂","Male • Natural AI",false);sreymomCard=voiceCard("Sreymom ♀","Female • Expressive",true);
  vr.addView(pisethCard);vr.addView(sreymomCard);root.addView(vr);refreshVoice();
  root.addView(tv("Voice quality",16,TXT,true));
  root.addView(tv("Natural = slower Edge prosody + pauses. Balanced = normal speed. Play on a voice card = STRICT Edge test (no fallback).",12,MUT,false));
  LinearLayout qr=new LinearLayout(this);qr.setOrientation(LinearLayout.HORIZONTAL);qr.setPadding(0,dp(6),0,dp(4));
  naturalBtn=new Button(this);naturalBtn.setText("🌿 NATURAL");naturalBtn.setTypeface(Typeface.DEFAULT_BOLD);
  balancedBtn=new Button(this);balancedBtn.setText("⚖ BALANCED");balancedBtn.setTypeface(Typeface.DEFAULT_BOLD);
  for(Button b:new Button[]{naturalBtn,balancedBtn}){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(56),1);p.setMargins(dp(4),0,dp(4),0);b.setLayoutParams(p);qr.addView(b);}
  naturalBtn.setOnClickListener(v->{naturalVoice=true;prefs.edit().putBoolean("natural_voice",true).apply();refreshQuality();log("Voice quality: NATURAL");});
  balancedBtn.setOnClickListener(v->{naturalVoice=false;prefs.edit().putBoolean("natural_voice",false).apply();refreshQuality();log("Voice quality: BALANCED");});
  root.addView(qr);refreshQuality();
  Button compare=bigBtn("▶▶  COMPARE NATURAL vs BALANCED",false);
  compare.setOnClickListener(v->compareVoice());root.addView(compare);
  root.addView(tv("Render smooth",16,TXT,true));
  root.addView(tv("Smooth = 720p30 default, fastest + smooth playback. Balanced = 1080p30. Quality = 1080p30 higher bitrate.",12,MUT,false));
  LinearLayout rr=new LinearLayout(this);rr.setOrientation(LinearLayout.HORIZONTAL);rr.setPadding(0,dp(6),0,dp(4));
  smoothBtn=new Button(this);smoothBtn.setText("⚡ SMOOTH");
  balancedRenderBtn=new Button(this);balancedRenderBtn.setText("⚖ BALANCED");
  qualityBtn=new Button(this);qualityBtn.setText("◆ QUALITY");
  Button[] rbs={smoothBtn,balancedRenderBtn,qualityBtn};
  for(int i=0;i<rbs.length;i++){final int m=i;rbs[i].setTypeface(Typeface.DEFAULT_BOLD);rbs[i].setTextSize(14);
   LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(56),1);p.setMargins(dp(3),0,dp(3),0);rbs[i].setLayoutParams(p);rr.addView(rbs[i]);
   rbs[i].setOnClickListener(v->{renderMode=m;prefs.edit().putInt("render_mode",m).apply();refreshRenderMode();log("Render mode: "+renderModeName());});}
  root.addView(rr);refreshRenderMode();
  // toggles
  sfxSw=toggle(root,"🔊  Khmer + SFX","Keep original background sound & effects",prefs.getBoolean("sfx",true));
  coverSw=toggle(root,"▦  Cover Chinese","Auto bottom blur for original subtitles",prefs.getBoolean("cover",true));
  subSw=toggle(root,"CC  Khmer subtitle","Render hardcoded subtitles on video",prefs.getBoolean("subs",false));
  ovVisible[OV_COVER]=coverSw.isChecked();ovVisible[OV_SUB]=subSw.isChecked();
  coverSw.setOnCheckedChangeListener((v,c)->{ovVisible[OV_COVER]=c;saveOverlayPrefs();refreshOverlay();});
  subSw.setOnCheckedChangeListener((v,c)->{ovVisible[OV_SUB]=c;saveOverlayPrefs();refreshOverlay();});
  sfxSw.setOnCheckedChangeListener((v,c)->prefs.edit().putBoolean("sfx",c).apply());
  // standalone on-phone pipeline (NO PC)
  LinearLayout pc=card(colB);pc.addView(tv("📱  FULL ANDROID — NO PC NEEDED",17,TXT,true));
  pc.addView(tv("ONE-CLICK auto-listens Chinese from the video on this phone (sherpa-onnx, 25MB model downloads once), then translate (internet) → Khmer voice → render MP4 here. Voice = online Edge Piseth/Sreymom neural Natural/Balanced (internet, no voice install), Google Khmer natural-pitch fallback labelled (no fake Piseth pitch). SFX = original sound ducked under Khmer (not Demucs).",13,MUT,false));
  status=tv("Ready bro — import Chinese video.",14,MUT,false);status.setMaxLines(3);status.setEllipsize(android.text.TextUtils.TruncateAt.END);pc.addView(status);
  bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);bar.setMax(100);bar.setProgress(0);pc.addView(bar);
  progressTxt=tv("Progress: —",14,MUT,false);pc.addView(progressTxt);
  LinearLayout soundRow=new LinearLayout(this);soundRow.setOrientation(LinearLayout.HORIZONTAL);soundRow.setGravity(Gravity.CENTER_VERTICAL);
  LinearLayout stx=new LinearLayout(this);stx.setOrientation(LinearLayout.VERTICAL);
  stx.addView(tv("🔔  Done sound + vibrate",15,TXT,true));
  stx.addView(tv("Plays once at 100% DONE. Error sound is different.",12,MUT,false));
  soundRow.addView(stx,new LinearLayout.LayoutParams(0,-2,1));
  soundSw=new Switch(this);soundSw.setChecked(prefs.getBoolean("done_sound",true));
  vibrateSw=new Switch(this);vibrateSw.setChecked(prefs.getBoolean("done_vibrate",true));
  int[][] swStates={{android.R.attr.state_checked},{}};
  for(Switch sw:new Switch[]{soundSw,vibrateSw}){
   sw.setThumbTintList(new ColorStateList(swStates,new int[]{Color.WHITE,0xFFB8C0CC}));
   sw.setTrackTintList(new ColorStateList(swStates,new int[]{RED,0xFF3A4152}));soundRow.addView(sw);}
  soundRow.addView(tv("♪",16,TXT,true));soundRow.addView(tv("≋",16,TXT,true));
  soundSw.setOnCheckedChangeListener((v,c)->prefs.edit().putBoolean("done_sound",c).apply());
  vibrateSw.setOnCheckedChangeListener((v,c)->prefs.edit().putBoolean("done_vibrate",c).apply());
  pc.addView(soundRow);
  Button testSound=bigBtn("▶  TEST DONE SOUND",false);
  testSound.setOnClickListener(v->{playDoneAlert(true);log("Test done sound (100% alert).");});pc.addView(testSound);
  dlBtn=bigBtn("⬇  SAVE KHMER MP4 TO DOWNLOADS",false);dlBtn.setEnabled(false);dlBtn.setAlpha(.78f);dlBtn.setOnClickListener(v->saveResult());pc.addView(dlBtn);
  Button cancel=bigBtn("■  STOP",false);cancel.setOnClickListener(v->{cancelFlag=true;log("Stopping… checkpoint (script) kept.");});pc.addView(cancel);
  // script card
  LinearLayout ph=card(colB);ph.addView(tv("🎙  CHINESE SCRIPT",17,TXT,true));
  ph.addView(tv("Auto-filled by ONE-CLICK listen. Edit if needed, tap MIC, or paste lines. Optional time per line: 00:05 你好…  No time = auto spread over video.",13,MUT,false));
  zhText=edit("Chinese lines here…  e.g.\n00:02 你好\n00:06 我们走吧",4);zhText.setText(prefs.getString("zh_script",""));ph.addView(zhText);
  Button mic=bigBtn("🎙  MIC LISTEN CHINESE (zh-CN)",false);mic.setOnClickListener(v->micListen());ph.addView(mic);
  Button tr=bigBtn("🌐  TRANSLATE ZH → KM",false);tr.setOnClickListener(v->translatePhone());ph.addView(tr);
  kmText=edit("Khmer lines (editable)…",4);kmText.setText(prefs.getString("km_script",""));ph.addView(kmText);
  android.text.TextWatcher staleWatcher=new android.text.TextWatcher(){
   public void beforeTextChanged(CharSequence a,int b,int c,int d){}
   public void onTextChanged(CharSequence a,int b,int c,int d){}
   public void afterTextChanged(android.text.Editable e){if(status!=null)refreshStaleState();}};
  zhText.addTextChangedListener(staleWatcher);kmText.addTextChangedListener(staleWatcher);
  Button speak=bigBtn("▶  SPEAK KHMER (ONLINE VOICE)",false);speak.setOnClickListener(v->speakKm(kmText.getText().toString()));ph.addView(speak);
  Button srt=bigBtn("⬇  EXPORT SRT",false);srt.setOnClickListener(v->exportSrt());ph.addView(srt);
  // realtime in-app update
  LinearLayout up=card(colB);up.addView(tv("🚀  APP UPDATE — REALTIME",17,TXT,true));
  up.addView(tv("Current v3.0 (12). Auto-check on launch every 6h, popup only when newer. Download + install directly in app. Manual CHECK UPDATE bypasses throttle/Later/Skip.",13,MUT,false));
  Button checkUp=bigBtn("🔄  CHECK UPDATE NOW",true);
  checkUp.setOnClickListener(v->{if(updateMgr!=null)updateMgr.check(true);});up.addView(checkUp);
  up.addView(tv("Update source (version.json URL) — empty = GitHub default",13,TXT,true));
  updateUrlEdit=edit(UpdateManager.DEFAULT_VERSION_URL,1);
  updateUrlEdit.setText(prefs.getString("update_url",""));up.addView(updateUrlEdit);
  LinearLayout ur=new LinearLayout(this);ur.setOrientation(LinearLayout.HORIZONTAL);
  Button saveUrl=new Button(this);saveUrl.setText("SAVE URL");saveUrl.setTypeface(Typeface.DEFAULT_BOLD);saveUrl.setTextColor(Color.WHITE);saveUrl.setBackground(gd(PANEL2,14,LINE));
  Button resetUrl=new Button(this);resetUrl.setText("RESET DEFAULT");resetUrl.setTypeface(Typeface.DEFAULT_BOLD);resetUrl.setTextColor(Color.WHITE);resetUrl.setBackground(gd(PANEL2,14,LINE));
  for(Button b:new Button[]{saveUrl,resetUrl}){LinearLayout.LayoutParams up2=new LinearLayout.LayoutParams(0,dp(52),1);up2.setMargins(dp(3),dp(4),dp(3),dp(4));b.setLayoutParams(up2);ur.addView(b);}
  saveUrl.setOnClickListener(v->{String u=updateUrlEdit.getText().toString().trim();
   if(!u.isEmpty()&&!u.startsWith("https://")){toast("Update URL must start https:// bro");return;}
   prefs.edit().putString("update_url",u).apply();log("Update source saved: "+(u.isEmpty()?"GitHub default":u));toast("Update URL saved ✅");});
  resetUrl.setOnClickListener(v->{updateUrlEdit.setText("");prefs.edit().putString("update_url","").apply();log("Update source reset to GitHub default.");toast("GitHub default ✅");});
  up.addView(ur);
  // history + log
  LinearLayout hi=card(colB);hi.addView(tv("🕘  HISTORY / DOWNLOADS",17,TXT,true));historyTxt=tv(prefs.getString("history","No downloads yet."),13,MUT,false);hi.addView(historyTxt);
  LinearLayout lg=card(colB);lg.addView(tv("Log",15,TXT,true));logTxt=tv("v3.0 ANDROID FULL ready — no PC.",12,MUT,false);logTxt.setMaxLines(14);logTxt.setEllipsize(android.text.TextUtils.TruncateAt.START);lg.addView(logTxt);
  // responsive assembly: phone centered max-width, tablet portrait wider, tablet landscape two-pane
  if(twoPane){
   LinearLayout panes=new LinearLayout(this);panes.setOrientation(LinearLayout.HORIZONTAL);
   ScrollView sa=new ScrollView(this);sa.setClipToPadding(false);sa.setFillViewport(true);sa.addView(root);panes.addView(sa,new LinearLayout.LayoutParams(0,-1,5));
   ScrollView sb=new ScrollView(this);sb.setClipToPadding(false);sb.setFillViewport(true);sb.addView(colB);panes.addView(sb,new LinearLayout.LayoutParams(0,-1,6));
   shell.addView(panes,new LinearLayout.LayoutParams(-1,0,1));
  }else{
   root.addView(colB);
   ScrollView scroll=new ScrollView(this);scroll.setClipToPadding(false);
   FrameLayout center=new FrameLayout(this);
   int maxW=tablet?760:560;
   FrameLayout.LayoutParams rp=new FrameLayout.LayoutParams(Math.min(dp(maxW),dp(widthDp)),-2);rp.gravity=Gravity.CENTER_HORIZONTAL;
   center.addView(root,rp);scroll.addView(center);
   shell.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
  }
  // bottom CTA bar in layout flow — never overlaps content
  LinearLayout ctaBar=new LinearLayout(this);ctaBar.setOrientation(LinearLayout.VERTICAL);
  ctaBar.setBackgroundColor(BG);ctaBar.setPadding(dp(16),dp(8),dp(16),dp(18));
  ctaBar.setOnApplyWindowInsetsListener((v,in)->{int bottom=Build.VERSION.SDK_INT>=30?in.getInsets(WindowInsets.Type.navigationBars()).bottom:in.getSystemWindowInsetBottom();
   v.setPadding(dp(16),dp(8),dp(16),dp(18)+bottom);return in;});
  oneClick=bigBtn("⇪  ONE-CLICK KHMER MP4",true);oneClick.setTextSize(19);oneClick.setLayoutParams(lp(-1,68,0,0));
  ctaBar.addView(oneClick);shell.addView(ctaBar);
  oneClick.setOnClickListener(v->{if(videoUri==null)pickVideo();else phoneDub();});
  setContentView(shell);
  if(videoUri!=null){video.setVideoURI(videoUri);video.seekTo(100);fileTxt.setText(videoName);playOverlay.setVisibility(View.VISIBLE);}
  updatePreviewGeometry();
  String savedLog=prefs.getString("log_save","");
  if(!savedLog.isEmpty()){StringBuilder keep=new StringBuilder();
   for(String ln:savedLog.split("\n")){String low=ln.toLowerCase(Locale.US);
    if(low.startsWith("error:")||low.contains("<!doctype")||low.contains("<html")||low.contains("no script bro"))continue;
    if(keep.length()>0)keep.append("\n");keep.append(shortErr(ln));}
   if(keep.length()>0)logTxt.setText(keep.toString());}
  refreshStaleState();
 }
 void refreshStaleState(){
  boolean hasScript=(zhText!=null&&!zhText.getText().toString().trim().isEmpty())||(kmText!=null&&!kmText.getText().toString().trim().isEmpty());
  if(lastOut!=null&&lastOut.exists()){
   status.setText("Done on phone! Tap SAVE KHMER MP4.");progressTxt.setText("Progress: 100% DONE ✅");bar.setProgress(100);
   dlBtn.setEnabled(true);dlBtn.setAlpha(1f);setReady("DONE ✅",GREEN);setStep(2);return;}
  String cur=status.getText().toString();
  if(hasScript&&(cur.contains("No Chinese")||cur.contains("No script")||cur.startsWith("❌"))){
   status.setText("Script ready bro — tap ONE-CLICK.");setReady(working?"WORKING":"READY",working?RED:GREEN);}
  else if(hasScript&&cur.startsWith("Ready bro"))status.setText("Script ready bro — tap ONE-CLICK.");
 }
 LinearLayout voiceCard(String name,String sub,boolean female){
  LinearLayout c=new LinearLayout(this);c.setOrientation(LinearLayout.VERTICAL);c.setPadding(dp(14),dp(14),dp(14),dp(14));
  LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);p.setMargins(dp(4),0,dp(4),0);c.setLayoutParams(p);
  c.addView(tv((female?"👩 ":"👨 ")+name,18,TXT,true));c.addView(tv(sub,12,MUT,false));
  Button play=new Button(this);play.setText("▶ Play");play.setTextColor(Color.WHITE);play.setBackground(gd(PANEL2,20,LINE));play.setLayoutParams(lp(-1,48,10,0));
  play.setOnClickListener(v->{sreymom=female;prefs.edit().putBoolean("sreymom",female).apply();refreshVoice();voiceSample(female);});
  c.addView(play);
  c.setOnClickListener(v->{sreymom=female;prefs.edit().putBoolean("sreymom",female).apply();refreshVoice();setStep(1);});
  return c;
 }
 void refreshVoice(){ui(()->{pisethCard.setBackground(gd(!sreymom?0xFF2A1220:PANEL,18,!sreymom?RED:LINE));sreymomCard.setBackground(gd(sreymom?0xFF2A1220:PANEL,18,sreymom?RED:LINE));});}
 void refreshQuality(){ui(()->{if(naturalBtn==null)return;
  naturalBtn.setBackground(naturalVoice?grad():gd(PANEL2,16,LINE));naturalBtn.setTextColor(Color.WHITE);
  balancedBtn.setBackground(!naturalVoice?grad():gd(PANEL2,16,LINE));balancedBtn.setTextColor(Color.WHITE);});}
 String voiceQuality(){return naturalVoice?VoiceEngine.NATURAL:VoiceEngine.BALANCED;}
 String renderModeName(){return renderMode==2?"Quality 1080p30":renderMode==1?"Balanced 1080p30":"Smooth 720p30";}
 void refreshRenderMode(){ui(()->{Button[] a={smoothBtn,balancedRenderBtn,qualityBtn};
  for(int i=0;i<a.length;i++)if(a[i]!=null){a[i].setBackground(i==renderMode?grad():gd(PANEL2,16,LINE));a[i].setTextColor(Color.WHITE);}});}
 void compareVoice(){
  log("Compare sample: 1) NATURAL then 2) BALANCED — "+(sreymom?"Sreymom":"Piseth")+" (engine labelled in log).");
  new Thread(()->{try{
   VoiceEngine ve=new VoiceEngine(this,m->log(m));
   String sample="សួស្តីបង! ថ្ងៃនេះយើងទៅភ្នំជាមួយគ្នា។ កុំបារម្ភ ខ្ញុំនៅក្បែរបងជានិច្ច។";
   File a=ve.synth(sample,sreymom,VoiceEngine.NATURAL);log("Compare NATURAL: "+ve.lastEngine);
   playWavBlocking(a);
   File b=ve.synth(sample,sreymom,VoiceEngine.BALANCED);log("Compare BALANCED: "+ve.lastEngine);
   playWavBlocking(b);
  }catch(Exception e){log("Compare failed: "+shortErr(e));}}).start();}
 void playWavBlocking(File wav)throws Exception{
  MediaPlayer mp=new MediaPlayer();mp.setDataSource(wav.getAbsolutePath());mp.prepare();
  java.util.concurrent.CountDownLatch latch=new java.util.concurrent.CountDownLatch(1);
  mp.setOnCompletionListener(m->{m.release();latch.countDown();});
  mp.setOnErrorListener((m,w,e)->{m.release();latch.countDown();return true;});
  mp.start();latch.await(60,java.util.concurrent.TimeUnit.SECONDS);}
 Switch toggle(LinearLayout root,String title,String sub,boolean on){
  LinearLayout c=card(root);LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity(Gravity.CENTER_VERTICAL);
  LinearLayout tx=new LinearLayout(this);tx.setOrientation(LinearLayout.VERTICAL);tx.addView(tv(title,17,TXT,true));tx.addView(tv(sub,12,MUT,false));
  row.addView(tx,new LinearLayout.LayoutParams(0,-2,1));
  Switch sw=new Switch(this);sw.setChecked(on);
  int[][] states={{android.R.attr.state_checked},{}};
  sw.setThumbTintList(new ColorStateList(states,new int[]{Color.WHITE,0xFFB8C0CC}));
  sw.setTrackTintList(new ColorStateList(states,new int[]{RED,0xFF3A4152}));row.addView(sw);c.addView(row);return sw;
 }
 EditText edit(String hint,int lines){EditText e=new EditText(this);e.setHint(hint);e.setTextColor(TXT);e.setHintTextColor(MUT);e.setBackground(gd(0xFF0B0D14,14,LINE));e.setPadding(dp(14),dp(12),dp(14),dp(12));e.setMinLines(lines);e.setGravity(Gravity.TOP);e.setLayoutParams(lp(-1,-2,7,7));return e;}
 void pickVideo(){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("video/*");i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,42);}
 protected void onActivityResult(int req,int res,Intent data){super.onActivityResult(req,res,data);
  if(req==42&&res==RESULT_OK&&data!=null){videoUri=data.getData();videoName=queryName(videoUri);
   try{getContentResolver().takePersistableUriPermission(videoUri,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}
   video.setVideoURI(videoUri);video.seekTo(100);playOverlay.setVisibility(View.VISIBLE);
   long dur=0;try{MediaMetadataRetriever m=new MediaMetadataRetriever();m.setDataSource(this,videoUri);dur=Long.parseLong(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION))/1000;
    String w=m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH),h=m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT),rot=m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
    if(w!=null&&h!=null){videoW=Integer.parseInt(w);videoH=Integer.parseInt(h);if("90".equals(rot)||"270".equals(rot)){int t=videoW;videoW=videoH;videoH=t;}}m.release();}catch(Exception ignored){}
   updatePreviewGeometry();
   fileTxt.setText(videoName+"  •  "+(dur/60)+":"+String.format("%02d",dur%60));setStep(1);clearError("Video ready bro — tap ONE-CLICK.");log("Imported "+videoName);
  }}
 String queryName(Uri u){String n="video.mp4";try(Cursor c=getContentResolver().query(u,null,null,null,null)){if(c!=null&&c.moveToFirst()){int i=c.getColumnIndex(OpenableColumns.DISPLAY_NAME);if(i>=0)n=c.getString(i);}}catch(Exception ignored){}return n;}
 String readAll(InputStream in)throws Exception{ByteArrayOutputStream o=new ByteArrayOutputStream();byte[] buf=new byte[8192];int n;while((n=in.read(buf))>0)o.write(buf,0,n);return o.toString("UTF-8");}
 String httpGet(String url)throws Exception{HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
  c.setConnectTimeout(8000);c.setReadTimeout(30000);
  c.setRequestProperty("User-Agent","Mozilla/5.0 (Linux; Android 14) NPRO-Dub/3.0");
  c.setRequestProperty("Accept","application/json,text/plain,*/*");
  int code=c.getResponseCode();InputStream in=code>=400?c.getErrorStream():c.getInputStream();
  String s=in==null?"":readAll(in);
  if(code==429||code==403)throw new Exception("Translate blocked (HTTP "+code+" captcha/rate-limit)");
  if(code>=400)throw new Exception("Translate HTTP "+code);
  String low=s.trim().toLowerCase(Locale.US);
  if(low.startsWith("<!doctype")||low.startsWith("<html")||low.contains("captcha"))
   throw new Exception("Translate blocked (captcha/rate-limit)");
  return s;}
 void voiceSample(boolean female){log("STRICT Edge test "+(female?"Sreymom":"Piseth")+" "+voiceQuality()+" — no fallback…");
  new Thread(()->{try{VoiceEngine ve=new VoiceEngine(this,m->log(m));
   File wav=ve.synthStrictEdge("សួស្តីបង! នេះជាសំឡេងខ្មែរ ធម្មជាតិ។",female,voiceQuality());
   log("STRICT Edge test PASS: "+ve.lastEngine);
   MediaPlayer mp=new MediaPlayer();mp.setDataSource(wav.getAbsolutePath());mp.prepare();mp.start();
   mp.setOnCompletionListener(m->m.release());
  }catch(Exception e){log(shortErr(e));toast("Strict Edge test failed — see log bro");}}).start();}
 void playOnlineVoice(String text,boolean female){
  new Thread(()->{try{VoiceEngine ve=new VoiceEngine(this,m->log(m));
   File wav=ve.synth(text,female,voiceQuality());log("Voice: "+ve.lastEngine);
   MediaPlayer mp=new MediaPlayer();mp.setDataSource(wav.getAbsolutePath());mp.prepare();mp.start();
   mp.setOnCompletionListener(m->m.release());
  }catch(Exception e){log("Online voice failed ("+shortErr(e)+") — phone TTS last fallback (labelled).");speakKmPhone(text);}}).start();}
 void speakKmPhone(String s){if(ttsReady){tts.setPitch(sreymom?1.1f:0.85f);tts.speak(s,TextToSpeech.QUEUE_FLUSH,null,"km");}
  else toast("Online voice failed and no phone Khmer TTS — check internet bro.");}
 static List<String> chunks(String text,int max){List<String> out=new ArrayList<>();String t=text.trim();
  while(t.length()>max){int cut=-1;
   for(int i=Math.min(max,t.length()-1);i>max/2;i--){char ch=t.charAt(i);
    if("。！？；，、.!?;, ".indexOf(ch)>=0){cut=i+1;break;}}
   if(cut<=0)cut=max;out.add(t.substring(0,cut).trim());t=t.substring(cut).trim();}
  if(!t.isEmpty())out.add(t);return out;}
 String cacheKey(String zh){try{byte[] d=java.security.MessageDigest.getInstance("MD5").digest(zh.getBytes(StandardCharsets.UTF_8));
  StringBuilder h=new StringBuilder();for(byte b:d)h.append(String.format("%02x",b));return "tr_"+h;}catch(Exception e){return "tr_"+zh.hashCode();}}
 String googleChunk(String zh)throws Exception{
  String url="https://translate.googleapis.com/translate_a/single?client=gtx&sl=zh-CN&tl=km&dt=t&q="+URLEncoder.encode(zh,"UTF-8");
  String body=httpGet(url).trim();
  if(!body.startsWith("["))throw new Exception("Translate blocked (captcha/rate-limit)");
  JSONArray arr=new JSONArray(body);StringBuilder sb=new StringBuilder();JSONArray parts=arr.getJSONArray(0);
  for(int i=0;i<parts.length();i++)sb.append(parts.getJSONArray(i).optString(0));
  String r=sb.toString().trim();if(r.isEmpty())throw new Exception("Google translate empty");return r;}
 String myMemoryChunk(String zh)throws Exception{
  String url="https://api.mymemory.translated.net/get?q="+URLEncoder.encode(zh,"UTF-8")+"&langpair="+URLEncoder.encode("zh-CN|km","UTF-8");
  JSONObject o=new JSONObject(httpGet(url));
  String r=o.getJSONObject("responseData").optString("translatedText","").trim();
  String up=r.toUpperCase(Locale.US);
  if(r.isEmpty()||up.contains("MYMEMORY WARNING")||up.contains("QUERY LENGTH LIMIT")||up.contains("INVALID"))
   throw new Exception("MyMemory translate unavailable/quota");
  return r;}
 boolean lastTranslateFallback=false;
 String translateOne(String zh)throws Exception{
  String key=cacheKey(zh);String cached=prefs.getString(key,"");
  if(!cached.isEmpty())return cached;
  StringBuilder out=new StringBuilder();Exception last=null;
  for(String chunk:chunks(zh,400)){
   String got=null;
   for(int attempt=0;attempt<3&&got==null;attempt++){
    try{got=googleChunk(chunk);}
    catch(Exception e){last=e;if(attempt<2)Thread.sleep(attempt==0?900:2200);}}
   if(got==null){ // labelled fallback, smaller chunks (MyMemory byte limit)
    StringBuilder fb=new StringBuilder();
    for(String small:chunks(chunk,160)){
     String g=null;Exception le=null;
     for(int attempt=0;attempt<2&&g==null;attempt++){
      try{g=myMemoryChunk(small);}catch(Exception e){le=e;if(attempt==0)Thread.sleep(1200);}}
     if(g==null)throw le!=null?le:new Exception("Translate failed");
     if(fb.length()>0)fb.append(" ");fb.append(g);}
    got=fb.toString();lastTranslateFallback=true;
    log("Google translate blocked — MyMemory fallback used (labelled).");}
   if(out.length()>0)out.append(" ");out.append(got);}
  String r=out.toString().trim();
  if(r.isEmpty())throw last!=null?last:new Exception("Translate empty");
  prefs.edit().putString(key,r).apply();return r;}
 static class TrResult{String km="";int ok=0,fail=0;boolean fallback=false;}
 TrResult translateLines(String zh){
  TrResult res=new TrResult();lastTranslateFallback=false;
  List<Parsed> parsed=new ArrayList<>();
  LinkedHashMap<String,String> done=new LinkedHashMap<>();
  for(String raw:zh.split("\n")){if(raw.trim().isEmpty())continue;Parsed p=parseLine(raw);parsed.add(p);done.put(p.text,null);}
  // Bounded 2-worker translate, unique lines only; order/checkpoint preserved.
  java.util.concurrent.ExecutorService pool=java.util.concurrent.Executors.newFixedThreadPool(2);
  Map<String,java.util.concurrent.Future<String>> fut=new LinkedHashMap<>();
  for(String text:done.keySet())fut.put(text,pool.submit(()->translateOne(text)));
  pool.shutdown();
  for(Map.Entry<String,java.util.concurrent.Future<String>> e:fut.entrySet()){
   try{done.put(e.getKey(),e.getValue().get());}
   catch(Exception ex){log("Translate line failed ("+shortErr(ex.getCause()!=null?ex.getCause():ex)+") — kept successes.");}
   StringBuilder partialB=new StringBuilder();
   for(Parsed p:parsed){String km=done.get(p.text);if(km==null)continue;
    if(p.ms>=0)partialB.append(fmtTime(p.ms)).append(" ");partialB.append(km).append("\n");}
   String partial=partialB.toString().trim();
   prefs.edit().putString("km_script",partial).apply();
   ui(()->{if(kmText!=null)kmText.setText(partial);});
  }
  StringBuilder out=new StringBuilder();
  for(Parsed p:parsed){String km=done.get(p.text);
   if(km==null){res.fail++;continue;}res.ok++;
   if(p.ms>=0)out.append(fmtTime(p.ms)).append(" ");out.append(km).append("\n");}
  res.km=out.toString().trim();res.fallback=lastTranslateFallback;return res;}
 static class Parsed{long ms=-1;String text;}
 Parsed parseLine(String raw){Parsed p=new Parsed();p.text=raw.trim();
  java.util.regex.Matcher m=java.util.regex.Pattern.compile("^(\\d{1,2}):(\\d{2})\\s+(.*)$").matcher(p.text);
  if(m.matches()){p.ms=(Long.parseLong(m.group(1))*60+Long.parseLong(m.group(2)))*1000;p.text=m.group(3);}return p;}
 String fmtTime(long ms){return String.format("%02d:%02d",ms/60000,(ms/1000)%60);}
 void translatePhone(){String zh=zhText.getText().toString().trim();if(zh.isEmpty()){toast("No Chinese script yet bro — ONE-CLICK auto-listens.");return;}
  prefs.edit().putString("zh_script",zh).apply();clearError("Translating ZH → KM…");
  new Thread(()->{TrResult r=translateLines(zh);
   if(r.ok==0){String m="Translate failed all "+r.fail+" lines — "+ "check internet, retry in a minute bro.";
    toast(m);log(m);ui(()->status.setText("❌ "+m));setReady("ERROR",RED);return;}
   ui(()->kmText.setText(r.km));
   String m="Translated "+r.ok+" lines"+(r.fail>0?" · "+r.fail+" FAILED (kept successes)":"")+(r.fallback?" · MyMemory fallback":"")+".";
   log(m);clearError(m);setStep(1);}).start();}
 void micListen(){
  if(checkSelfPermission("android.permission.RECORD_AUDIO")!=android.content.pm.PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{"android.permission.RECORD_AUDIO"},9);toast("Allow mic, then tap MIC again bro");return;}
  if(!SpeechRecognizer.isRecognitionAvailable(this)){toast("No speech recognizer on this device — paste script instead bro");return;}
  if(recognizer!=null)recognizer.destroy();
  recognizer=SpeechRecognizer.createSpeechRecognizer(this);
  recognizer.setRecognitionListener(new RecognitionListener(){
   public void onResults(Bundle b){ArrayList<String> r=b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
    if(r!=null&&!r.isEmpty()){String cur=zhText.getText().toString();zhText.setText((cur+"\n"+r.get(0)).trim());log("Heard zh: "+r.get(0));}setReady("READY",GREEN);}
   public void onError(int e){log("Mic recognizer error "+e+" — paste script instead.");setReady("READY",GREEN);}
   public void onReadyForSpeech(Bundle b){setReady("LISTENING 🎙",RED);status.setText("Listening Chinese… play video sound near mic / speak.");}
   public void onBeginningOfSpeech(){}public void onRmsChanged(float v){}public void onBufferReceived(byte[] b){}
   public void onEndOfSpeech(){}public void onPartialResults(Bundle b){}public void onEvent(int t,Bundle b){}
  });
  Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
  i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
  i.putExtra(RecognizerIntent.EXTRA_LANGUAGE,"zh-CN");i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,false);
  recognizer.startListening(i);
 }
 List<RenderEngine.Line> buildLines(long durMs)throws Exception{
  String km=kmText.getText().toString().trim();
  if(km.isEmpty()){ // auto translate first, partial success continues loud
   String zh=zhText.getText().toString().trim();
   if(zh.isEmpty())throw new Exception("No Chinese heard yet bro — tap ONE-CLICK to auto-listen.");
   TrResult r=translateLines(zh);km=r.km;
   if(r.ok==0)throw new Exception("Translate failed all "+r.fail+" lines — check internet, retry in a minute bro.");
   if(r.fail>0)log("⚠ Translate partial: "+r.ok+" ok, "+r.fail+" failed — continuing with successes.");
   if(r.fallback)log("Translate used MyMemory fallback (labelled).");
   String fk=km;ui(()->kmText.setText(fk));prefs.edit().putString("km_script",km).apply();
  }
  List<RenderEngine.Line> lines=new ArrayList<>();
  for(String raw:km.split("\n")){if(raw.trim().isEmpty())continue;Parsed p=parseLine(raw);
   RenderEngine.Line l=new RenderEngine.Line();l.startMs=p.ms;l.km=p.text;lines.add(l);}
  if(lines.isEmpty())throw new Exception("No Khmer lines bro");
  // auto timing for untimed lines
  for(int i=0;i<lines.size();i++){RenderEngine.Line l=lines.get(i);
   if(l.startMs<0)l.startMs=durMs>0?(long)((double)i/lines.size()*durMs):i*4000L;}
  Collections.sort(lines,(a,b)->Long.compare(a.startMs,b.startMs));
  return lines;
 }
 void phoneDub(){if(working)return;
  boolean needAsr=zhText.getText().toString().trim().isEmpty()&&kmText.getText().toString().trim().isEmpty();
  if(needAsr&&!AsrEngine.modelReady(this)&&!asrConsent){
   new AlertDialog.Builder(this).setTitle("Download Chinese listen model?")
    .setMessage("ONE-CLICK will auto-listen Chinese from your video on this phone.\n\nOne-time download: 25 MB (sherpa-onnx Zipformer zh, SHA-256 checked). After that, listening works offline.")
    .setPositiveButton("Download 25MB + Dub",(d,w)->{asrConsent=true;phoneDub();})
    .setNegativeButton("Cancel",null).show();
   return;
  }
  working=true;cancelFlag=false;doneAlertPlayed=false;errorAlertPlayed=false;setReady("WORKING",RED);setStep(1);clearError("Working bro — auto-listen → translate → voice → render.");
  ui(()->{oneClick.setEnabled(false);oneClick.setAlpha(.5f);dlBtn.setEnabled(false);dlBtn.setAlpha(.78f);});
  prefs.edit().putString("zh_script",zhText.getText().toString()).putString("km_script",kmText.getText().toString()).apply();
  new Thread(()->{try{
   long durMs=0;try{MediaMetadataRetriever m=new MediaMetadataRetriever();m.setDataSource(this,videoUri);durMs=Long.parseLong(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));m.release();}catch(Exception ignored){}
   ui(()->{bar.setProgress(3);progressTxt.setText("Progress: 3%  Auto-listen Chinese");status.setText("Listening Chinese from video on phone…");});
   if(zhText.getText().toString().trim().isEmpty()&&kmText.getText().toString().trim().isEmpty()){
    AsrEngine asr=new AsrEngine(this,new AsrEngine.Cb(){
     public void progress(int pct,String stage){showProgress(Math.max(3,Math.min(45,pct)),stage);}
     public boolean cancelled(){return cancelFlag;}});
    List<String> heard=asr.transcribe(videoUri,durMs);
    String zhJoined=String.join("\n",heard);
    prefs.edit().putString("zh_script",zhJoined).apply();
    ui(()->zhText.setText(zhJoined));
    clearError("Listened "+heard.size()+" Chinese lines ✅ Translating…");
    log("Auto-listened "+heard.size()+" Chinese lines from video (on phone).");
   }
   ui(()->{bar.setProgress(48);progressTxt.setText("Progress: 48%  Translate ZH → KM");status.setText("Translating to Khmer…");});
   List<RenderEngine.Line> lines=buildLines(durMs);
   log(lines.size()+" Khmer lines, voice "+(sreymom?"Sreymom":"Piseth")+" "+voiceQuality()+" online (no install).");
   java.util.Set<String> engines=java.util.Collections.synchronizedSet(new java.util.HashSet<>());
   // Voice prefetch: bounded 2 workers (never turbo), each own engine/state.
   final long durMsFinal=durMs;
   java.util.concurrent.ExecutorService vpool=java.util.concurrent.Executors.newFixedThreadPool(2);
   List<java.util.concurrent.Future<?>> vfuts=new ArrayList<>();
   List<Exception> verrors=Collections.synchronizedList(new ArrayList<>());
   java.util.concurrent.atomic.AtomicInteger vdone=new java.util.concurrent.atomic.AtomicInteger();
   for(int i=0;i<lines.size();i++){
    final int idx=i;RenderEngine.Line l=lines.get(i);
    vfuts.add(vpool.submit(()->{
     if(cancelFlag)throw new Exception("Cancelled — script checkpoint kept, tap ONE-CLICK to resume.");
     VoiceEngine ve=new VoiceEngine(this,m->log(m));
     l.wav=ve.synth(l.km,sreymom,voiceQuality());engines.add(ve.lastEngine);
     long slotEnd=(idx+1<lines.size()?lines.get(idx+1).startMs:(durMsFinal>0?durMsFinal:l.startMs+8000));
     long target=Math.max(1200,slotEnd-l.startMs-150);
     l.wav=ve.fitToSlot(l.wav,target);
     if(!ve.lastFit.isEmpty())log("Line "+(idx+1)+" "+ve.lastFit+".");
     int doneN=vdone.incrementAndGet();
     showProgress(50+(int)(12.0*doneN/lines.size()),"Khmer voice "+doneN+"/"+lines.size()+" ("+(sreymom?"Sreymom":"Piseth")+" online x2)");
     return null;
    }));
   }
   vpool.shutdown();
   for(int i=0;i<vfuts.size();i++){
    try{vfuts.get(i).get();}
    catch(Exception ex){
     Throwable cause=ex.getCause()!=null?ex.getCause():ex;
     if(cancelFlag||String.valueOf(cause.getMessage()).contains("Cancelled"))throw new Exception("Cancelled — script checkpoint kept, tap ONE-CLICK to resume.");
     verrors.add(cause instanceof Exception?(Exception)cause:new Exception(cause));
     // Phone TTS fallback stays sequential/labelled below.
     if(!ttsReady)throw (cause instanceof Exception?(Exception)cause:new Exception(cause));
     RenderEngine.Line l=lines.get(i);
     log("Line "+(i+1)+" online voice failed — phone TTS last fallback (labelled).");
     File dir2=new File(getCacheDir(),"dub");dir2.mkdirs();File wav=new File(dir2,"line"+i+".wav");l.wav=wav;
     tts.setLanguage(new Locale("km","KH"));tts.setPitch(sreymom?1.1f:0.85f);
     final java.util.concurrent.CountDownLatch latch=new java.util.concurrent.CountDownLatch(1);
     tts.setOnUtteranceProgressListener(new UtteranceProgressListener(){
      public void onStart(String id){}
      public void onDone(String id){latch.countDown();}
      public void onError(String id){latch.countDown();}});
     Bundle params=new Bundle();params.putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID,"l"+i);
     if(tts.synthesizeToFile(l.km,params,wav,"l"+i)!=TextToSpeech.SUCCESS)throw verrors.get(verrors.size()-1);
     latch.await(60,java.util.concurrent.TimeUnit.SECONDS);
     if(!wav.exists()||wav.length()<512)throw verrors.get(verrors.size()-1);
     engines.add("phone TTS last fallback");
    }
   }
   log("Voice engine: "+String.join(", ",engines));
   File dir=new File(getCacheDir(),"dub");dir.mkdirs();
   RenderEngine eng=new RenderEngine(this,new RenderEngine.Cb(){
    public void progress(int pct,String stage){showProgress(Math.max(62,Math.min(100,pct)),stage);}
    public boolean cancelled(){return cancelFlag;}});
   log("Render mode: "+renderModeName()+" · voice/translate x2 · progress throttled");
   lastOut=eng.render(videoUri,lines,ovVisible[OV_COVER],ovVisible[OV_SUB],sfxSw.isChecked(),0.12f,dir,renderMode,overlayConfig());
   log("Output probe: "+eng.lastProbe+" · frames in/out/drop "+eng.framesIn+"/"+eng.framesOut+"/"+eng.framesDropped);
   ui(()->{bar.setProgress(100);progressTxt.setText("Progress: 100% DONE ✅");status.setText("Done on phone! Tap SAVE KHMER MP4.");dlBtn.setEnabled(true);dlBtn.setAlpha(1f);});
   setStep(2);setReady("DONE ✅",GREEN);doneSound();notifyDone();log("DONE 100% on phone — "+lastOut.getName()+" ("+(lastOut.length()/1048576)+" MB)");
  }catch(Exception e){log("Error: "+shortErr(e));ui(()->{bar.setProgress(0);progressTxt.setText("Progress: — stopped");status.setText("❌ "+shortErr(e));});setReady("ERROR",RED);doneSoundErr();}
  finally{working=false;ui(()->{oneClick.setEnabled(true);oneClick.setAlpha(1f);});}}).start();}
 void saveResult(){if(lastOut==null||!lastOut.exists()){toast("No finished video yet bro");return;}
  new Thread(()->{try{String name="NPRO-Khmer-"+System.currentTimeMillis()+".mp4";Uri dest;
   if(Build.VERSION.SDK_INT>=29){ContentValues v=new ContentValues();v.put(MediaStore.Downloads.DISPLAY_NAME,name);v.put(MediaStore.Downloads.MIME_TYPE,"video/mp4");v.put(MediaStore.Downloads.RELATIVE_PATH,"Download/NPRO-Dub");dest=getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,v);}
   else{dest=Uri.fromFile(new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),name));}
   InputStream in=new FileInputStream(lastOut);if(dest==null)throw new Exception("Save destination unavailable");OutputStream out=getContentResolver().openOutputStream(dest);if(out==null)throw new Exception("Save stream unavailable");byte[] buf=new byte[512*1024];int n;long got=0;
   while((n=in.read(buf))>0){out.write(buf,0,n);got+=n;}
   out.close();in.close();
   String hist=name+"  •  "+(got/1048576)+" MB  •  "+new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm").format(new Date());
   prefs.edit().putString("history",(hist+"\n"+prefs.getString("history","")).trim()).apply();
   ui(()->{historyTxt.setText(prefs.getString("history",""));status.setText("✅ Saved Downloads/NPRO-Dub/"+name);progressTxt.setText("Progress: 100% DONE ✅");bar.setProgress(100);});setReady("DONE ✅",GREEN);log("Saved "+name);
  }catch(Exception e){log("Save failed: "+shortErr(e));toast("Save failed: "+shortErr(e));}}).start();}
 void speakKm(String s){if(s==null||s.trim().isEmpty()){toast("No Khmer text yet bro");return;}
  String first=s.trim().split("\n")[0].replaceAll("^\\d{1,2}:\\d{2} ","");
  playOnlineVoice(first,sreymom);}
 void exportSrt(){String km=kmText.getText().toString().trim();if(km.isEmpty()){toast("Translate first bro");return;}
  new Thread(()->{try{String name="NPRO-Khmer-"+System.currentTimeMillis()+".srt";String body="1\n00:00:00,000 --> 00:00:05,000\n"+km+"\n";
   if(Build.VERSION.SDK_INT>=29){ContentValues v=new ContentValues();v.put(MediaStore.Downloads.DISPLAY_NAME,name);v.put(MediaStore.Downloads.MIME_TYPE,"text/plain");v.put(MediaStore.Downloads.RELATIVE_PATH,"Download/NPRO-Dub");Uri u=getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,v);OutputStream o=getContentResolver().openOutputStream(u);o.write(body.getBytes(StandardCharsets.UTF_8));o.close();}
   else{File f=new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),name);FileOutputStream o=new FileOutputStream(f);o.write(body.getBytes(StandardCharsets.UTF_8));o.close();}
   toast("SRT saved to Downloads/NPRO-Dub");log("SRT exported "+name);
  }catch(Exception e){toast("SRT failed: "+shortErr(e));}}).start();}
 void vibrateAlert(long[] pattern){
  if(!prefs.getBoolean("done_vibrate",true))return;
  try{Vibrator vib=(Vibrator)getSystemService(VIBRATOR_SERVICE);if(vib==null)return;
   if(Build.VERSION.SDK_INT>=26)vib.vibrate(VibrationEffect.createWaveform(pattern,-1));
   else vib.vibrate(pattern,-1);}catch(Exception ignored){}}
 void playDoneAlert(boolean test){
  if(!test&&doneAlertPlayed)return;doneAlertPlayed=true;
  if(test||prefs.getBoolean("done_sound",true)){
   try{ToneGenerator t=new ToneGenerator(AudioManager.STREAM_NOTIFICATION,100);
    t.startTone(ToneGenerator.TONE_PROP_ACK,300);
    handler.postDelayed(()->{try{t.startTone(ToneGenerator.TONE_PROP_BEEP,220);}catch(Exception ignored){}},340);
    handler.postDelayed(()->{try{t.startTone(ToneGenerator.TONE_PROP_ACK,420);t.release();}catch(Exception ignored){}},620);
   }catch(Exception ignored){}}
  vibrateAlert(new long[]{0,180,90,180});
 }
 void doneSound(){playDoneAlert(false);}
 void doneSoundErr(){
  if(errorAlertPlayed)return;errorAlertPlayed=true;
  if(prefs.getBoolean("done_sound",true)){
   try{ToneGenerator t=new ToneGenerator(AudioManager.STREAM_NOTIFICATION,90);
    t.startTone(ToneGenerator.TONE_PROP_NACK,450);
    handler.postDelayed(()->{try{t.startTone(ToneGenerator.TONE_PROP_NACK,450);t.release();}catch(Exception ignored){}},520);
   }catch(Exception ignored){}}
  vibrateAlert(new long[]{0,350,120,350});
 }
 void notifyDone(){try{NotificationManager nm=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
  if(Build.VERSION.SDK_INT>=26)nm.createNotificationChannel(new NotificationChannel("done","Dub done",NotificationManager.IMPORTANCE_HIGH));
  Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,"done"):new Notification.Builder(this);
  nm.notify(1,b.setSmallIcon(R.drawable.ic_launcher).setContentTitle("NPRO Dub DONE ✅").setContentText("Khmer MP4 ready — tap DOWNLOAD in app.").setAutoCancel(true).build());}catch(Exception ignored){}}
 protected void onDestroy(){if(tts!=null)tts.shutdown();super.onDestroy();}
}
