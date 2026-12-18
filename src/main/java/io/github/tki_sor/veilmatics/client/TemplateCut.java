package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.LiquidMesh.*;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;

/// Mill the openings out of the stock, rather than painting black circles. Rows
/// are pre-joined into a few strips; two simultaneous holes cost at most 7 boxes.
final class TemplateCut {
    private record Strip(int x0,int x1,int z){}
    private static final Strip[][][] BANDS=new Strip[2][4][];
    static {
        for(int k=0;k<2;k++)for(int count=0;count<=3;count++){
            var bars=new java.util.ArrayList<Strip>();
            for(int z=0;z<5;z++){int start=-1;for(int x=0;x<=5;x++){
                boolean hole=x==1&&z==1&&count>=1 || x==(k==0?3:1)&&z==(k==0?1:3)&&count>=2 || k==1&&x==3&&z==3&&count>=3;
                if(x<5&&!hole){if(start<0)start=x;}
                else if(start>=0){bars.add(new Strip(start,x,z));start=-1;}
            }}BANDS[k][count]=bars.toArray(Strip[]::new);
        }
    }
    static void draw(VesselRenderer.State s,PoseStack pose,SubmitNodeCollector out){
        if(!s.quartet||s.recipe%4==3)return;
        int kind=s.recipe>=33?1:0,completed=Math.clamp((s.workPaid-2000)/(kind==0?2500:2000),0,kind==0?2:3);
        var stock=BANDS[kind][completed];pose.pushPose();pose.scale(1f/16,1f/16,1f/16);
        out.submitCustomGeometry(pose,RenderTypes.entitySolid(SPRITE),(m,v)->{
            int light=s.lightCoords;for(var strip:stock){float z=4.65f+strip.z*1.37f;
                volume(m,v,light,4.55f+1.42f*strip.x0,7.2f,z,4.55f+1.42f*strip.x1,7.88f,z+1.37f,0xff8c9b9c,0xff587076,0xff354b51);}
            if(completed==(kind==0?2:3))for(float x:new float[]{4.63f,11.10f})
                volume(m,v,light,x,7.88f,4.7f,x+.45f,8.13f,11.44f,0xffbf986e,0xff815d43,0xff503a31);
        });pose.popPose();
    }
    private TemplateCut(){}
}
