package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock;
import io.github.tki_sor.veilmatics.simulation.press.PressRule;
import io.github.tki_sor.veilmatics.simulation.press.PressStroke;
import java.lang.ref.WeakReference;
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
import org.jspecify.annotations.Nullable;

/// The iron billet and finished sheet are baked into the authoritative block states.
/// A blocked beam can arrive with its chunk. Only local progress changes move the ram.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class PressWorks {
    private static final ContextKey<Frame> KEY = new ContextKey<>(
            Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "press_works"));
    private static final LinkedHashMap<BlockPos, Stroke> MOVING = new LinkedHashMap<>();
    private static final LinkedHashMap<BlockPos, Direction> STOPS = new LinkedHashMap<>();
    // A powered stroke can be the last update before a portal. With no moving
    // presses in the destination we never enter extract's normal cleanup path.
    private static WeakReference<Level> current = new WeakReference<>(null);

    static {
        MechanicalPressBlock.receiveStops((level, pos, code) -> {
            select(level);
            if (code == 0) STOPS.remove(pos);
            else STOPS.put(pos.immutable(), Direction.from3DDataValue(code - 1));
        });
    }

    static @Nullable Direction stoppedAt(Level level, BlockPos pos) {
        return current.refersTo(level) ? STOPS.get(pos) : null;
    }

    private PressWorks() {}

    private static void select(@Nullable Level level) {
        if (level == null || current.get() != level) {
            MOVING.clear();
            STOPS.clear();
            current = new WeakReference<>(level);
        }
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        select(null);
    }

    public static void step(ClientLevel level, BlockPos pos, BlockState before, BlockState after) {
        select(level);
        var previous = MOVING.remove(pos);
        int progress = after.getValue(MechanicalPressBlock.PROGRESS);
        if (progress == PressRule.EMPTY) return;
        long now = level.getGameTime();
        float origin = previous == null ? 0 : previous.extension(now, 0);
        int prior = before.getValue(MechanicalPressBlock.PROGRESS);
        float offset = previous != null ? previous.pilot(now, 0, origin) - origin
                : prior > PressRule.EMPTY && prior < PressRule.READY ? 1 : 0;
        int ticks = PressStroke.duration(progress, after.getValue(MechanicalPressBlock.UPGRADED));
        if (MOVING.size() >= 512) MOVING.pollFirstEntry();
        boolean adjacent = prior + 1 == progress;
        // Only the final squeeze of the billet throws scale. Preserve its
        // time over the spring return; a preheated blank skips this strike.
        double contact = adjacent && progress == PressRule.HOT_FIRST_STROKE
                ? now + (double) ticks * PressStroke.CONTACT_PHASE
                : adjacent && previous != null && progress > PressRule.HOT_FIRST_STROKE
                        ? previous.contact : Double.POSITIVE_INFINITY;
        MOVING.put(pos.immutable(), new Stroke(now, origin, offset, after, progress, ticks, adjacent, contact));
    }

    private record Stroke(long start, float from, float offset, BlockState expected, int progress, int ticks, boolean adjacent,
                          double contact) {
        float pilot(long now, float partial, float depth) {
            return PressStroke.pilot(progress, offset, depth, (now - start + partial) / ticks);
        }

        float extension(long now, float partial) {
            return PressStroke.extension(from, progress, (now - start + partial) / ticks);
        }
    }

    @SubscribeEvent public static void extract(ExtractLevelRenderStateEvent event) {
        if (MOVING.isEmpty() && STOPS.isEmpty()) return;
        var level = event.getLevel();
        select(level);
        long now = level.getGameTime();
        var camera = event.getCamera().position();
        float partial = event.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        Frame frame = null;
        for (var it = MOVING.entrySet().iterator(); it.hasNext();) {
            var entry = it.next();
            var pos = entry.getKey();
            var stroke = entry.getValue();
            if (now < stroke.start || now - stroke.start >= stroke.ticks * 2L
                    || level.getBlockState(pos) != stroke.expected) {
                it.remove();
                continue;
            }
            double distance = pos.distToCenterSqr(camera);
            if (pos.getY() > WorkshopCutaway.ceiling() || distance > 40 * 40
                    || !event.getFrustum().isVisible(new AABB(pos))) continue;
            float extension = stroke.extension(now, partial);
            boolean close = distance <= 24 * 24;
            float crown = close ? PressStroke.crown(stroke.progress, extension,
                    stroke.adjacent && now - stroke.start < stroke.ticks) : 0;
            boolean cap = stroke.progress < PressRule.READY && camera.y > pos.getY() + .85;
            if (extension < .015f && crown < .005f && !cap) continue;
            if (frame == null) frame = new Frame();
            // The witness moves only while this client sees an actual paid stroke.
            var front = stroke.expected.getValue(MechanicalPressBlock.FACING);
            double age = now - stroke.contact + partial;
            float filings = distance < 12 * 12 && age >= 0 && age < WorkDust.WINDOW
                    && WorkDust.enabled() ? (float) age : -1;
            var pilot = now - stroke.start < stroke.ticks ? RunLight.WORK.still() : RunLight.OFF.still();
            frame.heads.add(new Head((float) (pos.getX() - camera.x), (float) (pos.getY() - camera.y),
                    (float) (pos.getZ() - camera.z), extension, LightCoordsUtil.getLightCoords(level, pos),
                    stroke.progress, crown, cap ? stroke.pilot(now, partial, extension) : -1, close, pilot, front, filings));
        }
        for (var it = STOPS.entrySet().iterator(); it.hasNext();) {
            var entry = it.next();
            var pos = entry.getKey();
            var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk == null) {
                it.remove();
                continue;
            }
            if (pos.getY() > WorkshopCutaway.ceiling() || pos.distToCenterSqr(camera) > 40 * 40
                    || !event.getFrustum().isVisible(new AABB(pos))) continue;
            var block = chunk.getBlockState(pos);
            if (!(block.getBlock() instanceof MechanicalPressBlock)) {
                it.remove();
                continue;
            }
            if (frame == null) frame = new Frame();
            var lens = RunLight.BLOCKED.at(now, partial, pos);
            frame.stops.add(new Stop((float) (pos.getX() + .5 - camera.x), (float) (pos.getY() - camera.y),
                    (float) (pos.getZ() + .5 - camera.z), block.getValue(MechanicalPressBlock.FACING), entry.getValue(),
                    block.getValue(MechanicalPressBlock.PROGRESS) == PressRule.READY,
                    lens.light(LightCoordsUtil.getLightCoords(level, pos)), lens.top()));
        }
        if (frame != null) event.getRenderState().setRenderData(KEY, frame);
    }

    @SubscribeEvent public static void submit(SubmitCustomGeometryEvent event) {
        var frame = event.getLevelRenderState().getRenderData(KEY);
        if (frame != null) event.getSubmitNodeCollector().submitCustomGeometry(event.getPoseStack(),
                RenderTypes.entitySolid(LiquidMesh.SPRITE), frame::draw);
    }

    private static final class Frame {
        final ArrayList<Head> heads = new ArrayList<>();
        final ArrayList<Stop> stops = new ArrayList<>();
        void draw(PoseStack.Pose pose, VertexConsumer out) {
            for (var head : heads) head.draw(pose, out);
            for (var stop : stops) stop.draw(pose, out);
        }
    }

    /// The receiver can hide the entire bed. Use the recessed beam lip or
    /// the bearing on the blocked side; vertical sockets use the paired stops.
    private record Stop(float x, float y, float z, Direction front, Direction outlet,
                        boolean sheet, int light, int colour) {
        void draw(PoseStack.Pose pose, VertexConsumer out) {
            if (outlet == Direction.DOWN) {
                for (int sign = -1; sign <= 1; sign += 2)
                    strip(pose, out, front, 5, 4.56F * sign, sheet ? 5.44F : 4.59F, .4F, 1.35F);
            } else if (outlet == Direction.UP) {
                strip(pose, out, front, 0, -6.08F, 15.98F, .6F, .66F);
                strip(pose, out, front, 0, 6.08F, 15.98F, .6F, .66F);
            } else if (outlet.getAxis() == front.getAxis()) {
                strip(pose, out, outlet, 2.92F, 0, 15.08F, 2.45F, .61F);
            } else strip(pose, out, outlet, 6.08F, 0, 15.98F, .66F, .6F);
        }

        private void strip(PoseStack.Pose pose, VertexConsumer out, Direction side, float along, float across,
                           float top, float width, float depth) {
            float dx = side.getStepX(), dz = side.getStepZ();
            float u = x + (dx * along - dz * across) / 16, v = z + (dz * along + dx * across) / 16;
            float w = (dx == 0 ? width : depth) / 16, h = (dz == 0 ? width : depth) / 16;
            LiquidMesh.cap(pose, out, light, u - w, y + top / 16, v - h, u + w, v + h, colour);
        }
    }

    private record Head(float x, float y, float z, float extension, int light,
                        int progress, float crown, float pin, boolean close, RunLight.Lens pilot,
                        Direction front, float filings) {
        private boolean alongZ() { return front.getAxis() == Direction.Axis.X; }

        void draw(PoseStack.Pose pose, VertexConsumer out) {
            if (crown > .005f) squeeze(pose, out);
            if (filings >= 0)
                WorkDust.HOT.draw(pose, out, light, x + .5F + .25F * front.getStepX(),
                        y + .29375F, z + .5F + .25F * front.getStepZ(), front, filings);
            if (pin >= 0) piston(pose, out);
            if (extension < .015f) return;
            float die = y + PressStroke.dieY(extension) / 16;
            LiquidMesh.solid(SolidView.RELATIVE, pose, out, light, x + .358f, die + .06f, z + .358f,
                    x + .642f, y + .716f, z + .642f, 0xfffdedce, 0xffaebcc3, 0xff675768);
            LiquidMesh.solid(SolidView.RELATIVE, pose, out, light, x + .242f, die + .025f, z + .242f,
                    x + .758f, die + .124f, z + .758f, 0xffffc57b, 0xffbd6341, 0xff663838);
            LiquidMesh.solid(SolidView.RELATIVE, pose, out, light, x + .262f, die, z + .262f,
                    x + .738f, die + .026f, z + .738f, 0xffb1baba, 0xff5c7479, 0xff243543);
            if (pin >= 0 && close) {
                float end = PressStroke.WEDGE_SEAT / 16;
                float tip = PressStroke.wedgeTip(extension) / 16;
                wedge(pose, out, end, tip);
                wedge(pose, out, 1 - tip, 1 - end);
            }
        }

        /// The pilot shares the die's paid stroke, not the world clock. Its
        /// collar lands above 12.37. Both upgrade marks sit on the shoulders.
        /// At full drop even the tip still covers the recessed steel core.
        private void piston(PoseStack.Pose pose, VertexConsumer out) {
            float down = 2.12F * pin;
            float rim = (close ? 14.94F : 14.65F) - down;
            sleeve(pose,out,6.49F,12.37F,14.65F-down,0xffd2e2e3,0xffa3b8c4,0xff48586b);
            if (close) sleeve(pose,out,6.09F,14.65F-down,rim,0xff345460,0xff233d48,0xff12232b);
            // Only the thin bearing shoulder takes light; the solid iron
            // centre stays matte. Retain that read as the wedges fall away.
            float edge = 6.09F / 16;
            LiquidMesh.solid(SolidView.RELATIVE,pose,out,pilot.light(light),
                    x+edge,y+rim/16,z+edge, x+1-edge,y+(15.43F-down)/16,z+1-edge,
                    pilot.top(),pilot.side(),pilot.shade());
            sleeve(pose,out,6.54F,15.43F-down,15.64F-down,0xffd6e4e3,0xffb6cad1,0xff849aaa);
        }

        private void sleeve(PoseStack.Pose pose, VertexConsumer out, float edge, float bottom,
                            float top, int lit, int side, int shade) {
            float inset = edge / 16;
            LiquidMesh.solid(SolidView.RELATIVE,pose,out,light,x+inset,y+bottom/16,z+inset,
                    x+1-inset,y+top/16,z+1-inset,lit,side,shade);
        }

        /// The ingot retains its old crown until contact. Only its excess height is
        /// dynamic: the widened foot and all settled stock stay in the chunk mesh.
        private void squeeze(PoseStack.Pose pose, VertexConsumer out) {
            float seat = PressStroke.stockTop(progress);
            float remaining = Math.clamp(crown / (PressStroke.stockTop(progress - 1) - seat), 0, 1);
            float width = switch (progress) {
                case 3 -> 2.35f;
                case 4 -> 3.70f - .20f * remaining;
                default -> 4 - .30f * remaining;
            };
            float length = switch (progress) {
                case 3 -> 1.50f;
                case 4 -> 3.25f - .75f * remaining;
                default -> 4 - .75f * remaining;
            };
            float hx = (alongZ() ? length : width) / 16, hz = (alongZ() ? width : length) / 16;
            LiquidMesh.solid(SolidView.RELATIVE, pose, out, light,
                    x + .5f - hx, y + (seat - .012f) / 16, z + .5f - hz,
                    x + .5f + hx, y + (seat + crown) / 16, z + .5f + hz, 0xfff5f2df, 0xffbfc9c8, 0xff8597a3);
        }

        /// Guide shoes stop short of the centre well, even at full compression.
        private void wedge(PoseStack.Pose pose, VertexConsumer out, float from, float to) {
            float side = 6.42f / 16;
            LiquidMesh.solid(SolidView.RELATIVE, pose, out, light, x + (alongZ() ? side : from), y + 14.26f / 16,
                    z + (alongZ() ? from : side), x + (alongZ() ? 1 - side : to), y + 14.98f / 16,
                    z + (alongZ() ? to : 1 - side), 0xffd49961, 0xff995d36, 0xff70513c);
        }
    }
}
