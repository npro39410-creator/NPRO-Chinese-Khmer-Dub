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
  String key(){return coverX+","+coverY+","+coverW+","+coverH+","+subX+","+subY+","+subW+","+subH+","
   +wmX+","+wmY+","+wmW+","+wmH+","+coverOn+subOn+wmOn+","+subSizePct+","+wmSizePct+","
   +subColor+","+wmColor+","+coverColor+","+wmText;}
 }
 OverlayConfig overlay=new OverlayConfig();
 final Context ctx; final Cb cb;
 public static final int MODE_SMOOTH=0,MODE_BALANCED=1,MODE_QUALITY=2;
 public String lastProbe=""; public int framesIn=0,framesOut=0,framesDropped=0;
 int mode=MODE_SMOOTH; long lastProgressAt=0; int lastProgressPct=-1; String lastProgressStage="";
 public RenderEngine(Context c,Cb cb){ctx=c;this.cb=cb;}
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
   if(cb.cancelled()||m.contains("Cancelled")||m.contains("No video track"))throw e;
   transErr=e;
   prog(70,"Transcode failed ["+m+"] — fallback: copy video + Khmer audio (no cover/subtitle, labelled)");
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
  StringBuilder b=new StringBuilder();b.append("overlay-v29|").append(overlay.key()).append("|").append(src).append('|').append(durMs).append('|').append(mode).append('|')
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
    if(mime!=null&&mime.startsWith("video/")){ex.selectTrack(i);long first=-1,last=-1;int n=0;
     while(ex.getSampleSize()>=0){long pts=ex.getSampleTime();if(first<0)first=pts;last=Math.max(last,pts);n++;ex.advance();}
     double sec=Math.max(0.001,(last-first)/1000000.0);double fps=n>1?(n-1)/sec:0;
     int w=fmt.containsKey(MediaFormat.KEY_WIDTH)?fmt.getInteger(MediaFormat.KEY_WIDTH):0;
     int h=fmt.containsKey(MediaFormat.KEY_HEIGHT)?fmt.getInteger(MediaFormat.KEY_HEIGHT):0;
     return w+"x"+h+" fps="+String.format(Locale.US,"%.1f",fps)+" frames="+n+" dur="+
      String.format(Locale.US,"%.1fs",Math.max(0,last)/1000000.0);}}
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
  int fps=Math.min(30,srcFps);
  int maxW=mode==MODE_SMOOTH?1280:mode==MODE_BALANCED?1920:1920;
  int maxH=mode==MODE_SMOOTH?720:mode==MODE_BALANCED?1080:1080;
  float scale=Math.min(1f,Math.min((float)maxW/w,(float)maxH/h));
  int ow=Math.max(2,(int)Math.round(w*scale/2)*2),oh=Math.max(2,(int)Math.round(h*scale/2)*2);
  double bpp=mode==MODE_SMOOTH?0.105:mode==MODE_BALANCED?0.14:0.19;
  int bitRate=(int)Math.max(900000,Math.min(12000000,ow*(long)oh*fps*bpp));
  prog(36,"Render "+modeName(mode)+" "+ow+"x"+oh+" "+fps+"fps "+(bitRate/1000000.0)+"Mbps (source "+srcFps+"fps)");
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
  int lineIdx=0;
  while(!outputDone){
   if(cb.cancelled())throw new Exception("Cancelled");
   if(System.currentTimeMillis()>deadline)throw new Exception("Video render timeout (codec stalled)");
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
      framesOut++;
      if(durMs>0)prog(35+(int)(55*Math.min(1.0,(double)tMs/Math.max(1,durMs))),"Rendering video on phone");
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

 // ---------- AUDIO ----------
 void encodeAudio(Uri src,List<Line> lines,boolean sfx,float duck,File out,long durMs)throws Exception{
  prog(5,"Mixing Khmer voice + SFX");
  int SR=44100;int total=(int)Math.max(SR,(durMs/1000+1)*SR);
  float[] mix=new float[total*2];
  if(sfx){
   float[] orig=decodeAudioPcm(src,SR);
   int n=Math.min(orig.length,mix.length);
   for(int i=0;i<n;i++)mix[i]+=orig[i]*duck;
  }
  for(Line l:lines){
   if(l.wav==null||!l.wav.exists())continue;
   float[] pcm;try{pcm=readWavPcm(l.wav,SR);}catch(Exception bad){prog(6,"Skipped corrupt voice line (labelled): "+bad.getMessage());continue;}
   int off=(int)(l.startMs/1000.0*SR)*2;
   for(int i=0;i<pcm.length&&off+i<mix.length;i++)mix[off+i]+=pcm[i]*0.95f;
  }
  for(int i=0;i<mix.length;i++)mix[i]=Math.max(-1f,Math.min(1f,mix[i]));
  // encode AAC — EOS queued exactly ONCE (root bug: repeated EOS queue -> Released-state error)
  MediaFormat f=MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC,SR,2);
  f.setInteger(MediaFormat.KEY_AAC_PROFILE,MediaCodecInfo.CodecProfileLevel.AACObjectLC);
  f.setInteger(MediaFormat.KEY_BIT_RATE,128000);f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE,16384);
  MediaCodec enc=null;MediaMuxer mux=null;boolean started=false;
  try{
  enc=MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
  enc.configure(f,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);enc.start();
  mux=new MediaMuxer(out.getAbsolutePath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
  int mt=-1;boolean done=false,inputEosQueued=false;int pos=0;long pts=0;
  MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
  long deadline=System.currentTimeMillis()+Math.max(120000L,durMs*2+60000L);
  while(!done){
   if(cb.cancelled())throw new Exception("Cancelled");
   if(System.currentTimeMillis()>deadline)throw new Exception("Audio encode timeout (codec stalled)");
   if(!inputEosQueued){
    int idx=enc.dequeueInputBuffer(5000);
    if(idx>=0){
     ByteBuffer b=enc.getInputBuffer(idx);
     int frames=Math.min(4096,(mix.length/2)-pos);
     if(b==null||frames<=0){enc.queueInputBuffer(idx,0,0,pts,MediaCodec.BUFFER_FLAG_END_OF_STREAM);inputEosQueued=true;}
     else{b.clear();for(int i=0;i<frames*2;i++){short sh=(short)(mix[pos*2+i]*32767);b.putShort(sh);}
      enc.queueInputBuffer(idx,0,frames*4,pts,0);pos+=frames;pts=pos*1000000L/SR;
      prog(8+(int)(24.0*pos/Math.max(1,mix.length/2)),"Encoding audio");}}
   }
   int oidx=enc.dequeueOutputBuffer(info,5000);
   if(oidx==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
    if(!started){mt=mux.addTrack(enc.getOutputFormat());mux.start();started=true;}}
   else if(oidx>=0){
    boolean eos=(info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0;
    if(started&&mt>=0&&info.size>0&&(info.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0){
     ByteBuffer b=enc.getOutputBuffer(oidx);
     if(b!=null){b.position(info.offset);b.limit(info.offset+info.size);mux.writeSampleData(mt,b,info);}}
    enc.releaseOutputBuffer(oidx,false);
    if(eos)done=true;}
  }
  if(!started)throw new Exception("Audio encoder produced no output (codec)");
  }finally{safeStopRelease(enc);safeMux(mux,started);}
 }
 float[] decodeAudioPcm(Uri src,int SR)throws Exception{
  MediaExtractor ex=null;MediaCodec dec=null;
  try{
  ex=new MediaExtractor();ex.setDataSource(ctx,src,null);
  int track=-1;MediaFormat fmt=null;
  for(int i=0;i<ex.getTrackCount();i++){MediaFormat ff=ex.getTrackFormat(i);String mime=ff.getString(MediaFormat.KEY_MIME);if(mime!=null&&mime.startsWith("audio/")){track=i;fmt=ff;break;}}
  if(track<0)return new float[0];
  ex.selectTrack(track);
  int inSr=fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE),inCh=fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)?fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT):2;
  dec=MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
  dec.configure(fmt,null,null,0);dec.start();
  ByteArrayOutputStream raw=new ByteArrayOutputStream();byte[] chunkBuf=new byte[65536];
  MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();boolean inDone=false,outDone=false;
  long deadline=System.currentTimeMillis()+300000L;
  while(!outDone){
   if(cb.cancelled())throw new Exception("Cancelled");
   if(System.currentTimeMillis()>deadline)throw new Exception("Original audio decode timeout (codec stalled)");
   if(!inDone){int idx=dec.dequeueInputBuffer(10000);
    if(idx>=0){ByteBuffer b=dec.getInputBuffer(idx);
     if(b==null){dec.queueInputBuffer(idx,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);inDone=true;}
     else{int n=ex.readSampleData(b,0);
      if(n<0){dec.queueInputBuffer(idx,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);inDone=true;}
      else{dec.queueInputBuffer(idx,0,n,ex.getSampleTime(),0);ex.advance();}}}}
   int oidx=dec.dequeueOutputBuffer(info,10000);
   if(oidx==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
    MediaFormat of=dec.getOutputFormat();
    if(of.containsKey(MediaFormat.KEY_SAMPLE_RATE))inSr=of.getInteger(MediaFormat.KEY_SAMPLE_RATE);
    if(of.containsKey(MediaFormat.KEY_CHANNEL_COUNT))inCh=of.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
   }else if(oidx>=0){
    boolean eos=(info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0;
    if(info.size>0){ByteBuffer b=dec.getOutputBuffer(oidx);
     if(b!=null){if(chunkBuf.length<info.size)chunkBuf=new byte[info.size];
      b.position(info.offset);b.limit(info.offset+info.size);b.get(chunkBuf,0,info.size);raw.write(chunkBuf,0,info.size);}}
    dec.releaseOutputBuffer(oidx,false);if(eos)outDone=true;}
  }
  byte[] bytes=raw.toByteArray();int frames=bytes.length/(2*Math.max(1,inCh));
  if(frames<=0)return new float[0];
  float[] out=new float[(int)((long)frames*SR/inSr)*2];
  for(int i=0;i<out.length/2;i++){
   double srcPos=(double)i*inSr/SR;int j=Math.min(frames-1,(int)srcPos);
   for(int ch=0;ch<2;ch++){int c=Math.min(ch,inCh-1);int off=(j*inCh+c)*2;
    if(off+1<bytes.length){short sh=(short)((bytes[off]&0xff)|(bytes[off+1]<<8));out[i*2+ch]=sh/32768f;}}
  }
  return out;
  }finally{safeStopRelease(dec);safeRelease(ex);}
 }
 float[] readWavPcm(File f,int SR)throws Exception{
  if(f.length()<64||f.length()>200_000_000L)throw new Exception("Corrupt voice cache file: "+f.getName());
  byte[] all=new byte[(int)f.length()];try(FileInputStream in=new FileInputStream(f)){int r=0;while(r<all.length){int n=in.read(all,r,all.length-r);if(n<0)break;r+=n;}}
  int sr=22050,ch=1,dataOff=44;
  for(int i=0;i+8<all.length;i++){
   String id=new String(all,i,4,"ASCII");
   if(id.equals("fmt ")){ch=all[i+10]&0xff;sr=(all[i+12]&0xff)|((all[i+13]&0xff)<<8)|((all[i+14]&0xff)<<16)|((all[i+15]&0xff)<<24);}
   if(id.equals("data")){dataOff=i+8;break;}
  }
  if(ch<1||ch>8||sr<4000||sr>192000||dataOff>=all.length)throw new Exception("Corrupt voice cache header: "+f.getName());
  int frames=(all.length-dataOff)/(2*ch);
  float[] out=new float[(int)((long)frames*SR/sr)*2];
  for(int i=0;i<out.length/2;i++){
   int j=Math.min(frames-1,(int)((double)i*sr/SR));
   for(int c=0;c<2;c++){int cc=Math.min(c,ch-1);int off=dataOff+(j*ch+cc)*2;
    if(off+1<all.length){short s=(short)((all[off]&0xff)|(all[off+1]<<8));out[i*2+c]=s/32768f;}}
  }
  return out;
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
  ByteBuffer buf=ByteBuffer.allocate(262144);
  while(true){
   long sz=ex.getSampleSize();if(sz<0)break;
   if(sz>buf.capacity())buf=ByteBuffer.allocate((int)sz);buf.clear();
   int n=ex.readSampleData(buf,0);if(n<0)break;
   long pts=Math.max(0,ex.getSampleTime());if(pts<=lastPts)pts=lastPts+1;lastPts=pts;
   info.offset=0;info.size=n;info.presentationTimeUs=pts;
   info.flags=ex.getSampleFlags()&~MediaCodec.BUFFER_FLAG_CODEC_CONFIG;
   if(n>0)mux.writeSampleData(track,buf,info);
   ex.advance();}
 }

 // ---------- GL ----------
 static class Gl{
  EGLDisplay display;EGLContext context;EGLSurface surface;int texId,prog,overlayTex=-1;
  final float[] quad={-1,-1, 1,-1, -1,1, 1,1};
  final float[] matrix=new float[16];final int[] oneTex=new int[1];
  FloatBuffer posBuf,uvBuf;int aPos=-1,aUv=-1,uM=-1,uTex=-1,uOver=-1,uOverOn=-1;
  Gl(Surface s,int w,int h){
   display=EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
   int[] ver=new int[2];EGL14.eglInitialize(display,ver,0,ver,1);
   int[] cfgAttr={EGL14.EGL_RED_SIZE,8,EGL14.EGL_GREEN_SIZE,8,EGL14.EGL_BLUE_SIZE,8,EGL14.EGL_ALPHA_SIZE,8,
    EGL14.EGL_RENDERABLE_TYPE,EGL14.EGL_OPENGL_ES2_BIT,0x3142,1,EGL14.EGL_NONE};
   EGLConfig[] cfgs=new EGLConfig[1];int[] num=new int[1];
   EGL14.eglChooseConfig(display,cfgAttr,0,cfgs,0,1,num,0);
   int[] ctxAttr={EGL14.EGL_CONTEXT_CLIENT_VERSION,2,EGL14.EGL_NONE};
   context=EGL14.eglCreateContext(display,cfgs[0],EGL14.EGL_NO_CONTEXT,ctxAttr,0);
   int[] surfAttr={EGL14.EGL_NONE};
   surface=EGL14.eglCreateWindowSurface(display,cfgs[0],s,surfAttr,0);
   EGL14.eglMakeCurrent(display,surface,surface,context);
   int[] tex=new int[1];GLES20.glGenTextures(1,tex,0);texId=tex[0];
   GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,texId);
   GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR);
   GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR);
   GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_WRAP_S,GLES20.GL_CLAMP_TO_EDGE);
   GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_WRAP_T,GLES20.GL_CLAMP_TO_EDGE);
   String vs="attribute vec4 aPos;attribute vec2 aUv;varying vec2 vUv;varying vec2 vRaw;uniform mat4 uM;void main(){gl_Position=aPos;vRaw=aUv;vUv=(uM*vec4(aUv,0.,1.)).xy;}";
   String fs="#extension GL_OES_EGL_image_external : require\nprecision mediump float;varying vec2 vUv;varying vec2 vRaw;uniform samplerExternalOES uTex;uniform sampler2D uOver;uniform float uOverOn;void main(){vec4 c=texture2D(uTex,vUv);if(uOverOn>0.5){vec4 o=texture2D(uOver,vec2(vRaw.x,1.0-vRaw.y));c=mix(c,o,o.a);}gl_FragColor=c;}";
   prog=link(vs,fs);
   posBuf=buf(quad);uvBuf=buf(new float[]{0,0,1,0,0,1,1,1});
   aPos=GLES20.glGetAttribLocation(prog,"aPos");aUv=GLES20.glGetAttribLocation(prog,"aUv");
   uM=GLES20.glGetUniformLocation(prog,"uM");uTex=GLES20.glGetUniformLocation(prog,"uTex");
   uOver=GLES20.glGetUniformLocation(prog,"uOver");uOverOn=GLES20.glGetUniformLocation(prog,"uOverOn");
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
   try{if(surface!=null&&surface!=EGL14.EGL_NO_SURFACE)EGL14.eglDestroySurface(display,surface);}catch(Exception ignored){}
   try{if(context!=null&&context!=EGL14.EGL_NO_CONTEXT)EGL14.eglDestroyContext(display,context);}catch(Exception ignored){}
   try{if(display!=null&&display!=EGL14.EGL_NO_DISPLAY)EGL14.eglTerminate(display);}catch(Exception ignored){}}
 }
}
