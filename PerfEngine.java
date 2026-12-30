package com.npro.zhkhdub;
import android.app.ActivityManager;import android.content.*;import android.database.Cursor;
import android.media.MediaMetadataRetriever;import android.net.Uri;import android.os.*;
import android.provider.OpenableColumns;
import java.io.*;import java.util.*;

/** v3.1 all-size performance profile: probe once, then bound every stage.
    AUTO picks output size / workers / ASR threads / cache caps from duration,
    file size, resolution, RAM, thermal state and battery. Manual render modes
    are respected for picture size; workers/cache still adapt down when hot,
    low-battery or low-RAM. No stage loads a whole video/audio file into RAM. */
public class PerfEngine {
 public static class Probe{
  public long durMs=0,sizeBytes=0;public int w=0,h=0,rotation=0,fps=0,bitrate=0;
  public long pixels(){return (long)Math.max(0,w)*Math.max(0,h);}
  public String label(){
   String d=durMs>0?String.format(Locale.US,"%d:%02d",durMs/60000,(durMs/1000)%60):"?";
   return (w>0?w+"x"+h:"video")+" · "+d+" · "+mb(sizeBytes);
  }
 }
 public static class Profile{
  public String name="AUTO Balanced",reason="";
  public int renderMode=1,maxW=1920,maxH=1080,fpsCap=30,workers=2,asrThreads=3;
  public int asrChunkSamples=16000;
  public double bitrateScale=1.0;
  public long voiceCacheCap=256L*1024*1024,thumbCacheCap=32L*1024*1024;
  public boolean lowMemory=false;
  public String label(){return name+" · "+maxW+"x"+maxH+"≤"+fpsCap+"fps · workers x"+workers
   +" · ASR threads "+asrThreads+(lowMemory?" · low-memory":"");}
 }
 public static class Power{
  public int batteryPct=-1,thermal=0;public boolean charging=false;
  public String label(){return "battery "+(batteryPct<0?"?":batteryPct+"%")+(charging?" charging":"")
   +" · thermal "+thermalName(thermal);}
 }
 static String thermalName(int t){
  switch(t){case 0:return "none";case 1:return "light";case 2:return "moderate";
   case 3:return "severe";case 4:return "critical";case 5:return "emergency";
   case 6:return "shutdown";default:return "unknown("+t+")";}
 }
 public static Probe probe(Context ctx,Uri uri){
  Probe p=new Probe();if(uri==null)return p;
  try(Cursor c=ctx.getContentResolver().query(uri,null,null,null,null)){
   if(c!=null&&c.moveToFirst()){
    int si=c.getColumnIndex(OpenableColumns.SIZE);
    if(si>=0&&!c.isNull(si))p.sizeBytes=Math.max(0,c.getLong(si));}
  }catch(Exception ignored){}
  MediaMetadataRetriever m=new MediaMetadataRetriever();
  try{m.setDataSource(ctx,uri);
   p.durMs=parseLong(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
   p.w=(int)parseLong(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
   p.h=(int)parseLong(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
   p.rotation=(int)parseLong(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION));
   if(p.rotation==90||p.rotation==270){int t=p.w;p.w=p.h;p.h=t;}
   p.bitrate=(int)parseLong(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE));
   if(Build.VERSION.SDK_INT>=23)
    p.fps=(int)Math.round(parseDouble(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)));
  }catch(Exception ignored){}finally{try{m.release();}catch(Exception ignored){}}
  return p;
 }
 static long parseLong(String s){try{return s==null?0:Long.parseLong(s.trim());}catch(Exception e){return 0;}}
 static double parseDouble(String s){try{return s==null?0:Double.parseDouble(s.trim());}catch(Exception e){return 0;}}
 public static long totalRam(Context ctx){
  try{ActivityManager am=(ActivityManager)ctx.getSystemService(Context.ACTIVITY_SERVICE);
   ActivityManager.MemoryInfo mi=new ActivityManager.MemoryInfo();am.getMemoryInfo(mi);
   return mi.totalMem;}catch(Exception e){return 0;}
 }
 public static long availRam(Context ctx){
  try{ActivityManager am=(ActivityManager)ctx.getSystemService(Context.ACTIVITY_SERVICE);
   ActivityManager.MemoryInfo mi=new ActivityManager.MemoryInfo();am.getMemoryInfo(mi);
   return mi.availMem;}catch(Exception e){return 0;}
 }
 public static Power power(Context ctx){
  Power pw=new Power();
  try{Intent i=ctx.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
   if(i!=null){int level=i.getIntExtra(BatteryManager.EXTRA_LEVEL,-1);
    int scale=i.getIntExtra(BatteryManager.EXTRA_SCALE,-1);
    if(level>=0&&scale>0)pw.batteryPct=level*100/scale;
    int st=i.getIntExtra(BatteryManager.EXTRA_STATUS,-1);
    pw.charging=st==BatteryManager.BATTERY_STATUS_CHARGING||st==BatteryManager.BATTERY_STATUS_FULL;}
  }catch(Exception ignored){}
  try{if(Build.VERSION.SDK_INT>=29){
   PowerManager pm=(PowerManager)ctx.getSystemService(Context.POWER_SERVICE);
   if(pm!=null)pw.thermal=pm.getCurrentThermalStatus();}
  }catch(Exception ignored){}
  return pw;
 }
 /** userMode: 0 Smooth 720, 1 Balanced 1080, 2 Quality 1080, 3 AUTO. */
 public static Profile choose(Context ctx,int userMode,Probe p){
  Profile pr=new Profile();Power pw=power(ctx);
  long ram=totalRam(ctx),avail=availRam(ctx);
  boolean lowRam=(ram>0&&ram<3L*1024*1024*1024)||(avail>0&&avail<700L*1024*1024);
  boolean huge=p.durMs>45L*60*1000||p.sizeBytes>2L*1024*1024*1024||p.pixels()>2560L*1440;
  boolean longV=p.durMs>12L*60*1000||p.sizeBytes>700L*1024*1024||p.pixels()>1920L*1080;
  boolean medium=p.durMs>4L*60*1000||p.sizeBytes>250L*1024*1024;
  boolean hot=pw.thermal>=3, warm=pw.thermal>=2;
  boolean lowBatt=pw.batteryPct>=0&&pw.batteryPct<=20&&!pw.charging;
  if(userMode>=0&&userMode<=2){
   pr.renderMode=userMode;
   pr.maxW=userMode==0?1280:1920;pr.maxH=userMode==0?720:1080;
   pr.name=userMode==0?"Smooth 720p":userMode==1?"Balanced 1080p":"Quality 1080p";
   pr.reason="manual render mode";
  }else if(huge||lowRam){
   pr.renderMode=0;pr.maxW=960;pr.maxH=540;pr.fpsCap=30;pr.bitrateScale=0.82;
   pr.name="AUTO Huge/Low-memory 540p";pr.lowMemory=true;
   pr.reason=huge?"huge/long file":"low RAM";
  }else if(longV||hot){
   pr.renderMode=0;pr.maxW=1280;pr.maxH=720;pr.fpsCap=30;pr.bitrateScale=0.95;
   pr.name="AUTO Long 720p";pr.reason=hot?"thermal severe":"long/large file";
  }else if(medium){
   pr.renderMode=1;pr.maxW=1600;pr.maxH=900;pr.bitrateScale=0.92;
   pr.name="AUTO Medium 900p";pr.reason="medium file";
  }else{
   pr.renderMode=1;pr.maxW=1920;pr.maxH=1080;
   pr.name="AUTO Small Balanced 1080p";pr.reason="small file";
  }
  pr.workers=(huge||lowRam||hot||lowBatt)?1:2;
  if(warm&&p.durMs>20L*60*1000)pr.workers=1;
  int cores=Runtime.getRuntime().availableProcessors();
  pr.asrThreads=(huge||lowRam||hot)?2:Math.max(2,Math.min(4,cores-1));
  pr.asrChunkSamples=(huge||lowRam)?8000:16000;
  if(pr.lowMemory||lowRam){pr.voiceCacheCap=128L*1024*1024;pr.thumbCacheCap=16L*1024*1024;}
  if(hot)pr.reason+=(pr.reason.isEmpty()?"":" + ")+"thermal "+thermalName(pw.thermal);
  if(lowBatt)pr.reason+=(pr.reason.isEmpty()?"":" + ")+"battery "+pw.batteryPct+"%";
  return pr;
 }
 /** Estimated bytes that must be free before starting: video tmp + audio tmp
     + final MP4 + margin. Checkpoint reuse can only make this smaller. */
 public static long estimateTempBytes(Probe p,Profile pr){
  double durSec=Math.max(1,p.durMs/1000.0);
  int ow=Math.min(pr.maxW,p.w>0?p.w:pr.maxW),oh=Math.min(pr.maxH,p.h>0?p.h:pr.maxH);
  double bpp=pr.renderMode==0?0.105:pr.renderMode==1?0.14:0.19;
  double vBps=Math.max(700000,Math.min(12000000,(double)ow*oh*pr.fpsCap*bpp*pr.bitrateScale));
  long out=(long)(durSec*(vBps+128000)/8.0);
  long audio=(long)(durSec*16000);
  return out*2+audio+180L*1024*1024;
 }
 public static long freeBytes(File dir){
  try{StatFs s=new StatFs(dir.getAbsolutePath());return s.getAvailableBytes();}
  catch(Exception e){return Long.MAX_VALUE;}
 }
 public static String mb(long b){
  if(b<=0)return "? MB";
  if(b>=1024L*1024*1024)return String.format(Locale.US,"%.2f GB",b/1073741824.0);
  return String.format(Locale.US,"%.0f MB",b/1048576.0);
 }
 /** LRU prune by lastModified; never touches files matching keepName. */
 public static long pruneDir(File dir,long capBytes,String keepName){
  if(dir==null||!dir.exists())return 0;
  File[] fs=dir.listFiles();if(fs==null)return 0;
  List<File> files=new ArrayList<>();long total=0;
  for(File f:fs){if(f.isFile()){files.add(f);total+=f.length();}}
  if(total<=capBytes)return 0;
  Collections.sort(files,(a,b)->Long.compare(a.lastModified(),b.lastModified()));
  long freed=0;
  for(File f:files){
   if(total<=capBytes)break;
   if(keepName!=null&&f.getName().equals(keepName))continue;
   long n=f.length();if(f.delete()){total-=n;freed+=n;}
  }
  return freed;
 }
 public static void touch(File f){try{if(f!=null&&f.exists())f.setLastModified(System.currentTimeMillis());}catch(Exception ignored){}}
}
