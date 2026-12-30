package com.npro.zhkhdub;
import android.content.Context;import android.media.*;
import java.io.*;import java.net.*;import java.nio.charset.StandardCharsets;import java.security.MessageDigest;
import java.text.SimpleDateFormat;import java.util.*;
import javax.net.ssl.SSLSocket;import javax.net.ssl.SSLSocketFactory;

/** Online Khmer voice — NO phone TTS install needed.
    1) Edge neural Piseth/Sreymom, exact edge-tts 7.4.3 websocket contract.
    2) Labelled fallback: Google Translate TTS km, natural pitch (never crude
       Piseth resample), sentence pauses + loudness normalization.
    MP3 decoded to PCM16 mono WAV via MediaCodec. Cache v26 in filesDir. */
public class VoiceEngine {
 public interface Log{void log(String s);}
 static final String TOKEN="6A5AA1D4EAFF4E9FB37E23D68491D6F4";
 final Context ctx; final Log log; public String lastEngine=""; public String lastFit="";
 // Edge circuit breaker: first failure logs ONCE, then Google direct for rest of job (10 min cooldown)
 static volatile long edgeDownUntil=0; static volatile boolean edgeDownLogged=false;
 static volatile long clockSkewMs=0; // DRM clock correction from server Date on 403 (edge-tts 7.4.3)
 public static final String NATURAL="natural",BALANCED="balanced";
 public VoiceEngine(Context c,Log l){ctx=c.getApplicationContext();log=l;}

 public File synth(String text,boolean female)throws Exception{return synth(text,female,NATURAL,false);}
 public File synth(String text,boolean female,String quality)throws Exception{return synth(text,female,quality,false);}
 public File synthStrictEdge(String text,boolean female,String quality)throws Exception{return synth(text,female,quality,true);}
 File synth(String text,boolean female,String quality,boolean strictEdge)throws Exception{
  String clean=cleanText(text);
  if(clean.isEmpty())throw new Exception("Empty Khmer line for voice");
  String q=BALANCED.equals(quality)?BALANCED:NATURAL;
  File dir=new File(ctx.getFilesDir(),"voice_cache_v26");dir.mkdirs();
  String base=md5("v26:"+q+":"+(female?"sreymom:":"piseth:")+clean);
  File edgeWav=new File(dir,base+"_edge.wav"),googleWav=new File(dir,base+"_google.wav");
  if(edgeWav.exists()&&edgeWav.length()>2048){PerfEngine.touch(edgeWav);lastEngine="Edge "+(female?"Sreymom":"Piseth")+" neural (v26 cache)";return edgeWav;}
  if(!strictEdge&&System.currentTimeMillis()<edgeDownUntil&&googleWav.exists()&&googleWav.length()>2048){
   PerfEngine.touch(googleWav);lastEngine="Google Khmer TTS fallback natural pitch (v26 cache)";return googleWav;}
  Exception last=null;
  if(strictEdge||System.currentTimeMillis()>=edgeDownUntil){
   try{List<Pcm> parts=new ArrayList<>();
    for(String chunk:sentenceChunks(clean,650))parts.add(decodeMp3Pcm(edgeMp3(chunk,female,q)));
    writeProcessed(parts,NATURAL.equals(q)?140:80,edgeWav);
    lastEngine="Edge "+(female?"Sreymom":"Piseth")+" neural "+q+" (online)";
    edgeDownLogged=false;edgeDownUntil=0;
    return edgeWav;
   }catch(Exception e){last=e;
    if(strictEdge)throw new Exception("STRICT Edge voice test FAILED — no fallback used. ("+shortMsg(last)+")");
    edgeDownUntil=System.currentTimeMillis()+10*60*1000L;
    if(!edgeDownLogged){edgeDownLogged=true;
     log.log("Edge voice unavailable ("+shortMsg(last)+") — Google Khmer natural-pitch fallback for this job (labelled, logged once).");}}
  }
  if(googleWav.exists()&&googleWav.length()>2048){PerfEngine.touch(googleWav);lastEngine="Google Khmer TTS fallback natural pitch (v26 cache)";return googleWav;}
  for(int attempt=0;attempt<3;attempt++){
   try{List<Pcm> parts=new ArrayList<>();
    for(String chunk:sentenceChunks(clean,170))parts.add(decodeMp3Pcm(googleMp3Chunk(chunk)));
    writeProcessed(parts,NATURAL.equals(q)?260:150,googleWav);
    lastEngine="Google Khmer TTS fallback natural pitch "+q+(female?"":" (female Google voice, labelled — no fake Piseth pitch)");
    return googleWav;
   }catch(Exception e){last=e;if(attempt<2)Thread.sleep(attempt==0?900:2200);}}
  if(googleWav.exists()&&googleWav.length()<=2048)googleWav.delete();
  throw new Exception("Online Khmer voice failed — check internet, retry bro. ("+shortMsg(last)+")");
 }
 static String cleanText(String text){
  if(text==null)return "";
  StringBuilder b=new StringBuilder();
  for(int i=0;i<text.length();i++){char c=text.charAt(i);
   // edge-tts remove_incompatible_characters: keep tab/LF/CR only among controls
   if(c<9||c==11||c==12||(c>=14&&c<32))b.append(' ');else b.append(c);}
  return b.toString().replaceAll("\\s+"," ").trim();
 }
 // Split at Khmer/Latin sentence punctuation first, then clauses/spaces.
 static List<String> sentenceChunks(String text,int max){
  List<String> out=new ArrayList<>();String t=text.trim();
  while(t.length()>max){
   int cut=-1;
   for(int i=Math.min(max,t.length()-1);i>max/3;i--){
    if("។៕.!?…".indexOf(t.charAt(i))>=0){cut=i+1;break;}}
   if(cut<0)for(int i=Math.min(max,t.length()-1);i>max/3;i--){
    if(";:，、 ".indexOf(t.charAt(i))>=0){cut=i+1;break;}}
   if(cut<=0)cut=max;
   String part=t.substring(0,cut).trim();if(!part.isEmpty())out.add(part);
   t=t.substring(cut).trim();
  }
  if(!t.isEmpty())out.add(t);return out;
 }
 static String shortMsg(Exception e){if(e==null)return "unknown";String m=e.getMessage();
  if(m==null||m.trim().isEmpty())m=e.getClass().getSimpleName();
  m=m.replaceAll("<[^>]+>"," ").replaceAll("\\s+"," ").trim();
  return m.length()>90?m.substring(0,87)+"…":m;}
 static String md5(String s){try{byte[] d=MessageDigest.getInstance("MD5").digest(s.getBytes(StandardCharsets.UTF_8));
  StringBuilder h=new StringBuilder();for(byte b:d)h.append(String.format("%02x",b));return h.toString();}
  catch(Exception e){return String.valueOf(s.hashCode());}}

 // ---------- Edge neural TTS (websocket, no library) ----------
 byte[] edgeMp3(String text,boolean female,String quality)throws Exception{
  // Exact edge-tts 7.4.3: legacy Bing host only (no invented api host),
  // Sec-MS-GEC v2 + version 2-143.0.3650.75, Edge 143 headers, muid cookie.
  // On HTTP 403, correct clock skew from server Date and retry ONCE.
  boolean drmRetried=false;
  while(true){
   try{byte[] mp3=edgeMp3Host(text,female,quality);
    if(mp3.length>=512)return mp3;
    throw new Exception("Edge voice empty");
   }catch(EdgeHttpException e){
    if(e.code!=403||drmRetried||e.serverDateMs<=0)throw e;
    clockSkewMs=e.serverDateMs-System.currentTimeMillis();
    drmRetried=true;
    log.log("Edge 403 — clock skew corrected from server Date, retrying Edge once (labelled).");
   }
  }
 }
 static class EdgeHttpException extends Exception{
  final int code;final long serverDateMs;
  EdgeHttpException(int code,long serverDateMs){super("Edge voice HTTP "+code);this.code=code;this.serverDateMs=serverDateMs;}
 }
 byte[] edgeMp3Host(String text,boolean female,String quality)throws Exception{
  String voice=female?"Microsoft Server Speech Text to Speech Voice (km-KH, SreymomNeural)"
                      :"Microsoft Server Speech Text to Speech Voice (km-KH, PisethNeural)";
  String connId=UUID.randomUUID().toString().replace("-","");
  String host="speech.platform.bing.com";
  String path="/consumer/speech/synthesize/readaloud/edge/v1?TrustedClientToken="+TOKEN
   +"&ConnectionId="+connId+"&Sec-MS-GEC="+secMsGec()+"&Sec-MS-GEC-Version=2-143.0.3650.75";
  SSLSocket sock=(SSLSocket)SSLSocketFactory.getDefault().createSocket();
  sock.connect(new InetSocketAddress(host,443),10000);
  sock.setSoTimeout(30000);sock.startHandshake();
  try{
   OutputStream out=sock.getOutputStream();InputStream in=new BufferedInputStream(sock.getInputStream());
   byte[] nonce=new byte[16];new java.security.SecureRandom().nextBytes(nonce);
   String key=Base64.getEncoder().encodeToString(nonce);
   String muid=UUID.randomUUID().toString().replace("-","").toUpperCase(Locale.US);
   String req="GET "+path+" HTTP/1.1\r\nHost: "+host+"\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
    +"Sec-WebSocket-Key: "+key+"\r\nSec-WebSocket-Version: 13\r\n"
    +"Pragma: no-cache\r\nCache-Control: no-cache\r\n"
    +"Origin: chrome-extension://jdiccldimpdaibmpdkjnbmckianbfold\r\n"
    +"User-Agent: Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36 Edg/143.0.0.0\r\n"
    +"Accept-Encoding: gzip, deflate, br, zstd\r\nAccept-Language: en-US,en;q=0.9\r\n"
    +"Cookie: muid="+muid+";\r\n\r\n";
   out.write(req.getBytes(StandardCharsets.US_ASCII));out.flush();
   StringBuilder head=new StringBuilder();int matched=0;
   while(matched<4){int b=in.read();if(b<0)throw new Exception("Edge voice closed handshake");
    head.append((char)b);matched=(b=="\r\n\r\n".charAt(matched))?matched+1:(b=='\r'?1:0);
    if(head.length()>16384)throw new Exception("Edge voice bad handshake");}
   String hs=head.toString();
   if(!hs.contains(" 101")){
    int code=0;long serverDate=0;
    try{code=Integer.parseInt(hs.split(" ")[1]);}catch(Exception ignored){}
    for(String line:hs.split("\r\n"))if(line.toLowerCase(Locale.US).startsWith("date:")){
     try{serverDate=new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz",Locale.US).parse(line.substring(5).trim()).getTime();}
     catch(Exception ignored){}}
    throw new EdgeHttpException(code,serverDate);}
   String ts=new SimpleDateFormat("EEE MMM dd yyyy HH:mm:ss 'GMT+0000 (Coordinated Universal Time)'",Locale.US)
    .format(new Date());
   // timestamp must be UTC
   SimpleDateFormat f=new SimpleDateFormat("EEE MMM dd yyyy HH:mm:ss 'GMT+0000 (Coordinated Universal Time)'",Locale.US);
   f.setTimeZone(TimeZone.getTimeZone("UTC"));ts=f.format(new Date());
   sendFrame(out,1,("X-Timestamp:"+ts+"\r\nContent-Type:application/json; charset=utf-8\r\nPath:speech.config\r\n\r\n"
    +"{\"context\":{\"synthesis\":{\"audio\":{\"metadataoptions\":{\"sentenceBoundaryEnabled\":\"true\",\"wordBoundaryEnabled\":\"false\"},"
    +"\"outputFormat\":\"audio-24khz-48kbitrate-mono-mp3\"}}}}\r\n").getBytes(StandardCharsets.UTF_8));
   boolean natural=NATURAL.equals(quality);
   String rate=natural?"-6%":"+0%";
   String pitch=natural?(female?"-2Hz":"-4Hz"):"+0Hz";
   String ssml="<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='en-US'>"
    +"<voice name='"+voice+"'><prosody pitch='"+pitch+"' rate='"+rate+"' volume='+0%'>"+xmlEscape(text)
    +"</prosody></voice></speak>";
   sendFrame(out,1,("X-RequestId:"+connId+"\r\nContent-Type:application/ssml+xml\r\nX-Timestamp:"+ts+"Z\r\nPath:ssml\r\n\r\n"+ssml)
    .getBytes(StandardCharsets.UTF_8));
   ByteArrayOutputStream audio=new ByteArrayOutputStream();
   ByteArrayOutputStream frag=null;int fragOp=0;
   while(true){
    int b0=in.read();if(b0<0)break;
    int b1=in.read();if(b1<0)break;
    boolean fin=(b0&0x80)!=0;int op=b0&0x0F;
    long len=b1&0x7F;
    if(len==126)len=((long)readByte(in)<<8)|readByte(in);
    else if(len==127){len=0;for(int i=0;i<8;i++)len=(len<<8)|readByte(in);}
    byte[] mask=null;
    if((b1&0x80)!=0){mask=new byte[4];readFully(in,mask);}
    if(len>8*1024*1024)throw new Exception("Edge voice frame too big");
    byte[] payload=new byte[(int)len];readFully(in,payload);
    if(mask!=null)for(int i=0;i<payload.length;i++)payload[i]^=mask[i%4];
    if(op==9){sendFrame(out,10,payload);continue;}
    if(op==8)break;
    if(op==0){if(frag!=null)frag.write(payload);if(fin&&frag!=null){handle(fragOp,frag.toByteArray(),audio);frag=null;}continue;}
    if(!fin){frag=new ByteArrayOutputStream();frag.write(payload);fragOp=op;continue;}
    if(handle(op,payload,audio))break;
   }
   return audio.toByteArray();
  }finally{try{sock.close();}catch(Exception ignored){}}
 }
 boolean handle(int op,byte[] payload,ByteArrayOutputStream audio)throws Exception{
  if(op==2){ // binary: 2-byte header len + headers + mp3
   if(payload.length<2)return false;
   int hl=((payload[0]&0xFF)<<8)|(payload[1]&0xFF);
   String h=new String(payload,2,Math.min(hl,Math.max(0,payload.length-2)),StandardCharsets.US_ASCII);
   if(h.contains("Path:audio")&&payload.length>2+hl)audio.write(payload,2+hl,payload.length-2-hl);
   return false;}
  if(op==1){String s=new String(payload,StandardCharsets.UTF_8);
   return s.contains("Path:turn.end");}
  return false;
 }
 static int readByte(InputStream in)throws Exception{int b=in.read();if(b<0)throw new Exception("Edge voice stream closed");return b;}
 static void readFully(InputStream in,byte[] buf)throws Exception{int off=0;
  while(off<buf.length){int n=in.read(buf,off,buf.length-off);if(n<0)throw new Exception("Edge voice stream closed");off+=n;}}
 static void sendFrame(OutputStream out,int op,byte[] payload)throws Exception{
  ByteArrayOutputStream f=new ByteArrayOutputStream();
  f.write(0x80|op);
  if(payload.length<126)f.write(0x80|payload.length);
  else if(payload.length<65536){f.write(0x80|126);f.write(payload.length>>8);f.write(payload.length&0xFF);}
  else{f.write(0x80|127);for(int i=7;i>=0;i--)f.write((int)((long)payload.length>>(8*i))&0xFF);}
  byte[] mask={0x12,0x34,0x56,0x78};f.write(mask);
  for(int i=0;i<payload.length;i++)f.write(payload[i]^mask[i%4]);
  out.write(f.toByteArray());out.flush();
 }
 static String secMsGec(){
  long ticks=((System.currentTimeMillis()+clockSkewMs)/1000L+11644473600L);
  ticks-=ticks%300;ticks*=10000000L;
  return secMsGecV2(ticks);
 }
 // ---------- Sec-MS-GEC v2 (CS64 + salted SHA-256; v1 plain SHA-256 now 403) ----------
 static final int[] SHA_INIT={0x6A09E667,0xBB67AE85,0x3C6EF372,0xA54FF53A,0x510E527F,0x9B05688C,0x1F83D9AB,0x5BE0CD19};
 static final int[] SHA_STATE={0xFD9FBEA2,0x91243CE7,0xBE499094,0xCD2E1E0A,0x6C006F49,0x04BD35AB,0xFEB0A7E4,0x03EFFBD2};
 static final int[] SHA_SCHED={0xEB24BF9E,0x1558691F,0xA0C09EE2,0x0CFA32BA,0xA622EE8C,0xD1DD9491,0xC0DD25A0,0xF9E70AB6,0xF0C31573,0x7058CE4E,0x7188E606,0x00E5AB33,0xD258B060,0x72766564};
 static final int[] SHA_K={0x428A2F98,0x71374491,0xB5C0FBCF,0xE9B5DBA5,0x3956C25B,0x59F111F1,0x923F82A4,0xAB1C5ED5,0xD807AA98,0x12835B01,0x243185BE,0x550C7DC3,0x72BE5D74,0x80DEB1FE,0x9BDC06A7,0xC19BF174,0xE49B69C1,0xEFBE4786,0x0FC19DC6,0x240CA1CC,0x2DE92C6F,0x4A7484AA,0x5CB0A9DC,0x76F988DA,0x983E5152,0xA831C66D,0xB00327C8,0xBF597FC7,0xC6E00BF3,0xD5A79147,0x06CA6351,0x14292967,0x27B70A85,0x2E1B2138,0x4D2C6DFC,0x53380D13,0x650A7354,0x766A0ABB,0x81C2C92E,0x92722C85,0xA2BFE8A1,0xA81A664B,0xC24B8B70,0xC76C51A3,0xD192E819,0xD6990624,0xF40E3585,0x106AA070,0x19A4C116,0x1E376C08,0x2748774C,0x34B0BCB5,0x391C0CB3,0x4ED8AA4A,0x5B9CCA4F,0x682E6FF3,0x748F82EE,0x78A5636F,0x84C87814,0x8CC70208,0x90BEFFFA,0xA4506CEB,0xBEF9A3F7,0xC67178F2};
 static final int[][] CS64_COEF={{0xE82E91B1,0xB32700D0},{0x44DE24C6,0x88DFF51D},{0x3BEB65BC,0x29514038},{0xC89C5933,0xB328CBDF},{0x8D1EC211,0xD405B4D5},{0x314EF5D5,0x26E55F3C},{0xE92491B1,0x607801C6},{0xF0A5B9D5,0x82B2C1FB},{0x06064CF3,0xFA51A3DA},{0xDA79FA60,0x207CC464},{0xBED20560,0x3C3C74F3},{0x89F9C9F8,0xD2D14B61},{0x35FA38C6,0xBB04A2C1},{0xCB49E3C6,0xC5626167}};
 static int rol16(int v){return Integer.rotateLeft(v,16);}
 static int sigma0(int v){return (v>>>7)^(v<<25)^(v>>>18)^(v<<14)^(v>>>3);}
 static int sigma1(int v){return (v>>>17)^(v<<15)^(v>>>19)^(v<<13)^(v>>>10);}
 static int[] shaRounds(int[] state,int[] w,int first){
  int a=state[0],b=state[1],c=state[2],d=state[3],e=state[4],f=state[5],g=state[6],h=state[7];
  for(int i=first;i<64;i++){
   int k=(first==14&&i==14)?0xC9DC06A7:SHA_K[i];
   int t1=h+(Integer.rotateRight(e,6)^Integer.rotateRight(e,11)^Integer.rotateRight(e,25))+(g^(e&(f^g)))+k+w[i];
   int t2=(Integer.rotateRight(a,2)^Integer.rotateRight(a,13)^Integer.rotateRight(a,22))+((a&b)|(c&(a|b)));
   h=g;g=f;f=e;e=d+t1;d=c;c=b;b=a;a=t1+t2;
  }
  return new int[]{a,b,c,d,e,f,g,h};
 }
 static void expandSched(List<Integer> w,int first){
  for(int i=first;i<64;i++)w.add(sigma1(w.get(i-2))+w.get(i-7)+sigma0(w.get(i-15))+w.get(i-16));
 }
 static int[] shaInit(byte[] data){
  List<Integer> w=new ArrayList<>();for(int i=0;i<16;i++)w.add(0);
  w.set(14,((data[0]&0xFF)<<16)|((data[1]&0xFF)<<8)|(data[2]&0xFF));
  w.set(15,((data[3]&0xFF)<<24)|((data[4]&0xFF)<<16)|((data[5]&0xFF)<<8)|(data[6]&0xFF));
  for(int i=16;i<30;i++){
   int v=SHA_SCHED[i-16];
   if(i-2>=14){int s=sigma1(w.get(i-2));v+=i==16?(s^0x000B92C0):s;}
   if(i-7>=14)v+=w.get(i-7);
   if(i-15>=14){int s=sigma0(w.get(i-15));v+=i==29?(s^0x059C0B80):s;}
   w.add(v);
  }
  w.add(sigma1(w.get(28))+w.get(23)+sigma0(w.get(15))+w.get(14)+0xC9DC06A7-SHA_K[14]);
  expandSched(w,31);
  int[] words=new int[64];for(int i=0;i<64;i++)words[i]=w.get(i);
  int[] working=shaRounds(SHA_STATE,words,14);
  int[] state=new int[8];for(int i=0;i<8;i++)state[i]=SHA_INIT[i]+working[i];
  return state;
 }
 static byte[] shaDigestV2(byte[] data){
  int length=57+data.length;
  ByteArrayOutputStream padded=new ByteArrayOutputStream();
  padded.write(data,7,data.length-7);padded.write(0x80);
  int zeros=((55-length)%64+64)%64;for(int i=0;i<zeros;i++)padded.write(0);
  long bits=(long)length*8;for(int i=7;i>=0;i--)padded.write((int)(bits>>(8*i))&0xFF);
  byte[] pad=padded.toByteArray();
  int[] state=shaInit(Arrays.copyOf(data,7));
  for(int off=0;off<pad.length;off+=64){
   List<Integer> w=new ArrayList<>();
   for(int i=0;i<16;i++){int j=off+i*4;w.add(((pad[j]&0xFF)<<24)|((pad[j+1]&0xFF)<<16)|((pad[j+2]&0xFF)<<8)|(pad[j+3]&0xFF));}
   expandSched(w,16);
   int[] words=new int[64];for(int i=0;i<64;i++)words[i]=w.get(i);
   int[] working=shaRounds(state,words,0);
   for(int i=0;i<8;i++)state[i]+=working[i];
  }
  byte[] digest=new byte[32];
  for(int i=0;i<8;i++)for(int j=0;j<4;j++)digest[i*4+j]=(byte)(state[i]>>(24-8*j));
  return digest;
 }
 static int[] cs64Digest(byte[] data,byte[] digest){
  int keyA=le32(digest,0)|1,keyB=le32(digest,4)|1;
  int[] factors={keyA*0x82893933,keyB*0x82893933};
  List<Integer> terms=new ArrayList<>(),offsets=new ArrayList<>();
  for(int i=0;i<CS64_COEF.length;i++){terms.add(CS64_COEF[i][0]*factors[i%2]);offsets.add(CS64_COEF[i][1]);}
  byte[] input=new byte[data.length+1];System.arraycopy(data,0,input,1,data.length);
  int wordCount=(input.length+3)/4;if(wordCount%2==1)wordCount++;
  for(int index=0;index<wordCount;index++){
   int word=0;for(int j=0;j<4;j++){int p=index*4+j;if(p<input.length)word|=(input[p]&0xFF)<<(8*j);}
   int term=word*(index%2==0?keyA:keyB);
   int offset=rol16(word)*(index%2==0?0xEF0569FB:0xC31713DB);
   if(index==0){term+=0xF2F90B1A*factors[0];offset+=0x0B1A0000;}
   terms.add(term);offsets.add(offset);
  }
  int swapAcc=0,swapLast=0,state=0,acc=0;
  for(int index=0;index<terms.size();index+=2){
   int x=terms.get(index),y=terms.get(index+1);
   int t=rol16(offsets.get(index)+x);int q=t*0x76F50F34;
   swapAcc+=rol16(q)*0xC3EFEA97+q;
   t=rol16(offsets.get(index+1)+y);q=t*0x1881CE3C;
   swapLast=rol16(q)*0x35BD1EC9+q;swapAcc+=swapLast;
   state=state*keyA+x;
   state=rol16(state)*0xCF98B111;state=rol16(state)*0x87085B9F;
   state=rol16(state)*0x12CEB96D;state=rol16(state)*0x257E1D83;
   acc+=state;
   t=state*keyB+y;t=rol16(t)*0xA27416F5;t=rol16(t)*0xD38396FF;
   state=rol16(rol16(t)*0x7C932B89)*0xBFA49F69;acc+=state;
  }
  return new int[]{swapLast^state,swapAcc^acc};
 }
 static int le32(byte[] b,int o){return (b[o]&0xFF)|((b[o+1]&0xFF)<<8)|((b[o+2]&0xFF)<<16)|((b[o+3]&0xFF)<<24);}
 static String hexUpper(byte[] b){StringBuilder h=new StringBuilder();for(byte x:b)h.append(String.format("%02X",x));return h.toString();}
 static String secMsGecV2(long ticks){
  byte[] data=(ticks+TOKEN).getBytes(StandardCharsets.US_ASCII);
  byte[] digest=shaDigestV2(data);int[] cs=cs64Digest(data,digest);
  byte[] csBytes=new byte[8];
  for(int i=0;i<4;i++){csBytes[i]=(byte)(cs[0]>>(8*i));csBytes[4+i]=(byte)(cs[1]>>(8*i));}
  return hexUpper(csBytes)+"-"+hexUpper(digest);
 }

 static String xmlEscape(String s){return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;")
  .replace("\"","&quot;").replace("'","&apos;");}

 // ---------- Google Translate TTS fallback (labelled) ----------
 byte[] googleMp3Chunk(String chunk)throws Exception{
   String url="https://translate.google.com/translate_tts?ie=UTF-8&client=tw-ob&tl=km&q="
    +URLEncoder.encode(chunk,"UTF-8");
   HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
   c.setConnectTimeout(8000);c.setReadTimeout(30000);
   c.setRequestProperty("User-Agent","Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/143.0.0.0 Mobile Safari/537.36");
   c.setRequestProperty("Referer","https://translate.google.com/");
   int code=c.getResponseCode();
   if(code>=400)throw new Exception("Google voice HTTP "+code);
   String type=c.getContentType()==null?"":c.getContentType().toLowerCase(Locale.US);
   byte[] body=readAll(c.getInputStream());
   boolean mp3=body.length>3&&((body[0]=='I'&&body[1]=='D'&&body[2]=='3')
    ||((body[0]&0xFF)==0xFF&&(body[1]&0xE0)==0xE0));
   if(!mp3||type.contains("html"))throw new Exception("Google voice blocked (captcha/rate-limit)");
   return body;
 }
 static byte[] readAll(InputStream in)throws Exception{ByteArrayOutputStream o=new ByteArrayOutputStream();
  byte[] buf=new byte[16384];int n;while((n=in.read(buf))>0)o.write(buf,0,n);return o.toByteArray();}
 // ---------- MP3 -> PCM, natural processing (no pitch resample) ----------
 static class Pcm{int sr;float[] x;Pcm(int sr,float[] x){this.sr=sr;this.x=x;}}
 Pcm decodeMp3Pcm(byte[] mp3)throws Exception{
  File dir=new File(ctx.getCacheDir(),"voice_tmp");dir.mkdirs();
  File tmp=File.createTempFile("voice",".mp3",dir);
  try(FileOutputStream o=new FileOutputStream(tmp)){o.write(mp3);}
  MediaExtractor ex=null;MediaCodec dec=null;
  try{
   ex=new MediaExtractor();ex.setDataSource(tmp.getAbsolutePath());
   int track=-1;MediaFormat fmt=null;
   for(int i=0;i<ex.getTrackCount();i++){MediaFormat ff=ex.getTrackFormat(i);
    String mime=ff.getString(MediaFormat.KEY_MIME);
    if(mime!=null&&mime.startsWith("audio/")){track=i;fmt=ff;break;}}
   if(track<0)throw new Exception("Voice audio decode: no audio track");
   ex.selectTrack(track);
   int sr=fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)?fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE):24000;
   int ch=fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)?fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT):1;
   dec=MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
   dec.configure(fmt,null,null,0);dec.start();
   ByteArrayOutputStream rawOut=new ByteArrayOutputStream();
   MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
   boolean inDone=false,outDone=false;long deadline=System.currentTimeMillis()+60000;
   while(!outDone){
    if(System.currentTimeMillis()>deadline)throw new Exception("Voice decode timeout");
    if(!inDone){int idx=dec.dequeueInputBuffer(10000);
     if(idx>=0){java.nio.ByteBuffer b=dec.getInputBuffer(idx);
      if(b==null){dec.queueInputBuffer(idx,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);inDone=true;}
      else{int n=ex.readSampleData(b,0);
       if(n<0){dec.queueInputBuffer(idx,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);inDone=true;}
       else{dec.queueInputBuffer(idx,0,n,ex.getSampleTime(),0);ex.advance();}}}}
    int oidx=dec.dequeueOutputBuffer(info,10000);
    if(oidx>=0){java.nio.ByteBuffer b=dec.getOutputBuffer(oidx);
     if(b!=null&&info.size>0){byte[] buf=new byte[info.size];
      b.position(info.offset);b.limit(info.offset+info.size);b.get(buf);rawOut.write(buf);}
     if((info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0)outDone=true;
     dec.releaseOutputBuffer(oidx,false);}
    else if(oidx==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
     MediaFormat of=dec.getOutputFormat();
     if(of.containsKey(MediaFormat.KEY_SAMPLE_RATE))sr=of.getInteger(MediaFormat.KEY_SAMPLE_RATE);
     if(of.containsKey(MediaFormat.KEY_CHANNEL_COUNT))ch=of.getInteger(MediaFormat.KEY_CHANNEL_COUNT);}
   }
   byte[] raw=rawOut.toByteArray();
   if(raw.length<1024)throw new Exception("Voice decode empty");
   int frames=raw.length/(2*Math.max(1,ch));float[] mono=new float[frames];
   for(int i=0;i<frames;i++){int sum=0;
    for(int c=0;c<ch;c++){int off=(i*ch+c)*2;sum+=(short)((raw[off]&0xFF)|(raw[off+1]<<8));}
    mono[i]=(sum/Math.max(1,ch))/32768f;}
   return new Pcm(sr,mono);
  }finally{
   if(dec!=null){try{dec.stop();}catch(Exception ignored){}try{dec.release();}catch(Exception ignored){}}
   if(ex!=null){try{ex.release();}catch(Exception ignored){}}
   tmp.delete();}
 }
 static float[] resample(float[] x,int from,int to){
  if(from==to)return x.clone();
  int n=Math.max(1,(int)((long)x.length*to/from));float[] y=new float[n];
  for(int i=0;i<n;i++){double p=(double)i*from/to;int j=Math.min(x.length-1,(int)p);
   int k=Math.min(x.length-1,j+1);double f=p-j;y[i]=(float)(x[j]*(1-f)+x[k]*f);}
  return y;
 }
 static float[] trimSilence(float[] x,int sr){
  float th=0.008f;int a=0,b=x.length-1;
  while(a<x.length&&Math.abs(x[a])<th)a++;
  while(b>a&&Math.abs(x[b])<th)b--;
  int pad=sr*35/1000;a=Math.max(0,a-pad);b=Math.min(x.length-1,b+pad);
  return Arrays.copyOfRange(x,a,b+1);
 }
 void writeProcessed(List<Pcm> parts,int pauseMs,File wav)throws Exception{
  final int SR=24000;List<float[]> segs=new ArrayList<>();int total=0;
  for(Pcm p:parts){float[] x=trimSilence(resample(p.x,p.sr,SR),SR);segs.add(x);total+=x.length;}
  total+=Math.max(0,segs.size()-1)*SR*pauseMs/1000;
  float[] y=new float[Math.max(1,total)];int pos=0;
  for(int i=0;i<segs.size();i++){
   if(i>0)pos+=SR*pauseMs/1000;
   System.arraycopy(segs.get(i),0,y,pos,segs.get(i).length);pos+=segs.get(i).length;}
  // loudness normalize: RMS target with peak ceiling (no clipping/robotic squash)
  double sum=0,peak=0;for(float v:y){sum+=(double)v*v;peak=Math.max(peak,Math.abs(v));}
  double rms=Math.sqrt(sum/Math.max(1,y.length));
  double gain=rms>0.001?0.16/rms:1.0;
  if(peak*gain>0.92)gain=0.92/Math.max(peak,0.001);
  gain=Math.max(0.35,Math.min(3.0,gain));
  int fade=Math.min(y.length/2,SR*6/1000);
  for(int i=0;i<y.length;i++){
   double g=gain;
   if(i<fade)g*=0.25+0.75*i/Math.max(1,fade);
   if(i>=y.length-fade)g*=0.25+0.75*(y.length-1-i)/Math.max(1,fade);
   y[i]=(float)Math.max(-0.98,Math.min(0.98,y[i]*g));}
  writeWav(y,SR,wav);
 }
 void writeWav(float[] y,int sr,File wav)throws Exception{
  File tmpWav=new File(wav.getParentFile(),wav.getName()+"."+Thread.currentThread().getId()+".tmp");
  try(FileOutputStream o=new FileOutputStream(tmpWav)){
   writeWavHeader(o,sr,y.length*2);
   byte[] buf=new byte[8192];int bi=0;
   for(float v:y){short sh=(short)(Math.max(-1,Math.min(1,v))*32767);
    buf[bi++]=(byte)(sh&0xFF);buf[bi++]=(byte)((sh>>8)&0xFF);
    if(bi>=buf.length-2){o.write(buf,0,bi);bi=0;}}
   if(bi>0)o.write(buf,0,bi);
  }
  if(wav.exists())wav.delete();
  if(!tmpWav.renameTo(wav))throw new Exception("Voice cache save failed");
 }
 // Pitch-preserving WSOLA timing fit, max 1.30x (never chipmunk/pitch shift).
 public File fitToSlot(File wav,long targetMs)throws Exception{
  lastFit="";
  if(wav==null||targetMs<900)return wav;
  byte[] all=readAll(new FileInputStream(wav));
  if(all.length<=44)return wav;
  int sr=(all[24]&0xFF)|((all[25]&0xFF)<<8)|((all[26]&0xFF)<<16)|((all[27]&0xFF)<<24);
  if(sr<4000||sr>192000)sr=24000;
  int frames=(all.length-44)/2;float[] x=new float[frames];
  for(int i=0;i<frames;i++)x[i]=((short)((all[44+i*2]&0xFF)|(all[45+i*2]<<8)))/32768f;
  long durMs=frames*1000L/sr;
  if(durMs<=targetMs)return wav;
  double ratio=Math.min(1.30,(double)durMs/targetMs);
  float[] y=wsola(x,ratio);
  File dir=new File(ctx.getFilesDir(),"voice_cache_v26");dir.mkdirs();
  File out=new File(dir,md5(wav.getName()+":"+targetMs)+"_fit.wav");
  if(!out.exists()||out.length()<=2048)writeWav(y,sr,out);
  lastFit="timing fit WSOLA "+String.format(Locale.US,"%.2fx",ratio)+" pitch preserved"
   +(durMs/ratio>targetMs?" (capped 1.30x, may overlap next line)":"");
  return out;
 }
 static float[] wsola(float[] x,double ratio){
  if(ratio<=1.01)return x.clone();
  int win=1024,hop=256,search=192;
  int outLen=Math.max(win,(int)(x.length/ratio));
  float[] y=new float[outLen],norm=new float[outLen];
  double inPos=0;int outPos=0;
  while(outPos<outLen){
   int center=(int)Math.round(inPos);
   int best=Math.max(0,Math.min(x.length-win,center));
   if(outPos>0&&outPos+hop<=outLen){
    double bestScore=-1e100;
    int lo=Math.max(0,center-search),hi=Math.min(x.length-win,center+search);
    for(int cand=lo;cand<=hi;cand+=16){
     double score=0;int overlap=win-hop;
     for(int i=0;i<overlap;i+=8){
      float ref=norm[outPos+i]>0.001f?y[outPos+i]/norm[outPos+i]:0f;
      double d=ref-x[cand+i];score-=d*d;}
     if(score>bestScore){bestScore=score;best=cand;}}}
   for(int i=0;i<win&&outPos+i<outLen;i++){
    double w=0.5-0.5*Math.cos(2*Math.PI*i/(win-1));
    y[outPos+i]+=x[best+i]*(float)w;norm[outPos+i]+=(float)w;}
   outPos+=hop;inPos+=hop*ratio;
   if(inPos>=x.length-win)break;
  }
  for(int i=0;i<y.length;i++)if(norm[i]>0.001f)y[i]/=norm[i];
  return y;
 }
 static void writeWavHeader(OutputStream o,int sr,int dataLen)throws Exception{
  byte[] h=new byte[44];
  System.arraycopy("RIFF".getBytes(StandardCharsets.US_ASCII),0,h,0,4);
  put32(h,4,36+dataLen);
  System.arraycopy("WAVEfmt ".getBytes(StandardCharsets.US_ASCII),0,h,8,8);
  put32(h,16,16);put16(h,20,1);put16(h,22,1);put32(h,24,sr);put32(h,28,sr*2);
  put16(h,32,2);put16(h,34,16);
  System.arraycopy("data".getBytes(StandardCharsets.US_ASCII),0,h,36,4);
  put32(h,40,dataLen);o.write(h);
 }
 static void put32(byte[] b,int off,int v){b[off]=(byte)v;b[off+1]=(byte)(v>>8);b[off+2]=(byte)(v>>16);b[off+3]=(byte)(v>>24);}
 static void put16(byte[] b,int off,int v){b[off]=(byte)v;b[off+1]=(byte)(v>>8);}
}
