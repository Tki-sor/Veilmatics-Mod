package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.simulation.InertiaRotor;
import net.minecraft.resources.Identifier;
import static io.github.tki_sor.veilmatics.client.KineticSkin.box;
import static io.github.tki_sor.veilmatics.client.KineticSkin.cut;

/// The perimeter isn't a circle painted around a guessed bounding box. Only
/// the rim sectors the player fitted rotate, on their actual floor and radius.
final class InertiaWorks {
    static final Identifier SHEET=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"textures/block/inertia_wheel.png");
    private static final KineticSkin COPPER=cut(12,0,16,4), IRON=cut(4,4,8,8), METAL=cut(8,0,12,4), AXLE=cut(4,8,8,12);
    static void draw(PoseStack.Pose pose,VertexConsumer sink,HydroKinetics.State s){
        var shape=s.inertia;var eye=s.eye;int light=s.lightCoords;
        for(int i=0;i<shape.size();i++){
            int w=shape.tile(i),cx=InertiaRotor.x(w),cy=InertiaRotor.y(w),cz=InertiaRotor.z(w);
            float x=cx*16,y=cy*16,z=cz*16;
            if(y>16*s.gear)continue;
            int mask=shape.joins(i);
            if(mask!=0){
                float lo=(mask&1)!=0?8:1.6f,hi=(mask&2)!=0?8:1.6f;
                if((mask&3)!=0)box(pose,sink,light,eye,x-lo,y-1.65f,z-1.45f,x+hi,y+1.65f,z+1.45f,METAL,AXLE);
                lo=(mask&4)!=0?8:1.6f;hi=(mask&8)!=0?8:1.6f;
                if((mask&12)!=0)box(pose,sink,light,eye,x-1.45f,y-1.6f,z-lo,x+1.45f,y+1.6f,z+hi,METAL,AXLE);
                // The center isn't represented by a moving voxel. Meet its shaft at the actual hub.
                if(Math.abs(cx)+Math.abs(cz)==1){
                    float hx=x/2,hz=z/2;
                    box(pose,sink,light,eye,Math.min(0,hx)-1.4f,y-1.55f,Math.min(0,hz)-1.4f,Math.max(0,hx)+1.4f,y+1.55f,Math.max(0,hz)+1.4f,METAL,AXLE);
                }
            }
            if(InertiaRotor.mass(w)==InertiaRotor.RIM){
                // A cast sector bridges the tangential part of the wheel. Its copper
                // keeper is narrow: metal mass, not an emissive disc, dominates.
                double angle=Math.atan2(cx,cz),co=Math.cos(angle),si=Math.sin(angle);
                var p=pose.copy();p.translate(x,y,z);p.rotateDegrees(Axis.YP,(float)Math.toDegrees(angle));
                double dx=eye.x()-x,dz=eye.z()-z;var local=new SolidView(co*dx-si*dz,eye.y()-y,si*dx+co*dz);
                box(p,sink,light,local,-7.6f,-2.8f,-2.9f,7.6f,2.8f,2.8f,METAL,IRON);
                if(!s.far){
                    box(p,sink,light,local,-6.6f,-3.1f,2.75f,6.6f,1.55f,3.8f,IRON,IRON);
                    box(p,sink,light,local,-.85f,2.78f,-2.6f,.85f,3.1f,2.65f,COPPER,IRON);
                }
            }else if(s.close)box(pose,sink,light,eye,x-1.85f,y+1.52f,z-1.85f,x+1.85f,y+2.1f,z+1.85f,AXLE,COPPER);
        }
    }
    private InertiaWorks(){}
}
