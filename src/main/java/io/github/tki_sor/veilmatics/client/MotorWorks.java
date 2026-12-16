package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.ElectricMotorBlock;
import io.github.tki_sor.veilmatics.server.ShaftClutchBlock;
import io.github.tki_sor.veilmatics.server.ShaftForkBlock;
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
        // Two successful strokes can coalesce into one block update.
        // A gap larger than two is only legal on the paired spindle.
        int paid = MotorTravel.spent(initial, after.getValue(ElectricMotorBlock.WORK), true);
        var previous = MOVING.remove(pos);
        if (paid == 0 || before.getValue(ElectricMotorBlock.FACING) != facing) return;
        long now = level.getGameTime();
        float engagement = previous == null ? 0 : previous.engagement(now, 0);
        var turn = new Turn(now, initial, paid, after, engagement);
        turn.trace(level, pos, facing);
        if (paid > 2 && !turn.paired) return;
        if (MOVING.size() >= 256) MOVING.pollFirstEntry();
        MOVING.put(pos.immutable(), turn);
    }

    private record Coupling(BlockPos pos, BlockState state, Direction axis, boolean gear) {}

    private static final class Turn {
        final long start;
        final int before, steps;
        final BlockState motor;
        boolean paired;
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

        private void clutchTrain(ClientLevel level, BlockPos at, Direction side, int length) {
            for (int i = length + 1; i <= PressRule.MAX_SHAFTS; ++i) {
                at = at.relative(side);
                if (!level.hasChunkAt(at)) break;
                var state = level.getBlockState(at);
                boolean clutch = state.getBlock() instanceof ShaftClutchBlock;
                if (!clutch && !state.is(ContentRegistry.SHAFT.get())
                        || state.getValue(RotatedPillarBlock.AXIS) != side.getAxis()) break;
                couplings.add(new Coupling(at, state, side, true));
                if (clutch && (!level.hasChunkAt(at.offset(1, 0, 1)) || !level.hasChunkAt(at.offset(1, 0, -1))
                        || !level.hasChunkAt(at.offset(-1, 0, 1)) || !level.hasChunkAt(at.offset(-1, 0, -1))
                        || level.hasNeighborSignal(at))) break;
            }
        }

        /// A paid stroke can cross one bevel gear. Never read outside loaded shaft blocks.
        void trace(ClientLevel level, BlockPos motorAt, Direction axis) {
            var pos = motorAt;
            boolean gear = false;
            for (int n = 1; n <= PressRule.MAX_SHAFTS; ++n) {
                pos = pos.relative(axis);
                if (!level.hasChunkAt(pos)) break;
                var part = level.getBlockState(pos);
                if (part.getBlock() instanceof ShaftForkBlock) {
                    if (gear || part.getValue(ShaftForkBlock.FACING) != axis) break;
                    var left = axis.getCounterClockWise();
                    var right = axis.getClockWise();
                    boolean a = ShaftForkBlock.engaged(part, left);
                    boolean b = ShaftForkBlock.engaged(part, right);
                    if (!a && !b) break;
                    paired = a && b;
                    couplings.add(new Coupling(pos, part, axis, true));
                    if (a) clutchTrain(level, pos, left, n);
                    if (b) clutchTrain(level, pos, right, n);
                    break;
                }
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
            double distance = pos.distToCenterSqr(camera);
            if (pos.getY() > WorkshopCutaway.ceiling() || distance > 45*45) continue;
            float amount = turn.engagement(now, partial);
            if (amount <= .05f) continue;
            float age = now - turn.start + partial;
            float angle = MotorTravel.degrees(turn.before, turn.steps, age);
            float rack = MotorTravel.rack(turn.motor.getValue(ElectricMotorBlock.WORK), turn.steps, age);
            if (frame == null) frame = new Frame();
            frame.add(event, pos, turn.motor.getValue(ElectricMotorBlock.FACING),
                    distance > 30*30 ? Kind.PILOT : Kind.MOTOR, angle, amount, rack);
            if (distance > (19 + PressRule.MAX_SHAFTS) * (19 + PressRule.MAX_SHAFTS)) continue;
            for (int i = 0; i < turn.couplings.size(); ++i) {
                var link = turn.couplings.get(i);
                if (!level.hasChunkAt(link.pos) || level.getBlockState(link.pos) != link.state) break;
                if (link.state.getBlock() instanceof ShaftElbowBlock) continue;
                var kind = link.state.getBlock() instanceof ShaftClutchBlock ? Kind.CLUTCH
                        : link.state.getBlock() instanceof ShaftForkBlock ? Kind.CROWN : Kind.KEYWAY;
                frame.add(event, link.pos, link.axis, kind, link.gear ? -angle : angle, amount, 0);
            }
        }
        if (frame != null && !frame.parts.isEmpty()) event.getRenderState().setRenderData(KEY, frame);
    }

    @SubscribeEvent public static void submit(SubmitCustomGeometryEvent event) {
        var frame = event.getLevelRenderState().getRenderData(KEY);
        if (frame != null) event.getSubmitNodeCollector().submitCustomGeometry(event.getPoseStack(),
                RenderTypes.entitySolid(LiquidMesh.SPRITE), frame::draw);
    }

    private enum Kind { MOTOR, PILOT, KEYWAY, CLUTCH, CROWN }

    private static final class Frame {
        final ArrayList<Part> parts = new ArrayList<>();

        void add(ExtractLevelRenderStateEvent event, BlockPos pos, Direction facing, Kind kind,
                 float angle, float amount, float rack) {
            var camera = event.getCamera().position();
            double distance = pos.distToCenterSqr(camera);
            if (distance > (kind == Kind.MOTOR || kind == Kind.PILOT ? 45*45 : 19*19)
                    || !event.getFrustum().isVisible(new AABB(pos))) return;
            float yaw = switch (facing) {
                case WEST -> 90;
                case EAST -> -90;
                case SOUTH -> 180;
                default -> 0;
            };
            parts.add(new Part((float) (pos.getX()+.5-camera.x), (float) (pos.getY()+.5-camera.y),
                    (float) (pos.getZ()+.5-camera.z), yaw, angle, amount, rack, kind, distance < 13*13,
                    LightCoordsUtil.getLightCoords(event.getLevel(), pos)));
        }

        void draw(PoseStack.Pose pose, VertexConsumer out) {
            for (var part : parts) part.draw(pose, out);
        }
    }

    private record Part(float x, float y, float z, float yaw, float angle, float amount, float rack, Kind kind,
                        boolean close, int light) {
        void draw(PoseStack.Pose base, VertexConsumer out) {
            var pin = base.copy();
            pin.translate(x, y, z);
            if (yaw != 0) pin.rotateDegrees(Axis.YP, yaw);
            pin.scale(1f/16, 1f/16, 1f/16);
            if (kind == Kind.CROWN) {
                // A brass crown rises through the gap in the two pawls.
                // The ceramic centre pin is baked into the foundation.
                pin.rotateDegrees(Axis.YP, angle);
                int teeth = close ? 8 : 4;
                float rise = 3.7f + amount * 2.65f;
                for (int i = 0; i < teeth; ++i) {
                    boolean lead = i == 0;
                    LiquidMesh.volume(pin, out, light, -.66f, 3.65f, 2.29f, .66f, rise, 3.85f,
                            lead ? 0xffb8fff5 : 0xffffd17c, lead ? 0xff2aa99c : 0xffcc813d, 0xff5f4136);
                    if (close) LiquidMesh.cap(pin, out, light, -.58f, rise + .015f, 3.25f, .62f, 3.77f,
                            lead ? 0xfff2fbd9 : 0xffffefb3);
                    pin.rotateDegrees(Axis.YP, 360f / teeth);
                }
                return;
            }
            if (kind == Kind.MOTOR || kind == Kind.PILOT) {
                // The existing terminal cover carries the light. Away from the
                // camera a paid motor draws this one face instead of a rotor.
                var lens = RunLight.WORK.still();
                LiquidMesh.cap(pin, out, lens.light(light), 4.05f, 6.80f, -4.28f, 7.20f, -3.22f, lens.top());
                if (kind == Kind.PILOT) return;
            }
            if (kind == Kind.MOTOR && close) {
                /// The follower lifts out of its channel only under torque. The front
                /// tell-tale remains brass while stopped with reserve in the motor.
                float centre = -2.5f + 8.5f * rack;
                float rise = 5.5f + .82f * amount;
                LiquidMesh.volume(pin, out, light, 4.35f, 5.3f, centre-.4f, 7.1f, rise, centre+.4f,
                        0xffffcf7b, 0xffc37537, 0xff834430);
                LiquidMesh.cap(pin, out, light, 5.35f, rise+.02f, centre-.35f, 6.4f, centre+.35f, 0xfffff3bd);
            }
            pin.rotateDegrees(Axis.ZP, angle);
            if (kind == Kind.MOTOR) {
                /// The two windings at z=4–6.25 and 10.75–12.5 stay bolted down.
                /// Four radial vanes rise between them in lockstep with the shaft.
                float end = 3.25f + 2.55f*amount;
                float front = -5.65f - .95f*amount;
                int pieces = close ? 4 : 2;
                for (int i = 0; i < pieces; ++i) {
                    boolean index = i == 0;
                    float rim = 2.7f + 2.95f * amount;
                    LiquidMesh.volume(pin, out, light, -.98f, 2.6f, -1.57f, .98f, rim, 2.56f,
                            index ? 0xff83e3d1 : 0xff84a3ad, index ? 0xff27867d : 0xff405971, 0xff192534);
                    if (close) LiquidMesh.cap(pin, out, light, -.98f, rim+.02f, -1.39f, -.46f, 2.42f,
                            index ? 0xffcdf2da : 0xffc8d4cb);
                    LiquidMesh.volume(pin, out, light, -.84f, 3.04f, front, .84f, end, -4.18f,
                            index ? 0xffffeeb3 : 0xffb5d9d2, index ? 0xffffb351 : 0xff478f99,
                            index ? 0xff99432e : 0xff1f3b57);
                    if (index && close)
                        LiquidMesh.volume(pin, out, light, -.48f, end-.52f, front-.12f, .48f, end-.08f, front,
                                0xfffdecac, 0xffefdd9b, 0xff9e5738);
                    pin.rotateDegrees(Axis.ZP, 360f/pieces);
                }
            } else {
                if (kind == Kind.KEYWAY) {
                    // One continuous milled flat, not another pair of bright
                    // rings at every block boundary. The end seats hide it.
                    float lift = 2.04f + .74f * amount;
                    LiquidMesh.volume(pin, out, light, -.56f, 1.86f, -7.98f, .56f, lift, 7.98f,
                            0xff93b8bc, 0xff577788, 0xff263a4d);
                    return;
                }
                float z0 = -5.8f;
                float reach = 2.2f + 1.55f*amount;
                LiquidMesh.volume(pin, out, light, -.68f, 2, z0, .68f, reach, z0+1.58f,
                        0xffffe4a3, 0xffe28c44, 0xff9b4732);
                if (close) LiquidMesh.volume(pin, out, light, -.65f, -reach, z0, .65f, -2, z0+1.58f,
                        0xffacf3e4, 0xff418d98, 0xff236273);
            }
        }
    }
}
