package com.npro.zhkhdub;
import android.content.*;import android.database.*;import android.net.Uri;import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;import java.io.*;

// Minimal FileProvider (no AndroidX in this manual build): serves only
// cacheDir/updates/*.apk through content:// with per-URI read grants.
public class FileProvider extends ContentProvider {
 public static final String AUTHORITY="com.npro.zhkhdub.fileprovider";
 public static Uri getUriForFile(Context ctx,File f){
  return new Uri.Builder().scheme("content").authority(AUTHORITY)
   .appendPath("updates").appendPath(f.getName()).build();
 }
 private File fileFor(Uri uri){
  String name=uri.getLastPathSegment();
  if(name==null||name.contains("/")||name.contains("..")||!name.toLowerCase().endsWith(".apk"))return null;
  File dir=new File(getContext().getCacheDir(),"updates");
  File f=new File(dir,name);
  try{if(!f.getCanonicalPath().startsWith(dir.getCanonicalPath()))return null;}catch(IOException e){return null;}
  return f;
 }
 public boolean onCreate(){return true;}
 public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException{
  File f=fileFor(uri);
  if(f==null||!f.exists())throw new FileNotFoundException(String.valueOf(uri));
  return ParcelFileDescriptor.open(f,ParcelFileDescriptor.MODE_READ_ONLY);
 }
 public String getType(Uri uri){return "application/vnd.android.package-archive";}
 public Cursor query(Uri uri,String[] proj,String sel,String[] args,String sort){
  MatrixCursor c=new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE});
  File f=fileFor(uri);
  if(f!=null&&f.exists())c.addRow(new Object[]{f.getName(),f.length()});
  return c;
 }
 public Uri insert(Uri uri,ContentValues v){throw new UnsupportedOperationException();}
 public int delete(Uri uri,String s,String[] a){return 0;}
 public int update(Uri uri,ContentValues v,String s,String[] a){return 0;}
}
