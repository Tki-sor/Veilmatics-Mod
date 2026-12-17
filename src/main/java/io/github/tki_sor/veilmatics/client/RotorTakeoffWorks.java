package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.AlternatorBlock;
import io.github.tki_sor.veilmatics.server.PowerCableBlock;
import io.github.tki_sor.veilmatics.server.RotorBedBlock;
import io.github.tki_sor.veilmatics.server.RotorTakeoffBlock;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

import static io.github.tki_sor.veilmatics.client.LiquidMesh.solid;

/// A live bevel box uses the same paid phase as the armature; no separate
/// block entity, animation clock, or per-frame shaft walk.
final class RotorTakeoffWorks {
    private record Seen(long tick, Direction front, int drums, int mask) {}
    private static final int MASK_UP = 0x4444;
    private final WeakHashMap<AlternatorBlock.CoilBuffer, Seen> seen = new WeakHashMap<>();

    int mask(AlternatorBlock.CoilBuffer generator, Level level, Direction front, int drums, long tick) {
        if (drums == 0) return 0;
        var old = seen.get(generator);
        if (old == null || old.front != front || old.drums != drums || tick < old.tick || tick-old.tick >= 5) {
            Direction left=front.getCounterClockWise(), right=front.getClockWise();
            var back=front.getOpposite();
            var pos=generator.getBlockPos();
            int mask=0;
            for (int i=1; i<=drums; i++) {
                var at=pos.relative(back,i);
                var drum=PowerCableBlock.loaded(level,at);
                if(drum==null || !(drum.getBlock() instanceof RotorBedBlock)
                        || drum.getValue(RotorBedBlock.FACING).getAxis() != front.getAxis()) break;
                int bits=(fastened(level,at,left)?1:0)|(fastened(level,at,right)?2:0)
                        |(fastened(level,at,Direction.UP)?4:0)|(fastened(level,at,Direction.DOWN)?8:0);
                mask|=bits<<((i-1)*4);
            }
            old=new Seen(tick,front,drums,mask);
            seen.put(generator,old);
        }
        return generator.getBlockPos().getY()>=WorkshopCutaway.ceiling() ? old.mask & ~MASK_UP : old.mask;
    }

    private static boolean fastened(Level level, BlockPos drum, Direction out) {
        var s=PowerCableBlock.loaded(level,drum.relative(out));
        return s!=null && s.getBlock() instanceof RotorTakeoffBlock && s.getValue(RotorTakeoffBlock.FACING)==out;
    }

    static void draw(PoseStack.Pose base, VertexConsumer out, HydroKinetics.State state) {
        int remaining=state.takeoffs;
        while (remaining!=0) {
            int bit=Integer.numberOfTrailingZeros(remaining);
            remaining&=remaining-1;
            int i=(bit>>>2)+1;
            int side=bit&3;
            float x=side==0?-16:side==1?16:0, y=side==2?16:side==3?-16:0, z=i*16;
            var hub=base.copy();
            hub.translate(x,y,z);
            var eye=state.eye.relativeTo(x,y,z);
            // The same casing points along -Z on each side. Apply the
            // inverse to the eye as well so the end walls survive culling.
            switch (side) {
                case 0 -> { hub.rotateDegrees(Axis.YP,90); eye=new SolidView(-eye.z(),eye.y(),eye.x()); }
                case 1 -> { hub.rotateDegrees(Axis.YP,-90); eye=new SolidView(eye.z(),eye.y(),-eye.x()); }
                case 2 -> { hub.rotateDegrees(Axis.XP,90); eye=eye.pitched(90); }
                case 3 -> { hub.rotateDegrees(Axis.XP,-90); eye=eye.pitched(-90); }
            }
            double degrees=(side==0||side==3?360:-360)*state.turns;
            hub.rotateDegrees(Axis.ZP,(float)degrees);
            double angle=Math.toRadians(degrees), c=Math.cos(angle), s=Math.sin(angle);
            eye=new SolidView(c*eye.x()+s*eye.y(),c*eye.y()-s*eye.x(),eye.z());
            int light=state.lightCoords;
            for (int n=0; n<4; n++) {
                solid(eye,hub,out,light,-.37f,1.45f,-6.38f,.37f,2.04f,-5.17f,
                        0xff93a8ac,0xff526e7d,0xff2e4653);
                if (n==0) solid(eye,hub,out,light,-.38f,1.51f,-7.83f,.38f,2.22f,-6.38f,
                        0xffeab574,0xffb77951,0xff774a39);
                hub.rotateDegrees(Axis.ZP,90);
                eye=new SolidView(eye.y(),-eye.x(),eye.z());
            }
        }
    }
}
