package com.npro.zhkhdub;
import android.app.*;import android.content.*;import android.content.res.*;import android.database.Cursor;import android.graphics.*;
import android.graphics.drawable.*;import android.media.*;import android.net.Uri;import android.os.*;
import android.provider.*;import android.speech.tts.*;import android.speech.*;import android.view.*;import android.widget.*;
import org.json.*;import java.io.*;import java.net.*;import java.nio.charset.StandardCharsets;import java.util.*;

public class MainActivity extends Activity {
 static final int BG=0xFF0B0D14,PANEL=0xFF141924,PANEL2=0xFF1D2230,LINE=0xFF2A3040,RED=0xFFFF3B53,RED2=0xFFE0283E,TXT=0xFFF4F6F8,MUT=0xFF8E9AA8,GREEN=0xFF10B981;
 SharedPreferences prefs; TextView status,readyPill,fileTxt,progressTxt,logTxt,historyTxt,step1,step2,step3;
 EditText zhText,kmText; VideoView video; View playOverlay,coverBox; TextView subOverlay,wmOverlay; FrameLayout videoFrame,videoBox; int videoW=16,videoH=9;
 LinearLayout pisethCard,sreymomCard,overlayBar; TextView overlayHint; View overlayHandle; Switch soundSw,vibrateSw; UpdateManager updateMgr; EditText updateUrlEdit; TextView updateStatusTxt;
 // Live-preview overlay editor: normalized x,y,w,h (exact % of video) shared preview=export.
 static final int OV_COVER=0,OV_SUB=1,OV_WM=2;
 float[][] ovGeom={{.04f,.84f,.92f,.13f},{.04f,.66f,.92f,.16f},{.03f,.025f,.45f,.07f}};
 boolean[] ovVisible={true,false,true}; int ovSelected=-1;
 String ovSubText="សួស្តីបង! នេះជាអក្សររត់ខ្មែរ",ovWmText="ពិភពរឿងភាគថ្មីៗ";
 float ovSubSize=4.5f,ovWmSize=3.5f; int ovSubColor=Color.WHITE,ovWmColor=Color.WHITE,ovCoverColor=0xF2111111;
 boolean doneAlertPlayed=false,errorAlertPlayed=false; Button naturalBtn,balancedBtn,autoBtn,smoothBtn,balancedRenderBtn,qualityBtn; boolean naturalVoice=true; int renderMode=3;
 TextView perfTxt; ImageView thumbView; EditorView editor; FrameLayout appRoot,styleSheet; boolean styleSheetExpanded=true; int styleSheetIdx=-1,styleSheetScroll=0; ScrollView mainScroll; java.util.List<Layer> layers=new ArrayList<>(); int selLayer=-1;
 java.util.Deque<String> undoStack=new ArrayDeque<>(),redoStack=new ArrayDeque<>(); LinearLayout nudgeBar; boolean safeZoneOn=false; Button undoBtn,redoBtn; PerfEngine.Probe lastProbe=null; PerfEngine.Profile lastProfile=null;
 long jobStartAt=0; static volatile java.util.concurrent.ExecutorService activePool=null; long lastJobSaveAt=0; Switch sfxSw,coverSw,subSw; SeekBar seekBar; TextView seekTxt; boolean seekScrub=false; ProgressBar bar; Button oneClick,dlBtn;
 Uri videoUri; String videoName=""; boolean sreymom=false,working=false,asrConsent=false;String lastLogMsg="";long lastLogAt=0; static volatile boolean cancelFlag=false; File lastOut=null; SpeechRecognizer recognizer;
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
  String eta="";
  if(jobStartAt>0&&pct>=5&&pct<100){long elapsed=now-jobStartAt;
   long remain=elapsed*(100-pct)/Math.max(1,pct);
   eta=" · elapsed "+fmtClock(elapsed)+" · ETA "+fmtClock(remain);}
  final String etaF=eta;
  ui(()->{if(bar!=null)bar.setProgress(pct);if(progressTxt!=null)progressTxt.setText("Progress: "+pct+"%  "+m+etaF);if(status!=null)status.setText(m);});}
 static String fmtClock(long ms){long sec=Math.max(0,ms/1000);
  return sec>=3600?String.format(Locale.US,"%d:%02d:%02d",sec/3600,(sec/60)%60,sec%60)
   :String.format(Locale.US,"%d:%02d",sec/60,sec%60);}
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
   v.setVisibility(View.GONE); // v3.4 legacy views OFF — EditorView layers are the only preview draw (double watermark fix)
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
 void refreshOverlay(){refreshEditor();}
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
  c.wmText=ovWmText;c.layers=new ArrayList<>();for(Layer l:layers)c.layers.add(l.copy());return c;
 }

 // ---------- v3.2 LIVE EDITOR PRO ----------
 Button toolBtn(LinearLayout parent,String label,View.OnClickListener cb){
  Button b=new Button(this);b.setText(label);b.setTextSize(13);b.setTypeface(Typeface.DEFAULT_BOLD);
  b.setTextColor(Color.WHITE);b.setBackground(gd(PANEL2,14,LINE));b.setAllCaps(false);b.setSingleLine(true);b.setPadding(dp(2),0,dp(2),0);b.setMinWidth(0);b.setMinimumWidth(0);
  LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(50),1);p.setMargins(dp(2),dp(4),dp(2),dp(4));
  b.setLayoutParams(p);b.setOnClickListener(cb);parent.addView(b);return b;}
 java.util.List<Layer> defaultLayers(){
  java.util.List<Layer> ls=new ArrayList<>();
  Layer cover=new Layer();cover.type=Layer.COVER;cover.name="Cover Chinese";
  cover.x=ovGeom[0][0];cover.y=ovGeom[0][1];cover.w=ovGeom[0][2];cover.h=ovGeom[0][3];
  cover.visible=ovVisible[0];cover.coverColor=ovCoverColor;cover.coverStyle=Layer.COVER_BLUR;cover.opacity=.92f;cover.radiusPct=18;ls.add(cover);
  Layer sub=new Layer();sub.type=Layer.SUB;sub.name="Khmer Subtitle";
  sub.x=ovGeom[1][0];sub.y=ovGeom[1][1];sub.w=ovGeom[1][2];sub.h=ovGeom[1][3];
  sub.visible=ovVisible[1];sub.text=ovSubText;sub.sizePct=ovSubSize;sub.color=ovSubColor;ls.add(sub);
  Layer wm=new Layer();wm.type=Layer.WM;wm.name="Watermark";
  wm.x=ovGeom[2][0];wm.y=ovGeom[2][1];wm.w=ovGeom[2][2];wm.h=ovGeom[2][3];
  wm.visible=ovVisible[2];wm.text=ovWmText;wm.sizePct=ovWmSize;wm.color=ovWmColor;wm.align=0;ls.add(wm);
  return ls;}
 void loadLayers(){
  String j=prefs.getString("layers_v32","");
  layers=j.isEmpty()?new ArrayList<>():Layer.listFromJson(j);
  if(layers.isEmpty()){layers=defaultLayers();}
  // v3.4 dedupe migration: exactly ONE watermark/subtitle/cover (keep first = user position).
  // Duplicate WM layers + legacy wmOverlay draw caused top-left+top-right double watermark.
  java.util.Set<Integer> seen=new java.util.HashSet<>();int removed=0;
  java.util.Iterator<Layer> it=layers.iterator();
  while(it.hasNext()){Layer l=it.next();
   if((l.type==Layer.WM||l.type==Layer.SUB||l.type==Layer.COVER)&&!seen.add(l.type)){it.remove();removed++;}}
  // v3.4: cover default = BLUR (was black, toggle said blur). One-time migrate existing black cover.
  if(!prefs.getBoolean("v34_blur_migrated",false)){
   Layer c=firstLayer(Layer.COVER);
   if(c!=null&&c.coverStyle==Layer.COVER_BLACK){c.coverStyle=Layer.COVER_BLUR;c.opacity=.92f;if(c.radiusPct<=0)c.radiusPct=18;}
   prefs.edit().putBoolean("v34_blur_migrated",true).apply();}
  saveLayers();
  final int removedF=removed;if(removedF>0)handler.postDelayed(()->log("Fixed duplicate layers: removed "+removedF+" extra (one watermark kept)."),800);
  safeZoneOn=prefs.getBoolean("safe_zone",false);}
 void saveLayers(){prefs.edit().putString("layers_v32",Layer.listToJson(layers))
   .putBoolean("safe_zone",safeZoneOn).apply();
  Layer c=firstLayer(Layer.COVER),su=firstLayer(Layer.SUB);
  if(c!=null)ovVisible[0]=c.visible;if(su!=null)ovVisible[1]=su.visible;}
 Layer firstLayer(int type){for(Layer l:layers)if(l.type==type)return l;return null;}
 boolean layerVisible(int type){Layer l=firstLayer(type);return l!=null&&l.visible;}
 void pushUndo(){undoStack.push(Layer.listToJson(layers));
  while(undoStack.size()>50)undoStack.removeLast();redoStack.clear();refreshUndoBtns();}
 void doUndo(){if(undoStack.isEmpty()){toast("Nothing to undo bro");return;}
  redoStack.push(Layer.listToJson(layers));layers=Layer.listFromJson(undoStack.pop());
  if(selLayer>=layers.size())selLayer=-1;saveLayers();refreshEditor();}
 void doRedo(){if(redoStack.isEmpty()){toast("Nothing to redo bro");return;}
  undoStack.push(Layer.listToJson(layers));layers=Layer.listFromJson(redoStack.pop());
  if(selLayer>=layers.size())selLayer=-1;saveLayers();refreshEditor();}
 void refreshUndoBtns(){if(undoBtn!=null)undoBtn.setAlpha(undoStack.isEmpty() ? .45f:1f);
  if(redoBtn!=null)redoBtn.setAlpha(redoStack.isEmpty() ? .45f:1f);}
 void refreshEditor(){
  if(editor!=null){Layer su=firstLayer(Layer.SUB);
   editor.safeZone=safeZoneOn;
   editor.setLayers(layers,selLayer,su!=null?su.text:ovSubText);}
  if(overlayHint!=null)overlayHint.setText(selLayer>=0&&selLayer<layers.size()?
   layers.get(selLayer).name+" selected — drag · pinch scale/rotate · corners resize · ↻ rotate · double-tap style":
   "Tap any layer in preview — drag, pinch, rotate. ☰ Layers for order/lock/hide.");
  if(nudgeBar!=null)nudgeBar.setVisibility(selLayer>=0?View.VISIBLE:View.GONE);
  if(coverSw!=null&&coverSw.isChecked()!=layerVisible(Layer.COVER))coverSw.setChecked(layerVisible(Layer.COVER));
  if(subSw!=null&&subSw.isChecked()!=layerVisible(Layer.SUB))subSw.setChecked(layerVisible(Layer.SUB));
  refreshUndoBtns();}
 void nudgeLayer(int dir){if(selLayer<0||selLayer>=layers.size())return;Layer l=layers.get(selLayer);
  if(l.locked){toast("Layer locked 🔒");return;}pushUndo();float st=.005f;
  if(dir==0)l.x-=st;else if(dir==1)l.y-=st;else if(dir==2)l.y+=st;else if(dir==3)l.x+=st;
  else{l.x=(1-l.w)/2f;l.y=(1-l.h)/2f;}
  l.clamp();saveLayers();refreshEditor();}
 void addTextLayer(){pushUndo();Layer l=new Layer();l.type=Layer.TEXT;
  l.name="Text "+(layers.size()+1);l.text="អក្សរថ្មី";l.x=.25f;l.y=.42f;l.w=.5f;l.h=.1f;l.sizePct=5f;
  layers.add(l);selLayer=layers.size()-1;saveLayers();refreshEditor();editLayerStyle(selLayer);}
 void pickLogo(){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("image/*");
  i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,43);}
 void addLogoLayer(Uri uri){
  new Thread(()->{try{
   File dir=new File(getFilesDir(),"logos");dir.mkdirs();
   File f=new File(dir,"logo_"+System.currentTimeMillis()+".img");
   try(InputStream in=getContentResolver().openInputStream(uri);FileOutputStream o=new FileOutputStream(f)){
    byte[] buf=new byte[65536];int n;while((n=in.read(buf))>0)o.write(buf,0,n);}
   ui(()->{pushUndo();Layer l=new Layer();l.type=Layer.LOGO;l.name="Logo";
    l.imagePath=f.getAbsolutePath();l.x=.78f;l.y=.03f;l.w=.18f;l.h=.12f;
    layers.add(l);selLayer=layers.size()-1;saveLayers();refreshEditor();
    log("Logo layer added — drag/pinch in preview, export burns same place.");});
  }catch(Exception e){log("Logo add failed: "+shortErr(e));}}).start();}
 void showLayerMenu(int idx){if(idx<0||idx>=layers.size())return;Layer l=layers.get(idx);
  String[] items={"✎ Style / customize","⧉ Duplicate",l.visible?"🙈 Hide":"👁 Show",
   l.locked?"🔓 Unlock":"🔒 Lock","⬆ Bring forward","⬇ Send backward","🗑 Delete","✓ Done"};
  new AlertDialog.Builder(this).setTitle(l.name+" ("+l.typeName()+")").setItems(items,(d,w)->{
   if(w==0)editLayerStyle(idx);
   else if(w==1)duplicateLayer(idx);
   else if(w==2){pushUndo();l.visible=!l.visible;saveLayers();refreshEditor();}
   else if(w==3){pushUndo();l.locked=!l.locked;saveLayers();refreshEditor();}
   else if(w==4)moveLayer(idx,1);else if(w==5)moveLayer(idx,-1);
   else if(w==6)deleteLayer(idx);else{selLayer=-1;refreshEditor();}}).show();}
 void duplicateLayer(int idx){pushUndo();Layer c=layers.get(idx).copy();
  c.name=c.name+" copy";c.x+=.03f;c.y+=.03f;c.clamp();
  layers.add(Math.min(layers.size(),idx+1),c);selLayer=idx+1;saveLayers();refreshEditor();}
 void deleteLayer(int idx){pushUndo();String n=layers.get(idx).name;
  layers.remove(idx);selLayer=-1;saveLayers();refreshEditor();log("Deleted layer: "+n+" (Undo can bring back)");}
 void moveLayer(int idx,int dir){int to=idx+dir;if(to<0||to>=layers.size())return;
  pushUndo();Layer l=layers.remove(idx);layers.add(to,l);selLayer=to;saveLayers();refreshEditor();}
 void showLayersDialog(){
  LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);
  box.setPadding(dp(14),dp(6),dp(14),dp(6));
  box.addView(tv("Top layer draws last (front). Tap name = select in preview.",12,MUT,false));
  for(int i=layers.size()-1;i>=0;i--){final int idx=i;Layer l=layers.get(i);
   LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);
   row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(6),dp(4),dp(6),dp(4));
   row.setBackground(gd(idx==selLayer?0xFF2A1220:PANEL2,12,idx==selLayer?RED:LINE));
   TextView nm=tv((l.visible?"":"🙈 ")+(l.locked?"🔒 ":"")+l.name+"\n"+l.typeName(),14,TXT,true);
   nm.setOnClickListener(v->{selLayer=idx;refreshEditor();});
   row.addView(nm,new LinearLayout.LayoutParams(0,-2,1));
   String[] acts={"👁","🔒","⬆","⬇","⧉","🗑"};
   for(int a=0;a<acts.length;a++){final int act=a;Button b=new Button(this);b.setText(acts[a]);
    b.setTextSize(14);b.setBackground(gd(PANEL,10,LINE));b.setTextColor(Color.WHITE);
    b.setLayoutParams(new LinearLayout.LayoutParams(dp(46),dp(46)));
    b.setOnClickListener(v->{selLayer=idx;
     if(act==0){pushUndo();l.visible=!l.visible;saveLayers();refreshEditor();}
     else if(act==1){pushUndo();l.locked=!l.locked;saveLayers();refreshEditor();}
     else if(act==2)moveLayer(idx,1);else if(act==3)moveLayer(idx,-1);
     else if(act==4)duplicateLayer(idx);else deleteLayer(idx);
     showLayersDialog();});
    row.addView(b);}
   LinearLayout.LayoutParams rp=lp(-1,-2,3,3);row.setLayoutParams(rp);box.addView(row);}
  ScrollView sv=new ScrollView(this);sv.addView(box);
  AlertDialog dlg=new AlertDialog.Builder(this).setTitle("☰ Layers ("+layers.size()+")")
   .setView(sv).setPositiveButton("✓ Done",null)
   .setNeutralButton("+ Text",(d,w)->addTextLayer()).create();
  dlg.show();}
 SeekBar slider(LinearLayout box,String label,int max,int prog,java.util.function.IntConsumer onChange){
  LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity(Gravity.CENTER_VERTICAL);
  TextView t=tv(label,12,TXT,true);t.setSingleLine(false);
  TextView val=tv(sliderValue(label,prog),12,GREEN,true);val.setGravity(Gravity.END);
  row.addView(t,new LinearLayout.LayoutParams(0,-2,1));row.addView(val,new LinearLayout.LayoutParams(dp(64),-2));box.addView(row);
  SeekBar b=new SeekBar(this);b.setMax(max);b.setProgress(Math.max(0,Math.min(max,prog)));b.setPadding(dp(4),0,dp(4),0);
  b.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   public void onProgressChanged(SeekBar sb,int p,boolean u){val.setText(sliderValue(label,p));if(u)onChange.accept(p);}
   public void onStartTrackingTouch(SeekBar sb){}public void onStopTrackingTouch(SeekBar sb){saveLayers();}});
  box.addView(b,new LinearLayout.LayoutParams(-1,dp(34)));return b;}
 String sliderValue(String label,int p){
  if(label.contains("Font size"))return String.format(Locale.US,"%.1f%%",1.5f+p/10f);
  if(label.contains("Line spacing"))return String.format(Locale.US,"%.2fx",.8f+p/100f);
  if(label.contains("Rotation"))return (p-180)+"°";
  if(label.contains("Width"))return Math.round(4+p)+"%";
  if(label.contains("Height"))return Math.round(2+p)+"%";
  if(label.contains("Opacity")||label.contains("opacity"))return p+"%";
  return String.valueOf(p);}
 Button sheetBtn(String text,int bg){
  Button b=new Button(this);b.setText(text);b.setAllCaps(false);b.setSingleLine(false);b.setMaxLines(2);
  b.setTextSize(12);b.setTypeface(Typeface.DEFAULT_BOLD);b.setGravity(Gravity.CENTER);
  b.setIncludeFontPadding(false);b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(dp(48));
  b.setPadding(dp(4),dp(5),dp(4),dp(5));b.setTextColor(Color.WHITE);b.setBackground(gd(bg,12,LINE));return b;}
 void addGrid(LinearLayout box,java.util.List<Button> buttons,int cols){
  for(int i=0;i<buttons.size();i+=cols){
   LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);
   for(int j=0;j<cols;j++){
    if(i+j<buttons.size()){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(50),1);
     p.setMargins(dp(2),dp(3),dp(2),dp(3));row.addView(buttons.get(i+j),p);}
    else row.addView(new View(this),new LinearLayout.LayoutParams(0,dp(50),1));
   }box.addView(row);}}
 void swatches(LinearLayout box,String label,int[] cols,String[] names,java.util.function.IntConsumer onPick){
  box.addView(tv(label,12,TXT,true));
  java.util.List<Button> bs=new ArrayList<>();
  for(int i=0;i<cols.length;i++){final int c=cols[i];Button b=sheetBtn("●\n"+names[i],c);
   b.setTextColor(c==Color.WHITE||c==0xFFFFD54F||c==0xF2FFFFFF||c==0xF2FFD54F?Color.BLACK:Color.WHITE);
   b.setOnClickListener(v->{onPick.accept(c);saveLayers();if(editor!=null)editor.invalidate();});bs.add(b);}
  addGrid(box,bs,3);}
 void closeStyleSheet(){
  if(styleSheet!=null&&styleSheet.getParent()!=null)((ViewGroup)styleSheet.getParent()).removeView(styleSheet);
  styleSheet=null;styleSheetIdx=-1;saveLayers();refreshEditor();}
 void showStyleSheet(LinearLayout content,String title,int idx){
  boolean same=styleSheetIdx==idx;if(!same)styleSheetScroll=0;
  closeStyleSheet();styleSheetIdx=idx;styleSheetExpanded=true;
  if(mainScroll!=null)mainScroll.post(()->mainScroll.smoothScrollTo(0,0));
  if(appRoot==null)return;
  int widthDp=getResources().getConfiguration().screenWidthDp;
  int heightDp=getResources().getConfiguration().screenHeightDp;
  boolean tablet=Math.min(widthDp,heightDp)>=600;
  styleSheet=new FrameLayout(this);styleSheet.setClickable(true);
  styleSheet.setBackground(gd(0xF2181D2A,tablet?18:22,LINE));styleSheet.setElevation(dp(18));
  LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);
  panel.setPadding(dp(12),dp(5),dp(12),dp(8));
  TextView handle=tv(tablet?"‹  drag  ›":"━━━  drag down / up  ━━━",11,MUT,true);
  handle.setGravity(Gravity.CENTER);handle.setPadding(0,dp(3),0,dp(3));panel.addView(handle);
  LinearLayout head=new LinearLayout(this);head.setOrientation(LinearLayout.HORIZONTAL);head.setGravity(Gravity.CENTER_VERTICAL);
  TextView ttl=tv(title,16,TXT,true);ttl.setSingleLine(false);head.addView(ttl,new LinearLayout.LayoutParams(0,-2,1));
  Button collapse=sheetBtn("Collapse",PANEL2);collapse.setLayoutParams(new LinearLayout.LayoutParams(dp(92),dp(42)));head.addView(collapse);
  Button done=sheetBtn("✓ Done",RED);done.setLayoutParams(new LinearLayout.LayoutParams(dp(82),dp(42)));
  LinearLayout.LayoutParams dpDone=(LinearLayout.LayoutParams)done.getLayoutParams();dpDone.setMargins(dp(5),0,0,0);head.addView(done);
  panel.addView(head);
  panel.addView(tv("Live preview stays visible above — changes show immediately.",11,MUT,false));
  ScrollView sv=new ScrollView(this);sv.setFillViewport(false);sv.setClipToPadding(false);
  sv.addView(content);panel.addView(sv,new LinearLayout.LayoutParams(-1,0,1));
  sv.setOnScrollChangeListener((v,x,y,ox,oy)->styleSheetScroll=y);
  sv.post(()->sv.scrollTo(0,styleSheetScroll));
  styleSheet.addView(panel,new FrameLayout.LayoutParams(-1,-1));
  FrameLayout.LayoutParams lp;
  if(tablet){lp=new FrameLayout.LayoutParams(dp(380),-1);lp.gravity=Gravity.END|Gravity.CENTER_VERTICAL;
   lp.setMargins(0,dp(10),dp(10),dp(10));}
  else{int h=(int)(getResources().getDisplayMetrics().heightPixels*.45f);
   lp=new FrameLayout.LayoutParams(-1,h);lp.gravity=Gravity.BOTTOM;lp.setMargins(dp(6),0,dp(6),dp(6));}
  appRoot.addView(styleSheet,lp);styleSheet.bringToFront();
  Runnable toggle=()->{
   styleSheetExpanded=!styleSheetExpanded;collapse.setText(styleSheetExpanded?"Collapse":"Expand");
   FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)styleSheet.getLayoutParams();
   if(tablet)p.width=dp(styleSheetExpanded?380:300);
   else p.height=(int)(getResources().getDisplayMetrics().heightPixels*(styleSheetExpanded?.45f:.22f));
   styleSheet.setLayoutParams(p);};
  collapse.setOnClickListener(v->toggle.run());
  done.setOnClickListener(v->closeStyleSheet());
  final float[] down={0,0};final int[] start={0};final boolean[] dragged={false};
  handle.setOnTouchListener((v,ev)->{
   if(ev.getActionMasked()==MotionEvent.ACTION_DOWN){down[0]=ev.getRawX();down[1]=ev.getRawY();
    FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)styleSheet.getLayoutParams();
    start[0]=tablet?p.width:p.height;dragged[0]=false;return true;}
   if(ev.getActionMasked()==MotionEvent.ACTION_MOVE){
    FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)styleSheet.getLayoutParams();
    if(tablet){int nw=start[0]+(int)(down[0]-ev.getRawX());p.width=Math.max(dp(280),Math.min(dp(460),nw));
     if(Math.abs(ev.getRawX()-down[0])>dp(8))dragged[0]=true;}
    else{int nh=start[0]+(int)(down[1]-ev.getRawY());
     int min=(int)(getResources().getDisplayMetrics().heightPixels*.18f);
     int max=(int)(getResources().getDisplayMetrics().heightPixels*.45f);
     p.height=Math.max(min,Math.min(max,nh));
     if(Math.abs(ev.getRawY()-down[1])>dp(8))dragged[0]=true;
     styleSheetExpanded=p.height>max*.8f;collapse.setText(styleSheetExpanded?"Collapse":"Expand");}
    styleSheet.setLayoutParams(p);return true;}
   if(ev.getActionMasked()==MotionEvent.ACTION_UP&&!dragged[0])toggle.run();
   return true;});
 }
 void editLayerStyle(int idx){if(idx<0||idx>=layers.size())return;selLayer=idx;refreshEditor();Layer l=layers.get(idx);
  if(styleSheetIdx!=idx)pushUndo();
  LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);
  box.setPadding(dp(4),dp(4),dp(4),dp(10));
  EditText nameIn=edit("Layer name",1);nameIn.setText(l.name);box.addView(nameIn);
  nameIn.addTextChangedListener(new android.text.TextWatcher(){
   public void beforeTextChanged(CharSequence a,int b,int c,int d){}
   public void onTextChanged(CharSequence a,int b,int c,int d){}
   public void afterTextChanged(android.text.Editable e){String n=nameIn.getText().toString().trim();
    if(!n.isEmpty())l.name=n;}});
  if(l.type!=Layer.COVER&&l.type!=Layer.LOGO){
   EditText textIn=edit(l.type==Layer.SUB?"Subtitle demo text (export = real Khmer line)":"Text",2);
   textIn.setText(l.text);box.addView(textIn);
   textIn.addTextChangedListener(new android.text.TextWatcher(){
    public void beforeTextChanged(CharSequence a,int b,int c,int d){}
    public void onTextChanged(CharSequence a,int b,int c,int d){}
    public void afterTextChanged(android.text.Editable e){l.text=textIn.getText().toString();
     if(editor!=null)editor.setLayers(layers,selLayer,firstLayer(Layer.SUB)!=null?firstLayer(Layer.SUB).text:"");}});
   Button fontBtn=bigBtn("Font: "+Layer.FONT_NAMES[l.font]+"  (tap = next)",false);
   fontBtn.setLayoutParams(lp(-1,52,5,5));
   fontBtn.setOnClickListener(v->{l.font=(l.font+1)%Layer.FONT_NAMES.length;
    fontBtn.setText("Font: "+Layer.FONT_NAMES[l.font]+"  (tap = next)");saveLayers();
    if(editor!=null)editor.invalidate();});
   box.addView(fontBtn);
   slider(box,"Font size",145,Math.round((l.sizePct-1.5f)*10),p->{l.sizePct=1.5f+p/10f;if(editor!=null)editor.invalidate();});
   int[] cols={Color.WHITE,0xFFFFD54F,0xFFFF3B53,0xFF4DD0E1,0xFF69F0AE,Color.BLACK};
   String[] cn={"White","Gold","Red","Cyan","Green","Black"};
   swatches(box,"Text color",cols,cn,c->l.color=c);
   slider(box,"Outline width",40,Math.round(l.outlineW),p->{l.outlineW=p;if(editor!=null)editor.invalidate();});
   swatches(box,"Outline color",cols,cn,c->l.outlineColor=c);
   slider(box,"Background pill opacity",100,Math.round(l.bgOpacity*100),p->{l.bgOpacity=p/100f;if(editor!=null)editor.invalidate();});
   swatches(box,"Background color",cols,cn,c->l.bgColor=c);
   slider(box,"Line spacing",150,Math.round((l.lineSpacing-.8f)*100),p->{l.lineSpacing=.8f+p/100f;if(editor!=null)editor.invalidate();});
   box.addView(tv("Alignment",12,TXT,true));
   java.util.List<Button> al=new ArrayList<>();String[] aln={"⬅ Left","⬌ Center","➡ Right"};
   for(int i=0;i<3;i++){final int ai=i;Button b=sheetBtn(aln[i],l.align==ai?RED:PANEL2);
    b.setOnClickListener(v->{l.align=ai;saveLayers();if(editor!=null)editor.invalidate();editLayerStyle(idx);});al.add(b);}
   addGrid(box,al,3);
   Switch sh=new Switch(this);sh.setText("Shadow");sh.setTextColor(TXT);sh.setChecked(l.shadow);
   sh.setOnCheckedChangeListener((v,c)->{l.shadow=c;saveLayers();if(editor!=null)editor.invalidate();});box.addView(sh);
  }
  if(l.type==Layer.COVER){
   box.addView(tv("Cover style — BLUR default: real video blur in export, frosted preview. Black / White / Red = solid bar.",12,TXT,true));
   String[] csn={"⬛ Black","🌫 Blur ✓","⬜ White","🟥 Red"};
   java.util.List<Button> cs=new ArrayList<>();
   for(int i=0;i<4;i++){final int ci=i;Button b=sheetBtn(csn[i],l.coverStyle==ci?RED:PANEL2);
    b.setOnClickListener(v->{l.coverStyle=ci;saveLayers();if(editor!=null)editor.invalidate();
     toast("Cover: "+csn[ci]+(ci==Layer.COVER_BLUR?" — real blur in export":" — solid bar"));editLayerStyle(idx);});cs.add(b);}
   addGrid(box,cs,2);
   int[] cols={0xF2111111,0xCC111111,0xF2FFFFFF,0xF2E0283E,0xF2FFD54F,0xF21B5E20};
   String[] cn={"Black","Soft black","White","Red","Gold","Green"};
   swatches(box,"Custom cover color",cols,cn,c->{l.coverColor=c;l.coverStyle=Layer.COVER_CUSTOM;});
  }
  slider(box,"Opacity",100,Math.round(l.opacity*100),p->{l.opacity=Math.max(.05f,p/100f);if(editor!=null)editor.invalidate();});
  slider(box,"Corner radius",100,Math.round(l.radiusPct),p->{l.radiusPct=p;if(editor!=null)editor.invalidate();});
  slider(box,"Rotation °",360,Math.round(l.rot+180),p->{l.rot=p-180;if(editor!=null)editor.invalidate();});
  slider(box,"Width %",116,Math.round((l.w-.04f)*100),p->{l.w=.04f+p/100f;l.clamp();if(editor!=null)editor.invalidate();});
  slider(box,"Height %",118,Math.round((l.h-.02f)*100),p->{l.h=.02f+p/100f;l.clamp();if(editor!=null)editor.invalidate();});
  String[] an={"⧉ Duplicate",l.visible?"🙈 Hide":"👁 Show",l.locked?"🔓 Unlock":"🔒 Lock","🗑 Delete"};
  java.util.List<Button> acts=new ArrayList<>();
  for(int i=0;i<4;i++){final int ai=i;Button b=sheetBtn(an[i],ai==3?RED2:PANEL2);
   b.setOnClickListener(v->{closeStyleSheet();
    if(ai==0)duplicateLayer(idx);
    else if(ai==1){l.visible=!l.visible;saveLayers();refreshEditor();}
    else if(ai==2){l.locked=!l.locked;saveLayers();refreshEditor();}
    else deleteLayer(idx);});acts.add(b);}
  addGrid(box,acts,2);
  showStyleSheet(box,"✎ "+l.name+" — "+l.typeName(),idx);}
 void applyBuiltinPreset(int which){pushUndo();
  for(Layer l:layers){
   if(which==0){ // Classic
    if(l.type==Layer.SUB){l.color=Color.WHITE;l.outlineW=0;l.bgOpacity=0;l.font=0;l.sizePct=4.5f;}
    if(l.type==Layer.COVER){l.coverStyle=Layer.COVER_BLUR;l.opacity=.92f;l.radiusPct=18;}
    if(l.type==Layer.WM){l.color=Color.WHITE;l.font=0;}}
   else if(which==1){ // Gold
    if(l.type==Layer.SUB){l.color=0xFFFFD54F;l.outlineW=14;l.outlineColor=Color.BLACK;l.bgOpacity=.55f;l.bgColor=Color.BLACK;l.font=2;l.radiusPct=40;}
    if(l.type==Layer.COVER){l.coverStyle=Layer.COVER_BLUR;l.radiusPct=30;}
    if(l.type==Layer.WM){l.color=0xFFFFD54F;l.outlineW=10;l.outlineColor=Color.BLACK;}}
   else if(which==2){ // Minimal
    if(l.type==Layer.SUB){l.color=Color.WHITE;l.outlineW=0;l.bgOpacity=0;l.shadow=false;l.font=1;l.sizePct=3.8f;}
    if(l.type==Layer.COVER){l.coverStyle=Layer.COVER_BLUR;l.opacity=.85f;}
    if(l.type==Layer.WM){l.opacity=.8f;l.sizePct=3f;}}
   else{ // Big Sub
    if(l.type==Layer.SUB){l.color=Color.WHITE;l.outlineW=18;l.outlineColor=Color.BLACK;l.bgOpacity=.65f;l.sizePct=6.5f;l.font=0;l.radiusPct=50;}
    if(l.type==Layer.COVER){l.coverStyle=Layer.COVER_BLUR;l.radiusPct=20;}}}
  saveLayers();refreshEditor();log("Preset applied (Undo can revert).");}
 void showPresetsDialog(){
  LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);
  box.setPadding(dp(16),dp(6),dp(16),dp(6));
  box.addView(tv("Built-in styles (apply to cover/subtitle/watermark)",13,TXT,true));
  String[] built={"Classic","🏆 Gold","Minimal","🔠 Big Subtitle"};
  for(int i=0;i<built.length;i++){final int bi=i;Button b=bigBtn(built[i],false);
   b.setOnClickListener(v->applyBuiltinPreset(bi));box.addView(b);}
  box.addView(tv("My presets — save full layer layout + styles",13,TXT,true));
  EditText nameIn=edit("Preset name e.g. My Drama Style",1);box.addView(nameIn);
  Button save=bigBtn("💾 SAVE CURRENT AS PRESET",true);
  save.setOnClickListener(v->{String n=nameIn.getText().toString().trim();
   if(n.isEmpty()){toast("Type preset name first bro");return;}
   prefs.edit().putString("preset_"+n,Layer.listToJson(layers)).apply();
   log("Preset saved: "+n);toast("Preset saved ✅ "+n);showPresetsDialog();});
  box.addView(save);
  java.util.List<String> names=new ArrayList<>();
  for(String k:prefs.getAll().keySet())if(k.startsWith("preset_"))names.add(k.substring(7));
  Collections.sort(names);
  if(names.isEmpty())box.addView(tv("No saved presets yet.",12,MUT,false));
  for(String n:names){
   LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);
   row.setGravity(Gravity.CENTER_VERTICAL);
   row.addView(tv("★ "+n,15,TXT,true),new LinearLayout.LayoutParams(0,-2,1));
   Button load=new Button(this);load.setText("LOAD");load.setTextColor(Color.WHITE);
   load.setBackground(gd(RED,12,LINE));load.setLayoutParams(new LinearLayout.LayoutParams(dp(84),dp(48)));
   load.setOnClickListener(v->{pushUndo();
    layers=Layer.listFromJson(prefs.getString("preset_"+n,"[]"));
    selLayer=-1;saveLayers();refreshEditor();log("Preset loaded: "+n);});
   row.addView(load);
   Button del=new Button(this);del.setText("🗑");del.setTextColor(Color.WHITE);
   del.setBackground(gd(PANEL2,12,LINE));del.setLayoutParams(new LinearLayout.LayoutParams(dp(52),dp(48)));
   del.setOnClickListener(v->{prefs.edit().remove("preset_"+n).apply();showPresetsDialog();});
   row.addView(del);box.addView(row);}
  ScrollView sv=new ScrollView(this);sv.addView(box);
  new AlertDialog.Builder(this).setTitle("★ Style Presets").setView(sv)
   .setPositiveButton("✓ Done",null).show();}

 protected void onCreate(Bundle b){super.onCreate(b);prefs=getSharedPreferences("zhkh",MODE_PRIVATE);
  loadOverlayPrefs();loadLayers();
  updateMgr=new UpdateManager(this,prefs,new UpdateManager.Host(){
   public void log(String m){MainActivity.this.log(m);}
   public void toast(String m){MainActivity.this.toast(m);}
   public boolean busy(){return working;}
   public void status(String m){ui(()->{if(updateStatusTxt!=null)updateStatusTxt.setText(m);});}});
  sreymom=prefs.getBoolean("sreymom",false);naturalVoice=prefs.getBoolean("natural_voice",true);renderMode=prefs.getInt("render_mode",3);
  if(!prefs.getBoolean("v31_auto_migrated",false)){renderMode=3;
   prefs.edit().putInt("render_mode",3).putBoolean("v31_auto_migrated",true).apply();}
  buildUi();
  tts=new TextToSpeech(this,s->{ttsReady=s==TextToSpeech.SUCCESS;if(ttsReady){int r=tts.setLanguage(new Locale("km","KH"));ttsReady=ttsReady&&(r!=TextToSpeech.LANG_MISSING_DATA&&r!=TextToSpeech.LANG_NOT_SUPPORTED);}});
  if(Build.VERSION.SDK_INT>=33)requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},7);
  if(updateMgr!=null)updateMgr.checkOnLaunch(); // v3.5: immediate on first open, no 1.5s delay / no throttle
 }
 protected void onResume(){super.onResume();if(updateMgr!=null)updateMgr.onResume();syncJobState();}
 protected void onPause(){super.onPause();if(updateMgr!=null)updateMgr.onPause();}
 public void onConfigurationChanged(Configuration c){super.onConfigurationChanged(c);
  if(zhText!=null)prefs.edit().putString("zh_script",zhText.getText().toString()).putString("km_script",kmText.getText().toString()).putString("log_save",logTxt.getText().toString()).apply();
  styleSheet=null;buildUi();
 }
 void togglePlay(){if(videoUri==null){pickVideo();return;}
  if(video.isPlaying()){video.pause();((TextView)playOverlay).setText("▶");playOverlay.setVisibility(View.VISIBLE);}
  else{if(thumbView!=null)thumbView.setVisibility(View.GONE);video.start();((TextView)playOverlay).setText("❚❚");playOverlay.setVisibility(View.VISIBLE);
   handler.postDelayed(()->{if(video!=null&&video.isPlaying())playOverlay.setVisibility(View.GONE);},900);}}
 void tickSeek(){if(video==null||seekBar==null)return;try{int d=video.getDuration(),p=video.getCurrentPosition();
  if(d>0&&!seekScrub)seekBar.setProgress((int)(1000L*p/d));
  seekTxt.setText(fmtClock(p)+" / "+fmtClock(Math.max(0,d))+(video.isPlaying()?"  ▶":"  ❚❚"));}catch(Exception ig){}
  handler.postDelayed(this::tickSeek,500);}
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
  ht.addView(tv("NPRO Dub",24,TXT,true));ht.addView(tv("Chinese → Khmer  ·  v3.8 ANDROID FULL",13,MUT,false));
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
  thumbView=new ImageView(this);thumbView.setScaleType(ImageView.ScaleType.CENTER_CROP);
  thumbView.setVisibility(View.GONE);videoBox.addView(thumbView,new FrameLayout.LayoutParams(-1,-1));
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
  coverBox.setVisibility(View.GONE);subOverlay.setVisibility(View.GONE);wmOverlay.setVisibility(View.GONE);overlayHandle.setVisibility(View.GONE);
  editor=new EditorView(this);editor.host=new EditorView.Host(){
   public void onSelect(int idx){selLayer=idx;refreshEditor();}
   public void onChanged(boolean commit){saveLayers();refreshEditor();}
   public void onDoubleTap(int idx){selLayer=idx;editLayerStyle(idx);}
   public void onLongPress(int idx){selLayer=idx;showLayerMenu(idx);}
   public void onEmptyTap(){togglePlay();}};
  videoBox.addView(editor,new FrameLayout.LayoutParams(-1,-1));
  playOverlay=tv("▶",34,Color.WHITE,true);((TextView)playOverlay).setGravity(Gravity.CENTER);
  FrameLayout.LayoutParams pp=new FrameLayout.LayoutParams(dp(78),dp(78));pp.gravity=Gravity.CENTER;videoBox.addView(playOverlay,pp);
  vf.addOnLayoutChangeListener((v,l,t,r,bt,ol,ot,or,ob)->{if(r-l!=or-ol)updatePreviewGeometry();});
  playOverlay.setBackground(gd(0xAA111111,40,0));playOverlay.setClickable(true);playOverlay.bringToFront();
  playOverlay.setOnClickListener(v->togglePlay());
  video.setOnCompletionListener(mp->{((TextView)playOverlay).setText("▶");playOverlay.setVisibility(View.VISIBLE);});
  root.addView(vf);
  LinearLayout seekRow=new LinearLayout(this);seekRow.setOrientation(LinearLayout.HORIZONTAL);seekRow.setGravity(Gravity.CENTER_VERTICAL);
  Button playBtn=new Button(this);playBtn.setText("▶ Play");playBtn.setAllCaps(false);playBtn.setTypeface(Typeface.DEFAULT_BOLD);
  playBtn.setTextColor(Color.WHITE);playBtn.setBackground(grad());playBtn.setPadding(dp(6),0,dp(6),0);playBtn.setMinWidth(0);
  playBtn.setLayoutParams(new LinearLayout.LayoutParams(dp(92),dp(52)));playBtn.setOnClickListener(v->togglePlay());seekRow.addView(playBtn);
  seekBar=new SeekBar(this);seekBar.setMax(1000);
  seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   public void onProgressChanged(SeekBar b,int p,boolean u){if(u&&video!=null&&video.getDuration()>0)video.seekTo((int)(video.getDuration()*p/1000L));}
   public void onStartTrackingTouch(SeekBar b){seekScrub=true;}
   public void onStopTrackingTouch(SeekBar b){seekScrub=false;}});
  seekRow.addView(seekBar,new LinearLayout.LayoutParams(0,dp(52),1));
  seekTxt=tv("0:00 / 0:00",13,TXT,true);seekRow.addView(seekTxt);root.addView(seekRow);
  handler.postDelayed(this::tickSeek,600);
  fileTxt=tv("No video yet — tap IMPORT VIDEO",13,MUT,false);fileTxt.setGravity(Gravity.CENTER);root.addView(fileTxt);
  overlayHint=tv("▶ Play button / tap empty preview = play-pause · tap layer = edit · double-tap layer = style",12,MUT,false);
  overlayHint.setGravity(Gravity.CENTER);overlayHint.setPadding(dp(8),dp(6),dp(8),dp(2));root.addView(overlayHint);
  overlayBar=new LinearLayout(this);overlayBar.setOrientation(LinearLayout.HORIZONTAL);overlayBar.setVisibility(View.VISIBLE);
  String[] barNames={"✎ Style","☰ Layers","+ Text","+ Logo","✓ Done"};
  for(int i=0;i<barNames.length;i++){final int bi=i;Button bb=new Button(this);bb.setText(barNames[i]);bb.setTextSize(12);bb.setAllCaps(false);bb.setSingleLine(true);bb.setPadding(dp(2),0,dp(2),0);bb.setMinWidth(0);bb.setMinimumWidth(0);
   bb.setTypeface(Typeface.DEFAULT_BOLD);bb.setTextColor(Color.WHITE);bb.setBackground(gd(bi==0?RED:PANEL2,14,LINE));
   LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(50),1);p.setMargins(dp(2),dp(4),dp(2),dp(4));bb.setLayoutParams(p);
   bb.setOnClickListener(v->{if(bi==0){if(selLayer<0)toast("Tap a layer in preview first bro");else editLayerStyle(selLayer);}
    else if(bi==1)showLayersDialog();
    else if(bi==2)addTextLayer();
    else if(bi==3)pickLogo();
    else{closeStyleSheet();selLayer=-1;refreshEditor();}});
   overlayBar.addView(bb);}
  root.addView(overlayBar);
  LinearLayout bar2=new LinearLayout(this);bar2.setOrientation(LinearLayout.HORIZONTAL);
  undoBtn=toolBtn(bar2,"↩ Undo",v->doUndo());redoBtn=toolBtn(bar2,"↪ Redo",v->doRedo());
  toolBtn(bar2,"▦ Safe zone",v->{safeZoneOn=!safeZoneOn;if(editor!=null){editor.safeZone=safeZoneOn;editor.invalidate();}
   toast("Safe zone "+(safeZoneOn?"ON":"OFF"));});
  toolBtn(bar2,"★ Presets",v->showPresetsDialog());
  toolBtn(bar2,"↺ Reset all",v->{pushUndo();layers=defaultLayers();selLayer=-1;saveLayers();refreshEditor();log("Layers reset to default.");});
  Button advBtn=bigBtn("⚙  Advanced editor (Undo / Safe / Presets / Nudge)",false);
  bar2.setVisibility(View.GONE);root.addView(advBtn);root.addView(bar2);
  nudgeBar=new LinearLayout(this);nudgeBar.setOrientation(LinearLayout.HORIZONTAL);nudgeBar.setGravity(Gravity.CENTER);
  nudgeBar.addView(tv("Nudge ",12,MUT,true));
  String[] nudges={"◀","▲","▼","▶","◎ Center"};
  for(int i=0;i<nudges.length;i++){final int ni=i;Button nb=new Button(this);nb.setText(nudges[i]);
   nb.setTextColor(Color.WHITE);nb.setBackground(gd(PANEL2,12,LINE));nb.setTextSize(14);
   nb.setAllCaps(false);nb.setSingleLine(true);nb.setPadding(dp(2),0,dp(2),0);nb.setMinWidth(0);nb.setMinimumWidth(0);
   LinearLayout.LayoutParams np=new LinearLayout.LayoutParams(0,dp(46),ni==4?1.6f:1f);
   np.setMargins(dp(2),dp(3),dp(2),dp(3));nb.setLayoutParams(np);
   nb.setOnClickListener(v->nudgeLayer(ni));nudgeBar.addView(nb);}
  nudgeBar.setVisibility(View.GONE);root.addView(nudgeBar);
  advBtn.setOnClickListener(v->{boolean show=bar2.getVisibility()!=View.VISIBLE;
   bar2.setVisibility(show?View.VISIBLE:View.GONE);nudgeBar.setVisibility(show?View.VISIBLE:View.GONE);
   advBtn.setText(show?"⚙  Hide advanced editor":"⚙  Advanced editor (Undo / Safe / Presets / Nudge)");});
  TextView kh=tv("ពិភពរឿងភាគថ្មីៗ",19,TXT,true);kh.setGravity(Gravity.CENTER);kh.setPadding(0,dp(10),0,dp(2));root.addView(kh);
  Button imp=bigBtn("+  IMPORT VIDEO",true);imp.setOnClickListener(v->pickVideo());root.addView(imp);
  TextView impSub=tv("Tap to replace or upload MP4",12,MUT,false);impSub.setGravity(Gravity.CENTER);root.addView(impSub);
  // voice
  root.addView(tv("🎙  Voice",19,TXT,true));root.addView(tv("Select AI voice talent",13,MUT,false));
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
  root.addView(tv("Render smooth — all file sizes",16,TXT,true));
  root.addView(tv("AUTO (recommended) chooses 540p/720p/900p/1080p + workers from duration, size, resolution, RAM, heat and battery. Small = Balanced, long = 720p, huge = low-memory streaming. Manual modes still available.",12,MUT,false));
  LinearLayout rr=new LinearLayout(this);rr.setOrientation(LinearLayout.HORIZONTAL);rr.setPadding(0,dp(6),0,dp(2));
  LinearLayout rr2=new LinearLayout(this);rr2.setOrientation(LinearLayout.HORIZONTAL);rr2.setPadding(0,dp(2),0,dp(4));
  autoBtn=new Button(this);autoBtn.setText("✦ AUTO");
  smoothBtn=new Button(this);smoothBtn.setText("⚡ SMOOTH 720");
  balancedRenderBtn=new Button(this);balancedRenderBtn.setText("⚖ BALANCED");
  qualityBtn=new Button(this);qualityBtn.setText("◆ QUALITY");
  Button[] rbs={autoBtn,smoothBtn,balancedRenderBtn,qualityBtn};int[] rmodes={3,0,1,2};
  for(int i=0;i<rbs.length;i++){final int m=rmodes[i];rbs[i].setTypeface(Typeface.DEFAULT_BOLD);rbs[i].setTextSize(14);
   LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(56),1);p.setMargins(dp(3),0,dp(3),0);rbs[i].setLayoutParams(p);
   (i<2?rr:rr2).addView(rbs[i]);
   rbs[i].setOnClickListener(v->{renderMode=m;prefs.edit().putInt("render_mode",m).apply();refreshRenderMode();refreshPerfText();log("Render mode: "+renderModeName());});}
  root.addView(rr);root.addView(rr2);refreshRenderMode();
  perfTxt=tv("Performance: import a video — AUTO profile + disk/battery check shows here.",12,MUT,false);
  perfTxt.setPadding(dp(4),dp(4),dp(4),dp(4));root.addView(perfTxt);
  root.addView(tv("▦  Cover + Subtitle",19,TXT,true));
  sfxSw=toggle(root,"🔊  Khmer + SFX","Keep original background sound & effects",prefs.getBoolean("sfx",true));
  coverSw=toggle(root,"▦  Cover Chinese","Bottom BLUR cover (default) — tap cover in preview → Style to change",prefs.getBoolean("cover",true));
  subSw=toggle(root,"CC  Khmer subtitle","Render hardcoded subtitles on video",prefs.getBoolean("subs",false));
  ovVisible[OV_COVER]=coverSw.isChecked();ovVisible[OV_SUB]=subSw.isChecked();
  coverSw.setOnCheckedChangeListener((v,c)->{Layer l=firstLayer(Layer.COVER);if(l!=null&&l.visible!=c){pushUndo();l.visible=c;saveLayers();refreshEditor();}});
  subSw.setOnCheckedChangeListener((v,c)->{Layer l=firstLayer(Layer.SUB);if(l!=null&&l.visible!=c){pushUndo();l.visible=c;saveLayers();refreshEditor();}});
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
  Button cancel=bigBtn("■  STOP",false);cancel.setOnClickListener(v->{JobService.cancel(this);
   log("Stopping service job… checkpoints kept, tap RESUME to continue.");});pc.addView(cancel);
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
  up.addView(tv("Current v3.8 (20). Auto-checks IMMEDIATELY every time you open / return to the app — no waiting, no throttle. Reads BOTH version.json + GitHub Releases, picks highest, popup only when newer. Later/Skip hide only that version; CHECK UPDATE NOW always shows it.",13,MUT,false));
  updateStatusTxt=tv(prefs.getString("update_status","Update status: checking on open…"),13,GREEN,true);up.addView(updateStatusTxt);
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
  LinearLayout lg=card(colB);lg.addView(tv("Log",15,TXT,true));logTxt=tv("v3.8 ANDROID FULL ready — no PC.",12,MUT,false);logTxt.setMaxLines(14);logTxt.setEllipsize(android.text.TextUtils.TruncateAt.START);lg.addView(logTxt);
  // responsive assembly: phone centered max-width, tablet portrait wider, tablet landscape two-pane
  if(twoPane){
   LinearLayout panes=new LinearLayout(this);panes.setOrientation(LinearLayout.HORIZONTAL);
   ScrollView sa=new ScrollView(this);mainScroll=sa;sa.setClipToPadding(false);sa.setFillViewport(true);sa.addView(root);panes.addView(sa,new LinearLayout.LayoutParams(0,-1,5));
   ScrollView sb=new ScrollView(this);sb.setClipToPadding(false);sb.setFillViewport(true);sb.addView(colB);panes.addView(sb,new LinearLayout.LayoutParams(0,-1,6));
   shell.addView(panes,new LinearLayout.LayoutParams(-1,0,1));
  }else{
   root.addView(colB);
   ScrollView scroll=new ScrollView(this);mainScroll=scroll;scroll.setClipToPadding(false);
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
  appRoot=new FrameLayout(this);appRoot.setBackgroundColor(BG);
  appRoot.addView(shell,new FrameLayout.LayoutParams(-1,-1));
  setContentView(appRoot);
  if(videoUri!=null){video.setVideoURI(videoUri);video.seekTo(100);fileTxt.setText(videoName);playOverlay.setVisibility(View.VISIBLE);}
  updatePreviewGeometry();
  String savedLog=prefs.getString("log_save","");
  if(!savedLog.isEmpty()){StringBuilder keep=new StringBuilder();
   for(String ln:savedLog.split("\n")){String low=ln.toLowerCase(Locale.US);
    if(low.startsWith("error:")||low.contains("<!doctype")||low.contains("<html")||low.contains("no script bro"))continue;
    if(keep.length()>0)keep.append("\n");keep.append(shortErr(ln));}
   if(keep.length()>0)logTxt.setText(keep.toString());}
  refreshEditor();refreshStaleState();restorePendingJob();syncJobState();
 }

 // ---- v3.4 background job checkpoint (survive leave-app / screen off / kill) ----
 void saveJobCheckpoint(int pct,String stage){
  long now=System.currentTimeMillis();if(now-lastJobSaveAt<4000&&pct<100)return;lastJobSaveAt=now;
  try{prefs.edit().putBoolean("job_pending",true)
   .putString("job_uri",videoUri!=null?videoUri.toString():"")
   .putString("job_name",videoName).putInt("job_pct",pct).putString("job_stage",stage)
   .putString("zh_script",zhText!=null?zhText.getText().toString():prefs.getString("zh_script",""))
   .putString("km_script",kmText!=null?kmText.getText().toString():prefs.getString("km_script",""))
   .putBoolean("sreymom",sreymom).putBoolean("natural_voice",naturalVoice)
   .putInt("render_mode",renderMode).apply();}catch(Exception ignored){}}
 void clearJobCheckpoint(){prefs.edit().putBoolean("job_pending",false).remove("job_stage").apply();}

 // v3.7: Activity is only a viewer. JobService owns pipeline; sync UI from it/prefs.
 JobService.Listener jobListener=new JobService.Listener(){
  public void onProgress(int pct,String stage){working=true;jobStartAt=JobService.startedAt;
   showProgress(pct,stage);ui(()->{if(oneClick!=null){oneClick.setEnabled(false);oneClick.setAlpha(.5f);}});}
  public void onLog(String m){log(m);}
  public void onDone(String savedName){working=false;
   String path=prefs.getString("last_out_path","");
   if(!path.isEmpty())lastOut=new File(path);
   ui(()->{bar.setProgress(100);progressTxt.setText("Progress: 100% DONE ✅");
    status.setText("Done ✅ Saved Downloads/NPRO-Dub/"+savedName);
    dlBtn.setEnabled(true);dlBtn.setAlpha(1f);
    if(oneClick!=null){oneClick.setEnabled(true);oneClick.setAlpha(1f);
     oneClick.setText("⇪  ONE-CLICK KHMER MP4");}
    if(zhText!=null)zhText.setText(prefs.getString("zh_script",""));
    if(kmText!=null)kmText.setText(prefs.getString("km_script",""));
    if(historyTxt!=null)historyTxt.setText(prefs.getString("history",""));});
   setStep(2);setReady("DONE ✅",GREEN);doneSound();
   log("DONE 100% — saved Downloads/NPRO-Dub/"+savedName);}
  public void onError(String m){working=false;
   ui(()->{progressTxt.setText("Progress: — stopped");status.setText("❌ "+shortErr(m));
    if(oneClick!=null){oneClick.setEnabled(true);oneClick.setAlpha(1f);
     oneClick.setText("▶  RESUME DUB (checkpoint)");}
    if(zhText!=null)zhText.setText(prefs.getString("zh_script",""));
    if(kmText!=null)kmText.setText(prefs.getString("km_script",""));});
   setReady("ERROR",RED);doneSoundErr();log("Error: "+shortErr(m));}};
 void syncJobState(){
  JobService.listener=jobListener;
  if(JobService.running){working=true;jobStartAt=JobService.startedAt;
   setReady("WORKING",RED);setStep(1);
   showProgress(JobService.pct,JobService.stage);
   ui(()->{if(oneClick!=null){oneClick.setEnabled(false);oneClick.setAlpha(.5f);}});
   return;}
  working=false;
  if(prefs.getBoolean("job_done",false)){
   String path=prefs.getString("last_out_path","");
   if(!path.isEmpty()&&new File(path).exists())lastOut=new File(path);
   if(lastOut!=null&&lastOut.exists()){
    ui(()->{bar.setProgress(100);progressTxt.setText("Progress: 100% DONE ✅");
     status.setText("Done ✅ Saved Downloads/NPRO-Dub/"+prefs.getString("job_saved_name",""));
     dlBtn.setEnabled(true);dlBtn.setAlpha(1f);});
    setReady("DONE ✅",GREEN);setStep(2);return;}}
 }
 void restorePendingJob(){
  if(working||JobService.running||prefs.getBoolean("job_done",false)||!prefs.getBoolean("job_pending",false))return;
  String u=prefs.getString("job_uri","");if(u.isEmpty())return;
  try{videoUri=Uri.parse(u);videoName=prefs.getString("job_name","video.mp4");
   sreymom=prefs.getBoolean("sreymom",sreymom);naturalVoice=prefs.getBoolean("natural_voice",naturalVoice);
   renderMode=prefs.getInt("render_mode",renderMode);
   if(video!=null){video.setVideoURI(videoUri);video.seekTo(100);}
   if(fileTxt!=null)fileTxt.setText(videoName+"  •  checkpoint");
   int pct=prefs.getInt("job_pct",0);String stage=prefs.getString("job_stage","");
   if(status!=null)status.setText("⏸ Job checkpoint "+pct+"% ("+stage+") — tap RESUME, checkpoints reuse listen/translate/voice/render.");
   if(progressTxt!=null)progressTxt.setText("Progress: "+pct+"%  checkpoint — tap RESUME");
   if(bar!=null)bar.setProgress(pct);
   if(oneClick!=null)oneClick.setText("▶  RESUME DUB (checkpoint)");
   setReady("RESUME",RED);refreshVoice();refreshQuality();refreshRenderMode();
   log("Background job checkpoint found "+pct+"% "+stage+" — tap RESUME (no restart from zero).");
   final Uri uri=videoUri;
   new Thread(()->{PerfEngine.Probe pr=PerfEngine.probe(this,uri);
    if(pr.w>0&&pr.h>0){videoW=pr.w;videoH=pr.h;}lastProbe=pr;
    lastProfile=PerfEngine.choose(this,renderMode,pr);
    ui(()->{updatePreviewGeometry();refreshPerfText();});}).start();
  }catch(Exception e){log("Resume restore failed: "+shortErr(e));}}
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
 String renderModeName(){return renderMode==3?"AUTO all-size":renderMode==2?"Quality 1080p30":renderMode==1?"Balanced 1080p30":"Smooth 720p30";}
 void refreshRenderMode(){ui(()->{Button[] a={autoBtn,smoothBtn,balancedRenderBtn,qualityBtn};int[] modes={3,0,1,2};
  for(int i=0;i<a.length;i++)if(a[i]!=null){a[i].setBackground(modes[i]==renderMode?grad():gd(PANEL2,16,LINE));a[i].setTextColor(Color.WHITE);}});}
 void refreshPerfText(){
  if(perfTxt==null)return;
  if(videoUri==null||lastProbe==null){ui(()->perfTxt.setText("Performance: import a video — AUTO profile + disk/battery check shows here."));return;}
  lastProfile=PerfEngine.choose(this,renderMode,lastProbe);
  PerfEngine.Power pw=PerfEngine.power(this);
  long need=PerfEngine.estimateTempBytes(lastProbe,lastProfile);
  long free=PerfEngine.freeBytes(getCacheDir());
  String txt="Performance: "+lastProbe.label()+" → "+lastProfile.label()+" ("+lastProfile.reason+")"
   +" · temp need ~"+PerfEngine.mb(need)+" · free "+PerfEngine.mb(free)+" · "+pw.label();
  ui(()->perfTxt.setText(txt));
 }
 String videoFingerprint(PerfEngine.Probe pr){
  String raw=String.valueOf(videoUri)+"|"+videoName+"|"+(pr==null?0:pr.durMs)+"|"+(pr==null?0:pr.sizeBytes);
  try{byte[] d=java.security.MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
   StringBuilder h=new StringBuilder();for(int i=0;i<12;i++)h.append(String.format("%02x",d[i]));return h.toString();}
  catch(Exception e){return String.valueOf(raw.hashCode());}
 }
 void loadThumbnailAsync(Uri uri,PerfEngine.Probe pr){
  new Thread(()->{
   try{
    File dir=new File(getCacheDir(),"thumbs");dir.mkdirs();
    File f=new File(dir,videoFingerprint(pr)+".jpg");
    Bitmap bm=null;
    if(f.exists()&&f.length()>0){
     BitmapFactory.Options o=new BitmapFactory.Options();o.inSampleSize=2;
     bm=BitmapFactory.decodeFile(f.getAbsolutePath(),o);PerfEngine.touch(f);
    }
    if(bm==null){
     MediaMetadataRetriever m=new MediaMetadataRetriever();
     try{m.setDataSource(this,uri);
      long atUs=Math.min(1000000L,Math.max(0,pr.durMs*500L));
      Bitmap full=m.getFrameAtTime(atUs,MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
      if(full!=null){
       int maxW=640;float scale=Math.min(1f,(float)maxW/Math.max(1,full.getWidth()));
       int w=Math.max(2,Math.round(full.getWidth()*scale)),h=Math.max(2,Math.round(full.getHeight()*scale));
       bm=Bitmap.createScaledBitmap(full,w,h,true);
       if(bm!=full)full.recycle();
       try(FileOutputStream o=new FileOutputStream(f)){bm.compress(Bitmap.CompressFormat.JPEG,78,o);}
      }
     }finally{try{m.release();}catch(Exception ignored){}}
    }
    PerfEngine.pruneDir(dir,lastProfile!=null?lastProfile.thumbCacheCap:32L*1024*1024,f.getName());
    final Bitmap show=bm;
    if(show!=null&&uri.equals(videoUri))ui(()->{if(thumbView!=null){thumbView.setImageBitmap(show);thumbView.setVisibility(View.VISIBLE);}
     playOverlay.bringToFront();if(editor!=null)editor.bringToFront();});
   }catch(Exception ignored){}
  }).start();
 }
 void pruneCaches(PerfEngine.Profile pr){
  try{
   PerfEngine.pruneDir(new File(getFilesDir(),"voice_cache_v26"),pr.voiceCacheCap,null);
   PerfEngine.pruneDir(new File(getCacheDir(),"thumbs"),pr.thumbCacheCap,null);
   File dub=new File(getCacheDir(),"dub");File[] fs=dub.listFiles();
   if(fs!=null)for(File f:fs){String n=f.getName();
    if(n.endsWith(".tmp")||n.endsWith(".part")||n.startsWith("line"))f.delete();}
   // Bound translation cache in prefs (LRU approx: excess entries dropped).
   Map<String,?> all=prefs.getAll();List<String> tr=new ArrayList<>();
   for(String k:all.keySet())if(k.startsWith("tr_"))tr.add(k);
   if(tr.size()>5000){SharedPreferences.Editor e=prefs.edit();
    for(int i=0;i<tr.size()-5000;i++)e.remove(tr.get(i));e.apply();
    log("Cache prune: translation cache capped at 5000 lines.");}
  }catch(Exception ignored){}
 }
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
  if(req==43&&res==RESULT_OK&&data!=null&&data.getData()!=null){addLogoLayer(data.getData());return;}
  if(req==42&&res==RESULT_OK&&data!=null){videoUri=data.getData();videoName=queryName(videoUri);
   try{getContentResolver().takePersistableUriPermission(videoUri,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}
   video.setVideoURI(videoUri);video.seekTo(100);playOverlay.setVisibility(View.VISIBLE);
   if(thumbView!=null){thumbView.setImageBitmap(null);thumbView.setVisibility(View.GONE);}
   fileTxt.setText(videoName+"  •  probing…");setStep(1);
   final Uri uri=videoUri;
   new Thread(()->{
    PerfEngine.Probe pr=PerfEngine.probe(this,uri);
    if(!uri.equals(videoUri))return;
    lastProbe=pr;
    if(pr.w>0&&pr.h>0){videoW=pr.w;videoH=pr.h;}
    lastProfile=PerfEngine.choose(this,renderMode,pr);
    ui(()->{updatePreviewGeometry();
     fileTxt.setText(videoName+"  •  "+pr.label());refreshPerfText();});
    log("Imported "+videoName+" · "+pr.label()+" → "+lastProfile.label());
    loadThumbnailAsync(uri,pr);
   }).start();
   clearError("Video ready bro — tap ONE-CLICK.");
  }}
 String queryName(Uri u){String n="video.mp4";try(Cursor c=getContentResolver().query(u,null,null,null,null)){if(c!=null&&c.moveToFirst()){int i=c.getColumnIndex(OpenableColumns.DISPLAY_NAME);if(i>=0)n=c.getString(i);}}catch(Exception ignored){}return n;}
 String readAll(InputStream in)throws Exception{ByteArrayOutputStream o=new ByteArrayOutputStream();byte[] buf=new byte[8192];int n;while((n=in.read(buf))>0)o.write(buf,0,n);return o.toString("UTF-8");}
 String httpGet(String url)throws Exception{HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
  c.setConnectTimeout(8000);c.setReadTimeout(30000);
  c.setRequestProperty("User-Agent","Mozilla/5.0 (Linux; Android 14) NPRO-Dub/3.1");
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
  int workers=lastProfile!=null?Math.max(1,Math.min(2,lastProfile.workers)):2;
  List<String> unique=new ArrayList<>(done.keySet());
  java.util.concurrent.ExecutorService pool=java.util.concurrent.Executors.newFixedThreadPool(workers);
  activePool=pool;
  int window=Math.max(4,workers*8),completed=0;long lastPartialAt=0;
  try{
   for(int base=0;base<unique.size();base+=window){
    if(cancelFlag)break;
    int endI=Math.min(unique.size(),base+window);
    Map<String,java.util.concurrent.Future<String>> fut=new LinkedHashMap<>();
    for(int i=base;i<endI;i++){final String text=unique.get(i);fut.put(text,pool.submit(()->translateOne(text)));}
    for(Map.Entry<String,java.util.concurrent.Future<String>> e:fut.entrySet()){
     try{done.put(e.getKey(),e.getValue().get());}
     catch(Exception ex){
      if(cancelFlag)break;
      log("Translate line failed ("+shortErr(ex.getCause()!=null?ex.getCause():ex)+") — kept successes.");}
     completed++;
     long now=System.currentTimeMillis();
     // Partial checkpoint/UI at most every 2s or 25 lines: no O(n^2) rebuild lag on huge scripts.
     if(now-lastPartialAt>2000||completed%25==0||completed==unique.size()){
      lastPartialAt=now;
      StringBuilder partialB=new StringBuilder();
      for(Parsed p:parsed){String km=done.get(p.text);if(km==null)continue;
       if(p.ms>=0)partialB.append(fmtTime(p.ms)).append(" ");partialB.append(km).append("\n");}
      String partial=partialB.toString().trim();
      prefs.edit().putString("km_script",partial).apply();
      ui(()->{if(kmText!=null)kmText.setText(partial);});
      showProgress(48+(int)(4.0*completed/Math.max(1,unique.size())),
       "Translate ZH → KM "+completed+"/"+unique.size()+" (x"+workers+")");
     }
    }
   }
  }finally{pool.shutdownNow();if(activePool==pool)activePool=null;}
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
 void phoneDub(){phoneDub(false);}
 void phoneDub(boolean forceGuard){if(working)return;
  boolean needAsr=zhText.getText().toString().trim().isEmpty()&&kmText.getText().toString().trim().isEmpty();
  if(needAsr&&!AsrEngine.modelReady(this)&&!asrConsent){
   new AlertDialog.Builder(this).setTitle("Download Chinese listen model?")
    .setMessage("ONE-CLICK will auto-listen Chinese from your video on this phone.\n\nOne-time download: 25 MB (sherpa-onnx Zipformer zh, SHA-256 checked). After that, listening works offline.")
    .setPositiveButton("Download 25MB + Dub",(d,w)->{asrConsent=true;phoneDub();})
    .setNegativeButton("Cancel",null).show();
   return;
  }
  // Preflight: probe + AUTO profile + disk + thermal/battery guard (no whole-file RAM).
  PerfEngine.Probe probe=lastProbe!=null?lastProbe:PerfEngine.probe(this,videoUri);
  lastProbe=probe;lastProfile=PerfEngine.choose(this,renderMode,probe);refreshPerfText();
  long needBytes=PerfEngine.estimateTempBytes(probe,lastProfile)
   +(needAsr&&!AsrEngine.modelReady(this)?30L*1024*1024:0);
  long freeBytes=PerfEngine.freeBytes(getCacheDir());
  log("Preflight "+probe.label()+" → "+lastProfile.label()+" ("+lastProfile.reason+") · temp ~"
   +PerfEngine.mb(needBytes)+" · free "+PerfEngine.mb(freeBytes));
  if(freeBytes<needBytes){
   String m="Not enough free space bro: need ~"+PerfEngine.mb(needBytes)+" temp, free "
    +PerfEngine.mb(freeBytes)+". Delete old downloads/cache, then ONE-CLICK (checkpoints kept).";
   toast(m);log(m);ui(()->status.setText("❌ "+m));setReady("ERROR",RED);return;}
  PerfEngine.Power pw=PerfEngine.power(this);
  boolean guard=(pw.thermal>=3)||(pw.batteryPct>=0&&pw.batteryPct<=10&&!pw.charging);
  if(guard&&!forceGuard){
   new AlertDialog.Builder(this).setTitle("Phone hot / battery low")
    .setMessage(pw.label()+"\n\nSuggestion: plug charger + let phone cool, or continue with "
     +lastProfile.label()+" (workers x"+lastProfile.workers+"). Checkpoints keep progress if you stop.")
    .setPositiveButton("Continue smooth",(d,w)->phoneDub(true))
    .setNegativeButton("Pause",null).show();
   return;}
  // v3.7: write immutable job request, hand ownership to JobService executor.
  // No pipeline thread in Activity: leave app / screen off / rotate cannot stop it.
  working=true;doneAlertPlayed=false;errorAlertPlayed=false;
  setReady("WORKING",RED);setStep(1);
  clearError("Working bro — background service owns the dub. Leave the app, it continues 🔔");
  if(Build.VERSION.SDK_INT>=33&&checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=android.content.pm.PackageManager.PERMISSION_GRANTED)
   requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},7);
  saveLayers();
  prefs.edit().putBoolean("job_pending",true).putBoolean("job_done",false)
   .remove("job_error")
   .putString("job_uri",videoUri!=null?videoUri.toString():"")
   .putString("job_name",videoName)
   .putString("zh_script",zhText.getText().toString())
   .putString("km_script",kmText.getText().toString())
   .putBoolean("sreymom",sreymom).putBoolean("natural_voice",naturalVoice)
   .putInt("render_mode",renderMode)
   .putBoolean("job_sfx",sfxSw!=null&&sfxSw.isChecked())
   .putBoolean("job_cover",layerVisible(Layer.COVER))
   .putBoolean("job_sub",layerVisible(Layer.SUB))
   .putString("job_layers",Layer.listToJson(layers))
   .putString("job_log","").apply();
  JobService.listener=jobListener;
  JobService.startJob(this);
  log("Background service ON (v3.8) — pipeline runs in service, not Activity. Leave app / screen off, notification heartbeat every 2s + STOP.");
  ui(()->{oneClick.setEnabled(false);oneClick.setAlpha(.5f);dlBtn.setEnabled(false);dlBtn.setAlpha(.78f);});
 }
 void saveResult(){if(lastOut==null||!lastOut.exists()){toast("No finished video yet bro");return;}
  new Thread(()->{Uri dest=null;try{String name="NPRO-Khmer-"+System.currentTimeMillis()+".mp4";
   if(Build.VERSION.SDK_INT>=29){ContentValues v=new ContentValues();v.put(MediaStore.Downloads.DISPLAY_NAME,name);v.put(MediaStore.Downloads.MIME_TYPE,"video/mp4");v.put(MediaStore.Downloads.RELATIVE_PATH,"Download/NPRO-Dub");v.put(MediaStore.Downloads.IS_PENDING,1);dest=getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,v);}
   else{dest=Uri.fromFile(new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),name));}
   if(dest==null)throw new Exception("Save destination unavailable");
   long total=lastOut.length(),got=0;
   try(InputStream in=new FileInputStream(lastOut);OutputStream out=getContentResolver().openOutputStream(dest)){
    if(out==null)throw new Exception("Save stream unavailable");
    byte[] buf=new byte[1024*1024];int n;long lastAt=0;
    while((n=in.read(buf))>0){out.write(buf,0,n);got+=n;
     long now=System.currentTimeMillis();
     if(now-lastAt>400){lastAt=now;final long g=got;
      ui(()->{status.setText("Saving… "+PerfEngine.mb(g)+" / "+PerfEngine.mb(total));});}}
    out.flush();
   }
   if(got!=total)throw new Exception("Save size mismatch "+got+"/"+total);
   if(Build.VERSION.SDK_INT>=29){ContentValues v=new ContentValues();v.put(MediaStore.Downloads.IS_PENDING,0);getContentResolver().update(dest,v,null,null);}
   String hist=name+"  •  "+PerfEngine.mb(got)+"  •  "+new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm").format(new Date());
   String[] oldHist=prefs.getString("history","").split("\n");
   StringBuilder hb=new StringBuilder(hist);
   for(int i=0;i<Math.min(29,oldHist.length);i++)if(!oldHist[i].trim().isEmpty())hb.append("\n").append(oldHist[i]);
   prefs.edit().putString("history",hb.toString()).apply();
   ui(()->{historyTxt.setText(prefs.getString("history",""));status.setText("✅ Saved Downloads/NPRO-Dub/"+name);progressTxt.setText("Progress: 100% DONE ✅");bar.setProgress(100);});setReady("DONE ✅",GREEN);log("Saved "+name+" ("+PerfEngine.mb(got)+", size verified)");
  }catch(Exception e){
   if(dest!=null&&Build.VERSION.SDK_INT>=29){try{getContentResolver().delete(dest,null,null);}catch(Exception ignored){}}
   log("Save failed: "+shortErr(e));toast("Save failed: "+shortErr(e));}}).start();}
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
 protected void onDestroy(){if(JobService.listener==jobListener)JobService.listener=null;if(tts!=null)tts.shutdown();super.onDestroy();}
}
