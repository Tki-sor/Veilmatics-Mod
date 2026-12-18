package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.BELT;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.ROLL_STAND;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.server.RollStandBlock;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import java.util.WeakHashMap;

/// Only real straight conveyor beds connect a roughing stand to its finishing stand.
/// One upstream renderer owns both foundation beams; open aisles never acquire a span.
final class RollLineFrame {
    private RollLineFrame() {}
    private record Scan(long at, int distance) {}
    private static final WeakHashMap<RollStandBlock.Spindle,Scan> LINKS=new WeakHashMap<>();

    static int ahead(RollStandBlock.Spindle drive,long now) {
        var s=drive.getBlockState();var world=drive.getLevel();
        if(world==null||!s.is(ROLL_STAND.get())||s.getValue(RollStandBlock.FINISH))return 0;
        var old=LINKS.get(drive);if(old!=null&&now>=old.at()&&now-old.at()<12)return old.distance();
        int result=0;var p=drive.getBlockPos();var out=s.getValue(RollStandBlock.FACING);
        for(int n=1;n<=6;n++){
            var q=p.relative(out,n);if(!ChunkView.loaded(world,q))break;
            var b=world.getBlockState(q.below());if(!b.is(BELT.get())||b.getValue(TransportBlock.SLOPE)!=TransportBlock.Slope.FLAT||TransportBlock.output(b)!=out)break;
            var arch=world.getBlockState(q);
            if(arch.is(ROLL_STAND.get())){
                if(arch.getValue(RollStandBlock.FACING)==out&&arch.getValue(RollStandBlock.FINISH))result=n;
                break;
            }
            if(!arch.isAir())break;
        }
        LINKS.put(drive,new Scan(now,result));return result;
    }

    static void draw(PoseStack.Pose pose,VertexConsumer sink,HydroKinetics.State s,int distance) {
        int end=-16*distance;float lo=end+7.7f,hi=-7.7f;
        int steel=0xff9aacae,cheek=0xff4c6671,base=0xff2d424c;
        for(int side=-1;side<=1;side+=2){
            float x=side*6.39f;
            box(pose,sink,s,x-.87f,-23.63f,lo,x+.87f,-22.91f,hi,cheek,base);
            box(pose,sink,s,x-.41f,-22.91f,lo,x+.41f,-20.88f,hi,cheek,base);
            box(pose,sink,s,x-.82f,-20.88f,lo,x+.82f,-20.40f,hi,0xff58717a,base);
            // Projecting plates join the foundations without a new bolt band at every block.
            for(int z:new int[]{-8,end+8}){
                float lip=Math.min(1.2f, distance==1?.24f:1.2f);
                box(pose,sink,s,x-.93f,-22.62f,z-lip,x+.93f,-21.16f,z+lip,cheek,0xff415863);
            }
            if(distance>1)box(pose,sink,s,x-.36f,-18.35f,lo,x+.36f,-16.27f,hi,steel,cheek);
        }
        int count=distance-1;
        for(int tile=1;tile<=count;tile++){
            float z=-16f*tile;
            if(tile%2==1){
                box(pose,sink,s,-6.99f,-23.85f,z-.63f,6.99f,-22.87f,z+.63f,cheek,base);
            }
            for(int dz=-6;dz<=6;dz+=4){
                float at=z+dz;
                // Flush, zoned metal tread across the original belt. The item retains its real height.
                box(pose,sink,s,-5.85f,-17.50f,at-.48f,5.85f,-16.89f,at+.48f,steel,cheek);
            }
        }
    }
    private static void box(PoseStack.Pose pose,VertexConsumer sink,HydroKinetics.State s,float x0,float y0,float z0,float x1,float y1,float z1,int top,int side){
        LiquidMesh.solid(s.eye,pose,sink,s.lightCoords,x0,y0,z0,x1,y1,z1,top,side,0xff22353d);
    }
}
