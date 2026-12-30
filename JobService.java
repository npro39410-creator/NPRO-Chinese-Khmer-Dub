package com.npro.zhkhdub;
import android.app.*;import android.content.*;import android.os.*;
/** Foreground service: keeps ONE-CLICK dub running when user leaves app / screen off. */
public class JobService extends Service {
 public static final String ACTION_START="com.npro.zhkhdub.JOB_START";
 public static final String ACTION_STOP="com.npro.zhkhdub.JOB_STOP";
 public static final String ACTION_CANCEL="com.npro.zhkhdub.JOB_CANCEL";
 static final String CH="npro_dub_job";static final int NID=44;
 static volatile JobService instance=null;
 PowerManager.WakeLock wake=null;int lastPct=0;String lastStage="Starting…";
 public IBinder onBind(Intent i){return null;}
 public void onCreate(){super.onCreate();instance=this;ensureChannel();}
 void ensureChannel(){if(Build.VERSION.SDK_INT>=26){
  NotificationManager nm=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
  if(nm!=null&&nm.getNotificationChannel(CH)==null){
   NotificationChannel c=new NotificationChannel(CH,"NPRO Dub job",NotificationManager.IMPORTANCE_LOW);
   c.setDescription("Khmer dub progress while app is in background");
   c.setShowBadge(false);nm.createNotificationChannel(c);}}}
 Notification buildNotif(int pct,String stage){
  Intent open=new Intent(this,MainActivity.class);
  open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP);
  int piFlags=PendingIntent.FLAG_UPDATE_CURRENT|(Build.VERSION.SDK_INT>=23?PendingIntent.FLAG_IMMUTABLE:0);
  PendingIntent openPi=PendingIntent.getActivity(this,1,open,piFlags);
  Intent cancel=new Intent(this,JobService.class).setAction(ACTION_CANCEL);
  PendingIntent cancelPi=PendingIntent.getService(this,2,cancel,piFlags);
  Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,CH):new Notification.Builder(this);
  b.setSmallIcon(R.drawable.ic_launcher)
   .setContentTitle("NPRO Dub — "+pct+"%")
   .setContentText(stage)
   .setSubText("Runs in background — tap to open")
   .setOngoing(true).setOnlyAlertOnce(true).setShowWhen(true)
   .setContentIntent(openPi)
   .addAction(android.R.drawable.ic_menu_close_clear_cancel,"STOP",cancelPi);
  if(pct>0&&pct<100)b.setProgress(100,pct,false);
  else if(pct<=0)b.setProgress(0,0,true);
  return b.build();}
 void show(int pct,String stage){lastPct=pct;lastStage=stage;
  try{NotificationManager nm=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
   if(nm!=null)nm.notify(NID,buildNotif(pct,stage));}catch(Exception ignored){}}
 public int onStartCommand(Intent intent,int flags,int startId){
  String a=intent!=null?intent.getAction():null;
  if(ACTION_CANCEL.equals(a)){
   MainActivity.cancelFlag=true;
   java.util.concurrent.ExecutorService pool=MainActivity.activePool;
   if(pool!=null)pool.shutdownNow();
   show(lastPct,"Stopping… checkpoints kept");
   return START_STICKY;}
  if(ACTION_STOP.equals(a)){releaseWake();stopForeground(true);stopSelf();return START_NOT_STICKY;}
  // START (also restart after process kill: sticky + checkpoint resume in activity)
  try{
   if(Build.VERSION.SDK_INT>=34)startForeground(NID,buildNotif(lastPct,lastStage),
     android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
   else startForeground(NID,buildNotif(lastPct,lastStage));
  }catch(Exception e){try{startForeground(NID,buildNotif(lastPct,lastStage));}catch(Exception ignored){}}
  try{PowerManager pm=(PowerManager)getSystemService(POWER_SERVICE);
   if(pm!=null&&(wake==null||!wake.isHeld())){
    wake=pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"NPRODub:job");
    wake.setReferenceCounted(false);wake.acquire(6L*60*60*1000);}}catch(Exception ignored){}
  return START_STICKY;}
 void releaseWake(){try{if(wake!=null&&wake.isHeld())wake.release();}catch(Exception ignored){}wake=null;}
 public void onDestroy(){releaseWake();if(instance==this)instance=null;super.onDestroy();}
 // Called from MainActivity progress (already throttled there).
 public static void update(int pct,String stage){JobService s=instance;if(s!=null)s.show(pct,stage);}
 public static void start(Context ctx){try{
  Intent i=new Intent(ctx,JobService.class).setAction(ACTION_START);
  if(Build.VERSION.SDK_INT>=26)ctx.startForegroundService(i);else ctx.startService(i);
 }catch(Exception ignored){}}
 public static void stop(Context ctx){try{
  ctx.startService(new Intent(ctx,JobService.class).setAction(ACTION_STOP));
 }catch(Exception ignored){}}
}
