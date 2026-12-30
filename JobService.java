package com.npro.zhkhdub;
import android.app.*;import android.content.*;import android.media.*;import android.net.Uri;
import android.net.wifi.WifiManager;import android.os.*;
/** v3.6: foreground service OWNS the ONE-CLICK pipeline executor.
    Activity only writes the job request to prefs and starts this service.
    Pipeline runs on service executor with application context, so leaving
    the app, screen off, or Activity destruction cannot stop/throttle it.
    Heartbeat notification every 2s: % + stage + elapsed, stall labelled. */
public class JobService extends Service {
 public static final String ACTION_START="com.npro.zhkhdub.JOB_START";
 public static final String ACTION_CANCEL="com.npro.zhkhdub.JOB_CANCEL";
 static final String CH="npro_dub_job",CH_DONE="npro_dub_done";
 static final int NID=44,NID_DONE=45;
 public interface Listener{void onProgress(int pct,String stage);void onLog(String s);
  void onDone(String savedName);void onError(String msg);}
 static volatile Listener listener=null;
 public static volatile boolean running=false,cancelFlag=false;
 public static volatile int pct=0;public static volatile String stage="";
 public static volatile long startedAt=0,lastProgressAt=0;
 static volatile java.util.concurrent.ExecutorService activePool=null;
 java.util.concurrent.ExecutorService executor=null;
 PowerManager.WakeLock wake=null;WifiManager.WifiLock wifi=null;
 Handler heartbeat=new Handler(Looper.getMainLooper());
 SharedPreferences prefs;long lastSaveAt=0;int lastShownPct=-1;long lastNotifAt=0;
 public IBinder onBind(Intent i){return null;}
 public void onCreate(){super.onCreate();
  prefs=getSharedPreferences("zhkh",MODE_PRIVATE);ensureChannels();}
 void ensureChannels(){if(Build.VERSION.SDK_INT>=26){
  NotificationManager nm=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
  if(nm==null)return;
  if(nm.getNotificationChannel(CH)==null){
   NotificationChannel c=new NotificationChannel(CH,"NPRO Dub job",NotificationManager.IMPORTANCE_LOW);
   c.setDescription("Khmer dub progress while app is in background");
   c.setShowBadge(false);nm.createNotificationChannel(c);}
  if(nm.getNotificationChannel(CH_DONE)==null){
   NotificationChannel c=new NotificationChannel(CH_DONE,"NPRO Dub done",NotificationManager.IMPORTANCE_HIGH);
   c.setDescription("Khmer dub finished");
   c.setSound(android.provider.Settings.System.DEFAULT_NOTIFICATION_URI,
    new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build());
   c.enableVibration(true);nm.createNotificationChannel(c);}}}
 static String clock(long ms){long s=Math.max(0,ms/1000);
  return s>=3600?String.format(java.util.Locale.US,"%d:%02d:%02d",s/3600,(s/60)%60,s%60)
   :String.format(java.util.Locale.US,"%d:%02d",s/60,s%60);}
 String stallLabel(){
  long idle=System.currentTimeMillis()-lastProgressAt;
  if(running&&idle>180000)return " ⚠ no progress "+clock(idle)+" — codec/network slow, checkpoint kept, STOP to resume later";
  if(running&&idle>60000)return " ⚠ no progress "+clock(idle)+" — still working (heartbeat on)";
  return "";}
 Notification buildNotif(){
  Intent open=new Intent(this,MainActivity.class);
  open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP);
  int f=PendingIntent.FLAG_UPDATE_CURRENT|(Build.VERSION.SDK_INT>=23?PendingIntent.FLAG_IMMUTABLE:0);
  PendingIntent openPi=PendingIntent.getActivity(this,1,open,f);
  PendingIntent cancelPi=PendingIntent.getService(this,2,
   new Intent(this,JobService.class).setAction(ACTION_CANCEL),f);
  Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,CH):new Notification.Builder(this);
  String elapsed=startedAt>0?" · "+clock(System.currentTimeMillis()-startedAt):"";
  b.setSmallIcon(R.drawable.ic_launcher)
   .setContentTitle("NPRO Dub — "+pct+"%"+elapsed)
   .setContentText(stage+stallLabel())
   .setStyle(new Notification.BigTextStyle().bigText(stage+stallLabel()+"\nBackground service running — leave app / screen off OK."))
   .setSubText("Background — tap to open")
   .setOngoing(true).setOnlyAlertOnce(true).setShowWhen(true).setWhen(startedAt)
   .setContentIntent(openPi)
   .addAction(android.R.drawable.ic_menu_close_clear_cancel,"STOP",cancelPi);
  if(pct>0&&pct<100)b.setProgress(100,pct,false);else b.setProgress(0,0,true);
  return b.build();}
 void showNotif(){try{NotificationManager nm=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
  if(nm!=null)nm.notify(NID,buildNotif());}catch(Exception ignored){}}
 Runnable heartbeatRun=new Runnable(){public void run(){
  if(!running)return;
  showNotif(); // every 2s even when % unchanged: elapsed + stall label move
  saveCheckpoint(false);
  heartbeat.postDelayed(this,2000);}};
 void saveCheckpoint(boolean force){
  long now=System.currentTimeMillis();
  if(!force&&now-lastSaveAt<4000)return;lastSaveAt=now;
  try{prefs.edit().putBoolean("job_pending",running)
   .putInt("job_pct",pct).putString("job_stage",stage)
   .putLong("job_started_at",startedAt).apply();}catch(Exception ignored){}}
 void onProgress(int p,String s){
  boolean changed=(p!=pct)||!s.equals(stage);
  pct=p;stage=s;
  if(changed)lastProgressAt=System.currentTimeMillis();
  long now=System.currentTimeMillis();
  if(changed&&(p!=lastShownPct||now-lastNotifAt>=1000)){
   lastShownPct=p;lastNotifAt=now;showNotif();saveCheckpoint(p>=100);}
  Listener l=listener;if(l!=null)l.onProgress(p,s);}
 void onLog(String s){
  try{String old=prefs.getString("job_log","");
   String next=(old+"\n"+s).trim();
   if(next.length()>6000)next=next.substring(next.length()-6000);
   prefs.edit().putString("job_log",next).apply();}catch(Exception ignored){}
  Listener l=listener;if(l!=null)l.onLog(s);}
 void acquireLocks(){
  try{PowerManager pm=(PowerManager)getSystemService(POWER_SERVICE);
   if(pm!=null&&(wake==null||!wake.isHeld())){
    wake=pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"NPRODub:job");
    wake.setReferenceCounted(false);wake.acquire(6L*60*60*1000);}}catch(Exception ignored){}
  try{WifiManager wm=(WifiManager)getApplicationContext().getSystemService(WIFI_SERVICE);
   if(wm!=null&&(wifi==null||!wifi.isHeld())){
    int mode=Build.VERSION.SDK_INT>=29?WifiManager.WIFI_MODE_FULL_LOW_LATENCY:WifiManager.WIFI_MODE_FULL_HIGH_PERF;
    wifi=wm.createWifiLock(mode,"NPRODub:job");wifi.setReferenceCounted(false);wifi.acquire();}}catch(Exception ignored){}}
 void releaseLocks(){
  try{if(wake!=null&&wake.isHeld())wake.release();}catch(Exception ignored){}wake=null;
  try{if(wifi!=null&&wifi.isHeld())wifi.release();}catch(Exception ignored){}wifi=null;}
 void startForegroundSafe(){
  try{
   if(Build.VERSION.SDK_INT>=34)startForeground(NID,buildNotif(),
    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
   else startForeground(NID,buildNotif());
  }catch(Exception e){try{startForeground(NID,buildNotif());}catch(Exception ignored){}}}
 void startPipeline(){
  if(running)return;
  running=true;cancelFlag=false;pct=3;stage="Starting in background service";
  startedAt=System.currentTimeMillis();lastProgressAt=startedAt;lastShownPct=-1;
  prefs.edit().putBoolean("job_pending",true).putBoolean("job_done",false)
   .remove("job_error").putLong("job_started_at",startedAt).apply();
  startForegroundSafe();acquireLocks();
  heartbeat.removeCallbacks(heartbeatRun);heartbeat.postDelayed(heartbeatRun,2000);
  executor=java.util.concurrent.Executors.newSingleThreadExecutor(r->{
   Thread t=new Thread(r,"npro-dub-service");t.setPriority(Thread.NORM_PRIORITY+1);return t;});
  executor.execute(()->{
   try{
    PipelineEngine eng=new PipelineEngine(getApplicationContext(),new PipelineEngine.Cb(){
     public void progress(int p,String s){onProgress(p,s);}
     public void log(String s){onLog(s);}
     public boolean cancelled(){return cancelFlag;}
     public void registerPool(java.util.concurrent.ExecutorService pool){activePool=pool;}});
    PipelineEngine.Result res=eng.run();
    running=false;
    prefs.edit().putBoolean("job_pending",false).putBoolean("job_done",true)
     .putString("job_saved_name",res.savedName).apply();
    notifyDone(res.savedName);
    Listener l=listener;if(l!=null)l.onDone(res.savedName);
   }catch(Exception e){
    running=false;
    String m=e.getMessage()==null?"unknown error":e.getMessage();
    prefs.edit().putBoolean("job_pending",true).putBoolean("job_done",false)
     .putString("job_error",m).putInt("job_pct",pct).putString("job_stage",stage).apply();
    notifyError(m);
    Listener l=listener;if(l!=null)l.onError(m);
   }finally{
    heartbeat.removeCallbacks(heartbeatRun);releaseLocks();
    try{stopForeground(true);}catch(Exception ignored){}
    if(executor!=null)executor.shutdown();
    stopSelf();
   }});}
 void notifyDone(String savedName){
  try{NotificationManager nm=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
   Intent open=new Intent(this,MainActivity.class);
   open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP);
   int f=PendingIntent.FLAG_UPDATE_CURRENT|(Build.VERSION.SDK_INT>=23?PendingIntent.FLAG_IMMUTABLE:0);
   Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,CH_DONE):new Notification.Builder(this);
   b.setSmallIcon(R.drawable.ic_launcher).setContentTitle("NPRO Dub DONE ✅")
    .setContentText("Saved Downloads/NPRO-Dub/"+savedName)
    .setStyle(new Notification.BigTextStyle().bigText("Khmer MP4 ready: Downloads/NPRO-Dub/"+savedName+" — tap to open app / SAVE again."))
    .setAutoCancel(true).setContentIntent(PendingIntent.getActivity(this,3,open,f));
   if(Build.VERSION.SDK_INT<26)b.setDefaults(Notification.DEFAULT_SOUND|Notification.DEFAULT_VIBRATE);
   if(prefs.getBoolean("done_vibrate",true)){
    try{Vibrator vib=(Vibrator)getSystemService(VIBRATOR_SERVICE);
     if(vib!=null){long[] pat={0,180,90,180};
      if(Build.VERSION.SDK_INT>=26)vib.vibrate(VibrationEffect.createWaveform(pat,-1));
      else vib.vibrate(pat,-1);}}catch(Exception ignored){}}
   if(nm!=null)nm.notify(NID_DONE,b.build());}catch(Exception ignored){}}
 void notifyError(String m){
  try{NotificationManager nm=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
   Intent open=new Intent(this,MainActivity.class);
   open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP);
   int f=PendingIntent.FLAG_UPDATE_CURRENT|(Build.VERSION.SDK_INT>=23?PendingIntent.FLAG_IMMUTABLE:0);
   Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,CH_DONE):new Notification.Builder(this);
   b.setSmallIcon(R.drawable.ic_launcher).setContentTitle("NPRO Dub stopped ⚠")
    .setContentText(m+" — tap RESUME, checkpoint kept.")
    .setAutoCancel(true).setContentIntent(PendingIntent.getActivity(this,4,open,f));
   if(nm!=null)nm.notify(NID_DONE,b.build());}catch(Exception ignored){}}
 public int onStartCommand(Intent intent,int flags,int startId){
  String a=intent!=null?intent.getAction():null;
  if(ACTION_CANCEL.equals(a)){
   cancelFlag=true;
   java.util.concurrent.ExecutorService pool=activePool;
   if(pool!=null)pool.shutdownNow();
   stage="Stopping… checkpoint kept";showNotif();
   return START_STICKY;}
  // ACTION_START, or sticky restart after process kill (intent null):
  // auto-resume from checkpoint if a job was pending.
  if(running){startForegroundSafe();return START_STICKY;}
  boolean pending=prefs.getBoolean("job_pending",false)
   &&!prefs.getString("job_uri","").isEmpty();
  if(ACTION_START.equals(a)||pending){startPipeline();return START_STICKY;}
  stopSelf();return START_NOT_STICKY;}
 public void onDestroy(){
  heartbeat.removeCallbacks(heartbeatRun);releaseLocks();super.onDestroy();}
 public static void startJob(Context ctx){try{
  Intent i=new Intent(ctx,JobService.class).setAction(ACTION_START);
  if(Build.VERSION.SDK_INT>=26)ctx.startForegroundService(i);else ctx.startService(i);
 }catch(Exception ignored){}}
 public static void cancel(Context ctx){
  cancelFlag=true;
  java.util.concurrent.ExecutorService pool=activePool;
  if(pool!=null)pool.shutdownNow();
  try{ctx.startService(new Intent(ctx,JobService.class).setAction(ACTION_CANCEL));}
  catch(Exception ignored){}}
 // legacy no-ops kept for any old call sites
 public static void update(int p,String s){}
 public static void start(Context ctx){startJob(ctx);}
 public static void stop(Context ctx){}
}
