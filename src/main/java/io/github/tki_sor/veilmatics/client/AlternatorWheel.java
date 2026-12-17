package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

/// Four insulated armature slots and one copper witness stripe. The iron
/// return, outboard bearings, copper field coils and skids stay baked.
final class AlternatorWheel {
    private AlternatorWheel() {}
    static void draw(PoseStack.Pose fixed,VertexConsumer out,HydroKinetics.State s){
        int light=s.lightCoords;
        for(int i=1;i<=s.gear;i++){
            float z=i*16;var rim=fixed.copy();
            rim.rotateDegrees(Axis.ZP,360*s.turns);
            double angle=s.turns*2*Math.PI, sin=Math.sin(angle),cos=Math.cos(angle);
            double x=cos*s.eye.x()+sin*s.eye.y(), y=cos*s.eye.y()-sin*s.eye.x();
            for(int n=0;n<4;n++){
                var eye=new SolidView(x,y,s.eye.z());
                LiquidMesh.solid(eye,rim,out,light,-1.46f,2.1f,z-3.52f,1.46f,4.22f,z+3.52f,
                        0xFF829C9D,0xFF466270,0xFF273D4E);
                LiquidMesh.solid(eye,rim,out,light,-1.02f,3.98f,z-3.45f,1.02f,4.63f,z+3.46f,
                        n==0?0xFFEDB879:0xFFA9A58A,n==0?0xFFB5774C:0xFF58717B,0xFF354B54);
                if(s.close)LiquidMesh.solid(eye,rim,out,light,-.29f,4.55f,z-2.60f,.29f,4.73f,z+2.60f,
                        0xFFE0AB6B,0xFF975E40,0xFF473730);
                rim.rotateDegrees(Axis.ZP,90);double tmp=x;x=y;y=-tmp;
            }
        }
    }
}
