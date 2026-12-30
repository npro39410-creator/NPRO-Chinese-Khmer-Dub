package com.npro.zhkhdub;
import android.content.Context;import android.media.*;import android.net.Uri;
import com.k2fsa.sherpa.onnx.*;
import java.io.*;import java.net.*;import java.nio.*;import java.security.MessageDigest;import java.util.*;

/** Real on-device Chinese ASR: sherpa-onnx streaming Zipformer zh 14M int8 (~25MB).
    Model files download once from Hugging Face, size + SHA-256 verified, then fully offline. */
public class AsrEngine {
 public interface Cb{void progress(int pct,String stage);boolean cancelled();}
 static final String BASE="https://huggingface.co/csukuangfj/sherpa-onnx-streaming-zipformer-zh-14M-2023-02-23/resolve/main/";
 static final String[] NAMES={"encoder-epoch-99-avg-1.int8.onnx","decoder-epoch-99-avg-1.int8.onnx","joiner-epoch-99-avg-1.int8.onnx","tokens.txt"};
 static final long[] SIZES={21621684L,1888682L,1795562L,48697L};
 static final String[] SHA={
  "1c556ea57cec304e55ec4b72e52c1cc098bb01476ed7d90f3de939fe126487b1",
  "22f123bb8cba9b38974b3df18a3f45e7081f4985ebb2e075d9f21f618c468bbf",
  "a7cf9d82757bdcf786059454495a9ca95e4bd7347f72473fc08d794475c36169",
  "8b294db9045d6e5f94647f4c1eec1af4da143a75053c399611444b378ff966ac"};
 public static final long TOTAL_BYTES=25354625L;
 final Context ctx;final Cb cb;
 int threads=Math.max(2,Math.min(4,Runtime.getRuntime().availableProcessors()-1));
 int chunkSamples=16000;File checkpointFile=null;String fingerprint="";
 public void setPerformance(PerfEngine.Profile pr){if(pr==null)return;threads=Math.max(1,Math.min(4,pr.asrThreads));chunkSamples=Math.max(4000,Math.min(16000,pr.asrChunkSamples));}
 public void setCheckpoint(File f,String fp){checkpointFile=f;fingerprint=fp==null?"":fp;}
 public AsrEngine(Context c,Cb cb){ctx=c.getApplicationContext();this.cb=cb;}
 File dir(){File d=new File(ctx.getFilesDir(),"asr-zh14m");d.mkdirs();return d;}
 public static boolean modelReady(Context c){
  File d=new File(c.getFilesDir(),"asr-zh14m");
  for(int i=0;i<NAMES.length;i++){File f=new File(d,NAMES[i]);if(!f.exists()||f.length()!=SIZES[i])return false;}
  return true;
 }
 static String sha256(File f)throws Exception{
  MessageDigest md=MessageDigest.getInstance("SHA-256");InputStream in=new FileInputStream(f);
  byte[] buf=new byte[262144];int n;while((n=in.read(buf))>0)md.update(buf,0,n);in.close();
  StringBuilder sb=new StringBuilder();for(byte b:md.digest())sb.append(String.format("%02x",b));return sb.toString();
 }
 public void ensureModel()throws Exception{
  if(modelReady(ctx)){cb.progress(15,"Chinese listen model ready (offline)");return;}
  long doneBytes=0;
  for(int i=0;i<NAMES.length;i++){
   File f=new File(dir(),NAMES[i]);
   if(f.exists()&&f.length()==SIZES[i]&&sha256(f).equals(SHA[i])){doneBytes+=SIZES[i];continue;}
   File part=new File(dir(),NAMES[i]+".part");
   long resumeAt=part.exists()&&part.length()<SIZES[i]?part.length():0;
   if(part.exists()&&part.length()>=SIZES[i]){part.delete();resumeAt=0;}
   HttpURLConnection c=(HttpURLConnection)new URL(BASE+NAMES[i]).openConnection();
   c.setConnectTimeout(15000);c.setReadTimeout(60000);c.setInstanceFollowRedirects(true);
   if(resumeAt>0)c.setRequestProperty("Range","bytes="+resumeAt+"-");
   int code=c.getResponseCode();
   if(code>=400)throw new Exception("Model download failed HTTP "+code+" — check internet, tap ONE-CLICK again.");
   boolean append=resumeAt>0&&code==206;
   InputStream in=c.getInputStream();OutputStream out=new FileOutputStream(part,append);
   byte[] buf=new byte[262144];int n;long got=append?resumeAt:0;
   while((n=in.read(buf))>0){
    if(cb.cancelled()){in.close();out.close();throw new Exception("Cancelled — model download resumes next ONE-CLICK.");}
    out.write(buf,0,n);got+=n;
    int pct=3+(int)(12.0*(doneBytes+got)/TOTAL_BYTES);
    cb.progress(pct,"Downloading Chinese listen model 25MB once… "+((doneBytes+got)/1048576)+"/25 MB");
   }
   out.close();in.close();
   if(part.length()!=SIZES[i]||!sha256(part).equals(SHA[i])){part.delete();throw new Exception("Model file check failed ("+NAMES[i]+") — tap ONE-CLICK to retry download.");}
   if(f.exists())f.delete();
   if(!part.renameTo(f))throw new Exception("Cannot save model file "+NAMES[i]);
   doneBytes+=SIZES[i];
  }
  cb.progress(15,"Chinese listen model ready (offline)");
 }
 OnlineRecognizer recognizer(){
  File d=dir();
  OnlineTransducerModelConfig tr=new OnlineTransducerModelConfig(
   new File(d,NAMES[0]).getAbsolutePath(),new File(d,NAMES[1]).getAbsolutePath(),new File(d,NAMES[2]).getAbsolutePath(),new QnnConfig());
  OnlineModelConfig mc=new OnlineModelConfig(tr,new OnlineParaformerModelConfig(),new OnlineZipformer2CtcModelConfig(),
   new OnlineNeMoCtcModelConfig(),new OnlineToneCtcModelConfig(),
   new File(d,NAMES[3]).getAbsolutePath(),threads,false,"cpu","","","");
  EndpointConfig ep=new EndpointConfig(new EndpointRule(true,2.4f,0f),new EndpointRule(true,1.2f,0f),new EndpointRule(false,0f,20f));
  OnlineRecognizerConfig cfg=new OnlineRecognizerConfig(new FeatureConfig(16000,80,0f),mc,
   new OnlineLMConfig(),new OnlineCtcFstDecoderConfig(),new HomophoneReplacerConfig(),ep,
   true,"greedy_search",4,"",1.5f,"","",0f);
  return new OnlineRecognizer(null,cfg);
 }
 void writeCheckpoint(List<String> lines,long nextMs){
  if(checkpointFile==null||fingerprint.isEmpty())return;
  try{checkpointFile.getParentFile().mkdirs();
   File tmp=new File(checkpointFile.getParentFile(),checkpointFile.getName()+".tmp");
   try(OutputStream o=new FileOutputStream(tmp)){
    o.write(("v31\t"+fingerprint+"\t"+nextMs+"\n").getBytes("UTF-8"));
    for(String ln:lines)o.write((ln+"\n").getBytes("UTF-8"));}
   if(checkpointFile.exists())checkpointFile.delete();
   tmp.renameTo(checkpointFile);
  }catch(Exception ignored){}
 }
 long readCheckpoint(List<String> lines){
  if(checkpointFile==null||!checkpointFile.exists()||fingerprint.isEmpty())return 0;
  try{
   List<String> all=java.nio.file.Files.readAllLines(checkpointFile.toPath(),java.nio.charset.StandardCharsets.UTF_8);
   if(all.isEmpty())return 0;
   String[] head=all.get(0).split("\t",-1);
   if(head.length<3||!head[0].equals("v31")||!head[1].equals(fingerprint))return 0;
   long nextMs=Long.parseLong(head[2]);
   for(int i=1;i<all.size();i++)if(!all.get(i).trim().isEmpty())lines.add(all.get(i));
   return Math.max(0,nextMs);
  }catch(Exception e){lines.clear();return 0;}
 }
 /** Decode video audio track -> 16kHz mono float -> streaming ASR. Returns "MM:SS text" lines. */
 public List<String> transcribe(Uri src,long durMs)throws Exception{
  ensureModel();
  OnlineRecognizer rec=recognizer();OnlineStream stream=rec.createStream("");
  List<String> lines=new ArrayList<>();long resumeMs=readCheckpoint(lines);
  MediaExtractor ex=new MediaExtractor();ex.setDataSource(ctx,src,null);
  int track=-1;MediaFormat fmt=null;
  for(int i=0;i<ex.getTrackCount();i++){MediaFormat f=ex.getTrackFormat(i);
   String mime=f.getString(MediaFormat.KEY_MIME);if(mime!=null&&mime.startsWith("audio/")){track=i;fmt=f;break;}}
  if(track<0){try{stream.release();}catch(Exception ignored){}try{rec.release();}catch(Exception ignored){}try{ex.release();}catch(Exception ignored){}throw new Exception("No audio track in this video bro");}
  ex.selectTrack(track);
  if(resumeMs>1000){try{ex.seekTo(resumeMs*1000,MediaExtractor.SEEK_TO_CLOSEST_SYNC);
   cb.progress(16,"Resuming Chinese listen checkpoint at "+fmt(resumeMs)+" ("+lines.size()+" lines kept)");
  }catch(Exception ignored){resumeMs=0;lines.clear();}}
  int rate=fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE);
  int ch=fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)?fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT):1;
  MediaCodec dec=MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
  dec.configure(fmt,null,null,0);dec.start();
  MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
  boolean inDone=false,outDone=false;
  long samples16k=resumeMs*16,segStartMs=resumeMs;float[] chunk=new float[chunkSamples];int chunkN=0;
  long lastCheckpointAt=System.currentTimeMillis(),lastDecodeAt=System.currentTimeMillis();
  double resamplePos=0; // position in source frames for next 16k sample
  try{
   while(!outDone){
    if(cb.cancelled()){writeCheckpoint(lines,segStartMs);
     throw new Exception("Cancelled — listen checkpoint kept at "+fmt(segStartMs)+", tap ONE-CLICK to resume.");}
    if(System.currentTimeMillis()-lastDecodeAt>90000){writeCheckpoint(lines,segStartMs);
     throw new Exception("Chinese listen stalled 90s — checkpoint kept at "+fmt(segStartMs));}
    if(!inDone){
     int idx=dec.dequeueInputBuffer(10000);
     if(idx>=0){ByteBuffer b=dec.getInputBuffer(idx);
      if(b==null){dec.queueInputBuffer(idx,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);inDone=true;}
      else if(ex.getSampleSize()>b.capacity()){ex.advance();dec.queueInputBuffer(idx,0,0,Math.max(0,ex.getSampleTime()),0);}
      else{int n=ex.readSampleData(b,0);
       if(n<0){dec.queueInputBuffer(idx,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);inDone=true;}
       else{dec.queueInputBuffer(idx,0,n,ex.getSampleTime(),0);ex.advance();}}}
    }
    int oidx=dec.dequeueOutputBuffer(info,10000);
    if(oidx==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
     MediaFormat f=dec.getOutputFormat();
     if(f.containsKey(MediaFormat.KEY_SAMPLE_RATE))rate=f.getInteger(MediaFormat.KEY_SAMPLE_RATE);
     if(f.containsKey(MediaFormat.KEY_CHANNEL_COUNT))ch=f.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
    }else if(oidx>=0){
     ByteBuffer ob=info.size>0?dec.getOutputBuffer(oidx):null;
     if(info.size>0&&ob!=null){
      ByteBuffer b=ob;b.position(info.offset);b.limit(info.offset+info.size);
      b.order(ByteOrder.LITTLE_ENDIAN);
      int frames=info.size/(2*Math.max(1,ch));
      // linear resample this block to 16k
      double step=(double)rate/16000.0;
      while(resamplePos<frames){
       int fi=(int)resamplePos;double frac=resamplePos-fi;
       float v=0;
       for(int c=0;c<ch;c++){
        short s1=b.getShort(info.offset+(fi*ch+c)*2);
        short s2=fi+1<frames?b.getShort(info.offset+((fi+1)*ch+c)*2):s1;
        v+=(s1+(s2-s1)*frac)/32768f;
       }
       chunk[chunkN++]=v/Math.max(1,ch);samples16k++;resamplePos+=step;
       if(chunkN==chunk.length){
        stream.acceptWaveform(chunk,16000);chunkN=0;
        while(rec.isReady(stream))rec.decode(stream);
        long nowMs=samples16k*1000/16000;
        if(rec.isEndpoint(stream)){
         String text=rec.getResult(stream).getText().trim();
         if(!text.isEmpty())lines.add(fmt(segStartMs)+" "+text);
         rec.reset(stream);segStartMs=nowMs;
         if(System.currentTimeMillis()-lastCheckpointAt>15000){writeCheckpoint(lines,segStartMs);lastCheckpointAt=System.currentTimeMillis();}
        }
        if(durMs>0){int pct=15+(int)(30.0*Math.min(1.0,(double)nowMs/durMs));
         cb.progress(pct,"Listening Chinese on phone… "+lines.size()+" lines");}
       }
      }
      resamplePos-=frames;
     }
     boolean eos=(info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0;
     if(info.size>0)lastDecodeAt=System.currentTimeMillis();
     dec.releaseOutputBuffer(oidx,false);if(eos)outDone=true;
    }
   }
   // flush tail: remaining chunk + 0.6s silence so last words endpoint
   if(chunkN>0){float[] tail=Arrays.copyOf(chunk,chunkN);stream.acceptWaveform(tail,16000);}
   stream.acceptWaveform(new float[9600],16000);stream.inputFinished();
   while(rec.isReady(stream))rec.decode(stream);
   String text=rec.getResult(stream).getText().trim();
   if(!text.isEmpty())lines.add(fmt(segStartMs)+" "+text);
  }finally{
   try{dec.stop();}catch(Exception ignored){}
   try{dec.release();}catch(Exception ignored){}
   try{ex.release();}catch(Exception ignored){}
   try{stream.release();}catch(Exception ignored){}
   try{rec.release();}catch(Exception ignored){}
  }
  if(checkpointFile!=null)checkpointFile.delete();
  cb.progress(45,"Listened "+lines.size()+" Chinese lines on phone");
  if(lines.isEmpty())throw new Exception("No Chinese speech heard in video bro — check video sound, or paste script manually below.");
  return lines;
 }
 static String fmt(long ms){return String.format("%02d:%02d",ms/60000,(ms/1000)%60);}
}
