package io.github.tki_sor.veilmatics.client;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;

/// Every rod terminates on its own straight slide; adjacent cylinders on the
/// same crankpin share the physical point even when their banks face apart.
final class PistonEngineMotion{
    static final Identifier SHEET=Identifier.fromNamespaceAndPath("veilmatics","textures/block/gear_train.png");
    static final KineticSkin steel=KineticSkin.cut(4,4,8,8),edge=KineticSkin.cut(0,4,4,8),bronze=KineticSkin.cut(12,4,16,8),joint=KineticSkin.cut(8,4,12,8);
    private static void rod(PoseStack.Pose base,VertexConsumer sink,int light,SolidView eye,double x0,double y0,double z0,double x1,double y1,double z1,float w,float h,KineticSkin metal,KineticSkin rim){
        double dx=x1-x0,dy=y1-y0,dz=z1-z0,flat=Math.hypot(dx,dz);float len=(float)Math.hypot(flat,dy);if(len<=.01f)return;
        double yaw=Math.atan2(dx,dz),pitch=-Math.atan2(dy,flat);var p=base.copy();p.translate((float)x0,(float)y0,(float)z0);
        p.rotateDegrees(Axis.YP,(float)Math.toDegrees(yaw));p.rotateDegrees(Axis.XP,(float)Math.toDegrees(pitch));
        var e=eye.relativeTo(x0,y0,z0);double c=Math.cos(yaw),s=Math.sin(yaw);
        e=new SolidView(c*e.x()-s*e.z(),e.y(),s*e.x()+c*e.z()).pitched(Math.toDegrees(pitch));
        KineticSkin.box(p,sink,light,e,-w,-h,0,w,h,len,metal,rim);
    }
    static void draw(PoseStack.Pose p,VertexConsumer v,HydroKinetics.State s){
        var geo=s.gearWheels;int light=s.lightCoords;var eye=s.eye;
        var a=Direction.fromAxisAndDirection(s.engineAxis,Direction.AxisDirection.POSITIVE);
        var zero=s.engineAxis==Direction.Axis.Y?Direction.NORTH:Direction.UP;
        int ax=a.getStepX(),ay=a.getStepY(),az=a.getStepZ(),zx=zero.getStepX(),zy=zero.getStepY(),zz=zero.getStepZ();
        int tx=ay*zz-az*zy,ty=az*zx-ax*zz,tz=ax*zy-ay*zx;
        int oldX=Integer.MIN_VALUE,oldY=oldX,oldZ=oldX;
        for(int i=0;i+5<geo.length;i+=6){
            int x=geo[i]*16,y=geo[i+1]*16,z=geo[i+2]*16;var r=Direction.from3DDataValue(geo[i+3]);int span=geo[i+4],quarter=geo[i+5];
            int rx=r.getStepX(),ry=r.getStepY(),rz=r.getStepZ();if(geo[i+1]>s.gear||geo[i+1]+span*ry>s.gear)continue;
            double phi=(s.gearTurns+quarter*.25)*Math.TAU,co=4*Math.cos(phi),si=4*Math.sin(phi);
            double dx=co*zx+si*tx,dy=co*zy+si*ty,dz=co*zz+si*tz;
            double parallel=dx*rx+dy*ry+dz*rz,rodLength=span*16.-8,slide=parallel+Math.sqrt(rodLength*rodLength-Math.max(0,16-parallel*parallel));
            if(oldX!=x||oldY!=y||oldZ!=z){
                oldX=x;oldY=y;oldZ=z;
                rod(p,v,light,eye,x-8*ax,y-8*ay,z-8*az,x+8*ax,y+8*ay,z+8*az,1.15f,1.15f,steel,edge);
                for(int h:new int[]{-2,2})rod(p,v,light,eye,x+h*ax-.8*dx,y+h*ay-.8*dy,z+h*az-.8*dz,x+h*ax+dx,y+h*ay+dy,z+h*az+dz,1.28f,1.03f,bronze,joint);
                rod(p,v,light,eye,x+dx-2*ax,y+dy-2*ay,z+dz-2*az,x+dx+2*ax,y+dy+2*ay,z+dz+2*az,1f,1f,steel,edge);
            }
            rod(p,v,light,eye,x+dx,y+dy,z+dz,x+rx*slide,y+ry*slide,z+rz*slide,.75f,.6f,steel,edge);
            rod(p,v,light,eye,x+rx*slide,y+ry*slide,z+rz*slide,x+rx*(slide+5),y+ry*(slide+5),z+rz*(slide+5),.70f,.70f,steel,edge);
            if(!s.far)rod(p,v,light,eye,x+rx*slide-1.7*ax,y+ry*slide-1.7*ay,z+rz*slide-1.7*az,x+rx*slide+1.7*ax,y+ry*slide+1.7*ay,z+rz*slide+1.7*az,1.14f,1.14f,bronze,joint);
        }
    }
    private PistonEngineMotion(){}
}
