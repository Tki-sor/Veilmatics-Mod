package io.github.tki_sor.veilmatics.client;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;

/// The grate is baked. Only stock and the support fingers actually taking
/// that stock to the next berth are redrawn; empty cold floors do not animate.
final class ReheatMotion{
    static final Identifier SHEET=Identifier.fromNamespaceAndPath("veilmatics","textures/block/forge_hammer.png");
    static final KineticSkin dark=KineticSkin.cut(0,0,4,4),face=KineticSkin.cut(4,0,8,4),clamp=KineticSkin.cut(8,0,12,4),hot=KineticSkin.cut(12,0,16,4);
    static long l(int a,int b){return (long)a<<32|(b&0xffffffffL);}
    static void render(PoseStack.Pose p,VertexConsumer out,HydroKinetics.State s){
        var a=s.gearWheels;
        for(int j=0;j+9<a.length;j+=10){var at=BlockPos.of(l(a[j+1],a[j+2]));var from=BlockPos.of(l(a[j+6],a[j+7]));
            var tick=(int)s.heatClock-a[j+9];double f=s.gearTurns>=0?Math.clamp((tick+s.gearTurns)/7.,0.,1.):1.;
            float x=(float)((from.getX()+(at.getX()-from.getX())*f)*16),z=(float)((from.getZ()+(at.getZ()-from.getZ())*f)*16);
            float level=(float)(from.getY()+(at.getY()-from.getY())*f);if(level>s.gear+.38f)continue;
            boolean ring=a[j]==2;int need=ring?8:4;float y=16*level-1.45f+(float)(f<1?1.92*Math.sin(Math.PI*f):0);
            if(f<1)for(int side=-1;side<=1;side+=2){float offset=side*2.85f;KineticSkin.box(p,out,s.lightCoords,s.eye,x-4.75f,y-1.1f,z+offset-.5f,x+4.75f,y-.3f,z+offset+.5f,face,dark);}
            var warm=a[j+3]>0&&(a[j+3]<need||s.heatClock<=l(a[j+4],a[j+5]));var outer=warm&&a[j+3]*2>=need?hot:face;var top=warm?clamp:dark;
            if(!ring){
                KineticSkin.box(p,out,s.lightCoords,s.eye,x-4.8f,y,z-.94f,x+4.8f,y+1.58f,z+.94f,outer,top);
                KineticSkin.box(p,out,s.lightCoords,s.eye,x-1.92f,y-.28f,z-1.56f,x+1.16f,y+1.94f,z+1.56f,outer,top);
            }else{float cx=x+8,cz=z+8;
                for(int d=-1;d<=1;d+=2){
                    KineticSkin.box(p,out,s.lightCoords,s.eye,cx+d*9.1f-.87f,y,cz-4.3f,cx+d*9.1f+.87f,y+1.9f,cz+4.3f,outer,top);
                    KineticSkin.box(p,out,s.lightCoords,s.eye,cx-4.3f,y,cz+d*9.1f-.87f,cx+4.3f,y+1.9f,cz+d*9.1f+.87f,outer,top);
                    for(int e=-1;e<=1;e+=2)for(int n=0;n<3;n++){float tx=cx+d*(5.24f+1.4f*n),tz=cz+e*(8.18f-1.35f*n);KineticSkin.box(p,out,s.lightCoords,s.eye,tx-1.17f,y,tz-1.06f,tx+1.17f,y+1.9f,tz+1.06f,outer,top);}
                }
            }
        }
    }
    private ReheatMotion(){}
}
