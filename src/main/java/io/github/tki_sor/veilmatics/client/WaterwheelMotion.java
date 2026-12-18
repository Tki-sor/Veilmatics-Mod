package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;

/// One shaft phase for the whole wheel, but only the arms, rims and scoops
/// actually installed in each cross section form its rotating silhouette.
final class WaterwheelMotion {
 static final Identifier SHEET=Identifier.fromNamespaceAndPath("veilmatics","textures/block/wheel_hall.png");
 private static final KineticSkin iron=KineticSkin.cut(0,0,4,4), timber=KineticSkin.cut(4,0,8,4),
  liner=KineticSkin.cut(8,0,12,4), copper=KineticSkin.cut(12,0,16,4), wear=KineticSkin.cut(0,4,4,8), seam=KineticSkin.cut(4,4,8,8);
 private static void box(PoseStack.Pose p,VertexConsumer v,int light,SolidView e,float a,float b,float c,float d,float f,float g,KineticSkin side,KineticSkin end){
  KineticSkin.box(p,v,light,e,a,b,c,d,f,g,side,end);
 }
 static void draw(PoseStack.Pose base,VertexConsumer v,HydroKinetics.State s){
  int[] a=s.gearWheels;int light=s.lightCoords;boolean az=s.engineAxis==Direction.Axis.Z;
  double spin=Math.IEEEremainder(s.gearTurns,1.)*360;int last=Integer.MIN_VALUE;
  for(int i=0;i+4<a.length;i+=5){
   int x=a[i]*16,y=a[i+1]*16,z=a[i+2]*16;Direction d=Direction.from3DDataValue(a[i+3]);int r=a[i+4]*16;
   var p=base.copy();p.translate(x,y,z);var eye=s.eye.relativeTo(x,y,z);
   if(az){p.rotateDegrees(Axis.YP,-90);eye=new SolidView(eye.z(),eye.y(),-eye.x());}
   if(last!=(az?z:x)&&a[i+1]<=s.gear){
    last=az?z:x;box(p,v,light,eye,-8,-1.4f,-1.4f,8,1.4f,1.4f,iron,wear);
   }
   double angle=spin+(d==Direction.UP?0:d==Direction.DOWN?180:(az?d==Direction.WEST:d==Direction.SOUTH)?90:-90);
   // Slice the rotating model by its current world height, never by where the installed bucket was at rest.
   double cos=Math.cos(Math.toRadians(angle)),ceiling=(s.gear-a[i+1])*16.+8;
   if(Math.min(0,cos*(r+5))>ceiling)continue;
   p.rotateDegrees(Axis.XP,(float)angle);eye=eye.pitched(angle);
   float reach=cos>0.0001?(float)Math.min(r-2,ceiling/cos):r-2;
   if(reach>1){
    box(p,v,light,eye,-3.8f,.25f,-.85f,-2.4f,reach,1.15f,iron,wear);
    box(p,v,light,eye,2.4f,.25f,-.85f,3.8f,reach,1.15f,iron,wear);
    if(!s.far&&reach>7)box(p,v,light,eye,-3.85f,reach*.55f,-1.13f,3.85f,reach*.55f+1.15f,1.22f,timber,copper);
   }
   if(cos*r>ceiling)continue;
   // An open scoop: replace a solid decorative paddle with an inclined
   // back, liner and two triangular-profile cheeks. The upper mouth stays open.
   box(p,v,light,eye,-5.65f,r-4,-4.8f,5.65f,r-2.8f,4.8f,timber,liner);
   box(p,v,light,eye,-5.65f,r-3,3.5f,5.65f,r+.2f,4.8f,liner,wear);
   box(p,v,light,eye,-5.65f,r-.1f,4.4f,5.65f,r+4,5.65f,timber,wear);
   for(int face=-1;face<=1;face+=2){
    float lo=face<0?-5.9f:4.9f;
    box(p,v,light,eye,lo,r-3.3f,-4.65f,lo+1,r-.75f,4.7f,iron,wear);
    box(p,v,light,eye,lo,r-.75f,-1.1f,lo+1,r+1.35f,4.9f,iron,wear);
    box(p,v,light,eye,lo,r+1.35f,2.1f,lo+1,r+3.8f,5.3f,iron,wear);
    if(s.close)box(p,v,light,eye,lo-.15f,r-2.8f,-1.2f,lo+1.15f,r-1.35f,.25f,copper,seam);
   }
  }
 }
 private WaterwheelMotion(){}
}
