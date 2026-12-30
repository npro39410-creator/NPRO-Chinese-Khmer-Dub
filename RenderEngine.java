package com.npro.zhkhdub;
import android.content.Context;import android.graphics.*;import android.media.*;import android.net.Uri;
import android.opengl.*;import android.view.Surface;
import java.io.*;import java.nio.*;import java.util.*;
import android.opengl.EGL14;import android.opengl.EGLConfig;import android.opengl.EGLDisplay;import android.opengl.EGLContext;import android.opengl.EGLSurface;import android.opengl.EGLExt;

/** On-phone render: MediaCodec decode -> OpenGL (cover/subtitle/watermark) -> AVC encode.
    Audio: original PCM ducked + Khmer TTS PCM placed per line -> AAC. Then remux. */
public class RenderEngine {
 public interface Cb{void progress(int pct,String stage);boolean cancelled();}
 static class Line{long startMs;String km;File wav;}
 /** Persisted live-preview overlay geometry: normalized x,y,w,h exact % of video. */
 public static class OverlayConfig{
  public float coverX=.04f,coverY=.84f,coverW=.92f,coverH=.13f;
  public float subX=.04f,subY=.66f,subW=.92f,subH=.16f;
  public float wmX=.03f,wmY=.025f,wmW=.45f,wmH=.07f;
  public boolean coverOn=true,subOn=false,wmOn=true;
  public float subSizePct=4.5f,wmSizePct=3.5f;
  public int subColor=Color.WHITE,wmColor=Color.WHITE,coverColor=0xF2111111;
  public String wmText="ពិភពរឿងភាគថ្មីៗ";
  public java.util.List<Layer> layers=null; // v3.2 live editor layers (preview=export)
  String key(){return coverX+","+coverY+","+coverW+","+coverH+","+subX+","+subY+","+subW+","+subH+","
   +wmX+","+wmY+","+wmW+","+wmH+","+coverOn+subOn+wmOn+","+subSizePct+","+wmSizePct+","
   +subColor+","+wmColor+","+coverColor+","+wmText+","+(layers==null?"":Layer.listToJson(layers));}
 }
 OverlayConfig overlay=new OverlayConfig();
 final Context ctx; final Cb cb;
 public static final int MODE_SMOOTH=0,MODE_BALANCED=1,MODE_QUALITY=2;
 public String lastProbe=""; public int framesIn=0,framesOut=0,framesDropped=0;
 int mode=MODE_SMOOTH; long lastProgressAt=0;
 int capW=0,capH=0,fpsCap=30;double bitrateScale=1.0;String profileName="";
 public void setPerformance(PerfEngine.Profile pr){if(pr==null)return;capW=pr.maxW;capH=pr.maxH;fpsCap=Math.max(1,Math.min(30,pr.fpsCap));bitrateScale=pr.bitrateScale;profileName=pr.name;} int lastProgressPct=-1; String lastProgressStage="";
 public RenderEngine(Context c,Cb cb){ctx=c.getApplicationContext();this.cb=cb;}
 void prog(int pct,String stage){long now=System.currentTimeMillis();
  boolean stageChanged=!stage.equals(lastProgressStage);
  if(pct<100&&!stageChanged&&pct==lastProgressPct)return;
  if(pct<100&&!stageChanged&&now-lastProgressAt<250&&Math.abs(pct-lastProgressPct)<2)return;
  lastProgressAt=now;lastProgressPct=pct;lastProgressStage=stage;cb.progress(pct,stage);}
 static String modeName(int m){return m==MODE_QUALITY?"Quality":m==MODE_BALANCED?"Balanced":"Smooth";}

 public File render(Uri src,List<Line> lines,boolean cover,boolean subs,boolean sfx,float duck,File outDir)throws Exception{
  return render(src,lines,cover,subs,sfx,duck,outDir,MODE_SMOOTH);}
 public File render(Uri src,List<Line> lines,boolean cover,boolean subs,boolean sfx,float duck,File outDir,int renderMode)throws Exception{
  return render(src,lines,cover,subs,sfx,duck,outDir,renderMode,null);}
 public File render(Uri src,List<Line> lines,boolean cover,boolean subs,boolean sfx,float duck,File outDir,int renderMode,OverlayConfig cfg)throws Exception{
  if(cfg!=null)overlay=cfg;overlay.coverOn=cover;overlay.subOn=subs;
  mode=Math.max(0,Math.min(2,renderMode));framesIn=framesOut=framesDropped=0;lastProbe="";
  File vTmp=new File(outDir,"v_tmp.mp4"),aTmp=new File(outDir,"a_tmp.m4a"),out=new File(outDir,"khmer_dub.mp4");
  File ck=new File(outDir,"render_checkpoint.txt");
  long durMs=durationMs(src);
  String key=checkpointKey(src,lines,cover,subs,sfx,duck,durMs);
  String saved="";try{if(ck.exists())saved=new String(java.nio.file.Files.readAllBytes(ck.toPath()),"UTF-8");}catch(Exception ignored){}
  boolean same=saved.startsWith(key+"\n");
  boolean audioDone=same&&saved.contains("\naudio=1")&&aTmp.exists()&&aTmp.length()>0;
  boolean videoDone=same&&saved.contains("\nvideo=1")&&vTmp.exists()&&vTmp.length()>0&&probeFile(vTmp).contains("fps=");
  if(!same){vTmp.delete();aTmp.delete();saved=key+"\n";}
  out.delete();
  prog(5,"Render "+modeName(mode)+" stage: audio mix"+(audioDone?" (checkpoint reuse)":""));
  if(!audioDone){encodeAudio(src,lines,sfx,duck,aTmp,durMs);
   saved=key+"\naudio=1\n";writeText(ck,saved);}
  if(cb.cancelled())throw new Exception("Cancelled");
  Exception transErr=null;
  try{
   prog(35,"Render "+modeName(mode)+" stage: video transcode"+(videoDone?" (checkpoint reuse)":" (cover/subtitle)"));
   if(!videoDone){encodeVideo(src,lines,cover,subs,vTmp,durMs);
    String vp=probeFile(vTmp);if(!vp.contains("fps="))throw new Exception("Video checkpoint probe failed: "+vp);
    saved=key+"\naudio=1\nvideo=1\n";writeText(ck,saved);}
   if(cb.cancelled())throw new Exception("Cancelled");
   prog(92,"Render stage: muxing MP4");
   remux(vTmp,aTmp,out);
  }catch(Exception e){
   String m=e.getMessage()==null?"":e.getMessage();
   if(cb.cancelled()||m.contains("Cancelled")||m.contains("No video track")){out.delete();throw e;}
   transErr=e;
   prog(70,"Transcode failed ["+m+"] — fallback: copy video + Khmer audio (NO blur cover/subtitle burned — labelled, not silent black)");
   vTmp.delete();out.delete();writeText(ck,key+"\naudio=1\n");
   try{ remuxCopyVideo(src,aTmp,out); }
   catch(Exception e2){ throw new Exception("Render failed. Transcode: "+m+" | Copy fallback: "+e2.getMessage()); }
  }
  if(!out.exists()||out.length()==0)throw new Exception("Render produced empty MP4");
  lastProbe=probeFile(out);
  // Keep a/v checkpoint for instant re-render/resume; only final is copied by UI.
  prog(100,(transErr==null?"Done":"Done (copy fallback, no cover/subtitle)")+" · "+lastProbe);
  return out;
 }
 String checkpointKey(Uri src,List<Line> lines,boolean cover,boolean subs,boolean sfx,float duck,long durMs){
  StringBuilder b=new StringBuilder();b.append("overlay-v34-layers|").append(overlay.key()).append("|").append(src).append('|').append(durMs).append('|').append(mode).append('|').append(capW).append('x').append(capH).append('@').append(fpsCap).append('/').append(bitrateScale).append('|')
   .append(cover).append(subs).append(sfx).append(duck);
  for(Line l:lines)b.append('|').append(l.startMs).append(':').append(l.km).append(':')
   .append(l.wav==null?"":l.wav.getAbsolutePath()+":"+l.wav.length()+":"+l.wav.lastModified());
  try{byte[] d=java.security.MessageDigest.getInstance("SHA-256").digest(b.toString().getBytes("UTF-8"));
   StringBuilder h=new StringBuilder();for(byte x:d)h.append(String.format("%02x",x));return h.toString();}
  catch(Exception e){return String.valueOf(b.toString().hashCode());}}
 static void writeText(File f,String s){try(FileOutputStream o=new FileOutputStream(f)){o.write(s.getBytes("UTF-8"));}catch(Exception ignored){}}
 String probeFile(File f){
  MediaExtractor ex=null;try{
   if(f==null||!f.exists()||f.length()==0)return "probe=missing";
   ex=new MediaExtractor();ex.setDataSource(f.getAbsolutePath());
   for(int i=0;i<ex.getTrackCount();i++){MediaFormat fmt=ex.getTrackFormat(i);String mime=fmt.getString(MediaFormat.KEY_MIME);
    if(mime!=null&&mime.startsWith("video/")){ex.selectTrack(i);
     int w=fmt.containsKey(MediaFormat.KEY_WIDTH)?fmt.getInteger(MediaFormat.KEY_WIDTH):0;
     int h=fmt.containsKey(MediaFormat.KEY_HEIGHT)?fmt.getInteger(MediaFormat.KEY_HEIGHT):0;
     long durUs=fmt.containsKey(MediaFormat.KEY_DURATION)?fmt.getLong(MediaFormat.KEY_DURATION):0;
     int fps=fmt.containsKey(MediaFormat.KEY_FRAME_RATE)?fmt.getInteger(MediaFormat.KEY_FRAME_RATE):0;
     // Verify real samples exist without walking a multi-hour file sample by sample.
     int checked=0;long first=-1,last=-1;
     while(checked<90&&ex.getSampleSize()>=0){long pts=ex.getSampleTime();if(first<0)first=pts;last=Math.max(last,pts);checked++;ex.advance();}
     if(checked==0)return "probe=no-samples";
     if(fps<1||fps>240){double sec=Math.max(0.001,(last-first)/1000000.0);fps=checked>1?(int)Math.round((checked-1)/sec):30;}
     if(fps<1||fps>240)fps=30;
     long frames=durUs>0?Math.round(durUs/1000000.0*fps):checked;
     return w+"x"+h+" fps="+fps+".0 frames~"+frames+" dur="+
      String.format(Locale.US,"%.1fs",Math.max(0,durUs)/1000000.0)+" checked="+checked;}}
   return "probe=no-video";
  }catch(Exception e){return "probe=failed";}finally{safeRelease(ex);}}

 // Fallback: original video track copied as-is + rendered Khmer AAC track.
 void remuxCopyVideo(Uri src,File a,File out)throws Exception{
  MediaMuxer mux=null;MediaExtractor ev=null,ea=null;boolean started=false;
  try{
   if(!a.exists()||a.length()==0)throw new Exception("copy-fallback: rendered audio missing");
   ev=new MediaExtractor();ev.setDataSource(ctx,src,null);
   int vt=-1;MediaFormat vf=null;
   for(int i=0;i<ev.getTrackCount();i++){MediaFormat f=ev.getTrackFormat(i);String mime=f.getString(MediaFormat.KEY_MIME);
    if(mime!=null&&mime.startsWith("video/")){vt=i;vf=f;break;}}
   if(vt<0)throw new Exception("copy-fallback: no video track");
   ea=new MediaExtractor();ea.setDataSource(a.getAbsolutePath());
   if(ea.getTrackCount()<1)throw new Exception("copy-fallback: audio track missing");
   mux=new MediaMuxer(out.getAbsolutePath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
   int mtV=mux.addTrack(vf);int mtA=mux.addTrack(ea.getTrackFormat(0));
   ev.selectTrack(vt);ea.selectTrack(0);mux.start();started=true;
   copyTrack(ev,mux,mtV);copyTrack(ea,mux,mtA);
  }finally{safeMux(mux,started);safeRelease(ev);safeRelease(ea);}
 }
 // idempotent cleanup helpers: stop and release in SEPARATE trys, muxer stop only if started
 static void safeStopRelease(MediaCodec c){if(c==null)return;try{c.stop();}catch(Exception ignored){}try{c.release();}catch(Exception ignored){}}
 static void safeMux(MediaMuxer m,boolean started){if(m==null)return;if(started){try{m.stop();}catch(Exception ignored){}}try{m.release();}catch(Exception ignored){}}
 static void safeRelease(MediaExtractor e){if(e==null)return;try{e.release();}catch(Exception ignored){}}
 long durationMs(Uri src){MediaMetadataRetriever m=new MediaMetadataRetriever();try{m.setDataSource(ctx,src);return Long.parseLong(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));}catch(Exception e){return 0;}finally{try{m.release();}catch(Exception ignored){}}}

 // ---------- VIDEO ----------
 void encodeVideo(Uri src,List<Line> lines,boolean cover,boolean subs,File out,long durMs)throws Exception{
  MediaExtractor ex=null;MediaCodec dec=null,enc=null;MediaMuxer mux=null;
  Gl gl=null;SurfaceTexture st=null;Surface decSurface=null,encSurface=null;
  boolean muxStarted=false;
  try{
  ex=new MediaExtractor();ex.setDataSource(ctx,src,null);
  int track=-1;MediaFormat fmt=null;
  for(int i=0;i<ex.getTrackCount();i++){MediaFormat f=ex.getTrackFormat(i);String mime=f.getString(MediaFormat.KEY_MIME);if(mime!=null&&mime.startsWith("video/")){track=i;fmt=f;break;}}
  if(track<0)throw new Exception("No video track in file");
  ex.selectTrack(track);
  int w=fmt.getInteger(MediaFormat.KEY_WIDTH),h=fmt.getInteger(MediaFormat.KEY_HEIGHT);
  int rot=0;try{rot=fmt.getInteger(MediaFormat.KEY_ROTATION);}catch(Exception ignored){}
  if(rot==90||rot==270){int t=w;w=h;h=t;}
  int srcFps=30;try{if(fmt.containsKey(MediaFormat.KEY_FRAME_RATE))srcFps=fmt.getInteger(MediaFormat.KEY_FRAME_RATE);}catch(Exception ignored){}
  if(srcFps<1||srcFps>240)srcFps=30;
  int fps=Math.min(fpsCap,srcFps);
  int maxW=capW>0?capW:(mode==MODE_SMOOTH?1280:1920);
  int maxH=capH>0?capH:(mode==MODE_SMOOTH?720:1080);
  float scale=Math.min(1f,Math.min((float)maxW/w,(float)maxH/h));
  int ow=Math.max(2,(int)Math.round(w*scale/2)*2),oh=Math.max(2,(int)Math.round(h*scale/2)*2);
  double bpp=mode==MODE_SMOOTH?0.105:mode==MODE_BALANCED?0.14:0.19;
  int bitRate=(int)Math.max(650000,Math.min(12000000,ow*(long)oh*fps*bpp*bitrateScale));
  prog(36,"Render "+(profileName.isEmpty()?modeName(mode):profileName)+" "+ow+"x"+oh+" "+fps+"fps "+(bitRate/1000000.0)+"Mbps (source "+srcFps+"fps)");
  MediaFormat encFmt=MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC,ow,oh);
  encFmt.setInteger(MediaFormat.KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
  encFmt.setInteger(MediaFormat.KEY_BIT_RATE,bitRate);
  encFmt.setInteger(MediaFormat.KEY_FRAME_RATE,fps);
  encFmt.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL,2);
  try{encFmt.setInteger(MediaFormat.KEY_BITRATE_MODE,MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR);}catch(Exception ignored){}
  try{encFmt.setInteger(MediaFormat.KEY_PRIORITY,0);}catch(Exception ignored){}
  try{encFmt.setInteger(MediaFormat.KEY_OPERATING_RATE,fps);}catch(Exception ignored){}
  try{encFmt.setInteger("max-bframes",0);}catch(Exception ignored){}
  enc=createAvcEncoder(encFmt,ow,oh);
  encSurface=enc.createInputSurface();enc.start();
  gl=new Gl(encSurface,ow,oh);
  if(overlay.layers!=null)for(Layer l:overlay.layers)
   if(l.visible&&l.type==Layer.COVER&&l.coverStyle==Layer.COVER_BLUR&&cover){
    gl.blurRect=new float[]{l.x,l.y,l.w,l.h};break;}
  prog(36,gl.blurRect!=null?"Cover: BLUR (real GL video blur in export)"
   :(cover?"Cover: SOLID bar (style is not Blur — tap cover → Style → 🌫 BLUR)":"Cover off"));
  st=new SurfaceTexture(gl.texId);st.setDefaultBufferSize(w,h);
  final Object frameLock=new Object();final boolean[] frameReady={false};
  st.setOnFrameAvailableListener(t->{synchronized(frameLock){frameReady[0]=true;frameLock.notifyAll();}});
  decSurface=new Surface(st);
  dec=MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
  dec.configure(fmt,decSurface,null,0);dec.start();
  mux=new MediaMuxer(out.getAbsolutePath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
  int muxTrack=-1;
  MediaCodec.BufferInfo info=new MediaCodec.BufferInfo(),einfo=new MediaCodec.BufferInfo();
  boolean inputDone=false,outputDone=false,encEosSignalled=false,decEosSeen=false;String curSub="__";
  long deadline=System.currentTimeMillis()+Math.max(180000L,durMs*4+120000L);
  long frameDurUs=Math.max(1,1000000L/Math.max(1,fps)),lastOutPts=-frameDurUs,lastSrcPts=-1;
  long lastFrameAt=System.currentTimeMillis();
  int lineIdx=0;
  while(!outputDone){
   if(cb.cancelled())throw new Exception("Cancelled");
   if(System.currentTimeMillis()>deadline)throw new Exception("Video render timeout (codec stalled)");
   if(System.currentTimeMillis()-lastFrameAt>90000)throw new Exception("Video render stalled 90s (no decoded frame) — checkpoint kept");
   // Feed several compressed samples per turn; zero-timeout avoids 10ms/frame pacing.
   for(int feed=0;feed<4&&!inputDone&&!decEosSeen;feed++){
    int idx=dec.dequeueInputBuffer(0);
    if(idx<0)break;
    ByteBuffer b=dec.getInputBuffer(idx);
    if(b==null){dec.queueInputBuffer(idx,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);inputDone=true;}
    else if(ex.getSampleSize()>b.capacity()){long p=Math.max(0,ex.getSampleTime());ex.advance();dec.queueInputBuffer(idx,0,0,p,0);}
    else{long p=Math.max(0,ex.getSampleTime());int n=ex.readSampleData(b,0);
     if(n<0){dec.queueInputBuffer(idx,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);inputDone=true;}
     else{dec.queueInputBuffer(idx,0,n,p,0);ex.advance();}}
   }
   if(!decEosSeen){
    int oidx=dec.dequeueOutputBuffer(info,5000);
    if(oidx>=0){
     boolean eos=(info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0;
     long srcPts=Math.max(0,info.presentationTimeUs);int sz=info.size;
     boolean renderFrame=sz>0;
     long outPts=srcPts;
     if(renderFrame){
      framesIn++;
      // Cap >30fps by dropping too-close frames; never duplicate/hold a frame.
      if(framesOut>0&&srcPts-lastSrcPts<frameDurUs*0.82){renderFrame=false;framesDropped++;}
      else{
       if(outPts<=lastOutPts)outPts=lastOutPts+frameDurUs; // monotonic, no duplicate pts
       lastSrcPts=srcPts;lastOutPts=outPts;
      }
     }
     dec.releaseOutputBuffer(oidx,renderFrame);
     if(renderFrame){
      synchronized(frameLock){long waitEnd=System.currentTimeMillis()+35;
       while(!frameReady[0]&&System.currentTimeMillis()<waitEnd){try{frameLock.wait(10);}catch(InterruptedException ie){Thread.currentThread().interrupt();break;}}
       frameReady[0]=false;}
      try{st.updateTexImage();}catch(Exception glErr){throw new Exception("video-gl updateTexImage: "+glErr.getMessage());}
      long tMs=srcPts/1000;
      while(lineIdx+1<lines.size()&&lines.get(lineIdx+1).startMs<=tMs)lineIdx++;
      String sub=subs&&!lines.isEmpty()&&lines.get(lineIdx).startMs<=tMs?lines.get(lineIdx).km:"";
      if(sub==null)sub="";
      if(!sub.equals(curSub)){curSub=sub;gl.setOverlay(makeOverlay(ow,oh,cover,sub));}
      gl.draw(st);
      EGLExt.eglPresentationTimeANDROID(gl.display,gl.surface,outPts*1000);
      EGL14.eglSwapBuffers(gl.display,gl.surface);
      framesOut++;lastFrameAt=System.currentTimeMillis();
      if(durMs>0&&(framesOut%15==0))prog(35+(int)(55*Math.min(1.0,(double)tMs/Math.max(1,durMs))),"Rendering video "+String.format(Locale.US,"%d:%02d/%d:%02d",(tMs/1000)/60,(tMs/1000)%60,(durMs/1000)/60,(durMs/1000)%60)+" · frame "+framesOut+" (offscreen GL)");
     }
     if(eos){decEosSeen=true;
      if(!encEosSignalled){enc.signalEndOfInputStream();encEosSignalled=true;}}
    }
   }
   // drain encoder (only while encoder alive; break on EOS, never dequeue after)
   while(!outputDone){
    int eidx=enc.dequeueOutputBuffer(einfo,decEosSeen?10000:0);
    if(eidx==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
     if(!muxStarted){muxTrack=mux.addTrack(enc.getOutputFormat());mux.start();muxStarted=true;}
    }else if(eidx>=0){
     boolean eos=(einfo.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0;
     if(muxStarted&&muxTrack>=0&&einfo.size>0&&(einfo.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0){
      ByteBuffer b=enc.getOutputBuffer(eidx);
      if(b!=null){b.position(einfo.offset);b.limit(einfo.offset+einfo.size);mux.writeSampleData(muxTrack,b,einfo);}}
     enc.releaseOutputBuffer(eidx,false);
     if(eos)outputDone=true;
    }else break;
   }
  }
  if(!muxStarted)throw new Exception("Video encoder produced no output (codec)");
  }finally{
   // order: codecs first, muxer (stop only if started), then GL/surfaces/extractor; each isolated
   safeStopRelease(dec);safeStopRelease(enc);safeMux(mux,muxStarted);
   try{if(gl!=null)gl.release();}catch(Exception ignored){}
   try{if(st!=null)st.release();}catch(Exception ignored){}
   try{if(decSurface!=null)decSurface.release();}catch(Exception ignored){}
   try{if(encSurface!=null)encSurface.release();}catch(Exception ignored){}
   safeRelease(ex);
  }
 }
 MediaCodec createAvcEncoder(MediaFormat base,int w,int h)throws Exception{
  int[] profiles={MediaCodecInfo.CodecProfileLevel.AVCProfileHigh,
   MediaCodecInfo.CodecProfileLevel.AVCProfileMain,0};
  Exception last=null;
  for(int profile:profiles){
   MediaCodec c=null;
   try{MediaFormat f=new MediaFormat(base);
    if(profile!=0){f.setInteger(MediaFormat.KEY_PROFILE,profile);
     f.setInteger(MediaFormat.KEY_LEVEL,w*h>1280*720?
      MediaCodecInfo.CodecProfileLevel.AVCLevel42:MediaCodecInfo.CodecProfileLevel.AVCLevel41);}
    c=MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
    c.configure(f,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);return c;
   }catch(Exception e){last=e;if(c!=null)try{c.release();}catch(Exception ignored){}}
  }
  throw last!=null?last:new Exception("AVC encoder unavailable");
 }
 String activeLine(List<Line> lines,long tMs){String s="";for(Line l:lines){if(l.startMs<=tMs)s=l.km;else break;}return s==null?"":s;}
 Bitmap overlayBm=null;Canvas overlayCanvas=null;
 final Paint coverPaint=new Paint(),wmPaint=new Paint(Paint.ANTI_ALIAS_FLAG),subPaint=new Paint(Paint.ANTI_ALIAS_FLAG);
 Bitmap makeOverlay(int w,int h,boolean cover,String sub){
  if(overlayBm==null||overlayBm.getWidth()!=w||overlayBm.getHeight()!=h){
   if(overlayBm!=null)overlayBm.recycle();
   overlayBm=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);overlayCanvas=new Canvas(overlayBm);}
  Bitmap bm=overlayBm;Canvas c=overlayCanvas;c.drawColor(Color.TRANSPARENT,PorterDuff.Mode.CLEAR);
  if(overlay.layers!=null&&!overlay.layers.isEmpty()){
   for(Layer l:overlay.layers){
    if(l.type==Layer.COVER&&!cover)continue;
    if(l.type==Layer.SUB&&(sub==null||sub.isEmpty()))continue;
    l.draw(ctx,c,w,h,l.type==Layer.SUB?sub:null,false);}
   return bm;}
  if(cover&&overlay.coverOn){coverPaint.setColor(overlay.coverColor);
   c.drawRect(w*overlay.coverX,h*overlay.coverY,w*(overlay.coverX+overlay.coverW),h*(overlay.coverY+overlay.coverH),coverPaint);}
  if(overlay.wmOn&&overlay.wmText!=null&&!overlay.wmText.isEmpty()){
   Paint wm=wmPaint;wm.setColor(overlay.wmColor);wm.setTypeface(Typeface.DEFAULT_BOLD);wm.setShadowLayer(6,0,2,Color.BLACK);
   float wmSize=Math.max(14,h*overlay.wmSizePct/100f);wm.setTextSize(wmSize);
   float maxW=w*overlay.wmW;
   while(wm.measureText(overlay.wmText)>maxW&&wmSize>12){wmSize*=0.92f;wm.setTextSize(wmSize);}
   c.drawText(overlay.wmText,w*overlay.wmX,h*overlay.wmY+wmSize,wm);}
  if(sub!=null&&!sub.isEmpty()){
   Paint p=subPaint;p.setColor(overlay.subColor);p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextAlign(Paint.Align.CENTER);p.setShadowLayer(8,0,3,Color.BLACK);
   // Wrap by measured width (Khmer often has no spaces); shrink long lines to max 3 rows.
   float textSize=Math.max(14,h*overlay.subSizePct/100f);List<String> rows=new ArrayList<>();
   for(int pass=0;pass<4;pass++){p.setTextSize(textSize);rows.clear();String rest=sub.trim();
    while(!rest.isEmpty()){int n=p.breakText(rest,true,w*overlay.subW*0.96f,null);if(n<=0)n=1;
     int cut=n;if(n<rest.length()){int sp=rest.lastIndexOf(' ',n);if(sp>n*0.55f)cut=sp;}
     rows.add(rest.substring(0,cut).trim());rest=rest.substring(cut).trim();}
    int maxRows=Math.max(1,(int)(h*overlay.subH/(textSize*1.25f)));
    if(rows.size()<=maxRows)break;textSize*=0.82f;}
   int maxRows=Math.max(1,(int)(h*overlay.subH/(textSize*1.25f)));
   if(rows.size()>maxRows){rows=new ArrayList<>(rows.subList(0,maxRows));rows.set(maxRows-1,rows.get(maxRows-1)+"…");}
   p.setTextSize(textSize);
   float lineH=textSize*1.25f;
   float bottomBaseline=h*(overlay.subY+overlay.subH)-lineH*0.22f; // exact preview box, preview=export
   float y=bottomBaseline-(rows.size()-1)*lineH;
   float cx=w*(overlay.subX+overlay.subW/2f);
   for(String r:rows){c.drawText(r,cx,y,p);y+=lineH;}
  }
  return bm;
 }

 // ---------- AUDIO (streaming, bounded RAM for any duration) ----------
 /** Original-audio PCM source: decoder -> small ring buffer -> resampled stereo
     blocks on demand. Peak RAM is the ring (<=2s source audio), never the file. */
 class OriginalPcm{
  MediaExtractor ex;MediaCodec dec;int inSr=44100,inCh=2;boolean inDone=false,outDone=false,available=false;
  float[] ring;int head=0,count=0;double pos=0;long lastProgressAt=System.currentTimeMillis();
  OriginalPcm(Uri src)throws Exception{this(src,0);}
  OriginalPcm(Uri src,long seekMs)throws Exception{
   ex=new MediaExtractor();ex.setDataSource(ctx,src,null);
   int track=-1;MediaFormat fmt=null;
   for(int i=0;i<ex.getTrackCount();i++){MediaFormat ff=ex.getTrackFormat(i);String mime=ff.getString(MediaFormat.KEY_MIME);
    if(mime!=null&&mime.startsWith("audio/")){track=i;fmt=ff;break;}}
   if(track<0){available=false;outDone=true;ring=new float[4];return;}
   ex.selectTrack(track);available=true;if(seekMs>0)ex.seekTo(seekMs*1000,MediaExtractor.SEEK_TO_CLOSEST_SYNC);
   inSr=fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE);
   inCh=fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)?fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT):2;
   dec=MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
   dec.configure(fmt,null,null,0);dec.start();
   int capFrames=Math.max(16384,Math.min(384000,inSr*2));
   ring=new float[capFrames*2];
  }
  int capFrames(){return ring.length/2;}
  float frameAt(long logical,int ch){
   if(logical<0||logical>=count)return 0f;
   int idx=(head+(int)logical)%capFrames();return ring[idx*2+ch];
  }
  void push(float l,float r){
   if(count>=capFrames()){head=(head+1)%capFrames();count--;if(pos>0)pos--;}
   int idx=(head+count)%capFrames();ring[idx*2]=l;ring[idx*2+1]=r;count++;
  }
  void discardConsumed(){
   long drop=Math.min(count,(long)Math.floor(pos));
   if(drop>0){head=(head+(int)drop)%capFrames();count-=drop;pos-=drop;}
  }
  boolean pull()throws Exception{
   if(outDone||dec==null)return false;
   if(cb.cancelled())throw new Exception("Cancelled");
   if(System.currentTimeMillis()-lastProgressAt>20000)
    throw new Exception("Original audio decode stalled 20s");
   for(int feed=0;feed<8&&!inDone;feed++){
    int idx=dec.dequeueInputBuffer(0);if(idx<0)break;
    ByteBuffer b=dec.getInputBuffer(idx);
    if(b==null){dec.queueInputBuffer(idx,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);inDone=true;}
    else if(ex.getSampleSize()>b.capacity()){ex.advance();dec.queueInputBuffer(idx,0,0,Math.max(0,ex.getSampleTime()),0);}
    else{int n=ex.readSampleData(b,0);
     if(n<0){dec.queueInputBuffer(idx,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);inDone=true;}
     else{dec.queueInputBuffer(idx,0,n,Math.max(0,ex.getSampleTime()),0);ex.advance();}}
   }
   MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
   boolean any=false;
   for(int drain=0;drain<8;drain++){
   int oidx=dec.dequeueOutputBuffer(info,any?0:10000);
   if(oidx==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
    MediaFormat of=dec.getOutputFormat();
    if(of.containsKey(MediaFormat.KEY_SAMPLE_RATE))inSr=of.getInteger(MediaFormat.KEY_SAMPLE_RATE);
    if(of.containsKey(MediaFormat.KEY_CHANNEL_COUNT))inCh=of.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
    any=true;continue;
   }
   if(oidx<0)break;
   boolean eos=(info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0;
   if(info.size>0){
    ByteBuffer b=dec.getOutputBuffer(oidx);
    if(b!=null){b.position(info.offset);b.limit(info.offset+info.size);b.order(ByteOrder.LITTLE_ENDIAN);
     int ch=Math.max(1,inCh);int frames=info.size/(2*ch);
     for(int i=0;i<frames;i++){
      float l=b.getShort(info.offset+i*ch*2)/32768f;
      float r=ch>1?b.getShort(info.offset+(i*ch+1)*2)/32768f:l;
      push(l,r);}
     lastProgressAt=System.currentTimeMillis();}
   }
   dec.releaseOutputBuffer(oidx,false);any=true;
   if(eos){outDone=true;break;}
   }
   return any;
  }
  /** Fill stereo float block at target SR; silence after source ends. */
  void fill(float[] out,int frames,int targetSr,float gain)throws Exception{
   Arrays.fill(out,0,frames*2,0f);
   if(!available)return;
   double step=(double)inSr/Math.max(1,targetSr);
   for(int i=0;i<frames;i++){
    while(!outDone&&pos+1>=count){if(!pull()){try{Thread.sleep(2);}catch(InterruptedException ie){Thread.currentThread().interrupt();break;}}}
    long j=(long)Math.floor(pos);double frac=pos-j;
    if(j<count){
     for(int ch=0;ch<2;ch++){
      float a=frameAt(j,ch),b=frameAt(j+1,ch);
      out[i*2+ch]=(float)((a+(b-a)*frac)*gain);}
    }
    pos+=step;
    if((i&1023)==0)discardConsumed();
   }
   discardConsumed();
  }
  void close(){safeStopRelease(dec);safeRelease(ex);}
 }
 /** Voice WAV read by block (RandomAccessFile), never whole-file. */
 static class WavLine{
  Line line;RandomAccessFile raf;int sr=24000,ch=1,dataOff=44;long frames=0,startFrame=0;boolean ok=false;
  WavLine(Line l,int targetSr){
   line=l;startFrame=Math.round(l.startMs/1000.0*targetSr);
   try{
    if(l.wav==null||!l.wav.exists()||l.wav.length()<64||l.wav.length()>400_000_000L)return;
    raf=new RandomAccessFile(l.wav,"r");
    int headLen=(int)Math.min(8192,raf.length());byte[] head=new byte[headLen];raf.readFully(head);
    for(int i=0;i+8<headLen;i++){
     String id=new String(head,i,4,"ASCII");
     if(id.equals("fmt ")){ch=head[i+10]&0xff;
      sr=(head[i+12]&0xff)|((head[i+13]&0xff)<<8)|((head[i+14]&0xff)<<16)|((head[i+15]&0xff)<<24);}
     if(id.equals("data")){dataOff=i+8;break;}
    }
    if(ch<1||ch>8||sr<4000||sr>192000||dataOff>=raf.length()){close();return;}
    frames=(raf.length()-dataOff)/(2L*ch);ok=frames>0;
   }catch(Exception e){close();}
  }
  long endFrame(int targetSr){return startFrame+Math.round(frames*(double)targetSr/Math.max(1,sr));}
  void addTo(float[] mix,long blockStart,int blockFrames,int targetSr,float gain)throws Exception{
   if(!ok)return;
   long from=Math.max(blockStart,startFrame),to=Math.min(blockStart+blockFrames,endFrame(targetSr));
   if(to<=from)return;
   long srcFrom=(long)Math.floor((from-startFrame)*(double)sr/targetSr);
   long srcTo=Math.min(frames,(long)Math.ceil((to-startFrame)*(double)sr/targetSr)+2);
   int srcFrames=(int)Math.max(0,srcTo-srcFrom);
   if(srcFrames<=0)return;
   byte[] buf=new byte[srcFrames*ch*2];
   raf.seek(dataOff+srcFrom*ch*2L);raf.readFully(buf);
   for(long gf=from;gf<to;gf++){
    double sp=(gf-startFrame)*(double)sr/targetSr;
    long j=(long)Math.floor(sp);double frac=sp-j;int local=(int)(j-srcFrom);
    if(local<0||local>=srcFrames)continue;
    for(int c=0;c<2;c++){
     int cc=Math.min(c,ch-1);
     int off=(local*ch+cc)*2;short s1=(short)((buf[off]&0xff)|(buf[off+1]<<8));
     short s2=s1;int off2=((local+1)*ch+cc)*2;
     if(off2+1<buf.length)s2=(short)((buf[off2]&0xff)|(buf[off2+1]<<8));
     mix[(int)(gf-blockStart)*2+c]+=(float)((s1+(s2-s1)*frac)/32768.0*gain);
    }
   }
  }
  void close(){try{if(raf!=null)raf.close();}catch(Exception ignored){}raf=null;ok=false;}
 }

 static String fmtMs(long ms){long sec=Math.max(0,ms/1000);return String.format(Locale.US,"%d:%02d",sec/60,sec%60);}
 /** Pre-decode original audio to PCM cache checkpoint (44100 stereo s16).
     Fresh-codec retry x2 from last written time; total failure = null =>
     labelled Khmer-only fallback, job never stops for SFX. */
 File predecodeOriginal(Uri src,File out,long durMs){
  File cache=new File(out.getParentFile(),"orig_pcm_cache.raw");
  File meta=new File(out.getParentFile(),"orig_pcm_cache.txt");
  String key=src+"|"+durMs+"|v37";
  long expect=Math.max(0,durMs/1000)*44100L*4L;
  try{if(cache.exists()&&meta.exists()&&new String(java.nio.file.Files.readAllBytes(meta.toPath()),"UTF-8").equals(key)
    &&cache.length()>=expect*0.9&&cache.length()>0){prog(6,"Original SFX cache checkpoint reuse ("+(cache.length()/1048576)+"MB)");return cache;}}catch(Exception ig){}
  long totalFrames=Math.max(44100,Math.round(durMs/1000.0*44100));
  long pos=0;int fails=0;
  try(FileOutputStream fos=new FileOutputStream(cache)){
   float[] block=new float[8192*2];
   while(pos<totalFrames){
    if(cb.cancelled())return null;
    OriginalPcm p=null;
    try{p=new OriginalPcm(src,pos*1000L/44100);
     if(!p.available){prog(6,"No original audio track — Khmer-only (labelled)");cache.delete();return null;}
     while(pos<totalFrames){
      int frames=(int)Math.min(8192,totalFrames-pos);
      p.fill(block,frames,44100,1f);
      byte[] rb=new byte[frames*4];
      for(int i=0;i<frames*2;i++){short v=(short)(Math.max(-1f,Math.min(1f,block[i]))*32767);rb[i*2]=(byte)v;rb[i*2+1]=(byte)(v>>8);}
      fos.write(rb);pos+=frames;fails=0;
      prog(5+(int)(3.0*pos/Math.max(1,totalFrames)),"Decoding original SFX "+fmtMs(pos*1000L/44100)+"/"+fmtMs(durMs)+" · frame "+pos);
      if(p.outDone&&pos<totalFrames){ // pad silence to duration
       byte[] z=new byte[8192*4];while(pos<totalFrames){int f2=(int)Math.min(8192,totalFrames-pos);fos.write(z,0,f2*4);pos+=f2;}break;}
     }
    }catch(Exception e){
     if(cb.cancelled())return null;
     fails++;prog(6,"Original audio decode failed ("+e.getMessage()+") — fresh codec retry "+fails+"/2 at "+fmtMs(pos*1000L/44100));
     if(fails>2){prog(6,"Original SFX unavailable — Khmer-only fallback, render continues (labelled)");cache.delete();return null;}
    }finally{if(p!=null)p.close();}
   }
  }catch(Exception e){prog(6,"Original SFX cache failed — Khmer-only fallback (labelled)");cache.delete();return null;}
  writeText(meta,key);prog(8,"Original SFX decoded cache ready");return cache;
 }
 void encodeAudio(Uri src,List<Line> lines,boolean sfx,float duck,File out,long durMs)throws Exception{
  prog(5,"Mixing Khmer voice + SFX (streaming blocks)");
  File origCache=sfx?predecodeOriginal(src,out,durMs):null;
  final int SR=44100;
  long totalFrames=Math.max(SR,Math.round(durMs/1000.0*SR)+SR/2);
  List<Line> sorted=new ArrayList<>(lines);
  Collections.sort(sorted,(a,b)->Long.compare(a.startMs,b.startMs));
  List<WavLine> wavs=new ArrayList<>();
  for(Line l:sorted){WavLine w=new WavLine(l,SR);
   if(w.ok)wavs.add(w);
   else if(l.wav!=null)prog(6,"Skipped corrupt voice line (labelled): "+l.wav.getName());}
  RandomAccessFile origRaf=null;MediaCodec enc=null;MediaMuxer mux=null;boolean started=false;
  try{
   origRaf=origCache!=null?new RandomAccessFile(origCache,"r"):null;
   MediaFormat f=MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC,SR,2);
   f.setInteger(MediaFormat.KEY_AAC_PROFILE,MediaCodecInfo.CodecProfileLevel.AACObjectLC);
   f.setInteger(MediaFormat.KEY_BIT_RATE,128000);f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE,65536);
   enc=MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
   enc.configure(f,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);enc.start();
   mux=new MediaMuxer(out.getAbsolutePath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
   int mt=-1;boolean done=false,eosQueued=false;
   MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
   final int BLOCK=8192; // ~186ms; mix block = 64KB float, any duration
   float[] mix=new float[BLOCK*2];
   long pos=0;int wavIdx=0;List<WavLine> active=new ArrayList<>();
   long deadline=System.currentTimeMillis()+Math.max(180000L,durMs*3+120000L);
   while(!done){
    if(cb.cancelled())throw new Exception("Cancelled");
    if(System.currentTimeMillis()>deadline)throw new Exception("Audio encode timeout (codec stalled)");
    if(!eosQueued){
     int idx=enc.dequeueInputBuffer(5000);
     if(idx>=0){
      ByteBuffer b=enc.getInputBuffer(idx);
      if(b==null||pos>=totalFrames){
       enc.queueInputBuffer(idx,0,0,pos*1000000L/SR,MediaCodec.BUFFER_FLAG_END_OF_STREAM);eosQueued=true;
      }else{
       int frames=(int)Math.min(BLOCK,totalFrames-pos);
       Arrays.fill(mix,0,frames*2,0f);
       if(origRaf!=null){try{byte[] rb=new byte[frames*4];origRaf.seek(pos*4L);int rn=origRaf.read(rb);
         for(int i=0;i<frames*2;i++){int o=i*2;if(o+1<rn)mix[i]=((short)((rb[o]&0xff)|(rb[o+1]<<8))/32768f)*duck;}}
        catch(Exception oe){prog(7,"Original SFX cache read failed — Khmer-only fallback (labelled)");try{origRaf.close();}catch(Exception ig){}origRaf=null;}}
       while(wavIdx<wavs.size()&&wavs.get(wavIdx).startFrame<pos+frames)active.add(wavs.get(wavIdx++));
       Iterator<WavLine> it=active.iterator();
       while(it.hasNext()){WavLine w=it.next();
        if(w.endFrame(SR)<=pos){w.close();it.remove();}
        else w.addTo(mix,pos,frames,SR,0.95f);}
       b.clear();
       for(int i=0;i<frames*2;i++){
        float v=Math.max(-1f,Math.min(1f,mix[i]));
        b.putShort((short)(v*32767));}
       enc.queueInputBuffer(idx,0,frames*4,pos*1000000L/SR,0);
       pos+=frames;
       prog(8+(int)(24.0*pos/Math.max(1,totalFrames)),"Encoding audio "+fmtMs(pos*1000L/SR)+"/"+fmtMs(totalFrames*1000L/SR)+" · frame "+pos+(origCache==null&&sfx?" · Khmer-only SFX fallback":""));
      }
     }
    }
    for(int drain=0;drain<16&&!done;drain++){
    int oidx=enc.dequeueOutputBuffer(info,drain==0?5000:0);
    if(oidx==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
     if(!started){mt=mux.addTrack(enc.getOutputFormat());mux.start();started=true;}}
    else if(oidx>=0){
     boolean eos=(info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0;
     if(started&&mt>=0&&info.size>0&&(info.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0){
      ByteBuffer b=enc.getOutputBuffer(oidx);
      if(b!=null){b.position(info.offset);b.limit(info.offset+info.size);mux.writeSampleData(mt,b,info);}}
     enc.releaseOutputBuffer(oidx,false);
     if(eos)done=true;}
    else if(oidx<0)break;
    }
   }
   if(!started)throw new Exception("Audio encoder produced no output (codec)");
  }catch(Exception e){
   // Partial audio is never a checkpoint; delete it, keep script/voice cache.
   try{out.delete();}catch(Exception ignored){}
   throw e;
  }finally{
   for(WavLine w:wavs)w.close();
   try{if(origRaf!=null)origRaf.close();}catch(Exception ig){}
   safeStopRelease(enc);safeMux(mux,started);
  }
 }
 void remux(File v,File a,File out)throws Exception{
  MediaMuxer mux=null;MediaExtractor ev=null,ea=null;boolean started=false;
  try{
  if(!v.exists()||v.length()==0)throw new Exception("Rendered video missing (codec)");
  if(!a.exists()||a.length()==0)throw new Exception("Rendered audio missing (codec)");
  mux=new MediaMuxer(out.getAbsolutePath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
  ev=new MediaExtractor();ev.setDataSource(v.getAbsolutePath());
  ea=new MediaExtractor();ea.setDataSource(a.getAbsolutePath());
  if(ev.getTrackCount()<1||ea.getTrackCount()<1)throw new Exception("Rendered track missing (codec)");
  int vt=mux.addTrack(ev.getTrackFormat(0));int at=mux.addTrack(ea.getTrackFormat(0));
  ev.selectTrack(0);ea.selectTrack(0);mux.start();started=true;
  copyTrack(ev,mux,vt);copyTrack(ea,mux,at);
  }finally{safeMux(mux,started);safeRelease(ev);safeRelease(ea);}
 }
 void copyTrack(MediaExtractor ex,MediaMuxer mux,int track)throws Exception{
  MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();long lastPts=-1;
  ByteBuffer buf=ByteBuffer.allocate(1048576);int copied=0;
  while(true){
   long sz=ex.getSampleSize();if(sz<0)break;
   if(sz>64L*1024*1024)throw new Exception("Mux sample too large ("+(sz/1048576)+"MB)");
   if(sz>buf.capacity())buf=ByteBuffer.allocate((int)sz);buf.clear();
   if((++copied&255)==0&&cb.cancelled())throw new Exception("Cancelled");
   int n=ex.readSampleData(buf,0);if(n<0)break;
   long pts=Math.max(0,ex.getSampleTime());if(pts<=lastPts)pts=lastPts+1;lastPts=pts;
   info.offset=0;info.size=n;info.presentationTimeUs=pts;
   info.flags=ex.getSampleFlags()&~MediaCodec.BUFFER_FLAG_CODEC_CONFIG;
   if(n>0)mux.writeSampleData(track,buf,info);
   ex.advance();}
 }

 // ---------- GL ----------
 static class Gl{
  EGLDisplay display;EGLContext context;EGLSurface surface,pbuffer;int texId,prog,overlayTex=-1;
  final float[] quad={-1,-1, 1,-1, -1,1, 1,1};
  final float[] matrix=new float[16];final int[] oneTex=new int[1];
  FloatBuffer posBuf,uvBuf;int aPos=-1,aUv=-1,uM=-1,uTex=-1,uOver=-1,uOverOn=-1,uBlurRect=-1,uBlurOn=-1,uTexel=-1;float[] blurRect=null;int viewW=1,viewH=1;
  Gl(Surface s,int w,int h){
   display=EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
   int[] ver=new int[2];EGL14.eglInitialize(display,ver,0,ver,1);
   // v3.6 offscreen: config must support BOTH encoder window surface and
   // EGL pbuffer, so GL never depends on a visible Activity surface.
   int[] cfgAttr={EGL14.EGL_RED_SIZE,8,EGL14.EGL_GREEN_SIZE,8,EGL14.EGL_BLUE_SIZE,8,EGL14.EGL_ALPHA_SIZE,8,
    EGL14.EGL_SURFACE_TYPE,EGL14.EGL_WINDOW_BIT|EGL14.EGL_PBUFFER_BIT,
    EGL14.EGL_RENDERABLE_TYPE,EGL14.EGL_OPENGL_ES2_BIT,0x3142,1,EGL14.EGL_NONE};
   EGLConfig[] cfgs=new EGLConfig[1];int[] num=new int[1];
   EGL14.eglChooseConfig(display,cfgAttr,0,cfgs,0,1,num,0);
   int[] ctxAttr={EGL14.EGL_CONTEXT_CLIENT_VERSION,2,EGL14.EGL_NONE};
   context=EGL14.eglCreateContext(display,cfgs[0],EGL14.EGL_NO_CONTEXT,ctxAttr,0);
   int[] surfAttr={EGL14.EGL_NONE};
   surface=EGL14.eglCreateWindowSurface(display,cfgs[0],s,surfAttr,0);
   int[] pbAttr={EGL14.EGL_WIDTH,1,EGL14.EGL_HEIGHT,1,EGL14.EGL_NONE};
   pbuffer=EGL14.eglCreatePbufferSurface(display,cfgs[0],pbAttr,0);
   // draw=encoder surface, read=offscreen pbuffer (background-safe)
   if(pbuffer==null||pbuffer==EGL14.EGL_NO_SURFACE||!EGL14.eglMakeCurrent(display,surface,pbuffer,context))
    EGL14.eglMakeCurrent(display,surface,surface,context);
   int[] tex=new int[1];GLES20.glGenTextures(1,tex,0);texId=tex[0];
   GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,texId);
   GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR);
   GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR);
   GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_WRAP_S,GLES20.GL_CLAMP_TO_EDGE);
   GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_WRAP_T,GLES20.GL_CLAMP_TO_EDGE);
   String vs="attribute vec4 aPos;attribute vec2 aUv;varying vec2 vUv;varying vec2 vRaw;uniform mat4 uM;void main(){gl_Position=aPos;vRaw=aUv;vUv=(uM*vec4(aUv,0.,1.)).xy;}";
   viewW=w;viewH=h;
   String fs="#extension GL_OES_EGL_image_external : require\nprecision mediump float;varying vec2 vUv;varying vec2 vRaw;uniform samplerExternalOES uTex;uniform sampler2D uOver;uniform float uOverOn;uniform vec4 uBlurRect;uniform float uBlurOn;uniform vec2 uTexel;void main(){vec4 c=texture2D(uTex,vUv);vec2 p=vec2(vRaw.x,1.0-vRaw.y);if(uBlurOn>0.5&&p.x>uBlurRect.x&&p.x<uBlurRect.x+uBlurRect.z&&p.y>uBlurRect.y&&p.y<uBlurRect.y+uBlurRect.w){vec4 s=vec4(0.);for(int i=-2;i<=2;i++)for(int j=-2;j<=2;j++)s+=texture2D(uTex,vUv+vec2(float(i),float(j))*uTexel*3.0);c=s/25.0;}if(uOverOn>0.5){vec4 o=texture2D(uOver,vec2(vRaw.x,1.0-vRaw.y));c=mix(c,o,o.a);}gl_FragColor=c;}";
   prog=link(vs,fs);
   posBuf=buf(quad);uvBuf=buf(new float[]{0,0,1,0,0,1,1,1});
   aPos=GLES20.glGetAttribLocation(prog,"aPos");aUv=GLES20.glGetAttribLocation(prog,"aUv");
   uM=GLES20.glGetUniformLocation(prog,"uM");uTex=GLES20.glGetUniformLocation(prog,"uTex");
   uOver=GLES20.glGetUniformLocation(prog,"uOver");uOverOn=GLES20.glGetUniformLocation(prog,"uOverOn");
   uBlurRect=GLES20.glGetUniformLocation(prog,"uBlurRect");uBlurOn=GLES20.glGetUniformLocation(prog,"uBlurOn");
   uTexel=GLES20.glGetUniformLocation(prog,"uTexel");
   GLES20.glViewport(0,0,w,h);
  }
  int shader(int type,String src){int s=GLES20.glCreateShader(type);GLES20.glShaderSource(s,src);GLES20.glCompileShader(s);return s;}
  int link(String vs,String fs){int p=GLES20.glCreateProgram();GLES20.glAttachShader(p,shader(GLES20.GL_VERTEX_SHADER,vs));GLES20.glAttachShader(p,shader(GLES20.GL_FRAGMENT_SHADER,fs));GLES20.glLinkProgram(p);return p;}
  void setOverlay(Bitmap bm){
   // Overlay uses RAW quad UV (vRaw), never SurfaceTexture-transformed vUv:
   // that matrix already flips Y for video, reusing it flipped cover/subtitle/watermark.
   // Reuse one texture + caller-owned bitmap; only subtitle line changes upload.
   if(overlayTex==-1){GLES20.glGenTextures(1,oneTex,0);overlayTex=oneTex[0];
    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,overlayTex);
    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR);
    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR);
    GLUtils.texImage2D(GLES20.GL_TEXTURE_2D,0,bm,0);
   }else{GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,overlayTex);
    GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D,0,0,0,bm);}
  }
  void draw(SurfaceTexture st){
   st.getTransformMatrix(matrix);
   GLES20.glClearColor(0,0,0,1);GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
   GLES20.glUseProgram(prog);
   posBuf.position(0);uvBuf.position(0);
   GLES20.glEnableVertexAttribArray(aPos);GLES20.glVertexAttribPointer(aPos,2,GLES20.GL_FLOAT,false,0,posBuf);
   GLES20.glEnableVertexAttribArray(aUv);GLES20.glVertexAttribPointer(aUv,2,GLES20.GL_FLOAT,false,0,uvBuf);
   GLES20.glUniformMatrix4fv(uM,1,false,matrix,0);
   GLES20.glActiveTexture(GLES20.GL_TEXTURE0);GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,texId);
   GLES20.glUniform1i(uTex,0);
   GLES20.glActiveTexture(GLES20.GL_TEXTURE1);
   if(overlayTex!=-1)GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,overlayTex);
   GLES20.glUniform1i(uOver,1);
   GLES20.glUniform1f(uOverOn,overlayTex!=-1?1f:0f);
   if(uBlurOn>=0)GLES20.glUniform1f(uBlurOn,blurRect!=null?1f:0f);
   if(uBlurRect>=0&&blurRect!=null)GLES20.glUniform4f(uBlurRect,blurRect[0],blurRect[1],blurRect[2],blurRect[3]);
   if(uTexel>=0)GLES20.glUniform2f(uTexel,1f/Math.max(1,viewW),1f/Math.max(1,viewH));
   GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP,0,4);
   GLES20.glDisableVertexAttribArray(aPos);GLES20.glDisableVertexAttribArray(aUv);
  }
  FloatBuffer buf(float[] a){ByteBuffer b=ByteBuffer.allocateDirect(a.length*4);b.order(ByteOrder.nativeOrder());FloatBuffer f=b.asFloatBuffer();f.put(a);f.position(0);return f;}
  boolean released=false;
  void release(){if(released)return;released=true;
   try{if(overlayTex!=-1)oneTex[0]=overlayTex;GLES20.glDeleteTextures(1,oneTex,0);}catch(Exception ignored){}
   try{oneTex[0]=texId;GLES20.glDeleteTextures(1,oneTex,0);}catch(Exception ignored){}
   try{if(prog!=0)GLES20.glDeleteProgram(prog);}catch(Exception ignored){}
   try{EGL14.eglMakeCurrent(display,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_CONTEXT);}catch(Exception ignored){}
   try{if(pbuffer!=null&&pbuffer!=EGL14.EGL_NO_SURFACE)EGL14.eglDestroySurface(display,pbuffer);}catch(Exception ignored){}
   try{if(surface!=null&&surface!=EGL14.EGL_NO_SURFACE)EGL14.eglDestroySurface(display,surface);}catch(Exception ignored){}
   try{if(context!=null&&context!=EGL14.EGL_NO_CONTEXT)EGL14.eglDestroyContext(display,context);}catch(Exception ignored){}
   try{if(display!=null&&display!=EGL14.EGL_NO_DISPLAY)EGL14.eglTerminate(display);}catch(Exception ignored){}}
 }
}
