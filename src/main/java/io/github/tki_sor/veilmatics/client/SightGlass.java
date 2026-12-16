package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.FluidPipeBlock;
import io.github.tki_sor.veilmatics.server.GlassPulse;
import io.github.tki_sor.veilmatics.simulation.GlassTransit;
import io.github.tki_sor.veilmatics.simulation.ReserveGlass;
import java.util.Arrays;
import java.util.LinkedHashMap;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;
import org.jspecify.annotations.Nullable;

/// A transfer creates a travelling liquid front, not an additional simulated inventory.
/// Only active pipes reach the renderer; normal and long-range views submit one material together.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class SightGlass {
    static final int LIMIT = 2048;
    static final int CONTINUOUS = 86;
    private static final ContextKey<Frame> KEY = new ContextKey<>(
            Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "sight_glass"));
    private static final Direction[] SIDES = Direction.values();
    private static final LinkedHashMap<BlockPos, Stroke> ACTIVE = new LinkedHashMap<>();
    private static @Nullable Level world;

    static {
        GlassPulse.receiveOnClient(SightGlass::accept);
        GlassPulse.receiveHead(SightGlass::reserve);
    }
    private SightGlass() {}

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        ACTIVE.clear();
        StandingColumn.clear();
        world = null;
    }

    private static void reserve(Level level, BlockPos pos, int face, int amount) {
        if (level != world && face < 0) return;
        select(level);
        StandingColumn.set(pos, face, amount);
    }

    private static void select(Level level) {
        if (level == world) return;
        world = level;
        ACTIVE.clear();
        StandingColumn.clear();
    }

    /// Brief impact at a real water outlet, for a machine's intake lip. A refill elsewhere
    /// on the same network, a reversed stroke or an idle pressure head cannot trigger it.
    public static float delivery(Level level, BlockPos pipe, Direction outlet) {
        if (world != level || !level.hasChunkAt(pipe)) return 0;
        var stroke = ACTIVE.get(pipe);
        if (stroke == null || stroke.hot) return 0;
        int bit = 1 << outlet.ordinal();
        if ((stroke.route & bit) != 0 || (stroke.route & bit << 6) == 0) return 0;
        long time = level.getGameTime(), age = time - Math.max(stroke.start, stroke.last);
        if (age < 0 || age >= 12 || time > stroke.end) return 0;
        var state = level.getBlockState(pipe);
        return state.getBlock() instanceof FluidPipeBlock && state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(outlet))
                ? 1f - age / 12f : 0;
    }

    private static void accept(Level level, BlockPos pos, int ports, int flow) {
        select(level);
        int side = flow & 7;
        boolean back = (ports & 128) != 0, hot = (ports & 64) != 0;
        int route = GlassTransit.route(side, ports, back);
        int delay = (flow >>> 3) & 7;
        if (back) delay = 7 - delay;
        long now = level.getGameTime();
        var previous = ACTIVE.remove(pos);
        boolean continuous = previous != null && previous.hot == hot && now <= previous.end;
        boolean simultaneous = continuous && previous.last == now;
        if (simultaneous) route |= previous.route;
        if (ACTIVE.size() >= LIMIT) ACTIVE.pollFirstEntry();
        long start = continuous ? previous.start : now + delay;
        int duration = hot ? 28 : 20 + (flow >>> 6) * 22;
        long end = now + delay + duration;
        if (simultaneous) {
            start = Math.min(start, now + delay);
            end = Math.max(end, previous.end);
        }
        ACTIVE.put(pos, new Stroke(pos, previous == null ? new AABB(pos) : previous.bounds, route, hot,
                now, start, end));
    }

    record Stroke(BlockPos pos, AABB bounds, int route, boolean hot, long last, long start, long end) {
        float fraction(long time, float partial) {
            return GlassTransit.pressure(time, partial, start, end);
        }
    }

    @SubscribeEvent public static void extract(ExtractLevelRenderStateEvent event) {
        var level = event.getLevel();
        select(level);
        long time = level.getGameTime();
        var resting = StandingColumn.sample(level, time);
        if (ACTIVE.isEmpty() && resting.isEmpty()) return;
        float partial = event.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        var camera = event.getCamera().position();
        var frame = new Frame(Math.min(96, ACTIVE.size() + resting.size()));
        for (var iterator = ACTIVE.values().iterator(); iterator.hasNext();) {
            var stroke = iterator.next();
            var pos = stroke.pos;
            if (time > stroke.end || time < stroke.last || !level.hasChunkAt(pos)) {
                iterator.remove();
                continue;
            }
            if (time < stroke.start || pos.getY() > WorkshopCutaway.ceiling()
                    || !event.getFrustum().isVisible(stroke.bounds)) continue;
            var state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof FluidPipeBlock)) {
                iterator.remove();
                continue;
            }
            int ports = 0;
            for (var side : SIDES)
                if (state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side))) ports |= 1 << side.ordinal();
            int active = GlassTransit.arms(stroke.route) & ports;
            if (active == 0) {
                iterator.remove();
                continue;
            }
            float fraction = stroke.fraction(time, partial);
            if (fraction <= 0) continue;
            int light = stroke.hot ? LightCoordsUtil.FULL_BRIGHT : LightCoordsUtil.getLightCoords(level, pos);
            float x = (float) (pos.getX() + .5 - camera.x);
            float y = (float) (pos.getY() + .5 - camera.y);
            float z = (float) (pos.getZ() + .5 - camera.z);
            frame.add(x, y, z, ports, active, stroke.route, fraction,
                    GlassHighlight.phase(time, partial, pos), light, stroke.hot);
        }
        for (var span : resting) {
            var pos = span.pos();
            var stroke = ACTIVE.get(pos);
            if (stroke != null && (stroke.hot
                    || GlassTransit.covers(stroke.route, stroke.fraction(time, partial), span.ports()))) continue;
            if (pos.getY() > WorkshopCutaway.ceiling()
                    || !event.getFrustum().isVisible(span.bounds()) || !level.hasChunkAt(pos)
                    || !(level.getBlockState(pos).getBlock() instanceof FluidPipeBlock)) continue;
            frame.add((float) (pos.getX() + .5 - camera.x), (float) (pos.getY() + .5 - camera.y),
                    (float) (pos.getZ() + .5 - camera.z), span.ports(), span.ports(), 0, span.surface(), -1,
                    LightCoordsUtil.getLightCoords(level, pos), false);
        }
        if (frame.count != 0) event.getRenderState().setRenderData(KEY, frame);
    }
    @SubscribeEvent public static void submit(SubmitCustomGeometryEvent event) {
        var snapshot = event.getLevelRenderState().getRenderData(KEY);
        if (snapshot != null) event.getSubmitNodeCollector().submitCustomGeometry(event.getPoseStack(),
                RenderTypes.entitySolid(LiquidMesh.SPRITE), snapshot::draw);
    }

    /// No block or world references cross the extraction boundary.
    private static final class Frame {
        private static final int WIDTH = 7;
        private float[] data;
        private int count;
        Frame(int capacity) { data = new float[capacity * WIDTH]; }
        void add(float x, float y, float z, int shape, int ports, int route, float fill, float phase, int light, boolean hot) {
            if (count + WIDTH > data.length) data = Arrays.copyOf(data, data.length * 2);
            data[count++] = x;
            data[count++] = y;
            data[count++] = z;
            // The actual shape and active route can differ at a tee or a hand-filling point.
            data[count++] = Float.intBitsToFloat(GlassHighlight.flags(ports, route, hot) | shape << 19);
            data[count++] = fill;
            data[count++] = phase;
            data[count++] = Float.intBitsToFloat(light);
        }
        void draw(PoseStack.Pose pose, VertexConsumer output) {
            MitredBore elbow = null;
            for (int i = 0; i < count; i += WIDTH) {
                float x = data[i], y = data[i + 1], z = data[i + 2], pressure = data[i + 4];
                int flags = Float.floatToRawIntBits(data[i + 3]), light = Float.floatToRawIntBits(data[i + 6]);
                float phase = data[i + 5];
                var bend = PipeProfile.bend(flags >>> 19);
                if (bend != null) {
                    if (elbow == null) elbow = new MitredBore();
                    curve(elbow, pose, output, light, bend, flags, x,y,z, phase, pressure);
                    continue;
                }
                if (phase < 0) {
                    // Leave a hairline clearance under a pulse at a pressurised tee.
                    GlassBore.draw(pose, output, light, flags, x, y, z, ReserveGlass.RADIUS, pressure,
                            0xFF459EB9, 0xFF225D85, 0xFF183858);
                    continue;
                }
                boolean hot = (flags & GlassHighlight.HEAT) != 0;
                boolean near = x * x + y * y + z * z <= 32 * 32;
                // Vary the bore, not the length: adjoining elbows must touch while a pulse tails off.
                float r = (float) Math.sqrt(pressure) * (3f / 32);
                int top = hot ? 0xFFFFB335 : 0xFF4BCEF3;
                int wall = hot ? 0xFFF3611A : 0xFF158DDE;
                int bottom = hot ? 0xFFA82910 : 0xFF1C5EAF;
                GlassBore.draw(pose, output, light, flags, x, y, z, r, .5f, top, wall, bottom);
                if (near) GlassHighlight.draw(pose, output, light, flags, x, y, z, r, phase);
            }
        }

        private static void curve(MitredBore elbow, PoseStack.Pose pose, VertexConsumer output, int light,
                                  PipeProfile.Bend path, int flags, float x, float y, float z, float phase, float fill) {
            if (phase < 0) {
                elbow.draw(pose,output,light,path,x,y,z,ReserveGlass.RADIUS,fill,0,1,
                        0xFF459EB9,0xFF225D85,0xFF183858);
                return;
            }
            boolean hot = (flags & GlassHighlight.HEAT) != 0;
            float r = (float) Math.sqrt(fill) * (3f / 32);
            int first = PipeProfile.bit(path.first()), second = PipeProfile.bit(path.last());
            float lo = (flags & first) == 0 ? .5f : 0;
            float hi = (flags & second) == 0 ? .5f : 1;
            elbow.draw(pose,output,light,path,x,y,z,r,.5f,lo,hi,
                    hot ? 0xFFFFB335 : 0xFF4BCEF3, hot ? 0xFFF3611A : 0xFF158DDE,
                    hot ? 0xFFA82910 : 0xFF1C5EAF);
            if (x*x + y*y + z*z > 32*32 || phase <= 0 || phase >= 1 + GlassHighlight.WIDTH) return;
            int in = flags >>> 6 & 63, disputed = flags >>> 13 & 63;
            if (disputed != 0 || Integer.bitCount(in) != 1 || hi - lo < 1) return;
            float head = Math.min(phase,1), tail = Math.max(phase - GlassHighlight.WIDTH,0);
            boolean reverse = (in & second) != 0;
            elbow.draw(pose,output,light,path,x,y,z,r+.004f,.5f,reverse ? 1-head : tail,reverse ? 1-tail : head,
                    hot ? 0xFFFFF194 : 0xFFB3FBFF, hot ? 0xFFFFB93E : 0xFF4EE1FF,
                    hot ? 0xFFF3611A : 0xFF158DDE);
        }
    }
}
