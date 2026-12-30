package com.npro.zhkhdub;
import android.content.Context;import android.graphics.*;
import org.json.*;import java.io.*;import java.util.*;

/** One live-preview layer. Geometry = normalized x,y,w,h exact % of video.
    Same Layer.draw() renders preview (EditorView) and export (RenderEngine overlay
    bitmap), so preview = export for every layer, style and position. */
public class Layer {
 public static final int COVER=0,SUB=1,WM=2,TEXT=3,LOGO=4;
 public static final int COVER_BLACK=0,COVER_BLUR=1,COVER_WHITE=2,COVER_RED=3,COVER_CUSTOM=4;
 public static final String[] FONT_NAMES={"Khmer Bold","Khmer Medium","Siemreap","System Bold","System","Serif","Mono","Casual"};
 public int type=TEXT;public String name="Text";
 public float x=.1f,y=.1f,w=.5f,h=.1f,rot=0f,opacity=1f;
 public boolean visible=true,locked=false;
 public String text="";public float sizePct=4.5f;public int font=0;
 public int color=Color.WHITE,outlineColor=Color.BLACK;public float outlineW=0f; // % of font size
 public boolean shadow=true;public int bgColor=Color.BLACK;public float bgOpacity=0f; // 0 = no bg pill
 public int align=1; // 0 left 1 center 2 right
 public float lineSpacing=1.25f;
 public int coverStyle=COVER_BLACK,coverColor=0xF2111111;public float radiusPct=0f; // radius % of layer height
 public String imagePath="";
 public Layer(){}
 public Layer copy(){Layer l=new Layer();l.fromJson(toJson());return l;}
 public String typeName(){return type==COVER?"Cover":type==SUB?"Subtitle":type==WM?"Watermark":type==LOGO?"Logo":"Text";}
 public JSONObject toJson(){JSONObject o=new JSONObject();try{
  o.put("type",type);o.put("name",name);o.put("x",x);o.put("y",y);o.put("w",w);o.put("h",h);
  o.put("rot",rot);o.put("op",opacity);o.put("vis",visible);o.put("lock",locked);
  o.put("text",text);o.put("size",sizePct);o.put("font",font);o.put("color",color);
  o.put("ocolor",outlineColor);o.put("ow",outlineW);o.put("shadow",shadow);
  o.put("bg",bgColor);o.put("bgop",bgOpacity);o.put("align",align);o.put("ls",lineSpacing);
  o.put("cstyle",coverStyle);o.put("ccolor",coverColor);o.put("radius",radiusPct);o.put("img",imagePath);
 }catch(Exception ignored){}return o;}
 public void fromJson(JSONObject o){if(o==null)return;
  type=o.optInt("type",TEXT);name=o.optString("name",typeName());
  x=(float)o.optDouble("x",x);y=(float)o.optDouble("y",y);w=(float)o.optDouble("w",w);h=(float)o.optDouble("h",h);
  rot=(float)o.optDouble("rot",0);opacity=(float)o.optDouble("op",1);
  visible=o.optBoolean("vis",true);locked=o.optBoolean("lock",false);
  text=o.optString("text","");sizePct=(float)o.optDouble("size",4.5);font=o.optInt("font",0);
  color=o.optInt("color",Color.WHITE);outlineColor=o.optInt("ocolor",Color.BLACK);
  outlineW=(float)o.optDouble("ow",0);shadow=o.optBoolean("shadow",true);
  bgColor=o.optInt("bg",Color.BLACK);bgOpacity=(float)o.optDouble("bgop",0);
  align=o.optInt("align",1);lineSpacing=(float)o.optDouble("ls",1.25);
  coverStyle=o.optInt("cstyle",COVER_BLACK);coverColor=o.optInt("ccolor",0xF2111111);
  radiusPct=(float)o.optDouble("radius",0);imagePath=o.optString("img","");
 }
 public static String listToJson(List<Layer> ls){JSONArray a=new JSONArray();
  for(Layer l:ls)a.put(l.toJson());return a.toString();}
 public static List<Layer> listFromJson(String s){List<Layer> out=new ArrayList<>();
  try{JSONArray a=new JSONArray(s);for(int i=0;i<a.length();i++){Layer l=new Layer();l.fromJson(a.optJSONObject(i));out.add(l);}}
  catch(Exception ignored){}return out;}
 public void clamp(){
  w=Math.max(.04f,Math.min(1.2f,w));h=Math.max(.02f,Math.min(1.2f,h));
  x=Math.max(-w*.6f,Math.min(1-w*.4f,x));y=Math.max(-h*.6f,Math.min(1-h*.4f,y));
  opacity=Math.max(.05f,Math.min(1f,opacity));sizePct=Math.max(1.5f,Math.min(16f,sizePct));
 }
 static final Map<Integer,Typeface> fontCache=new HashMap<>();
 public static Typeface typeface(Context ctx,int font){
  synchronized(fontCache){Typeface t=fontCache.get(font);if(t!=null)return t;
   try{
    if(ctx!=null&&font==0)t=ctx.getResources().getFont(R.font.notokhmer_bold);
    else if(ctx!=null&&font==1)t=ctx.getResources().getFont(R.font.notokhmer_medium);
    else if(ctx!=null&&font==2)t=ctx.getResources().getFont(R.font.siemreap);
   }catch(Exception ignored){}
   if(t==null)t=font==3?Typeface.DEFAULT_BOLD:font==5?Typeface.SERIF:font==6?Typeface.MONOSPACE
     :font==7?Typeface.create("casual",Typeface.NORMAL):Typeface.DEFAULT;
   fontCache.put(font,t);return t;}
 }
 static final Map<String,Bitmap> imgCache=new HashMap<>();
 public static Bitmap logoBitmap(String path){
  if(path==null||path.isEmpty())return null;
  synchronized(imgCache){Bitmap b=imgCache.get(path);if(b!=null&&!b.isRecycled())return b;
   try{BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;
    BitmapFactory.decodeFile(path,o);int ss=1;
    while(o.outWidth/ss>1024||o.outHeight/ss>1024)ss*=2;
    o.inJustDecodeBounds=false;o.inSampleSize=ss;
    b=BitmapFactory.decodeFile(path,o);
    if(b!=null){if(imgCache.size()>8)imgCache.clear();imgCache.put(path,b);}
    return b;
   }catch(Exception e){return null;}}
 }
 static int withAlpha(int c,float a){int al=Math.max(0,Math.min(255,Math.round(Color.alpha(c)*a)));
  return (al<<24)|(c&0x00FFFFFF);}
 /** Draw this layer into canvas of video pixel size W x H.
     subText: for SUB layer in export = current Khmer line; preview passes demo text.
     preview=true only changes blur cover to frosted approx (export blurs real video in GL). */
 public void draw(Context ctx,Canvas c,int W,int H,String subText,boolean preview){
  if(!visible)return;clamp();
  float lx=x*W,ly=y*H,lw=w*W,lh=h*H;
  int save=c.save();
  if(rot!=0)c.rotate(rot,lx+lw/2f,ly+lh/2f);
  if(type==COVER){
   Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
   int col=coverStyle==COVER_WHITE?0xF2FFFFFF:coverStyle==COVER_RED?0xF2E0283E
     :coverStyle==COVER_CUSTOM?coverColor:0xF2111111;
   if(coverStyle==COVER_BLUR&&preview)col=0xB3FFFFFF; // frosted approx; export = real GL blur
   if(coverStyle==COVER_BLUR&&!preview)col=0x26000000; // slight darken over GL blur
   p.setColor(withAlpha(col,opacity));
   float r=Math.max(0,Math.min(lh/2f,radiusPct/100f*lh));
   c.drawRoundRect(new RectF(lx,ly,lx+lw,ly+lh),r,r,p);
  }else if(type==LOGO){
   Bitmap b=logoBitmap(imagePath);
   if(b!=null){Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    p.setAlpha(Math.round(255*opacity));
    c.drawBitmap(b,null,new RectF(lx,ly,lx+lw,ly+lh),p);}
   else if(preview){Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setColor(0x66FFFFFF);
    c.drawRect(lx,ly,lx+lw,ly+lh,p);}
  }else{
   String txt=type==SUB?(subText==null?"":subText):text;
   if(txt!=null&&!txt.trim().isEmpty()){
    Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    p.setTypeface(typeface(ctx,font));
    float ts=Math.max(8,H*sizePct/100f);
    // wrap by measured width (Khmer often has no spaces); shrink to fit box height
    List<String> rows=new ArrayList<>();
    for(int pass=0;pass<5;pass++){p.setTextSize(ts);rows.clear();
     for(String para:txt.trim().split("\n")){String rest=para.trim();
      if(rest.isEmpty()){rows.add("");continue;}
      while(!rest.isEmpty()){int n=p.breakText(rest,true,lw*.96f,null);if(n<=0)n=1;
       int cut=n;if(n<rest.length()){int sp=rest.lastIndexOf(' ',n);if(sp>n*.55f)cut=sp;}
       rows.add(rest.substring(0,cut).trim());rest=rest.substring(cut).trim();}}
     if(rows.size()*ts*lineSpacing<=lh*1.15f||ts<=10)break;ts*=.85f;}
    p.setTextSize(ts);
    float lineH=ts*lineSpacing,blockH=rows.size()*lineH;
    float top=ly+Math.max(0,(lh-blockH)/2f);
    if(bgOpacity>0.01f){ // bg pill behind text block
     float maxRow=0;for(String r:rows)maxRow=Math.max(maxRow,p.measureText(r));
     float pad=ts*.35f;float bx=align==0?lx:align==2?lx+lw-maxRow-pad*2:lx+(lw-maxRow)/2f-pad;
     Paint bp=new Paint(Paint.ANTI_ALIAS_FLAG);
     bp.setColor(withAlpha(bgColor,bgOpacity*opacity));
     float r=Math.max(0,Math.min(lh/2f,radiusPct/100f*lh));
     c.drawRoundRect(new RectF(bx,top-pad*.5f,bx+maxRow+pad*2,top+blockH+pad*.5f),r,r,bp);}
    p.setTextAlign(align==0?Paint.Align.LEFT:align==2?Paint.Align.RIGHT:Paint.Align.CENTER);
    float tx=align==0?lx+lw*.02f:align==2?lx+lw*.98f:lx+lw/2f;
    float baseline=top+ts*.82f;
    for(String r:rows){
     if(shadow){p.setStyle(Paint.Style.FILL);p.setColor(withAlpha(Color.BLACK,opacity*.85f));
      p.clearShadowLayer();c.drawText(r,tx+ts*.045f,baseline+ts*.06f,p);}
     if(outlineW>0.01f){p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(Math.max(1,ts*outlineW/100f));
      p.setStrokeJoin(Paint.Join.ROUND);p.setColor(withAlpha(outlineColor,opacity));
      c.drawText(r,tx,baseline,p);}
     p.setStyle(Paint.Style.FILL);p.setColor(withAlpha(color,opacity));
     c.drawText(r,tx,baseline,p);
     baseline+=lineH;}
   }
  }
  c.restoreToCount(save);
 }
}
