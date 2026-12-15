package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.ElectricMotorBlock;
import io.github.tki_sor.veilmatics.server.ShaftClutchBlock;
import io.github.tki_sor.veilmatics.server.ShaftElbowBlock;
import io.github.tki_sor.veilmatics.simulation.press.MotorTravel;
import io.github.tki_sor.veilmatics.simulation.press.PressRule;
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
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;
import org.jspecify.annotations.Nullable;

/// Only a change in the motor's real reserve moves the clutch dogs. No ticking block
/// entities, per-frame shaft searches or extra packets. A static motor is baked terrain.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class MotorWorks {
    private static final ContextKey<Frame> KEY = new ContextKey<>(
            Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "motor_clutch"));
    private static final LinkedHashMap<BlockPos, Turn> MOVING = new LinkedHashMap<>();
    private static WeakReference<ClientLevel> current = new WeakReference<>(null);

    private MotorWorks() {}

    private static void select(@Nullable ClientLevel level) {
        if (level == null || current.get() != level) {
            MOVING.clear();
            current = new WeakReference<>(level);
        }
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        select(null);
    }

    public static void step(ClientLevel level, BlockPos pos, BlockState before, BlockState after) {
        select(level);
        var facing = after.getValue(ElectricMotorBlock.FACING);
        int initial = before.getValue(ElectricMotorBlock.WORK);
        int paid = MotorTravel.spent(initial, after.getValue(ElectricMotorBlock.WORK));
        var previous = MOVING.remove(pos);
        if (paid == 0 || before.getValue(ElectricMotorBlock.FACING) != facing) return;
        long now = level.getGameTime();
        float engagement = previous == null ? 0 : previous.engagement(now, 0);
        var turn = new Turn(now, initial, paid, after, engagement);
        turn.trace(level, pos, facing);
        if (MOVING.size() >= 256) MOVING.pollFirstEntry();
        MOVING.put(pos.immutable(), turn);
    }

    private record Coupling(BlockPos pos, BlockState state, Direction axis, boolean gear) {}

    private static final class Turn {
        final long start;
        final int before, steps;
        final BlockState motor;
        final float from;
        final ArrayList<Coupling> couplings = new ArrayList<>(3);

        Turn(long start, int before, int steps, BlockState motor, float from) {
            this.start = start;
            this.before = before;
            this.steps = steps;
            this.motor = motor;
            this.from = from;
        }

        float engagement(long now, float partial) {
            return MotorTravel.engagement(from, steps, now - start + partial);
        }

        /// A paid stroke can cross one bevel gear. Never read outside loaded shaft blocks.
        void trace(ClientLevel level, BlockPos motorAt, Direction axis) {
            var pos = motorAt;
            boolean gear = false;
            for (int n = 1; n <= PressRule.MAX_SHAFTS; ++n) {
                pos = pos.relative(axis);
                if (!level.hasChunkAt(pos)) break;
                var part = level.getBlockState(pos);
                if (part.getBlock() instanceof ShaftElbowBlock) {
                    if (gear || n == 1) break;
                    var exit = ShaftElbowBlock.otherPort(part.getValue(ShaftElbowBlock.FACING), axis.getOpposite());
                    if (exit == null) break;
                    axis = exit;
                    gear = true;
                    couplings.add(new Coupling(pos, part, axis, true));
                } else if ((part.is(ContentRegistry.SHAFT.get()) || part.getBlock() instanceof ShaftClutchBlock)
                        && part.getValue(RotatedPillarBlock.AXIS) == axis.getAxis())
                    couplings.add(new Coupling(pos, part, axis, gear));
                else break;
            }
        }
    }

    @SubscribeEvent public static void extract(ExtractLevelRenderStateEvent event) {
        if (MOVING.isEmpty()) return;
        var level = event.getLevel();
        select(level);
        long now = level.getGameTime();
        var camera = event.getCamera().position();
        float partial = event.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        Frame frame = null;
        for (var it = MOVING.entrySet().iterator(); it.hasNext();) {
            var entry = it.next();
            var pos = entry.getKey();
            var turn = entry.getValue();
            if (now < turn.start || now - turn.start >= PressRule.STEP_TICKS + MotorTravel.REST_TICKS
                    || !level.hasChunkAt(pos) || level.getBlockState(pos) != turn.motor) {
                it.remove();
                continue;
            }
            if (pos.getY() > WorkshopCutaway.ceiling() || pos.distToCenterSqr(camera) > 36*36) continue;
            float amount = turn.engagement(now, partial);
            if (amount <= .05f) continue;
            float angle = MotorTravel.degrees(turn.before, turn.steps, now - turn.start + partial);
            if (frame == null) frame = new Frame();
            frame.add(event, pos, turn.motor.getValue(ElectricMotorBlock.FACING), Kind.MOTOR, angle, amount);
            for (int i = 0; i < turn.couplings.size(); ++i) {
                var link = turn.couplings.get(i);
                if (!level.hasChunkAt(link.pos) || level.getBlockState(link.pos) != link.state) break;
                if (link.state.getBlock() instanceof ShaftElbowBlock) continue;
                var kind = link.state.getBlock() instanceof ShaftClutchBlock ? Kind.CLUTCH : Kind.COLLAR;
                frame.add(event, link.pos, link.axis, kind, link.gear ? -angle : angle, amount);
            }
        }
        if (frame != null && !frame.parts.isEmpty()) event.getRenderState().setRenderData(KEY, frame);
    }

    @SubscribeEvent public static void submit(SubmitCustomGeometryEvent event) {
        var frame = event.getLevelRenderState().getRenderData(KEY);
        if (frame != null) event.getSubmitNodeCollector().submitCustomGeometry(event.getPoseStack(),
                RenderTypes.entitySolid(LiquidMesh.SPRITE), frame::draw);
    }

    private enum Kind { MOTOR, COLLAR, CLUTCH }

    private static final class Frame {
        final ArrayList<Part> parts = new ArrayList<>();

        void add(ExtractLevelRenderStateEvent event, BlockPos pos, Direction facing, Kind kind,
                 float angle, float amount) {
            var camera = event.getCamera().position();
            double distance = pos.distToCenterSqr(camera);
            if (distance > (kind == Kind.MOTOR ? 30*30 : 19*19)
                    || !event.getFrustum().isVisible(new AABB(pos))) return;
            float yaw = switch (facing) {
                case WEST -> 90;
                case EAST -> -90;
                case SOUTH -> 180;
                default -> 0;
            };
            parts.add(new Part((float) (pos.getX()+.5-camera.x), (float) (pos.getY()+.5-camera.y),
                    (float) (pos.getZ()+.5-camera.z), yaw, angle, amount, kind, distance < 13*13,
                    LightCoordsUtil.getLightCoords(event.getLevel(), pos)));
        }

        void draw(PoseStack.Pose pose, VertexConsumer out) {
            for (var part : parts) part.draw(pose, out);
        }
    }

    private record Part(float x, float y, float z, float yaw, float angle, float amount, Kind kind,
                        boolean close, int light) {
        void draw(PoseStack.Pose base, VertexConsumer out) {
            var pin = base.copy();
            pin.translate(x, y, z);
            if (yaw != 0) pin.rotateDegrees(Axis.YP, yaw);
            pin.rotateDegrees(Axis.ZP, angle);
            pin.scale(1f/16, 1f/16, 1f/16);
            if (kind == Kind.MOTOR) {
                /// Radial dogs fold back into the octagonal drum after the final stroke.
                float end = 3.9f + 1.9f*amount;
                float front = -5.75f - .85f*amount;
                int pieces = close ? 4 : 2;
                for (int i = 0; i < pieces; ++i) {
                    boolean index = i == 0;
                    LiquidMesh.volume(pin, out, light, -.84f, 3.1f, front, .84f, end, -3.8f,
                            index ? 0xffffeeb3 : 0xffb5d9d2, index ? 0xffffb351 : 0xff478f99,
                            index ? 0xff99432e : 0xff1f3b57);
                    if (index && close)
                        LiquidMesh.volume(pin, out, light, -.48f, end-.52f, front-.12f, .48f, end-.08f, front,
                                0xfffdecac, 0xffefdd9b, 0xff9e5738);
                    pin.rotateDegrees(Axis.ZP, 360f/pieces);
                }
            } else {
                float z0 = kind == Kind.CLUTCH ? -5.8f : -.79f;
                float reach = 2.2f + 1.55f*amount;
                LiquidMesh.volume(pin, out, light, -.68f, 2, z0, .68f, reach, z0+1.58f,
                        0xffffe4a3, 0xffe28c44, 0xff9b4732);
                if (close) LiquidMesh.volume(pin, out, light, -.65f, -reach, z0, .65f, -2, z0+1.58f,
                        0xffacf3e4, 0xff418d98, 0xff236273);
            }
        }
    }
}
