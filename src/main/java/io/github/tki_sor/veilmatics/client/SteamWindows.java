package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.PowerCableBlock;
import io.github.tki_sor.veilmatics.server.SteamDuctBlock;
import io.github.tki_sor.veilmatics.server.SteamMain;
import io.github.tki_sor.veilmatics.simulation.SteamCourse;
import java.util.ArrayList;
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

    private record Stroke(long tick, long path, Span[] route) {
        boolean broken(BlockPos pos, BlockState state) {
            for (var span : route) if (span.pos.equals(pos)) return !span.joined(state);
            return false;
        }

        boolean unloaded(int x, int z) {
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
        if (age>SteamCourse.LIFE || age < -SteamCourse.LIFE) return;
        var previous = ACTIVE.get(end);
        if (previous!=null && previous.tick()>=tick && previous.tick()-tick<SteamCourse.LIFE) return;
        if (previous!=null && previous.path()==path) {
            ACTIVE.put(end,new Stroke(tick,path,previous.route()));
            return;
        }

        var spans = new Span[SteamCourse.steps(path)-1];
        var pos = end;
        for (int i=0;i<spans.length;i++) {
            var onward = SIDES[SteamCourse.face(path,i)];
            pos = pos.relative(onward);
            spans[i]=new Span(pos,SIDES[SteamCourse.face(path,i+1)],onward.getOpposite());
        }
        ACTIVE.put(end.immutable(),new Stroke(tick,path,spans));
        if (ACTIVE.size()>LIMIT) ACTIVE.pollFirstEntry();
    }

    public static void revise(ClientLevel level, BlockPos pos, BlockState state) {
        if (level==world && !ACTIVE.isEmpty()) ACTIVE.values().removeIf(stroke -> stroke.broken(pos,state));
    }

    @SubscribeEvent public static void unloaded(ChunkEvent.Unload event) {
        if (event.getLevel()!=world || ACTIVE.isEmpty()) return;
        var chunk = event.getChunk().getPos();
        ACTIVE.values().removeIf(stroke -> stroke.unloaded(chunk.x(),chunk.z()));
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
                frame.add(span,x,y,z,light,age,i);
            }
        }
        if (frame!=null) event.getRenderState().setRenderData(KEY,frame);
    }

    @SubscribeEvent public static void submit(SubmitCustomGeometryEvent event) {
        var snapshot=event.getLevelRenderState().getRenderData(KEY);
        if (snapshot!=null) event.getSubmitNodeCollector().submitCustomGeometry(event.getPoseStack(),
                RenderTypes.entitySolid(LiquidMesh.SPRITE),snapshot::draw);
    }

    private record Face(float x, float y, float z, int light, Direction side, float center) {
        void draw(PoseStack.Pose pose, VertexConsumer out) {
            final float radius=2.15f/16;
            float lo=Math.max(3.12f,center-1.28f)/16;
            float hi=Math.min(7.98f,center+1.28f)/16;
            float middle=(lo+hi)/2;
            float dx=side.getStepX(), dy=side.getStepY(), dz=side.getStepZ();
            float cx=x+middle*dx, cy=y+middle*dy, cz=z+middle*dz;
            float r=(hi-lo)/2;
            float rx=dx==0 ? radius : r, ry=dy==0 ? radius : r, rz=dz==0 ? radius : r;
            LiquidMesh.volume(pose,out,light,cx-rx,cy-ry,cz-rz,cx+rx,cy+ry,cz+rz,
                    0xffeee5d0,0xffbdc8c8,0xff8c9aa4);
        }
    }

    private static final class Frame {
        // Two turbines can legitimately share a tee on the same stroke. Render each arm once.
        private final it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap drawn = new it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap();
        private final ArrayList<Face> faces=new ArrayList<>();

        void add(Span span, float x, float y, float z, int light, float age, int index) {
            long key=span.pos.asLong();
            int in=1<<span.in.ordinal(), out=1<<span.out.ordinal();
            int arms=drawn.get(key);
            if ((arms&in)==0) faces.add(new Face(x,y,z,light,span.in,8-5*SteamCourse.plume(age,index,true)));
            if ((arms&out)==0) faces.add(new Face(x,y,z,light,span.out,3+5*SteamCourse.plume(age,index,false)));
            drawn.put(key,arms|in|out);
        }

        void draw(PoseStack.Pose pose, VertexConsumer output) {
            for (var face : faces) face.draw(pose,output);
        }
    }
}
