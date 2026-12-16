package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.FluidPipeBlock;
import io.github.tki_sor.veilmatics.server.GlassPulse;
import io.github.tki_sor.veilmatics.simulation.GlassMotion;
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
    private static final ContextKey<Frame> KEY = new ContextKey<>(
            Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "sight_glass"));
    private static final Direction[] SIDES = Direction.values();
    private static final LinkedHashMap<BlockPos, Stroke> ACTIVE = new LinkedHashMap<>(128, .75f, true);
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
        var state = level.getBlockState(pipe);
        return state.getBlock() instanceof FluidPipeBlock && state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(outlet))
                ? stroke.motion.delivery(level.getGameTime(), outlet.ordinal()) : 0;
    }

    private static void accept(Level level, BlockPos pos, int ports, int flow) {
        select(level);
        boolean hot = (ports & 64) != 0;
        var stroke = ACTIVE.get(pos);
        if (stroke == null || stroke.hot != hot) {
            if (stroke == null && ACTIVE.size() >= LIMIT) ACTIVE.pollFirstEntry();
            stroke = new Stroke(pos, new AABB(pos), hot, new GlassMotion());
            ACTIVE.put(pos, stroke);
        }
        stroke.motion.accept(level.getGameTime(), ports, flow);
    }

    record Stroke(BlockPos pos, AABB bounds, boolean hot, GlassMotion motion) {}

    @SubscribeEvent public static void extract(ExtractLevelRenderStateEvent event) {
        var level = event.getLevel();
        select(level);
        long time = level.getGameTime();
        var resting = StandingColumn.sample(level, time);
        if (ACTIVE.isEmpty() && resting.isEmpty()) return;
        float partial = event.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        var camera = event.getCamera().position();
        var frame = new Frame(Math.min(96, ACTIVE.size() + resting.size()), time, partial);
        var sample = new GlassMotion.Snapshot();
        for (var iterator = ACTIVE.values().iterator(); iterator.hasNext();) {
            var stroke = iterator.next();
            var pos = stroke.pos;
            if (!stroke.motion.alive(time) || !level.hasChunkAt(pos)) {
                iterator.remove();
                continue;
            }
            if (pos.getY() > WorkshopCutaway.ceiling()
                    || !event.getFrustum().isVisible(stroke.bounds)) continue;
            var state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof FluidPipeBlock)) {
                iterator.remove();
                continue;
            }
            int ports = 0;
            for (var side : SIDES)
                if (state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side))) ports |= 1 << side.ordinal();
            stroke.motion.sample(time, partial, ports, sample);
            if (sample.arms() == 0) continue;
            int light = stroke.hot ? LightCoordsUtil.FULL_BRIGHT : LightCoordsUtil.getLightCoords(level, pos);
            float x = (float) (pos.getX() + .5 - camera.x);
            float y = (float) (pos.getY() + .5 - camera.y);
            float z = (float) (pos.getZ() + .5 - camera.z);
            int odd = (pos.getX() ^ pos.getY() ^ pos.getZ()) & 1;
            frame.add(x,y,z,ports,sample.arms(),sample.route(),sample.fullness(),light,stroke.hot,
                    sample.widths(),sample.rates(),sample.brakes(),odd);
        }
        for (var span : resting) {
            var pos = span.pos();
            if (pos.getY() > WorkshopCutaway.ceiling()
                    || !event.getFrustum().isVisible(span.bounds()) || !level.hasChunkAt(pos)
                    || !(level.getBlockState(pos).getBlock() instanceof FluidPipeBlock)) continue;
            var stroke = ACTIVE.get(pos);
            if (stroke != null) {
                stroke.motion.sample(time, partial, span.ports(), sample);
                if (stroke.hot || sample.covers(span.ports())) continue;
            }
            frame.add((float) (pos.getX() + .5 - camera.x), (float) (pos.getY() + .5 - camera.y),
                    (float) (pos.getZ() + .5 - camera.z), span.ports(), span.ports(), 0, span.surface(),
                    LightCoordsUtil.getLightCoords(level, pos), false,0,0,0,0);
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
        private static final int WIDTH = 9;
        private final long tick;
        private final float partial;
        private float[] data;
        private int count;
        Frame(int capacity, long tick, float partial) {
            this.tick = tick;
            this.partial = partial;
            data = new float[capacity * WIDTH];
        }
        void add(float x, float y, float z, int shape, int ports, int route, float fill, int light,
                 boolean hot, int widths, int rates, int brakes, int odd) {
            if (count + WIDTH > data.length) data = Arrays.copyOf(data, data.length * 2);
            data[count++] = x;
            data[count++] = y;
            data[count++] = z;
            // A hand-filling point or a tee may have more connected arms than moving arms.
            data[count++] = Float.intBitsToFloat(GlassHighlight.flags(ports, route, hot) | shape << 19 | odd << 25);
            data[count++] = fill;
            data[count++] = Float.intBitsToFloat(widths);
            data[count++] = Float.intBitsToFloat(light);
            data[count++] = Float.intBitsToFloat(rates);
            data[count++] = Float.intBitsToFloat(brakes);
        }
        void draw(PoseStack.Pose pose, VertexConsumer output) {
            MitredBore elbow = null;
            for (int i = 0; i < count; i += WIDTH) {
                float x = data[i], y = data[i + 1], z = data[i + 2], fill = data[i + 4];
                int flags = Float.floatToRawIntBits(data[i + 3]), widths = Float.floatToRawIntBits(data[i + 5]);
                int light = Float.floatToRawIntBits(data[i + 6]);
                int ports = flags & 63;
                var bend = PipeProfile.bend(flags >>> 19);
                boolean still = widths == 0;
                boolean hot = (flags & GlassHighlight.HEAT) != 0;
                int top = still ? 0xFF459EB9 : hot ? 0xFFFFAB39 : 0xFF52CAEC;
                int wall = still ? 0xFF225D85 : hot ? 0xFFEB5D18 : 0xFF188BDD;
                int bottom = still ? 0xFF183858 : hot ? 0xFFA82910 : 0xFF1C5EAF;
                float r = still ? ReserveGlass.RADIUS : fill * GlassHighlight.RADIUS;
                float surface = still ? fill : .5f;
                if (bend != null) {
                    if (elbow == null) elbow = new MitredBore();
                    float lo = (ports & PipeProfile.bit(bend.first())) == 0 ? .5f : 0;
                    float hi = (ports & PipeProfile.bit(bend.last())) == 0 ? .5f : 1;
                    elbow.draw(pose,output,light,bend,x,y,z,r,surface,lo,hi,top,wall,bottom);
                } else if (still) {
                    GlassBore.draw(pose,output,light,ports,x,y,z,r,surface,top,wall,bottom);
                } else {
                    GlassBore.pulse(pose,output,light,ports,x,y,z,r,widths,top,wall,bottom);
                }
                if (!still && x*x + y*y + z*z <= 34*34) {
                    int rates = Float.floatToRawIntBits(data[i + 7]);
                    int brakes = Float.floatToRawIntBits(data[i + 8]);
                    GlassHighlight.draw(pose,output,light,flags,x,y,z,widths,rates,brakes,tick,partial);
                }
            }
        }
    }
}
