package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.PowerCableBlock;
import io.github.tki_sor.veilmatics.server.SteamDuctBlock;
import io.github.tki_sor.veilmatics.server.SteamMain;
import io.github.tki_sor.veilmatics.simulation.SteamCourse;
import java.util.Arrays;
import java.util.LinkedHashMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import org.jspecify.annotations.Nullable;

/// Steam moves only in the sight slots of the route that actually admitted a stroke.
/// No per-block ticker, particle emitter or ambient loop in a stationary main.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class SteamWindows {
    private static final ContextKey<Frame> KEY = new ContextKey<>(
            Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"steam_windows"));
    private static final Direction[] SIDES = Direction.values();
    private static final int LIMIT = 128;
    private static final LinkedHashMap<BlockPos,Stroke> ACTIVE = new LinkedHashMap<>(32,.75f,true);
    private static @Nullable Level world;

    static { SteamMain.listen(SteamWindows::accept); }
    private SteamWindows() {}

    private static final class Span {
        final BlockPos pos;
        final Direction in, out;
        final AABB bounds;

        Span(BlockPos pos, Direction in, Direction out) {
            this.pos = pos;
            this.in = in;
            this.out = out;
            this.bounds = new AABB(pos);
        }

        boolean joined(BlockState state) { return SteamDuctBlock.fits(state,in) && SteamDuctBlock.fits(state,out); }
    }

    private record Stroke(long tick, long path, BlockPos source, Span[] route) {
        boolean broken(BlockPos pos, BlockState state) {
            for (var span : route) if (span.pos.equals(pos)) return !span.joined(state);
            return false;
        }

        boolean unloaded(BlockPos end, int x, int z) {
            if ((end.getX()>>4)==x && (end.getZ()>>4)==z
                    || (source.getX()>>4)==x && (source.getZ()>>4)==z) return true;
            for (var span : route) if ((span.pos.getX()>>4)==x && (span.pos.getZ()>>4)==z) return true;
            return false;
        }
    }

    private static void accept(Level level, BlockPos end, long path, long tick) {
        if (world!=level) {
            ACTIVE.clear();
            world=level;
        }
        long age=level.getGameTime()-tick;
        if (age>=SteamCourse.LIFE || age < -SteamCourse.LIFE) return;
        var previous = ACTIVE.get(end);
        if (previous!=null && previous.tick()>=tick && previous.tick()-tick<SteamCourse.LIFE) return;
        if (previous!=null && previous.path()==path) {
            ACTIVE.put(end,new Stroke(tick,path,previous.source(),previous.route()));
            return;
        }

        var spans = new Span[SteamCourse.steps(path)-1];
        var pos = end;
        for (int i=0;i<spans.length;i++) {
            var onward = SIDES[SteamCourse.face(path,i)];
            pos = pos.relative(onward);
            spans[i]=new Span(pos,SIDES[SteamCourse.face(path,i+1)],onward.getOpposite());
        }
        var source = pos.relative(SIDES[SteamCourse.face(path,spans.length)]);
        ACTIVE.put(end.immutable(),new Stroke(tick,path,source,spans));
        if (ACTIVE.size()>LIMIT) ACTIVE.pollFirstEntry();
    }

    public static void revise(ClientLevel level, BlockPos pos, BlockState state) {
        if (level==world && !ACTIVE.isEmpty()) ACTIVE.values().removeIf(stroke -> stroke.broken(pos,state));
    }

    @SubscribeEvent public static void unloaded(ChunkEvent.Unload event) {
        if (event.getLevel()!=world || ACTIVE.isEmpty()) return;
        var chunk = event.getChunk().getPos();
        ACTIVE.entrySet().removeIf(e -> e.getValue().unloaded(e.getKey(),chunk.x(),chunk.z()));
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        ACTIVE.clear();
        world=null;
    }

    @SubscribeEvent public static void extract(ExtractLevelRenderStateEvent event) {
        var level = event.getLevel();
        if (level!=world || ACTIVE.isEmpty()) return;
        long time=level.getGameTime();
        float partial=event.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        var camera=event.getCamera().position();
        int ceiling=WorkshopCutaway.ceiling();
        Frame frame=null;
        var strokes=ACTIVE.sequencedValues().reversed().iterator();
        while (strokes.hasNext()) {
            var stroke=strokes.next();
            float age=time-stroke.tick()+partial;
            if (age>=SteamCourse.LIFE || age< -SteamCourse.LIFE) {
                strokes.remove();
                continue;
            }
            if (age<0) continue;
            // New consumers of a common header must not reset its visible phase.
            float clock = Math.floorMod(time + stroke.source().hashCode(), SteamCourse.LIFE) + partial;
            for (int i=0; i<stroke.route().length;i++) {
                var span=stroke.route()[i];
                var pos=span.pos;
                if (pos.getY()>ceiling || !event.getFrustum().isVisible(span.bounds)) continue;
                float x=(float)(pos.getX()+.5-camera.x);
                float y=(float)(pos.getY()+.5-camera.y);
                float z=(float)(pos.getZ()+.5-camera.z);
                if (x*x+y*y+z*z > 28*28) continue;
                var state = PowerCableBlock.loaded(level, pos);
                if (state == null || !span.joined(state)) continue;
                if (frame==null) frame=new Frame();
                int light=LightCoordsUtil.getLightCoords(level,pos);
                frame.add(span,x,y,z,light,clock,stroke.route().length - i - 1);
            }
        }
        if (frame!=null) event.getRenderState().setRenderData(KEY,frame);
    }

    @SubscribeEvent public static void submit(SubmitCustomGeometryEvent event) {
        var snapshot=event.getLevelRenderState().getRenderData(KEY);
        if (snapshot!=null) event.getSubmitNodeCollector().submitCustomGeometry(event.getPoseStack(),
                RenderTypes.entitySolid(LiquidMesh.SPRITE),snapshot::draw);
    }

    /// A sample duct on the research bench, in model space. Reuse the two
    /// real sight lines without publishing synthetic transport to the world.
    static void straight(PoseStack.Pose pose, VertexConsumer sink, float clock) {
        Frame.window(pose, sink, 0, 0, 0, LightCoordsUtil.FULL_BRIGHT, Direction.EAST, true,
                Frame.front(clock, 0, true));
        Frame.window(pose, sink, 0, 0, 0, LightCoordsUtil.FULL_BRIGHT, Direction.WEST, false,
                Frame.front(clock, 0, false));
    }

    private static final class Frame {
        private static final float SLIT = 4.85f; // steam_duct_arm, in model pixels
        private static final float CLOUD = 7.5f;
        private static final int WIDTH = 6;
        private final it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap drawn = new it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap();
        private float[] data = new float[WIDTH * 24];
        private int size;

        void add(Span span, float x, float y, float z, int light, float clock, int index) {
            long key = span.pos.asLong();
            int in = 1 << span.in.ordinal(), out = 1 << span.out.ordinal();
            int arms = drawn.get(key);
            if ((arms & (in | out)) == (in | out)) return;
            if ((arms & in) == 0) slot(x,y,z,light,span.in,true,clock,index);
            if ((arms & out) == 0) slot(x,y,z,light,span.out,false,clock,index);
            drawn.put(key,arms | in | out);
        }

        /// Clip a single moving cloud against the real apertures. It crosses
        /// the joint uninterrupted and disappears under the central casting.
        private static float front(float clock, int index, boolean inlet) {
            float front = SteamCourse.plume(clock,index,inlet) * SteamCourse.PITCH;
            if (!inlet) {
                front += SLIT;
                if (front >= SteamCourse.PITCH) front -= SteamCourse.PITCH;
            }
            return front;
        }

        private void slot(float x, float y, float z, int light, Direction side, boolean inlet, float clock, int index) {
            float front = front(clock, index, inlet);
            if (front <= 0 || front >= SLIT + CLOUD) return;
            if (size == data.length) data = Arrays.copyOf(data,2 * size);
            data[size++] = x;
            data[size++] = y;
            data[size++] = z;
            data[size++] = Float.intBitsToFloat(light);
            data[size++] = side.ordinal();
            data[size++] = inlet ? -front : front;
        }

        void draw(PoseStack.Pose pose, VertexConsumer output) {
            for (int i = 0; i < size; i += WIDTH) {
                float x = data[i], y = data[i+1], z = data[i+2];
                int light = Float.floatToRawIntBits(data[i+3]);
                var side = SIDES[(int) data[i+4]];
                float front = Math.abs(data[i+5]);
                boolean inlet = data[i+5] < 0;
                window(pose, output, x, y, z, light, side, inlet, front);
            }
        }

        private static void window(PoseStack.Pose pose, VertexConsumer output, float x, float y, float z, int light,
                                   Direction side, boolean inlet, float front) {
            if (front <= 0 || front >= SLIT + CLOUD) return;
            float lo = Math.max(0, front - CLOUD), hi = Math.min(SLIT, front);
            // Both halves use the same coupling, not two block centres at the LOD boundary.
            float u = x + .5f*side.getStepX(), v = y + .5f*side.getStepY(), w = z + .5f*side.getStepZ();
            float detail = Math.clamp((20*20 - u*u - v*v - w*w) / (20*20 - 17*17), 0, 1);
            float neck = Math.clamp(front - 1.6f*detail,lo,hi);
            if (neck > lo) band(pose,output,x,y,z,light,side,inlet,lo,neck,false);
            if (hi > neck) band(pose,output,x,y,z,light,side,inlet,neck,hi,true);
        }

        private static void band(PoseStack.Pose pose, VertexConsumer output, float x, float y, float z,
                                 int light, Direction side, boolean inlet, float lo, float hi, boolean crest) {
            float middle = (lo + hi) * .5f;
            float offset = (inlet ? 8 - middle : 8 - SLIT + middle) / 16;
            int dx = side.getStepX(), dy = side.getStepY(), dz = side.getStepZ();
            float cx = x + offset*dx, cy = y + offset*dy, cz = z + offset*dz;
            float r = (hi - lo) / 32, skin = 2.15f/16;
            float rx = dx==0 ? skin : r, ry = dy==0 ? skin : r, rz = dz==0 ? skin : r;
            int caps = dx!=0 ? 12 : dy!=0 ? 3 : 48;
            LiquidMesh.sleeve(pose,output,light,caps,cx-rx,cy-ry,cz-rz,cx+rx,cy+ry,cz+rz,
                    crest ? 0xffe7dec9 : 0xff9fbabe, crest ? 0xffbbc6c2 : 0xff78989d, crest ? 0xff899aa0 : 0xff566f7b);
        }
    }
}
