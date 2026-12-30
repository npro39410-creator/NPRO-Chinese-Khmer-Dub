package com.npro.zhkhdub;
import android.app.*;import android.content.*;import android.graphics.*;import android.graphics.drawable.GradientDrawable;
import android.net.Uri;import android.os.*;import android.provider.Settings;import android.view.*;import android.widget.*;
import org.json.*;import java.io.*;import java.net.*;import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;import java.util.*;

// Realtime in-app update v3.5: EVERY check reads BOTH version.json AND
// GitHub Releases latest (3 network tries each), picks the highest.
// v3.5 root fix: auto-check runs IMMEDIATELY on every cold launch and on
// every return to the app (resume after pause) — the old 10-min throttle
// + 1.5s delay meant first-open often showed nothing. No login exists;
// first open checks by itself. Later/Skip suppress only that one version
// (manual CHECK always bypasses; forceUpdate ignores them). Any
// suppressed/deferred popup reason is shown in the visible update status.
public class UpdateManager {
 public interface Host{void log(String s);void toast(String s);boolean busy();void status(String s);}
 public static final int CURRENT_CODE=17;
 public static final String CURRENT_NAME="3.6";
 public static final String DEFAULT_VERSION_URL=
  "https://raw.githubusercontent.com/npro39410-creator/NPRO-Chinese-Khmer-Dub/main/version.json";
 public static final String RELEASES_URL=
  "https://api.github.com/repos/npro39410-creator/NPRO-Chinese-Khmer-Dub/releases/latest";
 static final long LATER_SNOOZE_MS=24L*60*60*1000;   // Later = remind in 24h
 final Activity act;final SharedPreferences prefs;final Host host;
 final int curCode;final String curName; // real installed version, never stale constants
 volatile boolean downloading=false,cancelDownload=false,checking=false;
 boolean resumed=false,wasPaused=false,popupShowing=false,launchChecked=false; Info pendingInfo=null; boolean pendingManual=false;
 File pendingApk=null;boolean awaitingInstallPermission=false;

 static class Info{int code=0;String name="",url="",changelog="",sha256="",source="";long size=0;boolean force=false;
  String key(){return code>0?("c"+code):("v"+name);}
  String label(){return "v"+name+(code>0?" ("+code+")":"")+" via "+source;}}

 public UpdateManager(Activity a,SharedPreferences p,Host h){act=a;prefs=p;host=h;
  int c=CURRENT_CODE;String n=CURRENT_NAME;
  try{android.content.pm.PackageInfo pi=a.getPackageManager().getPackageInfo(a.getPackageName(),0);
   c=(int)(Build.VERSION.SDK_INT>=28?pi.getLongVersionCode():pi.versionCode);
   if(pi.versionName!=null&&!pi.versionName.isEmpty())n=pi.versionName;
  }catch(Exception ignored){}
  curCode=c;curName=n;}
 int dp(int v){return (int)(v*act.getResources().getDisplayMetrics().density);}
 String updateUrl(){String u=prefs.getString("update_url","").trim();return u.isEmpty()?DEFAULT_VERSION_URL:u;}
 boolean usingDefault(){return prefs.getString("update_url","").trim().isEmpty();}
 void say(String m){host.log(m);host.status(m);prefs.edit().putString("update_status",m).apply();}

 public void checkOnLaunch(){ // cold launch: immediate, NO throttle, NO delay
  if(launchChecked)return;launchChecked=true;
  say("Update: checking now on open (installed v"+curName+" ("+curCode+"))…");
  check(false);
 }
 public void onPause(){resumed=false;wasPaused=true;}
 public void check(final boolean manual){
  if(checking){if(manual)host.toast("Checking update…");return;}
  checking=true;
  prefs.edit().putLong("update_last_check",System.currentTimeMillis()).apply();
  say("Update check ("+(manual?"manual":"auto on open")+"): installed v"+curName+" ("+curCode+") · reading BOTH version.json + GitHub Releases (3 tries each)…");
  new Thread(()->{
   // BOTH sources, in parallel, every time — never version.json-only.
   final Info[] box=new Info[2];final String[] errs=new String[2];
   Thread t1=new Thread(()->{try{box[0]=retry(()->fetchVersionJson(updateUrl()));}catch(Exception e){errs[0]=shortMsg(e);}});
   Thread t2=new Thread(()->{try{box[1]=retry(()->fetchLatestRelease());}catch(Exception e){errs[1]=shortMsg(e);}});
   t1.start();t2.start();
   try{t1.join(90000);t2.join(90000);}catch(InterruptedException ignored){}
   Info info=pickHighest(box[0],box[1]);
   String diag="installed v"+curName+" ("+curCode+")"
    +" · version.json="+(box[0]!=null?box[0].label():"ERROR "+errs[0])
    +" · releases="+(box[1]!=null?box[1].label():"ERROR "+errs[1])
    +" · chosen="+(info!=null?info.label():"none");
   String err=info==null?("version.json: "+errs[0]+" · releases: "+errs[1]):null;
   final Info fi=info;final String fe=err;final String fd=diag;
   act.runOnUiThread(()->{checking=false;host.log("Update diag: "+fd);onResult(fi,fe,manual);});
  }).start();
 }
 interface Fetch{Info run()throws Exception;}
 Info retry(Fetch f)throws Exception{Exception last=null;
  for(int attempt=1;attempt<=3;attempt++){try{return f.run();}
   catch(Exception e){last=e;if(attempt<3){try{Thread.sleep(800L*attempt);}catch(InterruptedException ie){Thread.currentThread().interrupt();break;}}}}
  throw last==null?new IOException("update fetch failed"):last;}
 void onResult(Info info,String err,boolean manual){
  if(info==null){
   say("Update check failed after 3 tries: "+(err==null?"no update info":err)+" — reopen app or tap CHECK UPDATE NOW to retry.");
   if(manual)host.toast("Update check failed bro — check internet / update URL.");
   return;
  }
  if(!isNewer(info)){
   say("Update: up to date ✅ installed v"+curName+" ("+curCode+") · latest "+info.label()+". No popup (correct).");
   if(manual)host.toast("✅ Up to date — installed v"+curName+" · latest v"+info.name+" ("+info.source+")");
   return; // no popup when latest
  }
  // A version newer than the one skipped/snoozed must popup again: clear stale skip/snooze.
  String skipped=prefs.getString("update_skipped",""),snoozed=prefs.getString("update_snooze_key","");
  SharedPreferences.Editor ed=prefs.edit();boolean cleared=false;
  if(!skipped.isEmpty()&&!skipped.equals(info.key())){ed.remove("update_skipped");cleared=true;}
  if(!snoozed.isEmpty()&&!snoozed.equals(info.key())){ed.remove("update_snooze_key").remove("update_snooze_until");cleared=true;}
  if(cleared){ed.apply();host.log("Update: "+info.label()+" is a different version than skipped/snoozed — old Later/Skip cleared, popup shows.");}
  if(!manual&&!info.force){
   if(info.key().equals(prefs.getString("update_skipped",""))){say("Update "+info.label()+" available but popup hidden: you tapped Skip for THIS version. CHECK UPDATE NOW shows it.");return;}
   if(System.currentTimeMillis()<prefs.getLong("update_snooze_until",0)
      &&info.key().equals(prefs.getString("update_snooze_key",""))){say("Update "+info.label()+" available but popup hidden: Later (24h) for THIS version. CHECK UPDATE NOW shows it now.");return;}
  }
  if(popupShowing){say("Update "+info.label()+" available — popup already open.");return;}
  if(!resumed||act.isFinishing()||act.isDestroyed()){
   pendingInfo=info;pendingManual=manual;
   say("Update "+info.label()+" available — popup shows when app is in front.");return;}
  if(host.busy()&&!manual){pendingInfo=info;pendingManual=false;
   say("Update "+info.label()+" available — popup after dub job finishes (or tap CHECK UPDATE NOW).");return;}
  showPopup(info);
 }
 boolean isNewer(Info i){
  if(i.code>0&&curCode>0)return i.code>curCode;
  return compareSemver(i.name,curName)>0;
 }
 // Highest of the two sources: versionCode when both have it, else semver tag/name.
 // Tie -> version.json (carries sha256/size/force). Same-version metadata is merged.
 static Info pickHighest(Info a,Info b){
  if(a==null)return b;if(b==null)return a;
  int cmp=compareInfo(a,b);
  Info win=cmp>=0?a:b,other=cmp>=0?b:a;
  if(compareSemver(win.name,other.name)==0){ // same version: fill gaps from the other source
   if(win.sha256.isEmpty())win.sha256=other.sha256;
   if(win.size<=0)win.size=other.size;
   if(win.changelog.isEmpty())win.changelog=other.changelog;
   if(other.force)win.force=true;
   if(win.code<=0)win.code=other.code;
  }
  return win;
 }
 static int compareInfo(Info a,Info b){
  if(a.code>0&&b.code>0&&a.code!=b.code)return a.code<b.code?-1:1;
  int v=compareSemver(a.name,b.name);
  if(v!=0)return v;
  if(a.code!=b.code)return a.code<b.code?-1:1;
  return 0;
 }
 static int compareSemver(String a,String b){
  int[] x=parseVer(a),y=parseVer(b);
  for(int k=0;k<3;k++)if(x[k]!=y[k])return x[k]<y[k]?-1:1;
  return 0;
 }
 static int[] parseVer(String s){
  int[] out={0,0,0};if(s==null)return out;
  String t=s.trim().replaceFirst("^[vV]","").split("[-+ ]")[0];
  String[] p=t.split("\\.");
  for(int k=0;k<Math.min(3,p.length);k++){try{out[k]=Integer.parseInt(p[k].replaceAll("[^0-9]",""));}catch(Exception ignored){}}
  return out;
 }
 static String shortMsg(Exception e){String m=e.getMessage();return m==null?e.getClass().getSimpleName():m;}

 String httpGet(String url)throws Exception{
  String u=url+(url.contains("?")?"&":"?")+"t="+System.currentTimeMillis(); // realtime, no cache
  HttpURLConnection c=(HttpURLConnection)new URL(u).openConnection();
  c.setConnectTimeout(15000);c.setReadTimeout(20000);c.setInstanceFollowRedirects(true);
  c.setRequestProperty("User-Agent","NPRO-Dub/"+curName+" Android");
  c.setRequestProperty("Accept","application/json");
  c.setRequestProperty("Cache-Control","no-cache");
  int code=c.getResponseCode();
  if(code!=200)throw new IOException("HTTP "+code+" from update server");
  try(InputStream in=c.getInputStream();ByteArrayOutputStream o=new ByteArrayOutputStream()){
   byte[] buf=new byte[8192];int n;while((n=in.read(buf))>0)o.write(buf,0,n);
   return o.toString("UTF-8");
  }finally{c.disconnect();}
 }
 Info fetchVersionJson(String url)throws Exception{
  JSONObject j=new JSONObject(httpGet(url));
  Info i=new Info();
  i.code=j.optInt("versionCode",j.optInt("version_code",0));
  i.name=j.optString("versionName",j.optString("version","")).trim().replaceFirst("^[vV]","");
  i.url=j.optString("apkUrl",j.optString("downloadUrl",j.optString("url",""))).trim();
  i.changelog=j.optString("changelog",j.optString("notes","")).trim();
  i.size=j.optLong("apkSize",j.optLong("size",0));
  i.sha256=j.optString("sha256","").trim().toLowerCase(Locale.US);
  i.force=j.optBoolean("forceUpdate",j.optBoolean("force",false));
  if(i.name.isEmpty()||i.url.isEmpty())throw new IOException("version.json missing version/apkUrl");
  i.source="version.json";return i;
 }
 Info fetchLatestRelease()throws Exception{
  JSONObject j=new JSONObject(httpGet(RELEASES_URL));
  Info i=new Info();
  i.name=j.optString("tag_name","").trim().replaceFirst("^[vV]","");
  i.changelog=j.optString("body","").trim();
  JSONArray assets=j.optJSONArray("assets");
  if(assets!=null)for(int k=0;k<assets.length();k++){
   JSONObject a=assets.getJSONObject(k);
   String n=a.optString("name","");
   if(n.toLowerCase(Locale.US).endsWith(".apk")){
    i.url=a.optString("browser_download_url","");i.size=a.optLong("size",0);
    String dg=a.optString("digest","").trim().toLowerCase(Locale.US);
    if(dg.startsWith("sha256:"))i.sha256=dg.substring(7);
    break;
   }
  }
  if(i.name.isEmpty()||i.url.isEmpty())throw new IOException("latest GitHub Release has no APK asset");
  i.source="GitHub Releases";return i;
 }

 GradientDrawable gd(int c,int r,int stroke){GradientDrawable g=new GradientDrawable();g.setColor(c);g.setCornerRadius(dp(r));if(stroke!=0)g.setStroke(dp(1),stroke);return g;}
 TextView tv(String s,int sz,int c,boolean b){TextView t=new TextView(act);t.setText(s);t.setTextSize(sz);t.setTextColor(c);if(b)t.setTypeface(Typeface.DEFAULT_BOLD);return t;}
 Button btn(String s,boolean red){
  Button b=new Button(act);b.setText(s);b.setTextSize(15);b.setTypeface(Typeface.DEFAULT_BOLD);
  b.setTextColor(Color.WHITE);b.setAllCaps(false);b.setMinHeight(dp(54));b.setIncludeFontPadding(false);
  GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
   red?new int[]{0xFFFF3B53,0xFFE0283E}:new int[]{0xFF1D2230,0xFF1D2230});
  g.setCornerRadius(dp(16));if(!red)g.setStroke(dp(1),0xFF2A3040);b.setBackground(g);
  LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(58));p.setMargins(0,dp(5),0,dp(5));b.setLayoutParams(p);
  return b;
 }
 static String mb(long bytes){return bytes>0?String.format(Locale.US,"%.1f MB",bytes/1048576.0):"size unknown";}

 void showPopup(final Info info){
  LinearLayout box=new LinearLayout(act);box.setOrientation(LinearLayout.VERTICAL);
  box.setBackground(gd(0xFF141924,20,0xFF2A3040));box.setPadding(dp(20),dp(18),dp(20),dp(14));
  box.addView(tv("🚀  UPDATE AVAILABLE",20,Color.WHITE,true));
  box.addView(tv("NPRO Dub  v"+curName+" ("+curCode+")  →  v"+info.name+(info.code>0?" ("+info.code+")":""),16,0xFFFF3B53,true));
  box.addView(tv("Source: "+info.source+" · checked version.json + Releases, picked highest",12,0xFF8E9AA8,false));
  box.addView(tv("Download size: "+mb(info.size)+(info.force?"   ·   required update":""),13,0xFF8E9AA8,false));
  ScrollView sv=new ScrollView(act);
  TextView cl=tv(info.changelog.isEmpty()?"New version ready bro.":info.changelog,14,0xFFF4F6F8,false);
  cl.setPadding(0,dp(10),0,dp(10));sv.addView(cl);
  box.addView(sv,new LinearLayout.LayoutParams(-1,dp(150)));
  final AlertDialog[] dlg=new AlertDialog[1];
  Button dl=btn("⬇  DOWNLOAD NOW",true);
  dl.setOnClickListener(v->{dlg[0].dismiss();download(info);});
  box.addView(dl);
  if(!info.force){
   Button later=btn("Later (remind in 24h)",false);
   later.setOnClickListener(v->{
    prefs.edit().putLong("update_snooze_until",System.currentTimeMillis()+LATER_SNOOZE_MS)
     .putString("update_snooze_key",info.key()).apply();
    say("Update v"+info.name+": Later — popup hidden 24h for this version only. CHECK UPDATE NOW shows it.");dlg[0].dismiss();});
   box.addView(later);
   Button skip=btn("Skip this version",false);
   skip.setOnClickListener(v->{
    prefs.edit().putString("update_skipped",info.key()).apply();
    say("Update v"+info.name+" skipped — this version only. CHECK UPDATE NOW still shows it.");dlg[0].dismiss();});
   box.addView(skip);
  }
  dlg[0]=new AlertDialog.Builder(act).setView(box).setCancelable(!info.force).create();
  dlg[0].setOnDismissListener(d->{popupShowing=false;});popupShowing=true;
  if(dlg[0].getWindow()!=null)dlg[0].getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
  dlg[0].show();
  say("Update popup shown: installed v"+curName+" ("+curCode+") → "+info.label()+" ("+mb(info.size)+")");
 }

 void download(final Info info){
  if(downloading)return;downloading=true;cancelDownload=false;
  LinearLayout box=new LinearLayout(act);box.setOrientation(LinearLayout.VERTICAL);
  box.setBackground(gd(0xFF141924,20,0xFF2A3040));box.setPadding(dp(20),dp(18),dp(20),dp(14));
  box.addView(tv("⬇  Downloading v"+info.name,18,Color.WHITE,true));
  final TextView pct=tv("0%",15,0xFF8E9AA8,false);box.addView(pct);
  final ProgressBar bar=new ProgressBar(act,null,android.R.attr.progressBarStyleHorizontal);
  bar.setMax(100);box.addView(bar);
  final AlertDialog[] dlg=new AlertDialog[1];
  Button cancel=btn("Cancel download",false);
  cancel.setOnClickListener(v->{cancelDownload=true;});
  box.addView(cancel);
  dlg[0]=new AlertDialog.Builder(act).setView(box).setCancelable(false).create();
  if(dlg[0].getWindow()!=null)dlg[0].getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
  dlg[0].show();
  new Thread(()->{
   String err=null;File out=null;
   try{
    File dir=new File(act.getCacheDir(),"updates");dir.mkdirs();
    out=new File(dir,"NPRO-Chinese-Khmer-Dub-v"+info.name+"-ANDROID.apk");
    File tmp=new File(dir,out.getName()+".part");
    HttpURLConnection c=openFollow(info.url);
    long total=c.getContentLengthLong();if(total<=0)total=info.size;
    MessageDigest md=MessageDigest.getInstance("SHA-256");
    long done=0;long lastUi=0;
    try(InputStream in=c.getInputStream();FileOutputStream fo=new FileOutputStream(tmp)){
     byte[] buf=new byte[65536];int n;
     while((n=in.read(buf))>0){
      if(cancelDownload)throw new IOException("cancelled");
      fo.write(buf,0,n);md.update(buf,0,n);done+=n;
      long now=System.currentTimeMillis();
      if(now-lastUi>200){lastUi=now;final long d=done,t=total;
       act.runOnUiThread(()->{int p=t>0?(int)(d*100/t):0;bar.setProgress(p);
        pct.setText(p+"%  ·  "+mb(d)+(t>0?" / "+mb(t):""));});}
     }
    }finally{c.disconnect();}
    if(done<1024*1024){tmp.delete();throw new IOException("downloaded file too small ("+done+" bytes)");}
    if(info.size>0&&done!=info.size){tmp.delete();throw new IOException("size mismatch "+done+" vs "+info.size);}
    if(!info.sha256.isEmpty()){
     StringBuilder sb=new StringBuilder();
     for(byte b:md.digest())sb.append(String.format(Locale.US,"%02x",b));
     if(!sb.toString().equals(info.sha256)){tmp.delete();throw new IOException("SHA-256 mismatch — download blocked");}
    }
    if(out.exists())out.delete();
    if(!tmp.renameTo(out))throw new IOException("cannot save APK");
   }catch(Exception e){err=shortMsg(e);}
   final File fOut=out;final String fErr=err;
   act.runOnUiThread(()->{
    downloading=false;dlg[0].dismiss();
    if(fErr!=null||fOut==null||!fOut.exists()){
     host.log("Update download failed: "+fErr);
     if(!"cancelled".equals(fErr))host.toast("Download failed bro: "+fErr);
     return;
    }
    pendingApk=fOut;
    host.log("Update downloaded: "+fOut.getName()+" ("+mb(fOut.length())+") — opening installer.");
    installPending();
   });
  }).start();
 }
 HttpURLConnection openFollow(String url)throws Exception{
  String u=url;
  for(int hop=0;hop<6;hop++){
   HttpURLConnection c=(HttpURLConnection)new URL(u).openConnection();
   c.setConnectTimeout(20000);c.setReadTimeout(30000);c.setInstanceFollowRedirects(false);
   c.setRequestProperty("User-Agent","NPRO-Dub/"+curName+" Android");
   int code=c.getResponseCode();
   if(code==301||code==302||code==303||code==307||code==308){
    String loc=c.getHeaderField("Location");c.disconnect();
    if(loc==null)throw new IOException("redirect without location");
    u=new URL(new URL(u),loc).toString();continue;
   }
   if(code!=200){c.disconnect();throw new IOException("HTTP "+code+" downloading APK");}
   return c;
  }
  throw new IOException("too many redirects");
 }
 public void onResume(){
  resumed=true;
  if(awaitingInstallPermission&&pendingApk!=null&&pendingApk.exists()
     &&Build.VERSION.SDK_INT>=26&&act.getPackageManager().canRequestPackageInstalls()){
   awaitingInstallPermission=false;installPending();wasPaused=false;return;
  }
  if(pendingInfo!=null&&!popupShowing&&!host.busy()){
   Info p=pendingInfo;boolean m=pendingManual;pendingInfo=null;wasPaused=false;onResult(p,null,m);return;
  }
  if(wasPaused){wasPaused=false; // returned to app: realtime check again, no throttle
   if(!checking&&!popupShowing&&!downloading)check(false);}
 }
 void installPending(){
  if(pendingApk==null||!pendingApk.exists()){host.toast("APK file missing — download again bro.");return;}
  if(Build.VERSION.SDK_INT>=26&&!act.getPackageManager().canRequestPackageInstalls()){
   awaitingInstallPermission=true;
   new AlertDialog.Builder(act)
    .setTitle("Allow install bro")
    .setMessage("Android needs one permission: allow NPRO Dub to install apps, then come back — installer opens by itself.")
    .setPositiveButton("OPEN SETTINGS",(d,w)->{
     try{act.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
       Uri.parse("package:"+act.getPackageName())));}
     catch(Exception e){host.toast("Open Settings → Apps → NPRO Dub → Install unknown apps");}
    })
    .setNegativeButton("Later",null).show();
   return;
  }
  try{
   Uri uri=FileProvider.getUriForFile(act,pendingApk);
   Intent i=new Intent(Intent.ACTION_VIEW);
   i.setDataAndType(uri,"application/vnd.android.package-archive");
   i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_ACTIVITY_NEW_TASK);
   act.startActivity(i);
  }catch(Exception e){
   host.log("Installer open failed: "+shortMsg(e));
   host.toast("Cannot open installer: "+shortMsg(e));
  }
 }
}
