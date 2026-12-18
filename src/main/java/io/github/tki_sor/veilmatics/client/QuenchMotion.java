package io.github.tki_sor.veilmatics.client;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.resources.Identifier;

/// A single cached list of connected wet sections, one actual lifting head.
final class QuenchMotion{
 static final Identifier SHEET=Identifier.fromNamespaceAndPath("veilmatics","textures/block/quench_workshop.png");
 static final KineticSkin water=KineticSkin.cut(4,12,8,16),cable=KineticSkin.cut(4,4,8,8),metal=KineticSkin.cut(8,8,12,12),hot=KineticSkin.cut(12,4,16,8);
 static void render(PoseStack.Pose p,VertexConsumer sink,HydroKinetics.State s){
  var a=s.gearWheels;if(a.length<5)return;int dy=-16*a[0],level=s.plateSheets;float surface=dy-5+6.48f*level/8f;
  if(level>0&&dy<16*s.gear+8){for(int i=2;i+2<a.length;i+=3){float x=a[i]*16,z=a[i+1]*16;int n=a[i+2];
   KineticSkin.box(p,sink,s.lightCoords,s.eye,x-((n&8)!=0?8:5.89f),surface-.12f,z-((n&1)!=0?8:5.89f),x+((n&2)!=0?8:5.89f),surface,z+((n&4)!=0?8:5.89f),water,water);
  }}
  if(s.hotCarriage&&16*s.gear+8>2)carriage(p,sink,s);
  int stock=Math.abs(s.plateGauge);float center=(float)(dy-2+(4-dy)*s.plateFlow);
  float cx=0,cz=0;if(stock==2)for(int i=2;i+2<a.length;i+=3)if((a[i+2]&16)!=0){cx+=a[i]*4;cz+=a[i+1]*4;}
  float top=Math.min(16*s.gear+8,5);
  if(a[0]==1&&dy+1<top)for(int side=-1;side<=1;side+=2){float x=side*6.45f;KineticSkin.box(p,sink,s.lightCoords,s.eye,x-.42f,dy+1,3.8f,x+.42f,top,4.6f,metal,cable);}
  // A wide sling is borne by the physical hook block but reaches the center
  // of its real four-cell basin; it does not shrink the ring to fit one cell.
  if(stock==2&&top>=4){KineticSkin.box(p,sink,s.lightCoords,s.eye,Math.min(0,cx)-.7f,3.6f,-.7f,Math.max(0,cx)+.7f,4.85f,.7f,metal,cable);
   KineticSkin.box(p,sink,s.lightCoords,s.eye,cx-.7f,3.6f,Math.min(0,cz)-.7f,cx+.7f,4.85f,Math.max(0,cz)+.7f,metal,cable);}
  if(top>center)KineticSkin.box(p,sink,s.lightCoords,s.eye,cx-.30f,center,cz-.36f,cx+.30f,top,cz+.36f,cable,metal);
  if(center>16*s.gear+8)return;
  float span=stock==2?9.45f:2.45f;
  KineticSkin.box(p,sink,s.lightCoords,s.eye,cx-span,center-1.3f,cz-.46f,cx+span,center,cz+.46f,cable,metal);
  if(stock==0)return;var k=s.plateGauge>0?hot:metal;
  if(stock==1){KineticSkin.box(p,sink,s.lightCoords,s.eye,-4.8f,center-2.1f,-.83f,4.8f,center-.66f,.83f,k,k);KineticSkin.box(p,sink,s.lightCoords,s.eye,-2,center-2.53f,-1.45f,1.2f,center-.3f,1.45f,k,k);}
  else {
   for(int d=-1;d<=1;d+=2){
    float x=cx+d*9.3f,z=cz+d*9.3f;
    KineticSkin.box(p,sink,s.lightCoords,s.eye,x-.60f,center-3.8f,cz-4.8f,x+.60f,center-2.2f,cz+4.8f,k,k);
    KineticSkin.box(p,sink,s.lightCoords,s.eye,cx-4.8f,center-3.8f,z-.60f,cx+4.8f,center-2.2f,z+.60f,k,k);
    KineticSkin.box(p,sink,s.lightCoords,s.eye,x-.37f,center-3.1f,cz-.37f,x+.37f,center-.77f,cz+.37f,cable,metal);
    for(int j=0;j<3;j++)for(int side=-1;side<=1;side+=2){float px=cx+d*(5.1f+j*1.5f),pz=cz+side*(8.5f-j*1.5f);
        KineticSkin.box(p,sink,s.lightCoords,s.eye,px-1.05f,center-3.8f,pz-1.0f,px+1.05f,center-2.2f,pz+1.0f,k,k);}
   }
  }
 }
 // The lifted ring travels edge-on so a wide forging can pass under a
 // one-cell rail. It is turned flat only at the open immersion basin.
 private static void carriage(PoseStack.Pose p,VertexConsumer z,HydroKinetics.State s){
  float x=s.carriageX,v=s.carriageZ;
  KineticSkin.box(p,z,s.lightCoords,s.eye,x-3.68f,-.7f,v-2.3f,x+3.68f,1.55f,v+2.3f,cable,metal);
  for(int e=-1;e<=1;e+=2){float a=x+e*2.8f;
   KineticSkin.box(p,z,s.lightCoords,s.eye,a-.46f,.8f,v-1.9f,a+.46f,3.22f,v+1.9f,metal,cable);
   KineticSkin.box(p,z,s.lightCoords,s.eye,a-.74f,1.6f,v-1.35f,a+.74f,2.9f,v+1.35f,cable,metal);
  }
  // Only two suspended jaws appear on the moving carriage; the immersion
  // hook stays at the pool, so its motion never follows a second phantom load.
  KineticSkin.box(p,z,s.lightCoords,s.eye,x-.42f,-4.9f,v-.47f,x+.42f,-.45f,v+.47f,cable,metal);
  for(int e=-1;e<=1;e+=2){float a=x+e*(s.carriageStock==0?2.1f:1.3f);KineticSkin.box(p,z,s.lightCoords,s.eye,a-.5f,-7.25f,v-.7f,a+.5f,-4.5f,v+.7f,metal,cable);}
  var sw=s.carriageStock>0?hot:metal;int k=Math.abs(s.carriageStock);if(k==0)return;
  if(k==1){KineticSkin.box(p,z,s.lightCoords,s.eye,x-4.7f,-8.1f,v-.65f,x+4.7f,-6.35f,v+.65f,sw,sw);KineticSkin.box(p,z,s.lightCoords,s.eye,x-1.8f,-8.65f,v-1.15f,x+1.2f,-6.05f,v+1.15f,sw,sw);}
  else{
   for(int e=-1;e<=1;e+=2){float a=x+e*5.15f;KineticSkin.box(p,z,s.lightCoords,s.eye,a-.65f,-14.9f,v-.66f,a+.65f,-8.55f,v+.66f,sw,sw);}
   KineticSkin.box(p,z,s.lightCoords,s.eye,x-4.9f,-8.85f,v-.66f,x+4.9f,-7.5f,v+.66f,sw,sw);
   KineticSkin.box(p,z,s.lightCoords,s.eye,x-4.9f,-15.9f,v-.66f,x+4.9f,-14.55f,v+.66f,sw,sw);
  }
 }
}
