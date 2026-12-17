package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.CastingDiverterBlock;
import io.github.tki_sor.veilmatics.server.CastingTroughBlock;
import io.github.tki_sor.veilmatics.server.CastingTroughBlock.Section;
import io.github.tki_sor.veilmatics.server.PowerCableBlock;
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
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;

/// A travelling ribbon marks the last real pour. Dry channels have no renderer.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class HotStream {
    private static final int LIMIT = 128;
    private static final float FLOOR = 7.01f / 16;
    private static final ContextKey<Frame> KEY = new ContextKey<>(
            Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "hot_stream"));
    private static final ArrayDeque<Pour> ACTIVE = new ArrayDeque<>();
    private static @Nullable Level world;

    static { CastingTroughBlock.receiveOnClient(HotStream::poured); }

    private record Pour(Section[] path, AABB bounds, long tick, int distance, float size, boolean copper) {}

    private static void poured(Level level, BlockPos first, Direction in, boolean copper, int count, boolean mould) {
        if (level != world) {
            ACTIVE.clear();
            world = level;
        }
        var run = new ArrayList<Section>();
        int distance;
        if (mould) {
            var valve = PowerCableBlock.loaded(level, first);
            if (valve == null || !(valve.getBlock() instanceof CastingDiverterBlock)
                    || valve.getValue(CastingTroughBlock.FACING) != in.getOpposite()) return;
            run.add(new Section(first, in, CastingDiverterBlock.branch(valve), false));
            distance = 1;
        } else {
            var route = CastingTroughBlock.trace(level, first, in, run::add);
            if (route.failure() != null) return;
            distance = run.size() + first.getY() - route.end().getY();
        }
        if (ACTIVE.size() >= LIMIT) ACTIVE.removeFirst();
        ACTIVE.add(new Pour(run.toArray(Section[]::new), new AABB(first).inflate(distance + 1),
                level.getGameTime(), distance, Math.min(count, 4) * .5f + 1.5f, copper));
    }

    private static boolean matches(@Nullable BlockState state, Section link) {
        if (state == null) return false;
        if (state.getBlock() instanceof CastingDiverterBlock)
            return state.getValue(CastingTroughBlock.FACING) == link.in().getOpposite()
                    && (state.getValue(CastingTroughBlock.FACING) == link.out() || CastingDiverterBlock.branch(state) == link.out());
        return state.getBlock() instanceof CastingTroughBlock && state.getValue(CastingTroughBlock.FACING) == link.out();
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        ACTIVE.clear();
        world = null;
    }

    @SubscribeEvent public static void extract(ExtractLevelRenderStateEvent event) {
        if (ACTIVE.isEmpty()) return;
        var level = event.getLevel();
        if (level != world) {
            ACTIVE.clear();
            world = null;
            return;
        }
        long time = level.getGameTime();
        float partial = event.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        var camera = event.getCamera().position();
        int cutoff = WorkshopCutaway.ceiling();
        Frame frame = null;
        for (var it = ACTIVE.iterator(); it.hasNext();) {
            var pour = it.next();
            float front = (time - pour.tick + partial) * .62f;
            float tail = front - pour.size;
            if (front < 0 || tail >= pour.distance) {
                it.remove();
                continue;
            }
            if (!event.getFrustum().isVisible(pour.bounds)) continue;
            for (var link : pour.path) {
                if (front <= 0) break;
                var pos = link.pos();
                int span = link.falls() ? 2 : 1;
                if (tail < span && pos.getY() <= cutoff && pos.distToCenterSqr(camera) <= 48 * 48) {
                    var state = PowerCableBlock.loaded(level, pos);
                    if (!matches(state, link)) {
                        it.remove();
                        break;
                    }
                    if (frame == null) frame = new Frame();
                    float x = (float)(pos.getX() + .5 - camera.x);
                    float y = (float)(pos.getY() - camera.y) + FLOOR;
                    float z = (float)(pos.getZ() + .5 - camera.z);
                    frame.gutter(x, y, z, link.in(), .5f - front, .5f - tail, pour.copper);
                    frame.gutter(x, y, z, link.out(), tail - .5f, front - .5f, pour.copper);
                    if (link.falls() && front > 1 && tail < 2) {
                        float lipX = x + link.out().getStepX() * .54f, lipZ = z + link.out().getStepZ() * .54f;
                        frame.ribbon(lipX, y - Math.min(1, front-1), lipZ, lipX, y - Math.max(0, tail-1), lipZ, pour.copper);
                    }
                }
                tail -= span;
                front -= span;
            }
        }
        if (frame != null) event.getRenderState().setRenderData(KEY, frame);
    }

    @SubscribeEvent public static void submit(SubmitCustomGeometryEvent event) {
        var frame = event.getLevelRenderState().getRenderData(KEY);
        if (frame != null) event.getSubmitNodeCollector().submitCustomGeometry(event.getPoseStack(),
                net.minecraft.client.renderer.rendertype.RenderTypes.entitySolid(LiquidMesh.SPRITE), frame::draw);
    }

    private record Flume(float x0, float y0, float z0, float x1, float y1, float z1, boolean copper) {}

    /// Extraction owns all world access. Both strips are submitted together.
    private static final class Frame {
        private final ArrayList<Flume> spans = new ArrayList<>();

        void gutter(float x, float y, float z, Direction d, float from, float to, boolean copper) {
            float a = Math.max(0, from), b = Math.min(.5f, to);
            if (b <= a) return;
            ribbon(x + d.getStepX() * a, y, z + d.getStepZ() * a,
                    x + d.getStepX() * b, y, z + d.getStepZ() * b, copper);
        }

        void ribbon(float x, float y, float z, float u, float v, float w, boolean copper) {
            float halfX = x == u ? .152f : .005f;
            float halfZ = z == w ? .152f : .005f;
            spans.add(new Flume(Math.min(x,u)-halfX, y, Math.min(z,w)-halfZ,
                    Math.max(x,u)+halfX, v + .083f, Math.max(z,w)+halfZ, copper));
        }

        void draw(PoseStack.Pose pose, VertexConsumer out) {
            for (var p : spans) {
                LiquidMesh.solid(SolidView.RELATIVE, pose, out, LightCoordsUtil.FULL_BRIGHT,
                        p.x0, p.y0, p.z0, p.x1, p.y1, p.z1,
                        p.copper ? 0xffff984e : 0xffffd684, p.copper ? 0xffcd522a : 0xffe67838, 0xffa94427);
                float dx = p.x1 - p.x0 >= .30f ? .066f : 0;
                float dz = p.z1 - p.z0 >= .30f ? .066f : 0;
                LiquidMesh.solid(SolidView.RELATIVE, pose, out, LightCoordsUtil.FULL_BRIGHT,
                        p.x0+dx, p.y1, p.z0+dz, p.x1-dx, p.y1+.012f, p.z1-dz,
                        p.copper ? 0xffffcd78 : 0xffffedaf, 0xffffb861, 0xffe67838);
            }
        }
    }
}
