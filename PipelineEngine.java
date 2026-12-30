package com.npro.zhkhdub;
import android.content.*;import android.net.Uri;import android.os.Build;import android.provider.MediaStore;
import org.json.*;import java.io.*;import java.net.*;import java.nio.charset.StandardCharsets;import java.util.*;
/** v3.6 ONE-CLICK pipeline owned by JobService executor.
    Application context ONLY: no Activity, no views, no UI thread in any stage,
    so leaving the app / screen off / Activity destroyed cannot throttle or kill it.
    Request + checkpoints live in SharedPreferences (written by MainActivity once). */
public class PipelineEngine {
 public interface Cb{void progress(int pct,String stage);void log(String s);boolean cancelled();
  void registerPool(java.util.concurrent.ExecutorService p);}
 final Context ctx;final Cb cb;final SharedPreferences prefs;
 boolean lastTranslateFallback=false;
 public PipelineEngine(Context c,Cb cb){ctx=c.getApplicationContext();this.cb=cb;
  prefs=ctx.getSharedPreferences("zhkh",Context.MODE_PRIVATE);}
 void prog(int p,String s){cb.progress(Math.max(0,Math.min(100,p)),s);}
 void checkCancel()throws Exception{if(cb.cancelled())throw new Exception("Cancelled — checkpoint kept, tap RESUME.");}
 public static class Result{public File out;public String savedName="";}
 public Result run()throws Exception{
  String uriS=prefs.getString("job_uri","");if(uriS.isEmpty())throw new Exception("No video in job checkpoint");
  Uri uri=Uri.parse(uriS);
  boolean sreymom=prefs.getBoolean("sreymom",false);
  boolean natural=prefs.getBoolean("natural_voice",true);
  int renderMode=prefs.getInt("render_mode",3);
  boolean sfx=prefs.getBoolean("job_sfx",true);
  boolean cover=prefs.getBoolean("job_cover",true);
  boolean subs=prefs.getBoolean("job_sub",true);
  PerfEngine.Probe probe=PerfEngine.probe(ctx,uri);
  PerfEngine.Profile profile=PerfEngine.choose(ctx,renderMode,probe);
  cb.log("Service pipeline (no Activity): "+probe.label()+" → "+profile.label());
  prog(3,"Starting in background service (leave app OK)");
  String zh=prefs.getString("zh_script","").trim(),km=prefs.getString("km_script","").trim();
  if(zh.isEmpty()&&km.isEmpty()){
   AsrEngine asr=new AsrEngine(ctx,new AsrEngine.Cb(){
    public void progress(int pct,String stage){prog(Math.max(3,Math.min(45,pct)),stage);}
    public boolean cancelled(){return cb.cancelled();}});
   asr.setPerformance(profile);
   asr.setCheckpoint(new File(ctx.getCacheDir(),"asr_checkpoint.txt"),
    uri+"|"+probe.durMs+"|"+probe.sizeBytes);
   List<String> heard=asr.transcribe(uri,probe.durMs);
   zh=String.join("\n",heard);
   prefs.edit().putString("zh_script",zh).apply();
   cb.log("Auto-listened "+heard.size()+" Chinese lines (service, on phone).");
  }
  checkCancel();
  if(km.isEmpty()){
   prog(48,"Translate ZH → KM");
   TrResult r=translateLines(zh,profile);
   km=r.km;
   if(r.ok==0)throw new Exception("Translate failed all "+r.fail+" lines — check internet, retry in a minute bro.");
   if(r.fail>0)cb.log("⚠ Translate partial: "+r.ok+" ok, "+r.fail+" failed — continuing with successes.");
   if(r.fallback)cb.log("Translate used MyMemory fallback (labelled).");
   prefs.edit().putString("km_script",km).apply();
  }
  List<RenderEngine.Line> lines=buildLines(km,probe.durMs);
  String quality=natural?VoiceEngine.NATURAL:VoiceEngine.BALANCED;
  cb.log(lines.size()+" Khmer lines, voice "+(sreymom?"Sreymom":"Piseth")+" "+quality+" online (no install).");
  voiceAll(lines,sreymom,quality,profile,probe.durMs);
  checkCancel();
  RenderEngine.OverlayConfig cfg=new RenderEngine.OverlayConfig();
  String lj=prefs.getString("job_layers",prefs.getString("layers_v32",""));
  cfg.layers=lj.isEmpty()?null:Layer.listFromJson(lj);
  File dir=new File(ctx.getCacheDir(),"dub");dir.mkdirs();
  RenderEngine eng=new RenderEngine(ctx,new RenderEngine.Cb(){
   // Map render-internal 0..100 into 62..98 so % moves during encode
   // (old code passed it raw: stuck at 62 until internal passed 62).
   public void progress(int pct,String stage){prog(62+(int)(36.0*Math.max(0,Math.min(100,pct))/100.0),stage);}
   public boolean cancelled(){return cb.cancelled();}});
  eng.setPerformance(profile);
  prog(62,"Render "+profile.label()+" · offscreen GL (background-safe)");
  File out=eng.render(uri,lines,cover,subs,sfx,0.12f,dir,profile.renderMode,cfg);
  cb.log("Output probe: "+eng.lastProbe+" · frames in/out/drop "+eng.framesIn+"/"+eng.framesOut+"/"+eng.framesDropped);
  prog(99,"Saving Khmer MP4 to Downloads/NPRO-Dub");
  Result res=new Result();res.out=out;res.savedName=saveToDownloads(out);
  prefs.edit().putString("last_out_path",out.getAbsolutePath())
   .putString("last_saved_name",res.savedName).apply();
  prog(100,"DONE ✅ Saved Downloads/NPRO-Dub/"+res.savedName);
  return res;
 }
 void voiceAll(List<RenderEngine.Line> lines,boolean sreymom,String quality,
   PerfEngine.Profile profile,long durMs)throws Exception{
  java.util.Set<String> engines=Collections.synchronizedSet(new HashSet<>());
  int workers=profile!=null?Math.max(1,Math.min(2,profile.workers)):2;
  java.util.concurrent.ExecutorService pool=java.util.concurrent.Executors.newFixedThreadPool(workers);
  cb.registerPool(pool);
  List<java.util.concurrent.Future<?>> futs=new ArrayList<>();
  java.util.concurrent.atomic.AtomicInteger done=new java.util.concurrent.atomic.AtomicInteger();
  java.util.concurrent.Semaphore window=new java.util.concurrent.Semaphore(Math.max(4,workers*4));
  try{
   for(int i=0;i<lines.size();i++){
    checkCancel();window.acquire();
    final int idx=i;RenderEngine.Line l=lines.get(i);
    futs.add(pool.submit(()->{try{
     if(cb.cancelled())throw new Exception("Cancelled — checkpoint kept, tap RESUME.");
     VoiceEngine ve=new VoiceEngine(ctx,m->cb.log(m));
     l.wav=ve.synth(l.km,sreymom,quality);engines.add(ve.lastEngine);
     long slotEnd=(idx+1<lines.size()?lines.get(idx+1).startMs:(durMs>0?durMs:l.startMs+8000));
     l.wav=ve.fitToSlot(l.wav,Math.max(1200,slotEnd-l.startMs-150));
     int d=done.incrementAndGet();
     prog(52+(int)(10.0*d/Math.max(1,lines.size())),
      "Khmer voice "+d+"/"+lines.size()+" ("+(sreymom?"Sreymom":"Piseth")+" online x"+workers+")");
     return null;}finally{window.release();}}));
   }
   pool.shutdown();
   for(java.util.concurrent.Future<?> f:futs){
    try{f.get();}
    catch(Exception ex){Throwable c=ex.getCause()!=null?ex.getCause():ex;
     if(cb.cancelled()||String.valueOf(c.getMessage()).contains("Cancelled"))
      throw new Exception("Cancelled — checkpoint kept, tap RESUME.");
     throw c instanceof Exception?(Exception)c:new Exception(c);}}
  }finally{pool.shutdownNow();cb.registerPool(null);}
  cb.log("Voice engine: "+String.join(", ",engines));
 }
 String saveToDownloads(File src)throws Exception{
  String name="NPRO-Khmer-"+System.currentTimeMillis()+".mp4";
  Uri dest=null;
  if(Build.VERSION.SDK_INT>=29){
   ContentValues v=new ContentValues();
   v.put(MediaStore.Downloads.DISPLAY_NAME,name);
   v.put(MediaStore.Downloads.MIME_TYPE,"video/mp4");
   v.put(MediaStore.Downloads.RELATIVE_PATH,"Download/NPRO-Dub");
   v.put(MediaStore.Downloads.IS_PENDING,1);
   dest=ctx.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,v);
  }else{
   File d=new File(android.os.Environment.getExternalStoragePublicDirectory(
    android.os.Environment.DIRECTORY_DOWNLOADS),"NPRO-Dub");d.mkdirs();
   dest=Uri.fromFile(new File(d,name));}
  if(dest==null)throw new Exception("Save destination unavailable");
  long total=src.length(),got=0;
  try(InputStream in=new FileInputStream(src);
      OutputStream out=ctx.getContentResolver().openOutputStream(dest)){
   if(out==null)throw new Exception("Save stream unavailable");
   byte[] buf=new byte[1024*1024];int n;
   while((n=in.read(buf))>0){out.write(buf,0,n);got+=n;}
   out.flush();}
  if(got!=total)throw new Exception("Save size mismatch "+got+"/"+total);
  if(Build.VERSION.SDK_INT>=29){ContentValues v=new ContentValues();
   v.put(MediaStore.Downloads.IS_PENDING,0);
   ctx.getContentResolver().update(dest,v,null,null);}
  String hist=name+"  •  "+PerfEngine.mb(got)+"  •  "
   +new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.US).format(new Date());
  String old=prefs.getString("history","");
  prefs.edit().putString("history",(hist+"\n"+old).trim()).apply();
  return name;
 }
 // ---- translate (same contract as before: Google, labelled MyMemory fallback, cache) ----
 static class Parsed{long ms=-1;String text;}
 Parsed parseLine(String raw){Parsed p=new Parsed();p.text=raw.trim();
  java.util.regex.Matcher m=java.util.regex.Pattern.compile("^(\\d{1,2}):(\\d{2})\\s+(.*)$").matcher(p.text);
  if(m.matches()){p.ms=(Long.parseLong(m.group(1))*60+Long.parseLong(m.group(2)))*1000;p.text=m.group(3);}return p;}
 String fmtTime(long ms){return String.format(Locale.US,"%02d:%02d",ms/60000,(ms/1000)%60);}
 List<RenderEngine.Line> buildLines(String km,long durMs)throws Exception{
  List<RenderEngine.Line> lines=new ArrayList<>();
  for(String raw:km.split("\n")){if(raw.trim().isEmpty())continue;Parsed p=parseLine(raw);
   RenderEngine.Line l=new RenderEngine.Line();l.startMs=p.ms;l.km=p.text;lines.add(l);}
  if(lines.isEmpty())throw new Exception("No Khmer lines bro");
  for(int i=0;i<lines.size();i++){RenderEngine.Line l=lines.get(i);
   if(l.startMs<0)l.startMs=durMs>0?(long)((double)i/lines.size()*durMs):i*4000L;}
  Collections.sort(lines,(a,b)->Long.compare(a.startMs,b.startMs));
  return lines;}
 String httpGet(String url)throws Exception{
  HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
  c.setConnectTimeout(15000);c.setReadTimeout(30000);
  c.setRequestProperty("User-Agent","Mozilla/5.0 (Linux; Android) NPRODub/3.6");
  try(InputStream in=c.getInputStream()){
   ByteArrayOutputStream o=new ByteArrayOutputStream();byte[] b=new byte[16384];int n;
   while((n=in.read(b))>0)o.write(b,0,n);
   return o.toString("UTF-8");}
  finally{c.disconnect();}}
 List<String> chunks(String s,int max){
  List<String> out=new ArrayList<>();String rest=s.trim();
  while(rest.length()>max){int cut=rest.lastIndexOf(' ',max);
   if(cut<max/2)cut=max;out.add(rest.substring(0,cut).trim());rest=rest.substring(cut).trim();}
  if(!rest.isEmpty())out.add(rest);return out;}
 String cacheKey(String zh){try{byte[] d=java.security.MessageDigest.getInstance("MD5")
   .digest(zh.getBytes(StandardCharsets.UTF_8));
  StringBuilder h=new StringBuilder();for(byte b:d)h.append(String.format("%02x",b));
  return "tr_"+h;}catch(Exception e){return "tr_"+zh.hashCode();}}
 String googleChunk(String zh)throws Exception{
  String url="https://translate.googleapis.com/translate_a/single?client=gtx&sl=zh-CN&tl=km&dt=t&q="
   +URLEncoder.encode(zh,"UTF-8");
  String body=httpGet(url).trim();
  if(!body.startsWith("["))throw new Exception("Translate blocked (captcha/rate-limit)");
  JSONArray parts=new JSONArray(body).getJSONArray(0);StringBuilder sb=new StringBuilder();
  for(int i=0;i<parts.length();i++)sb.append(parts.getJSONArray(i).optString(0));
  String r=sb.toString().trim();if(r.isEmpty())throw new Exception("Google translate empty");return r;}
 String myMemoryChunk(String zh)throws Exception{
  String url="https://api.mymemory.translated.net/get?q="+URLEncoder.encode(zh,"UTF-8")
   +"&langpair="+URLEncoder.encode("zh-CN|km","UTF-8");
  JSONObject o=new JSONObject(httpGet(url));
  String r=o.getJSONObject("responseData").optString("translatedText","").trim();
  String up=r.toUpperCase(Locale.US);
  if(r.isEmpty()||up.contains("MYMEMORY WARNING")||up.contains("QUERY LENGTH LIMIT")||up.contains("INVALID"))
   throw new Exception("MyMemory translate unavailable/quota");
  return r;}
 String translateOne(String zh)throws Exception{
  String key=cacheKey(zh);String cached=prefs.getString(key,"");
  if(!cached.isEmpty())return cached;
  StringBuilder out=new StringBuilder();Exception last=null;
  for(String chunk:chunks(zh,400)){
   String got=null;
   for(int a=0;a<3&&got==null;a++){
    try{got=googleChunk(chunk);}
    catch(Exception e){last=e;if(a<2)Thread.sleep(a==0?900:2200);}}
   if(got==null){
    StringBuilder fb=new StringBuilder();
    for(String small:chunks(chunk,160)){
     String g=null;Exception le=null;
     for(int a=0;a<2&&g==null;a++){
      try{g=myMemoryChunk(small);}
      catch(Exception e){le=e;if(a==0)Thread.sleep(1200);}}
     if(g==null)throw le!=null?le:new Exception("Translate failed");
     if(fb.length()>0)fb.append(" ");fb.append(g);}
    got=fb.toString();lastTranslateFallback=true;
    cb.log("Google translate blocked — MyMemory fallback used (labelled).");}
   if(out.length()>0)out.append(" ");out.append(got);}
  String r=out.toString().trim();
  if(r.isEmpty())throw last!=null?last:new Exception("Translate empty");
  prefs.edit().putString(key,r).apply();return r;}
 static class TrResult{String km="";int ok=0,fail=0;boolean fallback=false;}
 TrResult translateLines(String zh,PerfEngine.Profile profile){
  TrResult res=new TrResult();lastTranslateFallback=false;
  List<Parsed> parsed=new ArrayList<>();
  LinkedHashMap<String,String> done=new LinkedHashMap<>();
  for(String raw:zh.split("\n")){if(raw.trim().isEmpty())continue;
   Parsed p=parseLine(raw);parsed.add(p);done.put(p.text,null);}
  int workers=profile!=null?Math.max(1,Math.min(2,profile.workers)):2;
  List<String> unique=new ArrayList<>(done.keySet());
  java.util.concurrent.ExecutorService pool=java.util.concurrent.Executors.newFixedThreadPool(workers);
  cb.registerPool(pool);
  int window=Math.max(4,workers*8),completed=0;long lastPartialAt=0;
  try{
   for(int base=0;base<unique.size();base+=window){
    if(cb.cancelled())break;
    int endI=Math.min(unique.size(),base+window);
    Map<String,java.util.concurrent.Future<String>> fut=new LinkedHashMap<>();
    for(int i=base;i<endI;i++){final String t=unique.get(i);fut.put(t,pool.submit(()->translateOne(t)));}
    for(Map.Entry<String,java.util.concurrent.Future<String>> e:fut.entrySet()){
     try{done.put(e.getKey(),e.getValue().get());}
     catch(Exception ex){if(cb.cancelled())break;
      Throwable c=ex.getCause()!=null?ex.getCause():ex;
      cb.log("Translate line failed ("+c.getMessage()+") — kept successes.");}
     completed++;
     long now=System.currentTimeMillis();
     if(now-lastPartialAt>2000||completed%25==0||completed==unique.size()){
      lastPartialAt=now;
      StringBuilder pb=new StringBuilder();
      for(Parsed p:parsed){String km=done.get(p.text);if(km==null)continue;
       if(p.ms>=0)pb.append(fmtTime(p.ms)).append(" ");pb.append(km).append("\n");}
      prefs.edit().putString("km_script",pb.toString().trim()).apply();
      prog(48+(int)(4.0*completed/Math.max(1,unique.size())),
       "Translate ZH → KM "+completed+"/"+unique.size()+" (x"+workers+")");}}}}
  finally{pool.shutdownNow();cb.registerPool(null);}
  StringBuilder out=new StringBuilder();
  for(Parsed p:parsed){String km=done.get(p.text);
   if(km==null){res.fail++;continue;}res.ok++;
   if(p.ms>=0)out.append(fmtTime(p.ms)).append(" ");out.append(km).append("\n");}
  res.km=out.toString().trim();res.fallback=lastTranslateFallback;return res;}
}
