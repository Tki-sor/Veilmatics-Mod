package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.ElectricMotorBlock;
import io.github.tki_sor.veilmatics.server.HydraulicDrive;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock;
import io.github.tki_sor.veilmatics.server.MoonResonatorBlock;
import io.github.tki_sor.veilmatics.server.PowerCableBlock;
import io.github.tki_sor.veilmatics.server.ResonatorSlide;
import io.github.tki_sor.veilmatics.server.ShaftClutchBlock;
import io.github.tki_sor.veilmatics.server.ShaftForkBlock;
import io.github.tki_sor.veilmatics.server.ShaftElbowBlock;
import io.github.tki_sor.veilmatics.simulation.MoonCycle;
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
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;
import org.jspecify.annotations.Nullable;

/// Only a paid motor step or water stroke moves the clutch dogs. No ticking block
/// entities, per-frame shaft searches or extra packets. A static motor is baked terrain.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class MotorWorks {
    private static final ContextKey<Frame> KEY = new ContextKey<>(
            Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "motor_clutch"));
    private static final int LINK_RADIUS = 27;
    private static final int SHAFT_RANGE = LINK_RADIUS + PressRule.MAX_SHAFTS;
    private static final LinkedHashMap<BlockPos, Turn> MOVING = new LinkedHashMap<>();
    private static final LinkedHashMap<BlockPos, WaterTurn> WATER = new LinkedHashMap<>();
    private static WeakReference<ClientLevel> current = new WeakReference<>(null);

    private MotorWorks() {}

    private static void select(@Nullable ClientLevel level) {
        if (level == null || current.get() != level) {
            MOVING.clear();
            WATER.clear();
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
                var state = PowerCableBlock.loaded(level, at);
                if (state == null) break;
                boolean clutch = state.getBlock() instanceof ShaftClutchBlock;
                if (!clutch && !state.is(ContentRegistry.SHAFT.get())
                        || state.getValue(RotatedPillarBlock.AXIS) != side.getAxis()) break;
                /// The dog is on the output side. A released clutch must not
                /// turn because the sibling branch paid for a stroke.
                if (clutch && (!ChunkView.loaded(level, at, 2) || level.hasNeighborSignal(at))) break;
                couplings.add(new Coupling(at, state, side, true));
            }
        }

        /// A paid stroke can cross one bevel gear. Never read outside loaded shaft blocks.
        void trace(ClientLevel level, BlockPos motorAt, Direction axis) {
            var pos = motorAt;
            boolean gear = false;
            for (int n = 1; n <= PressRule.MAX_SHAFTS; ++n) {
                pos = pos.relative(axis);
                var part = PowerCableBlock.loaded(level, pos);
                if (part == null) break;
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

    /// Follow only the inlet that supplied this stroke. A nearby spinning
    /// wheel is not evidence of a load on its shaft.
    static void water(BlockEntity machine, @Nullable Direction inlet, long paid, int duration, Vec3 camera) {
        if (inlet == null || !inlet.getAxis().isHorizontal() || !(machine.getLevel() instanceof ClientLevel level)) return;
        long now = level.getGameTime();
        if (paid <= now - duration || paid > now) return;
        var bed = machine.getBlockPos();
        if (bed.distToCenterSqr(camera) >= SHAFT_RANGE * SHAFT_RANGE) return;
        var owner = machine.getBlockState();
        select(level);
        var previous = WATER.get(bed);
        if (previous != null && previous.start == paid && previous.owner == owner) return;
        engage(level, bed, owner, inlet, paid, duration, false);
    }

    /// Presses and resonators already send their stroke in the block state.
    /// Resolve the same right-hand priority once, when the work arrives.
    public static void crank(ClientLevel level, BlockPos bed, BlockState before, BlockState after) {
        Direction front;
        int duration;
        if (after.getBlock() instanceof MoonResonatorBlock) {
            front = after.getValue(MoonResonatorBlock.FACING);
            int steps = after.getValue(MoonResonatorBlock.PROGRESS) - before.getValue(MoonResonatorBlock.PROGRESS);
            if (before.getValue(MoonResonatorBlock.FACING) != front
                    || Math.floorMod(steps, MoonCycle.RESONANCE_STEPS) != 1) return;
            duration = MoonCycle.RESONANCE_TICKS;
        } else {
            front = after.getValue(MechanicalPressBlock.FACING);
            int prior = before.getValue(MechanicalPressBlock.PROGRESS);
            int next = after.getValue(MechanicalPressBlock.PROGRESS);
            if (before.getValue(MechanicalPressBlock.FACING) != front
                    || next != prior + 1 && !(prior == PressRule.EMPTY && next == PressRule.HOT_FIRST_STROKE)) return;
            duration = PressRule.stepTicks(prior, after.getValue(MechanicalPressBlock.UPGRADED));
        }
        select(level);
        long now = level.getGameTime();
        var right = front.getClockWise();
        if (engage(level, bed, after, right, now, duration, true) == Route.DRY)
            engage(level, bed, after, right.getOpposite(), now, duration, true);
    }

    private enum Route { DRY, UNSEEN, DRIVEN }

    private static Route engage(ClientLevel level, BlockPos bed, BlockState owner, Direction inlet,
                                long paid, int duration, boolean checkWheel) {
        ArrayList<Coupling> path = null;
        var axis = inlet;
        var p = bed;
        int bend = 0;
        for (int n = 1; n <= PressRule.MAX_SHAFTS + 1; n++) {
            p = p.relative(axis);
            var block = PowerCableBlock.loaded(level, p);
            if (block == null) return Route.UNSEEN;
            if (block.is(ContentRegistry.WATER_WHEEL.get())) {
                if (path == null || n <= bend + 1 || block.getValue(RotatedPillarBlock.AXIS) != axis.getAxis())
                    return Route.DRY;
                if (checkWheel && HydroKinetics.torque(level, p, axis.getAxis()) == 0)
                    return ChunkView.loaded(level, p, 1) ? Route.DRY : Route.UNSEEN;
                if (WATER.size() >= 256 && !WATER.containsKey(bed)) WATER.pollFirstEntry();
                WATER.put(bed.immutable(), new WaterTurn(paid, duration, owner, p, block, axis, bend > 0, path));
                return Route.DRIVEN;
            }
            var back = axis.getOpposite();
            boolean bent = bend > 0;
            if (block.getBlock() instanceof ShaftElbowBlock) {
                if (bent || n == 1 || n >= PressRule.MAX_SHAFTS) return Route.DRY;
                var other = ShaftElbowBlock.otherPort(block.getValue(ShaftElbowBlock.FACING), back);
                if (other == null) return Route.DRY;
                axis = other;
                bend = n;
            } else {
                boolean clutch = block.getBlock() instanceof ShaftClutchBlock;
                if (!clutch && !block.is(ContentRegistry.SHAFT.get())
                        || block.getValue(RotatedPillarBlock.AXIS) != axis.getAxis()) return Route.DRY;
                if (clutch) {
                    if (!ChunkView.loaded(level, p, 2)) return Route.UNSEEN;
                    if (level.hasNeighborSignal(p)) return Route.DRY;
                }
            }
            if (path == null) path = new ArrayList<>(3);
            path.add(new Coupling(p, block, back, bent));
        }
        return Route.DRY;
    }

    private record WaterTurn(long start, int duration, BlockState owner, BlockPos source, BlockState wheel, Direction axis,
                             boolean bent, ArrayList<Coupling> path) {
        boolean intact(ClientLevel level) {
            if (PowerCableBlock.loaded(level, source) != wheel) return false;
            for (var link : path) {
                if (PowerCableBlock.loaded(level, link.pos) != link.state) return false;
                if (link.state.getBlock() instanceof ShaftClutchBlock &&
                        (!ChunkView.loaded(level, link.pos, 2) || level.hasNeighborSignal(link.pos))) return false;
            }
            return true;
        }

        void submit(ExtractLevelRenderStateEvent event, Frame frame, long now, float partial) {
            var level = event.getLevel();
            if (!(level.getBlockEntity(source) instanceof HydraulicDrive wheelDrive)) return;
            var rim = wheelDrive.rim();
            if (rim.needsContact(now)) rim.sample(now, HydroKinetics.torque(level, source, axis.getAxis()));
            float angle = (axis.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 360 : -360)
                    * (WorkshopMotion.reduced() ? 0 : rim.turns(now, partial));
            for (var link : path) {
                if (link.state.getBlock() instanceof ShaftElbowBlock) {
                    frame.add(event, link.pos, link.state.getValue(ShaftElbowBlock.FACING), Kind.ELBOW, 0, 1, 0, true);
                } else {
                    var part = link.state.getBlock() instanceof ShaftClutchBlock ? Kind.CLUTCH : Kind.KEYWAY;
                    frame.add(event, link.pos, link.axis, part, link.gear == bent ? angle : -angle, 1, 0, true);
                }
            }
        }
    }

    @SubscribeEvent public static void extract(ExtractLevelRenderStateEvent event) {
        if (MOVING.isEmpty() && WATER.isEmpty()) return;
        var level = event.getLevel();
        select(level);
        long now = level.getGameTime();
        var camera = event.getCamera().position();
        float partial = event.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        Frame frame = null;
        for (var it = WATER.entrySet().iterator(); it.hasNext();) {
            var entry = it.next();
            var bed = entry.getKey();
            var turn = entry.getValue();
            if (now < turn.start || now - turn.start >= turn.duration || PowerCableBlock.loaded(level, bed) != turn.owner) {
                it.remove();
                continue;
            }
            if (bed.getY() > WorkshopCutaway.ceiling() || bed.distToCenterSqr(camera) > SHAFT_RANGE * SHAFT_RANGE) continue;
            if (!turn.intact(level) || turn.owner.getBlock() instanceof MoonResonatorBlock
                    && (!(level.getBlockEntity(bed) instanceof ResonatorSlide slide) || !slide.live(now))) {
                it.remove();
                continue;
            }
            if (frame == null) frame = new Frame();
            turn.submit(event, frame, now, partial);
        }
        for (var it = MOVING.entrySet().iterator(); it.hasNext();) {
            var entry = it.next();
            var pos = entry.getKey();
            var turn = entry.getValue();
            if (now < turn.start || now - turn.start >= PressRule.STEP_TICKS + MotorTravel.REST_TICKS
                    || PowerCableBlock.loaded(level, pos) != turn.motor) {
                it.remove();
                continue;
            }
            double distance = pos.distToCenterSqr(camera);
            if (pos.getY() > WorkshopCutaway.ceiling() || distance > 45*45) continue;
            float age = now - turn.start + partial;
            float amount = turn.engagement(now, partial);
            /// A half step lands on alternating two- and three-tick boundaries.
            /// Keep the indicator steady between them, not through the spring return.
            boolean driving = age < Math.ceil(MotorTravel.duration(turn.steps));
            if (!driving && (amount <= .05f || distance > 30*30)) continue;
            float angle = MotorTravel.degrees(turn.before, turn.steps, age);
            float rack = MotorTravel.rack(turn.motor.getValue(ElectricMotorBlock.WORK), turn.steps, age);
            if (frame == null) frame = new Frame();
            frame.add(event, pos, turn.motor.getValue(ElectricMotorBlock.FACING),
                    distance > 30*30 ? Kind.PILOT : Kind.MOTOR, angle, amount, rack, driving);
            if (distance > SHAFT_RANGE * SHAFT_RANGE) continue;
            for (int i = 0; i < turn.couplings.size(); ++i) {
                var link = turn.couplings.get(i);
                if (PowerCableBlock.loaded(level, link.pos) != link.state) {
                    if (!turn.paired || link.axis == turn.motor.getValue(ElectricMotorBlock.FACING)) break;
                    /// An unloaded branch cannot stop its neighbour.
                    while (i+1 < turn.couplings.size() && turn.couplings.get(i+1).axis == link.axis) ++i;
                    continue;
                }
                if (link.state.getBlock() instanceof ShaftElbowBlock) {
                    if (driving) frame.add(event, link.pos, link.state.getValue(ShaftElbowBlock.FACING),
                            Kind.ELBOW, 0, amount, 0, true);
                    continue;
                }
                var kind = link.state.getBlock() instanceof ShaftClutchBlock ? Kind.CLUTCH
                        : link.state.getBlock() instanceof ShaftForkBlock ? Kind.CROWN : Kind.KEYWAY;
                frame.add(event, link.pos, link.axis, kind, link.gear ? -angle : angle, amount, 0, driving);
            }
        }
        if (frame != null && !frame.parts.isEmpty()) event.getRenderState().setRenderData(KEY, frame);
    }

    @SubscribeEvent public static void submit(SubmitCustomGeometryEvent event) {
        var frame = event.getLevelRenderState().getRenderData(KEY);
        if (frame != null) event.getSubmitNodeCollector().submitCustomGeometry(event.getPoseStack(),
                RenderTypes.entitySolid(LiquidMesh.SPRITE), frame::draw);
    }

    /// Keep the same eye-space geometry and lighting as a powered shaft in the world.
    static void display(PoseStack.Pose pose, VertexConsumer out, Vec3 eye,
                        float angle, float amount, float rack, boolean engaged) {
        var frame = pose.copy();
        float x = (float) eye.x, y = (float) eye.y, z = (float) eye.z;
        frame.translate(x, y, z);
        for (int i = 0; i < 2; i++) {
            var part = new Part(i - x, -y, -z, Direction.EAST, angle, amount, rack,
                    i == 0 ? Kind.MOTOR : Kind.KEYWAY, engaged, true, LightCoordsUtil.FULL_BRIGHT);
            part.draw(frame, out);
        }
    }

    private enum Kind { MOTOR, PILOT, KEYWAY, CLUTCH, CROWN, ELBOW }

    private static final class Frame {
        final ArrayList<Part> parts = new ArrayList<>();

        void add(ExtractLevelRenderStateEvent event, BlockPos pos, Direction facing, Kind kind,
                 float angle, float amount, float rack, boolean driving) {
            var camera = event.getCamera().position();
            double distance = pos.distToCenterSqr(camera);
            if (distance > (kind == Kind.MOTOR || kind == Kind.PILOT ? 45*45 : LINK_RADIUS*LINK_RADIUS)
                    || !event.getFrustum().isVisible(new AABB(pos))) return;
            parts.add(new Part((float) (pos.getX()+.5-camera.x), (float) (pos.getY()+.5-camera.y),
                    (float) (pos.getZ()+.5-camera.z), facing, angle, amount, rack, kind, driving, distance < 13*13,
                    LightCoordsUtil.getLightCoords(event.getLevel(), pos)));
        }

        void draw(PoseStack.Pose pose, VertexConsumer out) {
            for (var part : parts) part.draw(pose, out);
        }
    }

    private record Part(float x, float y, float z, Direction facing, float angle, float amount, float rack, Kind kind,
                        boolean driving, boolean close, int light) {
        void draw(PoseStack.Pose base, VertexConsumer out) {
            var pin = base.copy();
            pin.translate(x, y, z);
            if (facing != Direction.NORTH) pin.rotateDegrees(Axis.YP, switch (facing) {
                case WEST -> 90;
                case EAST -> -90;
                default -> 180;
            });
            pin.scale(1f/16, 1f/16, 1f/16);
            var lens = (driving ? RunLight.WORK : RunLight.OFF).still();
            var eye = new SolidView(16*(x*facing.getStepZ()-z*facing.getStepX()), -16*y,
                    16*(x*facing.getStepX()+z*facing.getStepZ()));
            if (kind == Kind.ELBOW) {
                /// The copper mitre catches the light where the two shafts meet.
                int lit = lens.light(light);
                if (eye.y() <= 5.05) return;
                LiquidMesh.cap(pin, out, lit, -.54f, 5.05f, -4.8f, .54f, .54f, lens.side());
                LiquidMesh.cap(pin, out, lit, .54f, 5.05f, -.54f, 4.8f, .54f, lens.side());
                return;
            }
            if (kind == Kind.MOTOR || kind == Kind.PILOT) {
                terminal(pin, out, eye, lens);
                if (kind == Kind.PILOT) return;
            }
            double radians = Math.toRadians(angle);
            double c = Math.cos(radians), s = Math.sin(radians);
            if (kind == Kind.CROWN) {
                pin.rotateDegrees(Axis.YP, angle);
                crown(pin, out, new SolidView(c*eye.x()-s*eye.z(), eye.y(), s*eye.x()+c*eye.z()), lens);
                return;
            }
            pin.rotateDegrees(Axis.ZP, angle);
            eye = new SolidView(c*eye.x()+s*eye.y(), c*eye.y()-s*eye.x(), eye.z());
            if (kind == Kind.MOTOR) rotor(pin, out, eye, lens);
            else if (kind == Kind.KEYWAY) shaft(pin, out, eye, lens);
            else clutch(pin, out, eye);
        }

        private void terminal(PoseStack.Pose pin, VertexConsumer out, SolidView eye, RunLight.Lens lens) {
            int lit = lens.light(light);
            /// The moving contact runs over a live strip. At rest the baked
            /// terminal is brass for stored work, dark for an empty motor.
            float centre = -2.5f + 8.5f * rack;
            if (driving && eye.y() > 5.56f) {
                if (eye.y() > 6.80f) LiquidMesh.cap(pin, out, lit, 4.05f, 6.80f, -4.28f, 7.20f, -3.22f, lens.top());
                LiquidMesh.cap(pin, out, lit, 4.97f, 5.56f, -2.76f, 6.48f, centre, lens.side());
            }
            if (close) {
                float rise = 5.58f + .82f * amount;
                LiquidMesh.solid(eye, pin, out, light, 4.35f, 5.3f, centre-.4f, 7.1f, rise, centre+.4f,
                        0xffffcf7b, 0xffc37537, 0xff834430);
                if (eye.y() > rise) LiquidMesh.cap(pin, out, light, 5.35f, rise+.02f, centre-.35f, 6.4f,
                        centre+.35f, 0xfffff3bd);
            }
        }

        private void rotor(PoseStack.Pose pin, VertexConsumer out, SolidView eye, RunLight.Lens lens) {
            int lit = lens.light(light);
            /// The two windings at z=4–6.25 and 10.75–12.5 stay bolted down.
            /// Four radial vanes rise between them in lockstep with the shaft.
            float end = 3.25f + 2.55f*amount;
            float front = -5.65f - .95f*amount;
            int pieces = close ? 4 : 2;
            for (int i = 0; i < pieces; ++i) {
                boolean index = i == 0;
                float rim = 2.7f + 2.95f * amount;
                LiquidMesh.solid(eye, pin, out, index ? lit : light, -.98f, 2.6f, -1.57f, .98f, rim, 2.56f,
                        index ? lens.top() : 0xff84a3ad, index ? lens.side() : 0xff405971, 0xff192534);
                if (close && eye.y() > rim) LiquidMesh.cap(pin, out, light, -.98f, rim+.02f, -1.39f, -.46f, 2.42f,
                        index ? 0xffcdf2da : 0xffc8d4cb);
                LiquidMesh.solid(eye, pin, out, light, -.84f, 3.04f, front, .84f, end, -4.18f,
                        index ? 0xffffeeb3 : 0xffb5d9d2, index ? 0xffffb351 : 0xff478f99,
                        index ? 0xff99432e : 0xff1f3b57);
                if (index && close)
                    LiquidMesh.solid(eye, pin, out, light, -.48f, end-.52f, front-.12f, .48f, end-.08f, front,
                            0xfffdecac, 0xffefdd9b, 0xff9e5738);
                pin.rotateDegrees(Axis.ZP, 360f/pieces);
                eye = close ? quarter(eye) : new SolidView(-eye.x(), -eye.y(), eye.z());
            }
        }

        private void crown(PoseStack.Pose pin, VertexConsumer out, SolidView eye, RunLight.Lens lens) {
            int lit = lens.light(light);
            /// The witness tooth rises between the two stationary pawls.
            int teeth = close ? 8 : 4;
            double diagonal = Math.sqrt(.5);
            float rise = 3.7f + amount * 2.65f;
            double dx = eye.x(), dz = eye.z();
            for (int i = 0; i < teeth; ++i) {
                boolean lead = i == 0;
                LiquidMesh.solid(new SolidView(dx, eye.y(), dz), pin, out, lead ? lit : light,
                        -.66f, 3.65f, 2.29f, .66f, rise, 3.85f,
                        lead ? lens.top() : 0xffffd17c, lead ? lens.side() : 0xffcc813d, 0xff5f4136);
                if (close && eye.y() > rise) LiquidMesh.cap(pin, out, light, -.58f, rise + .015f, 3.25f, .62f, 3.77f,
                        lead ? lens.top() : 0xffffefb3);
                pin.rotateDegrees(Axis.YP, 360f / teeth);
                double next = close ? (dx - dz)*diagonal : -dz;
                dz = close ? (dx + dz)*diagonal : dx;
                dx = next;
            }
        }

        private void shaft(PoseStack.Pose pin, VertexConsumer out, SolidView eye, RunLight.Lens lens) {
            /// Alternate two steel finishes so the shaft stays readable
            /// when the keyed face rotates underneath.
            float lift = 2.04f + .68f*amount;
            for (int i = 0; i < 4; ++i) {
                if (eye.y() > (close ? 1.86 : lift)) {
                    int steel = (i & 1) == 0 ? 0xff94b6bc : 0xff567583;
                    int tone = i == 0 && driving ? lens.side() : steel;
                    if (close) LiquidMesh.solid(eye, pin, out, light, -.77f, 1.86f, -8, .77f, lift, 8,
                            tone, 0xff426375, 0xff263a4d);
                    else LiquidMesh.cap(pin, out, light, -.77f, lift, -8, .77f, 8, tone);
                }
                pin.rotateDegrees(Axis.ZP, 90);
                eye = quarter(eye);
            }
        }

        private void clutch(PoseStack.Pose pin, VertexConsumer out, SolidView eye) {
            float reach = 2.2f + 1.55f*amount;
            LiquidMesh.solid(eye, pin, out, light, -.68f, 2, -5.8f, .68f, reach, -4.22f,
                    0xffffe4a3, 0xffe28c44, 0xff9b4732);
            if (close) LiquidMesh.solid(eye, pin, out, light, -.65f, -reach, -5.8f, .65f, -2, -4.22f,
                    0xffacf3e4, 0xff418d98, 0xff236273);
        }

        private static SolidView quarter(SolidView eye) {
            return new SolidView(eye.y(), -eye.x(), eye.z());
        }
    }
}
