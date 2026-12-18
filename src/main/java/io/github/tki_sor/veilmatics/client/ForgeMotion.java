package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.*;
import net.minecraft.resources.Identifier;

/// The moving crosshead is assembled from the very cells hung by the player.
/// Only the real paid stroke changes their position; a finished cold forging has no glow.
final class ForgeMotion {
    static final Identifier SHEET=Identifier.fromNamespaceAndPath("veilmatics","textures/block/forge_hammer.png");
    static final KineticSkin iron=KineticSkin.cut(0,0,4,4),face=KineticSkin.cut(4,0,8,4),pin=KineticSkin.cut(8,0,12,4),hot=KineticSkin.cut(12,0,16,4);
    static void draw(PoseStack.Pose p,VertexConsumer v,HydroKinetics.State s){
        int[] a=s.gearWheels;if(a.length<5)return;
        float bottom=-(a[0]+2)*16, up=(float)Math.clamp(s.plateFlow,0.,1.);
        float height=-(1-up)*a[0]*16;
        int light=s.lightCoords;var view=s.eye;
        if(s.gear>=-1){
            float end=Math.min(16*s.gear+8,-2);float lo=-12+height;
            if(end>lo)KineticSkin.box(p,v,light,view,-.55f,lo,-.55f,.55f,end,.55f,iron,face);
        }
        for(int i=2;i+2<a.length;i+=4){
            float x=a[i]*16,y=a[i+1]*16+height,z=a[i+2]*16;
            if(y>16*s.gear+7)continue;
            // Each block keeps its well and latch. Flat inverted joints join the
            // adjacent weights, leaving individual keys legible at close range.
            KineticSkin.box(p,v,light,view,x-6.5f,y-5.4f,z-6.5f,x+6.5f,y+3.7f,z+6.5f,iron,face);
            KineticSkin.box(p,v,light,view,x-6.75f,y-7,z-6.75f,x+6.75f,y-5.4f,z+6.75f,face,iron);
            KineticSkin.box(p,v,light,view,x-5.55f,y+3.7f,z-5.55f,x+5.55f,y+5.13f,z+5.55f,iron,face);
            if(i==2||!s.far)KineticSkin.box(p,v,light,view,x-1.7f,y+5,z-1.7f,x+1.7f,y+6.75f,z+1.7f,pin,iron);
            for(int axis=0;axis<2;axis++){
                if((a[i+3]&(1<<axis))==0)continue;int dx=1-axis,dz=axis;
                float ox=x+dx*8,oz=z+dz*8;
                KineticSkin.box(p,v,light,view,ox-2.0f,y+.5f,oz-2f,ox+2f,y+3f,oz+2f,iron,pin);
            }
        }
        ropes(p,v,s,height,up);
        if(s.plateGauge==0||bottom>16*s.gear+7)return;
        float y=bottom+6.9f;var metal=s.plateGauge>0?hot:face;
        if(Math.abs(s.plateGauge)==1) {
            KineticSkin.box(p,v,light,view,-5.8f,y,-1.2f,5.8f,y+1.45f,1.2f,metal,metal);
            KineticSkin.box(p,v,light,view,-2.7f,y,-2.05f,1.7f,y+2.4f,2.05f,metal,metal);
        }else{
            KineticSkin.box(p,v,light,view,-3.9f,y,-3.9f,3.9f,y+1.6f,-2.3f,metal,metal);
            KineticSkin.box(p,v,light,view,-3.9f,y,2.3f,3.9f,y+1.6f,3.9f,metal,metal);
            KineticSkin.box(p,v,light,view,-3.9f,y,-2.3f,-2.3f,y+1.6f,2.3f,metal,metal);
            KineticSkin.box(p,v,light,view,2.3f,y,-2.3f,3.9f,y+1.6f,2.3f,metal,metal);
        }
    }
    private static void ropes(PoseStack.Pose p,VertexConsumer v,HydroKinetics.State s,float dy,float up){
        int[] rr=s.rigging;if(rr.length<4)return;int light=s.lightCoords;var eye=s.eye;
        // The cable stays in the steel groove on each real roof beam until an
        // actual return block lifts it over the edge. Empty spans have no rope.
        int[] course=s.ropePath;float crown=5.73f;boolean topVisible=16*s.gear+7>=crown;
        if(topVisible)for(int j=2;j+1<course.length;j+=2){
            float x0=course[j-2]*16,z0=course[j-1]*16,x1=course[j]*16,z1=course[j+1]*16;
            KineticSkin.box(p,v,light,eye,Math.min(x0,x1)-.5f,crown-.49f,Math.min(z0,z1)-.5f,Math.max(x0,x1)+.5f,crown+.49f,Math.max(z0,z1)+.5f,iron,face);
            if(!s.far&&j+2<course.length)KineticSkin.box(p,v,light,eye,x1-1.48f,crown-.67f,z1-1.48f,x1+1.48f,crown+.63f,z1+1.48f,pin,iron);
        }
        for(int i=0;i+3<rr.length;i+=4){
            float x=16*rr[i],y=16*rr[i+1],z=16*rr[i+2];if(rr[i+1]>s.gear+2)continue;
            var f=net.minecraft.core.Direction.from3DDataValue(rr[i+3]);float fx=f.getStepX(),fz=f.getStepZ();
            if(topVisible){
                float upper=Math.min(y-1.9f,16*s.gear+7);
                if(upper>crown)KineticSkin.box(p,v,light,eye,x-.47f,crown,z-.47f,x+.47f,upper,z+.47f,face,iron);
            }
            if(i==0){
                // A brass pin is embedded in the drum head. It follows the paid
                // hammer position rather than a world clock; a stopped winch stays still.
                double angle=up*Math.max(1,(rr.length-4)/2)*Math.PI*2;
                float across=(float)(2.6*Math.cos(angle)),vertical=(float)(2.6*Math.sin(angle));
                float bx=x+fx*5.95f+fz*across,bz=z+fz*5.95f-fx*across;
                KineticSkin.box(p,v,light,eye,bx-.67f,y+vertical-.67f,bz-.67f,bx+.67f,y+vertical+.67f,bz+.67f,pin,face);
                continue;
            }
            float bx=x+fx*8.65f,bz=z+fz*8.65f,low=y-30+dy,top=y-1.9f;
            float ceiling=16*s.gear+7;if(low>ceiling)continue;float hi=Math.min(ceiling,top);
            if(ceiling>=top)KineticSkin.box(p,v,light,eye,Math.min(x,bx)-.46f,top-.46f,Math.min(z,bz)-.46f,Math.max(x,bx)+.46f,top+.46f,Math.max(z,bz)+.46f,face,iron);
            for(int side=-1;side<=1;side+=2){float xx=bx+fz*side*1.9f,zz=bz-fx*side*1.9f;
                if(hi>low)KineticSkin.box(p,v,light,eye,xx-.40f,low,zz-.40f,xx+.40f,hi,zz+.40f,face,iron);}
            KineticSkin.box(p,v,light,eye,bx-2.9f,low-2.4f,bz-2.9f,bx+2.9f,low+.28f,bz+2.9f,iron,pin);
            float ax=x+fx*6.1f,az=z+fz*6.1f;KineticSkin.box(p,v,light,eye,Math.min(ax,bx)-.57f,low-2.2f,Math.min(az,bz)-.57f,Math.max(ax,bx)+.57f,low-.4f,Math.max(az,bz)+.57f,pin,face);
        }
    }
    private ForgeMotion(){}
}
