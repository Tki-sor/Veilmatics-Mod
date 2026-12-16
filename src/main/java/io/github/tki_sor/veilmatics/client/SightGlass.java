package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.FluidPipeBlock;
import io.github.tki_sor.veilmatics.server.ShuttleValveBlock;
import io.github.tki_sor.veilmatics.server.GlassPulse;
import io.github.tki_sor.veilmatics.simulation.GlassMotion;
import io.github.tki_sor.veilmatics.simulation.ReserveGlass;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.PipeBlock;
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

    /// -1 means no delivery. Positive and zero grades are the outlet's own volume
    /// bins (GlassDose.band); an inlet or a stationary full branch never splashes.
    public static int deliveryBand(Level level, BlockPos pipe, Direction outlet) {
        if (world != level || !level.hasChunkAt(pipe)) return -1;
        var stroke = ACTIVE.get(pipe);
        if (stroke == null || stroke.hot) return -1;
        var state = level.getBlockState(pipe);
        return state.getBlock() instanceof FluidPipeBlock && state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(outlet))
                ? stroke.motion.deliveryBand(level.getGameTime(), outlet.ordinal()) : -1;
    }

    static int bore(BlockState state) {
        if (state.getBlock() instanceof ShuttleValveBlock) return ShuttleValveBlock.passage(state);
        return state.getBlock() instanceof FluidPipeBlock ? ConnectedPipeModel.ports(state) : 0;
    }

    /// Invalidate on the *change*, not the next visible frame: a hidden pipe can
    /// be removed and replaced between two visits to the same cutaway layer.
    public static void revise(ClientLevel level, BlockPos pos, BlockState before, BlockState after) {
        int old = bore(before);
        int next = bore(after);
        if (old == next && before.getBlock() == after.getBlock()) return; // collar only
        WaterLineOverlay.topologyChanged(level, pos);
        if (level != world) return;
        StandingColumn.changed(pos);
        int gone = old & ~next;
        if (gone != 0 && !ACTIVE.isEmpty()) disconnect(ACTIVE, pos, gone, level.getGameTime());
    }

    private record Cut(BlockPos pos, int mask) {}

    /// Follow cached deliveries only. No chunk, machine, path or inventory reads.
    /// Each physical arm is detached at most once, including loops and reversals.
    static void disconnect(LinkedHashMap<BlockPos, Stroke> active, BlockPos pos, int mask, long now) {
        var pending = new ArrayDeque<Cut>();
        pending.add(new Cut(pos, mask));
        boolean first = true;
        while (!pending.isEmpty()) {
            var cut = pending.removeFirst();
            var stroke = active.get(cut.pos);
            int lost = 0;
            if (stroke != null) {
                lost = stroke.motion.unplug(cut.mask, now);
                if (!stroke.motion.alive(now)) active.remove(cut.pos);
            }
            // A centre marker may have aged out before either of its neighbours.
            lost = first ? lost | mask : lost & ~cut.mask;
            first = false;
            for (; lost != 0; lost &= lost - 1) {
                var side = SIDES[Integer.numberOfTrailingZeros(lost)];
                var next = cut.pos.relative(side);
                if (active.containsKey(next))
                    pending.add(new Cut(next, 1 << side.getOpposite().ordinal()));
            }
        }
    }

    @SubscribeEvent public static void loaded(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ClientLevel level) {
            var chunk = event.getChunk().getPos();
            Minecraft.getInstance().execute(() -> {
                if (world == level) StandingColumn.changed(chunk);
            });
        }
    }

    @SubscribeEvent public static void unloaded(ChunkEvent.Unload event) {
        if (!(event.getLevel() instanceof ClientLevel level)) return;
        var chunk = event.getChunk().getPos();
        Minecraft.getInstance().execute(() -> {
            if (world != level) return;
            StandingColumn.changed(chunk);
            if (ACTIVE.isEmpty()) return;
            var gone = new ArrayList<BlockPos>();
            for (var pos : ACTIVE.keySet()) if (chunk.contains(pos)) gone.add(pos);
            for (var pos : gone)
                if (ACTIVE.containsKey(pos)) disconnect(ACTIVE, pos, 63, level.getGameTime());
        });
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
        Frame frame = null;
        int ceiling = WorkshopCutaway.ceiling();
        int capacity = Math.min(96, ACTIVE.size() + resting.size());
        GlassMotion.Snapshot sample = null;
        for (var iterator = ACTIVE.values().iterator(); iterator.hasNext();) {
            var stroke = iterator.next();
            var pos = stroke.pos;
            if (!stroke.motion.alive(time)) {
                iterator.remove();
                continue;
            }
            if (pos.getY() > ceiling || !event.getFrustum().isVisible(stroke.bounds)) continue;
            if (!level.hasChunkAt(pos)) {
                iterator.remove();
                continue;
            }
            var state = level.getBlockState(pos);
            int ports = bore(state);
            if (ports == 0) {
                iterator.remove();
                continue;
            }
            if (sample == null) sample = new GlassMotion.Snapshot();
            stroke.motion.sample(time, partial, ports, sample);
            var reserve = stroke.hot || resting.isEmpty() || sample.covers(ports) ? null : StandingColumn.at(pos);
            int arms = sample.arms();
            if (arms == 0 && reserve == null) continue;
            boolean full = reserve != null && WaterInk.full(ports, reserve.surface());
            int light = stroke.hot ? LightCoordsUtil.FULL_BRIGHT : LightCoordsUtil.getLightCoords(level, pos);
            float x = (float) (pos.getX() + .5 - camera.x);
            float y = (float) (pos.getY() + .5 - camera.y);
            float z = (float) (pos.getZ() + .5 - camera.z);
            if (frame == null) frame = new Frame(capacity, time, partial);
            if (arms != 0) {
                int odd = (pos.getX() ^ pos.getY() ^ pos.getZ()) & 1;
                frame.add(x,y,z,ports,arms,sample.route(),sample.fullness(),light,stroke.hot,full,
                        sample.widths(),sample.rates(),sample.brakes(),odd,sample.offsets());
            }
            // The still branch of a tee, a partially filled riser, or the interval
            // before the front arrives. Reuse this sample, mask, frustum check and light.
            if (reserve != null && (!full || arms != ports))
                frame.add(x,y,z,ports,ports,0,reserve.surface(),light,false,false,0,0,0,0,0);
        }
        for (var span : resting) {
            var pos = span.pos();
            if (pos.getY() > ceiling || ACTIVE.containsKey(pos)
                    || !event.getFrustum().isVisible(span.bounds()) || !level.hasChunkAt(pos)) continue;
            if (frame == null) frame = new Frame(capacity, time, partial);
            frame.add((float) (pos.getX() + .5 - camera.x), (float) (pos.getY() + .5 - camera.y),
                    (float) (pos.getZ() + .5 - camera.z), span.ports(), span.ports(), 0, span.surface(),
                    LightCoordsUtil.getLightCoords(level, pos), false,false,0,0,0,0,0);
        }
        if (frame != null) event.getRenderState().setRenderData(KEY, frame);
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
        private long @Nullable [] phaseShifts;
        private int count;
        Frame(int capacity, long tick, float partial) {
            this.tick = tick;
            this.partial = partial;
            data = new float[capacity * WIDTH];
        }
        void add(float x, float y, float z, int shape, int ports, int route, float fill, int light,
                 boolean hot, boolean held, int widths, int rates, int brakes, int odd, long shift) {
            if (count + WIDTH > data.length) {
                data = Arrays.copyOf(data, data.length * 2);
                if (phaseShifts != null) phaseShifts = Arrays.copyOf(phaseShifts, data.length / WIDTH);
            }
            // No array in a stable, dry or resting network.
            if (shift != 0) {
                if (phaseShifts == null) phaseShifts = new long[data.length / WIDTH];
                phaseShifts[count / WIDTH] = shift;
            }
            data[count++] = x;
            data[count++] = y;
            data[count++] = z;
            // A hand-filling point or a tee may have more connected arms than moving arms.
            data[count++] = Float.intBitsToFloat(GlassHighlight.flags(ports, route, hot) | shape << 19
                    | odd << 25 | (held ? GlassHighlight.HELD : 0));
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
                boolean held = (flags & GlassHighlight.HELD) != 0;
                int peak = still ? 0 : Math.round(fill * 31);
                var ink = still ? WaterInk.STILL : WaterInk.moving(hot,held,peak);
                float r = still ? ReserveGlass.RADIUS : WaterInk.radius(peak,held);
                float surface = still ? fill : .5f;
                if (bend != null) {
                    if (elbow == null) elbow = new MitredBore();
                    float lo = (ports & PipeProfile.bit(bend.first())) == 0 ? .5f : 0;
                    float hi = (ports & PipeProfile.bit(bend.last())) == 0 ? .5f : 1;
                    elbow.draw(pose,output,light,bend,x,y,z,r,surface,lo,hi,ink.roof(),ink.wall(),ink.base());
                } else if (still) {
                    GlassBore.draw(pose,output,light,ports,x,y,z,r,surface,ink.roof(),ink.wall(),ink.base());
                } else {
                    GlassBore.pulse(pose,output,light,ports,x,y,z,r,widths,peak,held,ink);
                }
                if (!still && x*x + y*y + z*z <= 34*34) {
                    int rates = Float.floatToRawIntBits(data[i + 7]);
                    int brakes = Float.floatToRawIntBits(data[i + 8]);
                    long shift = phaseShifts == null ? 0 : phaseShifts[i / WIDTH];
                    GlassHighlight.draw(pose,output,light,flags,x,y,z,widths,rates,brakes,shift,tick,partial);
                }
            }
        }
    }
}
