package com.npro.zhkhdub;
import android.content.Context;import android.graphics.*;import android.view.*;
import java.util.*;

/** Smooth live-preview editor surface over the video.
    Touch updates layer fields + invalidate() only — NO layout rebuild, no prefs
    write during move (saved on finger-up), so drag/pinch stays 60fps.
    Snap to center/edges/other layers with guides; corner handles resize,
    top handle rotates, two fingers pinch-scale + rotate. */
public class EditorView extends View {
 public interface Host{
  void onSelect(int idx);void onChanged(boolean commit);void onDoubleTap(int idx);void onLongPress(int idx);default void onEmptyTap(){}
 }
 public List<Layer> layers=new ArrayList<>();
 public int selected=-1;public boolean safeZone=false;
 public String subDemo="";Host host;
 final Paint selPaint=new Paint(Paint.ANTI_ALIAS_FLAG),guidePaint=new Paint(Paint.ANTI_ALIAS_FLAG),
  handlePaint=new Paint(Paint.ANTI_ALIAS_FLAG),safePaint=new Paint(Paint.ANTI_ALIAS_FLAG);
 float guideX=-1,guideY=-1;
 static final int M_NONE=0,M_DRAG=1,M_RESIZE=2,M_ROTATE=3,M_PINCH=4;
 int mode=M_NONE,handleCorner=-1;
 float downX,downY,startLX,startLY,startLW,startLH,startRot,startSize;
 float pinchDist0,pinchAng0;long downAt,lastTapAt;boolean moved,longFired;
 final Runnable longPress=()->{if(!moved&&selected>=0){longFired=true;if(host!=null)host.onLongPress(selected);}};
 public EditorView(Context c){super(c);setWillNotDraw(false);
  selPaint.setStyle(Paint.Style.STROKE);selPaint.setColor(0xFFFF3B53);selPaint.setStrokeWidth(dp(2));
  guidePaint.setStyle(Paint.Style.STROKE);guidePaint.setColor(0xFF4DD0E1);guidePaint.setStrokeWidth(dp(1.5f));
  handlePaint.setStyle(Paint.Style.FILL);handlePaint.setColor(0xFFFF3B53);
  safePaint.setStyle(Paint.Style.STROKE);safePaint.setColor(0x88FFFFFF);safePaint.setStrokeWidth(dp(1));
  setLayerType(View.LAYER_TYPE_HARDWARE,null);
 }
 float dp(float v){return v*getResources().getDisplayMetrics().density;}
 public void setLayers(List<Layer> ls,int sel,String demo){layers=ls;selected=sel;subDemo=demo;invalidate();}
 protected void onDraw(Canvas c){
  int W=getWidth(),H=getHeight();if(W<=0||H<=0)return;
  for(Layer l:layers)l.draw(getContext(),c,W,H,l.type==Layer.SUB?subDemo:null,true);
  if(safeZone){ // 5% title-safe + center cross
   c.drawRect(W*.05f,H*.05f,W*.95f,H*.95f,safePaint);
   c.drawLine(W/2f,H*.05f,W/2f,H*.95f,safePaint);
   c.drawLine(W*.05f,H/2f,W*.95f,H/2f,safePaint);}
  if(guideX>=0)c.drawLine(guideX*W,0,guideX*W,H,guidePaint);
  if(guideY>=0)c.drawLine(0,guideY*H,W,guideY*H,guidePaint);
  if(selected>=0&&selected<layers.size()){
   Layer l=layers.get(selected);if(!l.visible)return;
   float lx=l.x*W,ly=l.y*H,lw=l.w*W,lh=l.h*H;
   int save=c.save();if(l.rot!=0)c.rotate(l.rot,lx+lw/2f,ly+lh/2f);
   c.drawRect(lx,ly,lx+lw,ly+lh,selPaint);
   float hs=dp(9);
   float[][] corners={{lx,ly},{lx+lw,ly},{lx,ly+lh},{lx+lw,ly+lh}};
   for(float[] p:corners){c.drawCircle(p[0],p[1],hs,handlePaint);
    Paint wht=new Paint(Paint.ANTI_ALIAS_FLAG);wht.setStyle(Paint.Style.STROKE);wht.setColor(Color.WHITE);wht.setStrokeWidth(dp(2));
    c.drawCircle(p[0],p[1],hs,wht);}
   // rotate handle above top-center
   float rx=lx+lw/2f,ry=ly-dp(30);
   c.drawLine(rx,ly,rx,ry,selPaint);c.drawCircle(rx,ry,hs+dp(2),handlePaint);
   Paint tp=new Paint(Paint.ANTI_ALIAS_FLAG);tp.setColor(Color.WHITE);tp.setTextSize(dp(13));
   tp.setTextAlign(Paint.Align.CENTER);c.drawText("↻",rx,ry+dp(4.5f),tp);
   if(l.locked){tp.setTextSize(dp(14));c.drawText("🔒",lx+dp(12),ly+dp(16),tp);}
   c.restoreToCount(save);
  }
 }
 // point in layer-local normalized coords (rotation undone), null if outside
 float[] local(Layer l,float px,float py){
  int W=getWidth(),H=getHeight();
  float cx=(l.x+l.w/2f)*W,cy=(l.y+l.h/2f)*H;
  double a=Math.toRadians(-l.rot);float dx=px-cx,dy=py-cy;
  float rx=(float)(dx*Math.cos(a)-dy*Math.sin(a)),ry=(float)(dx*Math.sin(a)+dy*Math.cos(a));
  return new float[]{cx+rx,cy+ry};
 }
 boolean inside(Layer l,float px,float py,float padPx){
  int W=getWidth(),H=getHeight();float[] p=local(l,px,py);
  return p[0]>=l.x*W-padPx&&p[0]<=(l.x+l.w)*W+padPx&&p[1]>=l.y*H-padPx&&p[1]<=(l.y+l.h)*H+padPx;
 }
 int hitHandle(Layer l,float px,float py){
  int W=getWidth(),H=getHeight();float[] p=local(l,px,py);
  float lx=l.x*W,ly=l.y*H,lw=l.w*W,lh=l.h*H,hs=dp(20);
  float[][] corners={{lx,ly},{lx+lw,ly},{lx,ly+lh},{lx+lw,ly+lh}};
  for(int i=0;i<4;i++)if(Math.hypot(p[0]-corners[i][0],p[1]-corners[i][1])<hs)return i;
  if(Math.hypot(p[0]-(lx+lw/2f),p[1]-(ly-dp(30)))<hs+dp(4))return 9; // rotate
  return -1;
 }
 float snap(float v,float[] targets,float thresh,float[] guide){
  for(float t:targets)if(Math.abs(v-t)<thresh){guide[0]=t;return t;}
  guide[0]=-1;return v;
 }
 void applySnap(Layer l){
  guideX=-1;guideY=-1;float th=.012f;float[] g=new float[1];
  List<Float> tx=new ArrayList<>(),ty=new ArrayList<>();
  tx.add(0f);tx.add(.5f-l.w/2f);tx.add(1f-l.w);tx.add(.05f);tx.add(.95f-l.w);
  ty.add(0f);ty.add(.5f-l.h/2f);ty.add(1f-l.h);ty.add(.05f);ty.add(.95f-l.h);
  for(Layer o:layers){if(o==l||!o.visible)continue;
   tx.add(o.x);tx.add(o.x+o.w-l.w);tx.add(o.x+o.w/2f-l.w/2f);
   ty.add(o.y);ty.add(o.y+o.h-l.h);ty.add(o.y+o.h/2f-l.h/2f);}
  float[] ax=new float[tx.size()],ay=new float[ty.size()];
  for(int i=0;i<tx.size();i++)ax[i]=tx.get(i);for(int i=0;i<ty.size();i++)ay[i]=ty.get(i);
  l.x=snap(l.x,ax,th,g);if(g[0]>=0)guideX=g[0]+(Math.abs(g[0]+l.w/2f-.5f)<.001?l.w/2f:0);
  l.y=snap(l.y,ay,th,g);if(g[0]>=0)guideY=g[0]+(Math.abs(g[0]+l.h/2f-.5f)<.001?l.h/2f:0);
 }
 public boolean onTouchEvent(MotionEvent ev){
  int W=getWidth(),H=getHeight();if(W<=0||H<=0)return true;
  switch(ev.getActionMasked()){
   case MotionEvent.ACTION_DOWN:{
    getParent().requestDisallowInterceptTouchEvent(true);
    downX=ev.getX();downY=ev.getY();downAt=System.currentTimeMillis();
    moved=false;longFired=false;mode=M_NONE;handleCorner=-1;
    if(selected>=0&&selected<layers.size()){
     Layer l=layers.get(selected);
     if(l.visible&&!l.locked){int hc=hitHandle(l,downX,downY);
      if(hc>=0){handleCorner=hc;mode=hc==9?M_ROTATE:M_RESIZE;startOf(l);invalidate();return true;}}}
    int hit=-1;
    for(int i=layers.size()-1;i>=0;i--){Layer l=layers.get(i);
     if(l.visible&&inside(l,downX,downY,dp(6))){hit=i;break;}}
    if(hit!=selected){selected=hit;if(host!=null)host.onSelect(hit);}
    if(hit>=0&&!layers.get(hit).locked){mode=M_DRAG;startOf(layers.get(hit));}
    postDelayed(longPress,550);invalidate();return true;}
   case MotionEvent.ACTION_POINTER_DOWN:{
    removeCallbacks(longPress);
    if(selected>=0&&selected<layers.size()&&!layers.get(selected).locked&&ev.getPointerCount()>=2){
     mode=M_PINCH;moved=true;Layer l=layers.get(selected);startOf(l);
     pinchDist0=(float)Math.hypot(ev.getX(0)-ev.getX(1),ev.getY(0)-ev.getY(1));
     pinchAng0=(float)Math.toDegrees(Math.atan2(ev.getY(1)-ev.getY(0),ev.getX(1)-ev.getX(0)));}
    return true;}
   case MotionEvent.ACTION_MOVE:{
    if(selected<0||selected>=layers.size())return true;
    Layer l=layers.get(selected);if(l.locked)return true;
    if(mode==M_PINCH&&ev.getPointerCount()>=2&&pinchDist0>0){
     float d=(float)Math.hypot(ev.getX(0)-ev.getX(1),ev.getY(0)-ev.getY(1));
     float scale=Math.max(.3f,Math.min(3.5f,d/pinchDist0));
     float ang=(float)Math.toDegrees(Math.atan2(ev.getY(1)-ev.getY(0),ev.getX(1)-ev.getX(0)));
     float cx=startLX+startLW/2f,cy=startLY+startLH/2f;
     l.w=startLW*scale;l.h=startLH*scale;l.x=cx-l.w/2f;l.y=cy-l.h/2f;
     l.rot=startRot+(ang-pinchAng0);
     if(l.type!=Layer.COVER&&l.type!=Layer.LOGO)l.sizePct=Math.max(1.5f,Math.min(16f,startSize*scale));
     l.clamp();invalidate();return true;}
    float dx=ev.getX()-downX,dy=ev.getY()-downY;
    if(Math.hypot(dx,dy)>dp(6)){if(!moved){moved=true;removeCallbacks(longPress);}}
    if(!moved)return true;
    if(mode==M_DRAG){l.x=startLX+dx/W;l.y=startLY+dy/H;applySnap(l);l.clamp();}
    else if(mode==M_RESIZE){
     float[] p=local(l,ev.getX(),ev.getY());
     float nx=p[0]/W,ny=p[1]/H;
     if(handleCorner==3){l.w=nx-l.x;l.h=ny-l.y;}
     else if(handleCorner==2){l.w=(startLX+startLW)-nx;l.x=nx;l.h=ny-l.y;}
     else if(handleCorner==1){l.w=nx-l.x;l.h=(startLY+startLH)-ny;l.y=ny;}
     else if(handleCorner==0){l.w=(startLX+startLW)-nx;l.x=nx;l.h=(startLY+startLH)-ny;l.y=ny;}
     if(l.type!=Layer.COVER&&l.type!=Layer.LOGO&&startLH>0)
      l.sizePct=Math.max(1.5f,Math.min(16f,startSize*l.h/startLH));
     l.clamp();}
    else if(mode==M_ROTATE){
     float cx=(l.x+l.w/2f)*W,cy=(l.y+l.h/2f)*H;
     double ang=Math.toDegrees(Math.atan2(ev.getY()-cy,ev.getX()-cx));
     l.rot=(float)(ang+90);
     // snap rotation to 0/45/90...
     float snapped=Math.round(l.rot/45f)*45f;
     if(Math.abs(l.rot-snapped)<4)l.rot=snapped;
     while(l.rot>180)l.rot-=360;while(l.rot<-180)l.rot+=360;}
    invalidate();return true;}
   case MotionEvent.ACTION_POINTER_UP:{
    if(mode==M_PINCH){mode=M_NONE;commit();}return true;}
   case MotionEvent.ACTION_UP:case MotionEvent.ACTION_CANCEL:{
    removeCallbacks(longPress);guideX=-1;guideY=-1;
    boolean wasMode=mode!=M_NONE;mode=M_NONE;
    if(ev.getActionMasked()==MotionEvent.ACTION_UP&&!moved&&!longFired&&selected<0){if(host!=null)host.onEmptyTap();}
    if(ev.getActionMasked()==MotionEvent.ACTION_UP&&!moved&&!longFired&&selected>=0){
     long now=System.currentTimeMillis();
     if(now-lastTapAt<350){lastTapAt=0;if(host!=null)host.onDoubleTap(selected);}
     else lastTapAt=now;}
    if(wasMode&&moved)commit();else invalidate();
    getParent().requestDisallowInterceptTouchEvent(false);
    return true;}
  }
  return true;
 }
 void startOf(Layer l){startLX=l.x;startLY=l.y;startLW=l.w;startLH=l.h;startRot=l.rot;startSize=l.sizePct;}
 void commit(){invalidate();if(host!=null)host.onChanged(true);}
}
