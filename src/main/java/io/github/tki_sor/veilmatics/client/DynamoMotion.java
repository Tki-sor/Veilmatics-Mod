package io.github.tki_sor.veilmatics.client;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;

/// Only the shaft, its bolted rotor extensions and pole crowns turn.
/// Boxes are defined in their installed axes; fixed stator metal is baked.
final class DynamoMotion{
    static final Identifier SHEET=Identifier.fromNamespaceAndPath("veilmatics","textures/block/rotary_iron.png");
    static final KineticSkin iron=KineticSkin.cut(4,0,8,4),stripe=KineticSkin.cut(8,0,12,4),shine=KineticSkin.cut(12,0,16,4),
            copper=KineticSkin.cut(8,4,12,8),shadow=KineticSkin.cut(0,0,4,4);
    static int dim(Direction.Axis a){return switch(a){case X->0;case Y->1;case Z->2;};}
    static SolidView inverse(SolidView e,Direction.Axis axis,double deg){double a=Math.toRadians(deg),c=Math.cos(a),s=Math.sin(a);
        return switch(axis){case X->e.pitched(deg);case Y->new SolidView(c*e.x()-s*e.z(),e.y(),s*e.x()+c*e.z());case Z->new SolidView(c*e.x()+s*e.y(),c*e.y()-s*e.x(),e.z());};}
    // Shaft direction, radial direction and tangent form a world-aligned basis
    // before the installed rotor turns; avoid allocating per-vertex geometry.
    static void prism(PoseStack.Pose p,VertexConsumer o,HydroKinetics.State s,int axis,int ray,float offset,
                      float l0,float r0,float t0,float l1,float r1,float t1,KineticSkin light,KineticSkin wall){
        int other=3-axis-ray;float x0=axis==0?l0+offset:ray==0?r0:t0,y0=axis==1?l0+offset:ray==1?r0:t0,z0=axis==2?l0+offset:ray==2?r0:t0;
        float x1=axis==0?l1+offset:ray==0?r1:t1,y1=axis==1?l1+offset:ray==1?r1:t1,z1=axis==2?l1+offset:ray==2?r1:t1;
        KineticSkin.box(p,o,s.lightCoords,s.eye,x0,y0,z0,x1,y1,z1,light,wall);
    }
    static void draw(PoseStack.Pose p,VertexConsumer o,HydroKinetics.State s){
        int axis=dim(s.dynamoOut.getAxis()),regular=axis==0?1:0,sign=-s.dynamoOut.getAxisDirection().getStep();
        if(s.gear<0&&axis!=1)return;
        for(int n=0;n<=s.dynamoLength+1;n++){
            float offset=n*16*sign;if(axis==1&&offset>s.gear*16+8)continue;
            prism(p,o,s,axis,regular,offset,-8,-1.65f,-1.65f,8,1.65f,1.65f,shine,stripe);
            if(s.tailClaws&&n==s.dynamoLength+1){
                float a=sign*6.5f,b=sign*7.75f;
                for(int side:new int[]{-1,1}){float u=side*.65f,v=side*2.2f;
                    prism(p,o,s,axis,regular,offset,Math.min(a,b),Math.min(u,v),-1.95f,Math.max(a,b),Math.max(u,v),1.95f,copper,shine);}
            }
            if(n==0||n==s.dynamoLength+1)continue;
            prism(p,o,s,axis,regular,offset,-5,-3.1f,-2.45f,5,3.1f,2.45f,stripe,iron);
            prism(p,o,s,axis,regular,offset,-5,-2.45f,-3.1f,5,2.45f,3.1f,stripe,iron);
        }
        for(int i=0;i+2<s.gearWheels.length;i+=3){
            int n=s.gearWheels[i],r=s.gearWheels[i+2];if(n<1||n>s.dynamoLength||r<1||r>4)continue;
            int ray=dim(Direction.from3DDataValue(s.gearWheels[i+1]).getAxis());if(ray==axis)continue;
            float off=n*16*sign,R=(r-1)*16+5.8f;if(axis==1&&off>s.gear*16+8)continue;
            for(int dir:new int[]{-1,1}){
                float lo=dir<0?-R+2.5f:1.85f,hi=dir<0?-1.85f:R-2.5f;
                prism(p,o,s,axis,ray,off,-3.35f,lo,-1.65f,3.35f,hi,1.65f,stripe,iron);
                float face=dir*R;prism(p,o,s,axis,ray,off,-5,Math.min(face,face-dir*2.65f),-2.86f,5,Math.max(face,face-dir*2.65f),2.86f,shine,stripe);
                if(!s.far){prism(p,o,s,axis,ray,off,-3.9f,Math.min(face-dir*.7f,face-dir*1.5f),-2.95f,-3.05f,Math.max(face-dir*.7f,face-dir*1.5f),2.96f,copper,shadow);}
            }
        }
    }
    private DynamoMotion(){}
}
