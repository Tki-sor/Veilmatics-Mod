package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.FluidPipeBlock;
import io.github.tki_sor.veilmatics.server.PowerCableBlock;
import io.github.tki_sor.veilmatics.server.SaddlePipeBlock;
import io.github.tki_sor.veilmatics.server.ShuttleValveBlock;
import io.github.tki_sor.veilmatics.server.GlassPulse;
import io.github.tki_sor.veilmatics.server.PenstockBlock;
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
    /// Only a new delivery renews a stroke. Looking at a tank must not change eviction or drawing order.
    private static final LinkedHashMap<Object, Stroke> ACTIVE = new LinkedHashMap<>(128);
    private static @Nullable Level world;
    private static int lastVisible;
    private static long plumbing;

    static long plumbingRevision() { return plumbing; }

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
        lastVisible = 0;
        ACTIVE.clear();
        StandingColumn.clear();
    }

    record Impact(Direction side, float strength, int band, boolean directValve) {}

    /// Cull by actual deliveries before reading neighbours. Both the impulse
    /// and its volume come from the same arm of the same bore, never from the
    /// crossing tube above it or a quiet pressure head.
    static @Nullable Impact deliveryInto(Level level, BlockPos cell, int ceiling, float partial) {
        if (world != level || ACTIVE.isEmpty()) return null;
        var cursor = new BlockPos.MutableBlockPos();
        var upper = new SaddleGlass(cursor); // lookup only, never inserted
        long now = level.getGameTime();
        for (var side : SIDES) {
            cursor.setWithOffset(cell, side);
            if (cursor.getY() > ceiling) continue;
            var stroke = ACTIVE.get(cursor);
            if (stroke == null && (!side.getAxis().isHorizontal() || !ACTIVE.containsKey(upper))) continue;
            var state = PowerCableBlock.loaded(level, cursor);
            if (state == null) continue;
            var outlet = side.getOpposite();
            boolean valve = state.getBlock() instanceof ShuttleValveBlock;
            if (valve) {
                if (!ShuttleValveBlock.passes(state, outlet)) continue;
            } else if (!FluidPipeBlock.coupled(state, outlet)) continue;
            if (state.getBlock() instanceof SaddlePipeBlock && state.getValue(SaddlePipeBlock.OVER) == side.getAxis())
                stroke = ACTIVE.get(upper);
            if (stroke == null || stroke.hot) continue;
            float strength = stroke.motion.delivery(now, outlet.ordinal()) - partial / 12f;
            if (strength > 0) return new Impact(side, strength, stroke.motion.deliveryBand(now, outlet.ordinal()), valve);
        }
        return null;
    }

    static int bore(BlockState state) {
        if (state.getBlock() instanceof PenstockBlock) return PenstockBlock.bore(state);
        if (state.getBlock() instanceof SaddlePipeBlock) return SaddleGlass.geometry(state);
        if (state.getBlock() instanceof ShuttleValveBlock) return ShuttleValveBlock.passage(state);
        return state.getBlock() instanceof FluidPipeBlock ? ConnectedPipeModel.ports(state) : 0;
    }

    /// Invalidate on the *change*, not the next visible frame: a hidden pipe can
    /// be removed and replaced between two visits to the same cutaway layer.
    public static void revise(ClientLevel level, BlockPos pos, BlockState before, BlockState after) {
        // Opening a previously capped end into air may leave its model
        // unchanged while allowing a new connection in the planner.
        plumbing++;
        int old = bore(before);
        int next = bore(after);
        if (old == next && before.getBlock() == after.getBlock()) return; // collar only
        WaterLineOverlay.topologyChanged(level, pos);
        if (level != world) return;
        StandingColumn.changed(pos);
        // A straight tube may become the upper or lower bore without losing
        // any physical sockets. Retire both old pictures before reusing the keys.
        int gone = old & ((old >>> 6) == (next >>> 6) ? ~next : 63) & 63;
        if (gone != 0 && !ACTIVE.isEmpty()) disconnect(ACTIVE, pos, gone, level.getGameTime());
    }

    private record Cut(BlockPos pos, int mask) {}

    /// Follow cached deliveries only. No chunk, machine, path or inventory reads.
    /// Each physical arm is detached at most once, including loops and reversals.
    static void disconnect(LinkedHashMap<?, Stroke> active, BlockPos pos, int mask, long now) {
        var pending = new ArrayDeque<Cut>();
        pending.add(new Cut(pos, mask));
        boolean first = true;
        while (!pending.isEmpty()) {
            var cut = pending.removeFirst();
            int lost = release(active, cut.pos, cut.mask, now)
                    | release(active, new SaddleGlass(cut.pos), cut.mask, now);
            // A centre marker may have aged out before either of its neighbours.
            lost = first ? lost | mask : lost & ~cut.mask;
            first = false;
            for (; lost != 0; lost &= lost - 1) {
                var side = SIDES[Integer.numberOfTrailingZeros(lost)];
                var next = cut.pos.relative(side);
                if (active.containsKey(next) || active.containsKey(new SaddleGlass(next)))
                    pending.add(new Cut(next, 1 << side.getOpposite().ordinal()));
            }
        }
    }

    private static int release(LinkedHashMap<?, Stroke> active, Object key, int mask, long now) {
        var stroke = active.get(key);
        if (stroke == null) return 0;
        int lost = stroke.motion.unplug(mask, now);
        if (!stroke.motion.alive(now)) active.remove(key);
        return lost;
    }

    @SubscribeEvent public static void loaded(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ClientLevel level) {
            var chunk = event.getChunk().getPos();
            Minecraft.getInstance().execute(() -> {
                plumbing++;
                WaterLineOverlay.streamed(level, false);
                if (world == level) StandingColumn.changed(chunk);
            });
        }
    }

    @SubscribeEvent public static void unloaded(ChunkEvent.Unload event) {
        if (!(event.getLevel() instanceof ClientLevel level)) return;
        var chunk = event.getChunk().getPos();
        Minecraft.getInstance().execute(() -> {
            plumbing++;
            WaterLineOverlay.streamed(level, true);
            if (world != level) return;
            StandingColumn.unloaded(chunk);
            if (ACTIVE.isEmpty()) return;
            var gone = new ArrayList<BlockPos>();
            for (var stroke : ACTIVE.values()) if (chunk.contains(stroke.pos)) gone.add(stroke.pos);
            for (var pos : gone)
                if (ACTIVE.containsKey(pos) || ACTIVE.containsKey(new SaddleGlass(pos)))
                    disconnect(ACTIVE, pos, 63, level.getGameTime());
        });
    }

    private static void accept(Level level, BlockPos pos, int ports, int flow) {
        select(level);
        boolean hot = (ports & 64) != 0;
        Object key = (ports & GlassPulse.ARCH) == 0 ? pos : new SaddleGlass(pos);
        var stroke = ACTIVE.get(key);
        if (stroke == null || stroke.hot != hot) {
            if (stroke == null && ACTIVE.size() >= LIMIT) ACTIVE.pollFirstEntry();
            stroke = new Stroke(pos, new AABB(pos), hot, new GlassMotion());
        }
        ACTIVE.putLast(key, stroke);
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
        // Reserve by the last view rather than repeatedly doubling the
        // buffers in a large hall. Render snapshots never share arrays.
        int capacity = Math.min(Math.max(96, lastVisible), ACTIVE.size() + 2 * resting.size());
        GlassMotion.Snapshot sample = null;
        for (var iterator = ACTIVE.entrySet().iterator(); iterator.hasNext();) {
            var entry = iterator.next();
            var key = entry.getKey();
            var stroke = entry.getValue();
            var pos = stroke.pos;
            if (!stroke.motion.alive(time)) {
                iterator.remove();
                continue;
            }
            if (pos.getY() > ceiling || !event.getFrustum().isVisible(stroke.bounds)) continue;
            var state = PowerCableBlock.loaded(level, pos);
            if (state == null) {
                iterator.remove();
                continue;
            }
            int ports = SaddleGlass.connected(bore(state), key);
            if (ports == 0) {
                iterator.remove();
                continue;
            }
            if (sample == null) sample = new GlassMotion.Snapshot();
            stroke.motion.sample(time, partial, ports, sample);
            var reserve = stroke.hot || resting.isEmpty() || sample.covers(ports) ? null : StandingColumn.at(key);
            int arms = sample.arms();
            if (arms == 0 && reserve == null) continue;
            boolean full = reserve != null && reserve.full();
            int light = LightCoordsUtil.getLightCoords(level, pos);
            // Hot liquid has a local ember colour. No white-hot skylight
            // override along an entire blacked-out hall.
            if (stroke.hot) light = LightCoordsUtil.lightCoordsWithEmission(light, 9);
            float x = (float) (pos.getX() + .5 - camera.x);
            float y = (float) (pos.getY() + .5 - camera.y);
            float z = (float) (pos.getZ() + .5 - camera.z);
            if (frame == null) frame = new Frame(capacity, time, partial);
            // With a full pressure head, represent quiet arms *in* the
            // moving junction with width zero. Drawing a second intact bore
            // behind it caused coincident films at tees as one arm stopped.
            boolean share = reserve != null && full && arms != 0 && reserve.ports() == ports
                    && (!(key instanceof SaddleGlass) || Integer.bitCount(ports) == 2);
            if (arms != 0) {
                int odd = (pos.getX() ^ pos.getY() ^ pos.getZ()) & 1;
                frame.add(x,y,z,ports | (key instanceof SaddleGlass ? SaddleGlass.ARCH : 0),share ? ports : arms,sample.route(),sample.fullness(),light,stroke.hot,full,
                        sample.widths(),sample.rates(),sample.brakes(),odd,sample.offsets());
            }
            // The still branch of a tee, a partially filled riser, or the interval
            // before the front arrives. Reuse this sample, mask, frustum check and light.
            if (reserve != null && !share && (!full || arms != ports))
                frame.still(x,y,z,light,reserve);
        }
        for (var span : resting) {
            var pos = span.pos();
            if (pos.getY() > ceiling || ACTIVE.containsKey(span.key())
                    || !event.getFrustum().isVisible(span.bounds()) || !WorkshopPicking.loaded(level, pos)) continue;
            if (frame == null) frame = new Frame(capacity, time, partial);
            frame.still((float) (pos.getX() + .5 - camera.x), (float) (pos.getY() + .5 - camera.y),
                    (float) (pos.getZ() + .5 - camera.z), LightCoordsUtil.getLightCoords(level, pos), span);
        }
        lastVisible = frame == null ? 0 : frame.count / Frame.WIDTH;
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
        private static final int BODY = 63 | (63 << 19) | GlassHighlight.HEAT | GlassHighlight.HELD | SaddleGlass.ARCH;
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
        void still(float x, float y, float z, int light, StandingColumn.Span span) {
            int ports = span.ports();
            if (span.key() instanceof SaddleGlass) {
                int both = SaddlePipeBlock.passage(SIDES[Integer.numberOfTrailingZeros(ports)]);
                int shape = both | SaddleGlass.ARCH;
                if (span.carried()) {
                    add(x,y,z,shape,both,0,span.surface(),light,false,false,0,0,0,0,0);
                } else {
                    // West/north and east/south can wet the two ramps independently.
                    int first = Integer.lowestOneBit(both);
                    if (span.rising() > -.5f) add(x,y,z,shape,first,0,span.rising(),light,false,false,0,0,0,0,0);
                    if (span.falling() > -.5f) add(x,y,z,shape,both ^ first,0,span.falling(),light,false,false,0,0,0,0,0);
                }
            } else add(x,y,z,ports,ports,0,span.surface(),light,false,false,0,0,0,0,0);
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
            data[count++] = Float.intBitsToFloat(GlassHighlight.flags(ports, route, hot) | (shape & 63) << 19 | (shape & SaddleGlass.ARCH)
                    | odd << 25 | (held ? GlassHighlight.HELD : 0));
            data[count++] = fill;
            data[count++] = Float.intBitsToFloat(widths);
            data[count++] = Float.intBitsToFloat(light);
            data[count++] = Float.intBitsToFloat(rates);
            data[count++] = Float.intBitsToFloat(brakes);
        }

        /// Scan only successive samples, already in dispatch order. Never sort
        /// a frame or span a missing cell, bend, pressure step or light change.
        private int runEnd(int start, int flags, int widths) {
            int ports = flags & 63;
            int axis = GlassBore.straightAxis(ports);
            if (axis < 0 || (flags & SaddleGlass.ARCH) != 0 || (flags >>> 19 & 63) != ports) return start;
            boolean riser = widths == 0 && axis == 1;
            int pair = widths >>> (5 * Integer.numberOfTrailingZeros(ports));
            if ((pair & 31) != (pair >>> 5 & 31)) return start;

            int a = (axis + 1) % 3, b = (axis + 2) % 3;
            int last = start, direction = 0;
            for (int j = start + WIDTH; j < count; j += WIDTH) {
                if (data[j + a] != data[start + a] || data[j + b] != data[start + b]
                        || ((Float.floatToRawIntBits(data[j + 3]) ^ flags) & BODY) != 0
                        || data[j + 5] != data[start + 5]
                        || data[j + 6] != data[start + 6]) break;
                int step = Math.round(data[j + axis] - data[last + axis]);
                if (Math.abs(step) != 1 || (direction != 0 && step != direction)) break;
                // An upper meniscus can share its wall with a full sleeve
                // below it; never carry water across a dry gap.
                if (riser) {
                    int lower = step > 0 ? last : j;
                    if (data[lower + 4] < .5f) break;
                } else if (data[j + 4] != data[start + 4]) break;
                direction = step;
                last = j;
            }
            return last;
        }

        /// On a straight run the middle cannot be farther than both ends.
        /// Opposing strokes or a parked half leave a real gap in the film.
        private boolean continuousRim(int start, int end, int side) {
            if (distanceSquared(start) >= LiquidRibbon.RIM_RANGE || distanceSquared(end) >= LiquidRibbon.RIM_RANGE) return false;
            for (int j = start; j <= end; j += WIDTH) {
                int rates = Float.floatToRawIntBits(data[j + 7]) >>> (3*side);
                int opposed = Float.floatToRawIntBits(data[j + 3]) >>> (13 + side);
                if ((opposed & 3) != 0 || (rates & 7) == 0 || (rates >>> 3 & 7) == 0) return false;
            }
            return true;
        }

        private float distanceSquared(int i) {
            float x = data[i], y = data[i+1], z = data[i+2];
            return x*x + y*y + z*z;
        }

        void draw(PoseStack.Pose pose, VertexConsumer output) {
            MitredBore elbow = null;
            for (int i = 0; i < count; i += WIDTH) {
                float x = data[i], y = data[i + 1], z = data[i + 2], fill = data[i + 4];
                int flags = Float.floatToRawIntBits(data[i + 3]), widths = Float.floatToRawIntBits(data[i + 5]);
                int light = Float.floatToRawIntBits(data[i + 6]);
                int ports = flags & 63;
                var bend = (flags & SaddleGlass.ARCH) != 0 ? PipeProfile.arch(flags >>> 19 & 63)
                        : PipeProfile.bend(flags >>> 19);
                boolean still = widths == 0;
                boolean hot = (flags & GlassHighlight.HEAT) != 0;
                boolean held = (flags & GlassHighlight.HELD) != 0;
                int peak = still ? 0 : Math.round(fill * 31);
                var ink = still ? WaterInk.STILL : WaterInk.moving(hot,held,peak);
                float r = still ? ReserveGlass.RADIUS : WaterInk.radius(peak,held);
                float surface = still ? fill : .5f;
                int end = bend == null ? runEnd(i, flags, widths) : i;
                int rim = 0;
                if (end != i) {
                    if (still && data[end+1] > y) surface = data[end+4];
                    GlassBore.span(pose,output,light,r,surface,ink,x,y,z,data[end],data[end+1],data[end+2]);
                    int side = Integer.numberOfTrailingZeros(ports);
                    if (peak >= 8 && continuousRim(i,end,side)) {
                        LiquidRibbon.joinedRim(pose,output,light,side,r,ink,x,y,z,data[end],data[end+1],data[end+2]);
                        rim = GlassHighlight.JOINED_RIM;
                    }
                } else if (bend != null) {
                    if (elbow == null) elbow = new MitredBore();
                    float lo = (ports & PipeProfile.bit(bend.first())) == 0 ? .5f : 0;
                    float hi = (ports & PipeProfile.bit(bend.last())) == 0 ? .5f : 1;
                    int left = widths >>> (bend.first().ordinal()*5) & 31;
                    int right = widths >>> (bend.last().ordinal()*5) & 31;
                    if (lo == 0 && hi == 1 && left != right) {
                        // Two independently braked packets can meet exactly
                        // halfway around a mitre. Match each adjacent sleeve.
                        var a = WaterInk.moving(hot,held,left);
                        var b = WaterInk.moving(hot,held,right);
                        LiquidRibbon.flow(elbow,pose,output,light,bend,x,y,z,left,held,0,.5f,a);
                        LiquidRibbon.flow(elbow,pose,output,light,bend,x,y,z,right,held,.5f,1,b);
                    } else if (still) {
                        elbow.draw(pose,output,light,bend,x,y,z,r,surface,lo,hi,ink.roof(),ink.wall(),ink.base());
                    } else LiquidRibbon.flow(elbow,pose,output,light,bend,x,y,z,peak,held,lo,hi,ink);
                } else if (still) {
                    GlassBore.draw(pose,output,light,ports,x,y,z,r,surface,ink.roof(),ink.wall(),ink.base());
                } else {
                    GlassBore.pulse(pose,output,light,ports,x,y,z,r,widths,peak,held,ink);
                }
                if (!still) for (int j = i; j <= end; j += WIDTH) {
                    float u = data[j], v = data[j+1], w = data[j+2];
                    if (u*u + v*v + w*w >= 34*34) continue;
                    int pulse = Float.floatToRawIntBits(data[j + 3]) | rim;
                    int rates = Float.floatToRawIntBits(data[j + 7]);
                    int brakes = Float.floatToRawIntBits(data[j + 8]);
                    long shift = phaseShifts == null ? 0 : phaseShifts[j / WIDTH];
                    GlassHighlight.draw(pose,output,light,pulse,u,v,w,widths,rates,brakes,shift,tick,partial);
                }
                i = end;
            }
        }
    }
}
