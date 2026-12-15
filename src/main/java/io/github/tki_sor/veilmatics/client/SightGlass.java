package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.FluidPipeBlock;
import io.github.tki_sor.veilmatics.server.GlassPulse;
import io.github.tki_sor.veilmatics.simulation.GlassTransit;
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
        float age = (time & 63) + partial;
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
            frame.add(x, y, z, active, stroke.route, fraction, age, light, stroke.hot);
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
                    (float) (pos.getZ() + .5 - camera.z), span.ports(), 0, span.surface(), -1,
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
        void add(float x, float y, float z, int ports, int route, float fill, float age, int light, boolean hot) {
            if (count + WIDTH > data.length) data = Arrays.copyOf(data, data.length * 2);
            data[count++] = x;
            data[count++] = y;
            data[count++] = z;
            data[count++] = ports | GlassTransit.entering(route) << 6 | (hot ? 4096 : 0)
                    | GlassTransit.opposing(route) << 13;
            data[count++] = fill;
            data[count++] = age;
            data[count++] = Float.intBitsToFloat(light);
        }
        void draw(PoseStack.Pose pose, VertexConsumer output) {
            for (int i = 0; i < count; i += WIDTH) {
                float x = data[i], y = data[i + 1], z = data[i + 2], pressure = data[i + 4];
                int flags = (int) data[i + 3], light = Float.floatToRawIntBits(data[i + 6]);
                float age = data[i + 5];
                if (age < 0) {
                    still(pose, output, light, flags, x, y, z, pressure);
                    continue;
                }
                boolean hot = (flags & 4096) != 0;
                boolean near = x * x + y * y + z * z <= 32 * 32;
                // Vary the bore, not the length: adjoining elbows must touch while a pulse tails off.
                float r = (float) Math.sqrt(pressure) * (3f / 32);
                int top = hot ? 0xFFFFB335 : 0xFF4BCEF3;
                int wall = hot ? 0xFFF3611A : 0xFF158DDE;
                int bottom = hot ? 0xFFA82910 : 0xFF1C5EAF;
                LiquidMesh.volume(pose, output, light, x-r,y-r,z-r,x+r,y+r,z+r,top,wall,bottom);
                for (var side : SIDES) {
                    if ((flags & 1 << side.ordinal()) == 0) continue;
                    boolean incoming = (flags & 64 << side.ordinal()) != 0;
                    float start = r, end = .5f;
                    arm(pose, output, light, side, x,y,z, r, start,end,top,wall,bottom);
                    if (!near || (flags & 8192 << side.ordinal()) != 0) continue;
                    float turn = (age % 16f) / 16f;
                    if (incoming) turn = 1 - turn;
                    float stripe = (turn * 2f - 1f) * .5f;
                    if (stripe < start || stripe >= end) continue;
                    arm(pose,output,light,side,x,y,z,r + .004f,stripe,Math.min(end,stripe+.073f),
                            hot ? 0xFFFFF194 : 0xFFB3FBFF, hot ? 0xFFFFB93E : 0xFF4EE1FF,wall);
                }
            }
        }
        private static void still(PoseStack.Pose pose, VertexConsumer out, int light, int ports, float x, float y,
                                  float z, float surface) {
            // A narrow clearance prevents coincident side faces on a pressurised tee.
            float r = .090f;
            float west = x - ((ports & 1 << Direction.WEST.ordinal()) != 0 ? .5f : r);
            float east = x + ((ports & 1 << Direction.EAST.ordinal()) != 0 ? .5f : r);
            float north = z - ((ports & 1 << Direction.NORTH.ordinal()) != 0 ? .5f : r);
            float south = z + ((ports & 1 << Direction.SOUTH.ordinal()) != 0 ? .5f : r);
            float foot = y - ((ports & 1 << Direction.DOWN.ordinal()) != 0 ? .5f : r);
            float head = y + Math.min(surface, (ports & 1 << Direction.UP.ordinal()) != 0 ? .5f : r);
            int top = 0xFF459EB9, body = 0xFF225D85, bed = 0xFF183858;
            if (head > foot) LiquidMesh.volume(pose,out,light,x-r,foot,z-r,x+r,head,z+r,top,body,bed);
            if (surface <= -r) return;
            float high = y + Math.min(r,surface), low = y-r;
            if (west < x-r) LiquidMesh.volume(pose,out,light,west,low,z-r,x-r,high,z+r,top,body,bed);
            if (east > x+r) LiquidMesh.volume(pose,out,light,x+r,low,z-r,east,high,z+r,top,body,bed);
            if (north < z-r) LiquidMesh.volume(pose,out,light,x-r,low,north,x+r,high,z-r,top,body,bed);
            if (south > z+r) LiquidMesh.volume(pose,out,light,x-r,low,z+r,x+r,high,south,top,body,bed);
        }
        private static void arm(PoseStack.Pose pose, VertexConsumer output, int light, Direction side,
                                float x, float y, float z, float r, float a, float b, int hi, int mid, int lo) {
            int dx = side.getStepX(), dy = side.getStepY(), dz = side.getStepZ();
            LiquidMesh.volume(pose, output, light,
                    x + (dx == 0 ? -r : dx > 0 ? a : -b),
                    y + (dy == 0 ? -r : dy > 0 ? a : -b),
                    z + (dz == 0 ? -r : dz > 0 ? a : -b),
                    x + (dx == 0 ? r : dx > 0 ? b : -a),
                    y + (dy == 0 ? r : dy > 0 ? b : -a),
                    z + (dz == 0 ? r : dz > 0 ? b : -a), hi, mid, lo);
        }
    }
}
