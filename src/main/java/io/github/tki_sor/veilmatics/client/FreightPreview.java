package io.github.tki_sor.veilmatics.client;

import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer.Canvas;
import io.github.tki_sor.veilmatics.server.BridgeCraneBlock;
import io.github.tki_sor.veilmatics.server.CasingPressBlock;
import io.github.tki_sor.veilmatics.simulation.press.RollPass;
import io.github.tki_sor.veilmatics.server.CraneRailBlock;
import io.github.tki_sor.veilmatics.server.DemandFeederBlock;
import io.github.tki_sor.veilmatics.server.FreightDispatcherBlock;
import io.github.tki_sor.veilmatics.server.FreightGateBlock;
import io.github.tki_sor.veilmatics.server.FreightGateEntity;
import io.github.tki_sor.veilmatics.server.FreightHubEntity;
import io.github.tki_sor.veilmatics.server.IndustrialAnalyzerBlock;
import io.github.tki_sor.veilmatics.server.PickerArmBlock;
import io.github.tki_sor.veilmatics.server.PowerAccumulatorBlock;
import io.github.tki_sor.veilmatics.server.RestockGaugeBlock;
import io.github.tki_sor.veilmatics.server.RopeLoaderBlock;
import io.github.tki_sor.veilmatics.server.RopewayStationBlock;
import io.github.tki_sor.veilmatics.server.SpurArmBlock;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.TransportBlockEntity.SplitGuide;
import io.github.tki_sor.veilmatics.simulation.AssemblyClock;
import io.github.tki_sor.veilmatics.simulation.BeltTransfer;
import io.github.tki_sor.veilmatics.simulation.CableFeed;
import io.github.tki_sor.veilmatics.simulation.ConveyorMotion;
import io.github.tki_sor.veilmatics.simulation.GondolaRig;
import io.github.tki_sor.veilmatics.simulation.GripperMotion;
import io.github.tki_sor.veilmatics.simulation.HoistChain;
import io.github.tki_sor.veilmatics.simulation.OverheadTravel;
import io.github.tki_sor.veilmatics.simulation.RopeSpan;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import io.github.tki_sor.veilmatics.server.BucketDockBlock;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import io.github.tki_sor.veilmatics.simulation.RailBill;
import net.minecraft.world.level.block.DetectorRailBlock;
import net.minecraft.world.level.block.RailBlock;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION;

/// A single consignment rides each mechanism. Flight paths, winding drums and
/// item clearances are the same solvers used for a live shipment.
final class FreightPreview {
    private static final int LIGHT = LightCoordsUtil.FULL_BRIGHT;
    private static final RopeSpan SPAN = new RopeSpan(3, 0);
    private static final OverheadTravel[] STROKES = strokes(3);
    private final Canvas c;
    private final DeckIcons icons;
    private final Vec3 eye;

    FreightPreview(Canvas canvas, DeckIcons icons) {
        this.c = canvas;
        this.icons = icons;
        eye = ResearchScene.observer(c).pos.subtract(.5, .5, .5);
    }

    private static OverheadTravel[] strokes(int reach) {
        var steps = new OverheadTravel[2 * reach + 4];
        var trip = OverheadTravel.pick(reach);
        for (int i = 0; i < steps.length; i++) {
            steps[i] = trip;
            trip = trip.advance();
        }
        return steps;
    }

    private void start(float x, float y, float z) {
        c.pose().pushPose();
        c.pose().rotateDegrees(Axis.YP, 180);
        c.pose().translate(x - .5f, y - .5f, z - .5f);
    }

    private void stock(Item item, float x, float y, float z, float yaw) {
        var icon = icons.icon(item, Minecraft.getInstance().level);
        if (icon == null) return;
        var p = c.pose();
        p.pushPose();
        p.rotateDegrees(Axis.YP, 180);
        p.translate(x, y, z);
        p.rotateDegrees(Axis.YP, yaw);
        boolean upright = CarriedPart.upright(item, icon);
        CarriedPart.bed(icon, p, c.out(), LIGHT, .42f, upright ? .42f : .13f, upright);
        p.popPose();
    }

    private void belt(float x, float y, float z, Direction dir) {
        var state = BELT.get().defaultBlockState().setValue(TransportBlock.FACING, dir);
        c.belt(state, dir, dir.getOpposite(), -x, y, -z);
    }

    /// The twin wrist can reload while its other side returns. The plain arm
    /// must sweep back empty; show the real difference in delivery rate.
    void picker(float tick, boolean twin) {
        int half = AssemblyClock.ARM_HALF_TICKS;
        int period = AssemblyClock.armTicks(twin);
        float t = tick % period, fraction = (t % half) / half;
        boolean carrying = t < half;
        float pickup = carrying ? 12 : -12;
        var arm = PICKER_ARM.get().defaultBlockState()
                .setValue(PickerArmBlock.FACING, WEST).setValue(PickerArmBlock.ROTARY, twin);
        c.block(arm, 0, 0, 0, 1);
        belt(1, 0, 0, WEST);
        belt(-1, 0, 0, WEST);
        var s = new PickerArmRenderer.State();
        s.draw = s.detailed = s.near = true;
        s.installed = twin;
        s.lightCoords = LIGHT;
        s.facing = WEST;
        s.front = 180 - WEST.toYRot();
        s.pose = GripperMotion.stroke(pickup, 8, 0, -pickup, 8, 0, s.front, fraction, carrying, false);
        var eye = ResearchScene.observer(c).pos;
        double dx = 16 * (eye.x - .5), dy = 16 * eye.y, dz = 16 * (eye.z - .5);
        s.rotary = PickerArmRenderer.viewpoint(dx, dy, dz, s.pose.yaw());
        s.lamp = s.wrist = RunLight.WORK.still();
        if (twin) {
            s.opposing = GripperMotion.returning(-12, 8, 0, 12, 8, 0, -12, 0, fraction);
            s.other = PickerArmRenderer.viewpoint(dx, dy, dz, s.opposing.yaw());
        }
        if (carrying) {
            s.cargo = icons.icon(IRON_PLATE.get(), Minecraft.getInstance().level);
            s.cargoHeight = PickerArmRenderer.GRIP_HEIGHT;
            s.cargoSpan = PickerArmRenderer.GRIP_SPAN;
            s.cargoTilt = 12 * Math.clamp(Math.min(fraction, 1 - fraction) * 4, 0, 1);
        }
        start(0, 0, 0);
        PickerArmRenderer.display(s, c.pose(), c.out());
        c.pose().popPose();
        float floor = ConveyorMotion.DECK - .495f;
        if (period - t <= 6) stock(IRON_PLATE.get(), .75f + (period - t) / 8, floor, 0, 0);
        float released = t - (twin ? 0 : half);
        if (released >= 0 && released <= 6) stock(IRON_PLATE.get(), -.75f - released / 8, floor, 0, 0);
    }

    /// A mixed trunk above a bench. One induction sample per three loads is
    /// needed by the experiment; copper ingots stay on the through route.
    /// Both exits start at the centre of the ratchet, never at the seam.
    void samples(float tick, BlockState arm) {
        int step = BeltTransfer.STANDARD_TICKS;
        int pitch = 2 * step;
        int period = 3 * pitch;
        float age = tick + step * .32f;
        float time = age % period;
        int load = (int) time / pitch;
        float stroke = time % pitch;
        boolean divert = load == 0;
        var sample = INDUCTION_SPECIMEN.get();

        for (int x=-1; x<=1; x++) belt(x, 0, 1, WEST);
        belt(0, 0, 0, NORTH);
        c.block(arm.setValue(SpurArmBlock.FACING, NORTH), 0, 1, -1, 1);
        start(0, 1, 1);
        float duration = divert ? step : Math.min(5, step);
        SpurArmRenderer.sample(c.pose(), c.out(), LIGHT, NORTH, Math.min(stroke / duration, 1), divert);
        c.pose().popPose();

        float floor = ConveyorMotion.DECK - .495f;
        float t = stroke / step;
        float approach = t < 1 ? 1.5f - t : .5f - ConveyorMotion.position(t - 1, false, true);
        stock(load == 2 ? sample : Items.COPPER_INGOT, approach, floor, 1, -WEST.toYRot());
        if (t < 1) {
            float r = .5f + ConveyorMotion.position(t, true, false);
            if (divert) stock(sample, 0, floor, 1-r,
                    BeltContact.bearing(EAST, NORTH, ConveyorMotion.squareUp(t), true, false));
            else stock(Items.COPPER_INGOT, -r, floor, 1, -WEST.toYRot());
        }
        AnalyzerPreview.receiver(c, icons, sample, time - step, (int) (age / period));
    }

    /// One piece per stroke, four requested. The jaw parks as soon as
    /// stock plus in-flight gears is four, not when the last gear arrives.
    void restock(float tick, BlockState gauge) {
        float beat = tick / BeltTransfer.STANDARD_TICKS % 8;
        var part = STEEL_GEAR.get();
        var icon = icons.icon(part, Minecraft.getInstance().level);
        var crate = WORKS_CRATE.get().defaultBlockState().setValue(BarrelBlock.FACING, UP);
        c.block(crate, -2, -.5, 0, 1);
        c.block(crate, 2, -.5, 0, 1);
        belt(0, -.5f, 0, WEST);
        belt(-1, -.5f, 0, WEST);
        c.block(DEMAND_FEEDER.get().defaultBlockState().setValue(DemandFeederBlock.FACING, WEST), -1, -.5, 0, 1);
        start(1, -.5f, 0);
        DemandFeederRenderer.sample(c.pose(), c.out(), LIGHT, WEST,
                SolidView.facing(eye.x - 1, eye.y + .5, eye.z, -1, 0),
                icon, CarriedPart.upright(part, icon), beat < 4 ? beat % 1 : 1);
        c.pose().popPose();

        int arrived = 0, moving = 0;
        for (int i = 0; i < 4; i++) {
            float progress = beat - i;
            if (progress < 0) break;
            if (progress >= 2) {
                arrived++;
                continue;
            }
            moving++;
            stock(part, .5f - progress, ConveyorMotion.DECK - .995f, 0, -WEST.toYRot());
        }
        c.block(gauge.setValue(RestockGaugeBlock.FACING, DOWN), 2, .5, 0, 1);
        start(-2, .5f, 0);
        RestockGaugeRenderer.sample(c.pose(), c.out(), LIGHT, DOWN, icon, arrived * .25f, moving * .25f);
        c.pose().popPose();
    }


    /// The same two paid indexes as the live machine. One barrel travels
    /// with the belt; the crate above the jaws is the fixed pattern.
    void refit(float tick, BlockState head) {
        float step = BeltTransfer.STANDARD_TICKS;
        float cycle = step + RollPass.ticks(false);
        float time = tick % cycle;
        float phase = Math.clamp((time - step * .5f) / RollPass.ticks(false), 0, 1);
        var result = WORKS_CRATE_ITEM.get();
        for (int x = -1; x <= 1; x++) belt(x, -.5f, 0, WEST);
        c.block(head.setValue(CasingPressBlock.FACING, WEST), 0, .5f, 0, 1);
        start(0, .5f, 0);
        CasingPressRenderer.draw(c.pose(), c.out(), LIGHT, WEST,
                icons.icon(result, Minecraft.getInstance().level), phase,
                (phase > 0 && phase < 1 ? RunLight.WORK : RunLight.OFF).still(), true);
        c.pose().popPose();
        float deck = ConveyorMotion.DECK - .995f;
        for (int offset = -1; offset <= 1; offset++) {
            float transit = time / step + 3 * offset;
            if (transit < -3 || transit >= 4) continue;
            // The incoming belt can already be loaded while the jaws close.
            // Brake short of the work and take off again at seam velocity.
            float approach = Math.max(0, -2 - transit);
            float release = Math.max(0, transit + .5f);
            float x = transit < 0 ? .75f + .75f * approach * approach - release * release
                    : transit < 1 ? .5f - ConveyorMotion.position(transit, false, true)
                    : transit < 2 ? 0
                    : transit < 3 ? -.5f * (transit - 2) * (transit - 2)
                    : 2.5f - transit;
            stock(transit < 1.5f ? Items.BARREL : result, x, deck, 0, -WEST.toYRot());
        }
    }

    void splitter(float tick) {
        var state = SPLITTER.get().defaultBlockState().setValue(TransportBlock.FACING, NORTH);
        c.block(state, 0, 0, 0, 1);
        belt(0, 0, 1, NORTH);
        belt(0, 0, -1, NORTH);
        belt(1, 0, 0, EAST);
        belt(-1, 0, 0, WEST);
        int turn = (int) (tick / 16);
        float lift = ConveyorMotion.rollerLift(tick % 16, 16);
        var guide = switch (turn % 3) {
            case 0 -> SplitGuide.FRONT;
            default -> SplitGuide.SIDES;
        };
        start(0, 0, 0);
        new SplitterFace(NORTH, guide, RunLight.WORK.still(), lift, true).draw(c.pose(), c.out(), LIGHT);
        c.pose().popPose();
        for (int i = -1; i <= 1; i++) {
            int lane = Math.floorMod(turn + i, 3);
            var exit = lane == 0 ? NORTH : lane == 1 ? EAST : WEST;
            var metal = lane == 0 ? Items.IRON_INGOT : Items.COPPER_INGOT;
            float t = tick % 16 / 16 - i;
            float floor = ConveyorMotion.DECK - .495f;
            if (t < 0) stock(metal, 0, floor, .5f - t, 180);
            else if (t > 1) stock(metal, (t - .5f) * exit.getStepX(), floor, (t - .5f) * exit.getStepZ(), -exit.toYRot());
            else if (exit == NORTH) stock(metal, 0, floor, .5f - t, 180);
            else {
                float p = ConveyorMotion.turn(t);
                stock(metal, ConveyorMotion.cornerOffset(1-p) * exit.getStepX(), floor, ConveyorMotion.cornerOffset(p),
                        BeltContact.bearing(SOUTH, exit, p, true, false));
            }
        }
    }

    void crane(float tick) {
        var trolley = BRIDGE_CRANE.get().defaultBlockState().setValue(BridgeCraneBlock.FACING, EAST);
        c.block(trolley, 1.5, 1, 0, 1);
        for (int i = 1; i <= 3; i++) {
            var rail = CRANE_RAIL.get().defaultBlockState().setValue(CraneRailBlock.AXIS, Direction.Axis.X)
                    .setValue(CraneRailBlock.LOW, false).setValue(CraneRailBlock.HIGH, i == 3);
            c.block(rail, 1.5 - i, 1, 0, 1);
        }
        var storage = WORKS_CRATE.get().defaultBlockState().setValue(BarrelBlock.FACING, UP);
        c.block(storage, 1.5, -1, 0, 1);
        c.block(storage, -1.5, -1, 0, 1);
        int cycle = STROKES.length * OverheadTravel.PERIOD;
        float phase = tick % cycle / OverheadTravel.PERIOD;
        var trip = STROKES[(int) phase];
        float t = phase % 1;
        var s = new BridgeCraneRenderer.State();
        s.visible = s.near = s.detail = true;
        s.lightCoords = s.jawLight = LIGHT;
        s.eye = new SolidView(-eye.z * 16, (eye.y - .5) * 16, (eye.x + 1.5 - trip.reach(t)) * 16);
        s.yaw = -EAST.toYRot();
        s.run = 16 * trip.reach(t);
        s.loaded = trip.loaded();
        s.tray = -6.5f - HoistChain.STANDARD.payout(trip, t);
        s.jaw = 5.25f - 1.625f * HoistChain.STANDARD.grip(trip, t);
        s.lens = RunLight.WORK.still();
        var material = (int) (tick / cycle) % 2 == 0 ? Items.COPPER_INGOT : Items.IRON_INGOT;
        if (s.loaded) {
            s.item = icons.icon(material, Minecraft.getInstance().level);
            BridgeCraneRenderer.load(s, material, 4);
        }
        start(-1.5f, 1, 0);
        BridgeCraneRenderer.display(s, c.pose(), c.out());
        c.pose().popPose();
        if (trip.phase() == OverheadTravel.Phase.OPEN)
            stock(material, 1.5f, -.47f - .37f * t, 0, 90);
    }

    /// Two reusable buckets half a lap apart. Both cradles finish together,
    /// then the full bucket crosses the front run while its empty twin comes
    /// back on the far lane. One cycle always moves exactly one bucket.
    private static final int CROSSING = 3 * BeltTransfer.STANDARD_TICKS;

    static float waterFrame() {
        return BucketDockBlock.cycleTicks(0) + CROSSING * .5f;
    }

    private void dock(float x, float z, Direction face, int recipe, boolean drawing, float t) {
        var camera = ResearchScene.observer(c);
        int cycle = BucketDockBlock.cycleTicks(recipe);
        var dock = BUCKET_DOCK.get().defaultBlockState().setValue(BucketDockBlock.FACING, face);
        c.block(dock, -x, 0, -z, 1);
        start(x, 0, z);
        var s = new VesselRenderer.State();
        s.facing = face;
        s.blockPos = BlockPos.ZERO;
        s.lightCoords = LIGHT;
        s.active = t >= 0 && t < cycle;
        s.pilot = (s.active ? RunLight.WORK : RunLight.IDLE).still();
        s.recipe = s.active ? recipe | (drawing ? BucketDockBlock.FILL : BucketDockBlock.POUR) : 0;
        s.phase = s.active ? t / cycle : 0;
        BucketWorks.submit(s, c.pose(), c.out(), camera);
        c.pose().popPose();
    }

    private void tank(float x, float z, float level) {
        var camera = ResearchScene.observer(c);
        c.block(SURGE_TANK.get().defaultBlockState(), -x, 0, -z, 1);
        start(x, 0, z);
        var view = new SolidView(camera.pos.x - x, camera.pos.y, camera.pos.z - z);
        c.out().submitCustomGeometry(c.pose(), RenderTypes.entitySolid(LiquidMesh.SPRITE),
                (pose, sink) -> ReserveWindow.draw(view, pose, sink, LIGHT, level, 0, true, false));
        c.pose().popPose();
    }

    private static final int PUMP = BucketDockBlock.cycleTicks(BucketDockBlock.CANISTER);
    private static final int RUN = 10;
    private static final int CALL = PUMP + RailBill.PERIOD;
    private static final int HALF = CALL + RUN;
    private static final int START = PUMP - 8;

    static float railFrame() { return 2 * HALF + CALL + RUN * .5f - START; }

    /// One circulating canister. The origin loses four buckets when its
    /// clamp seats; the other tank gains them only after its own paid stroke.
    void waterTrain(float tick) {
        int visits = ProcessWater.RESERVE_MB / ProcessWater.CANISTER_MB;
        int leg = (int)((tick + START) / HALF) % (visits * 2);
        float t = (tick + START) % HALF;
        int from = (leg & 1) == 0 ? 1 : -1;
        float cart = from * (1 - 2 * Math.clamp((t - CALL) / RUN, 0, 1));
        float phase = (t - PUMP) / RailBill.PERIOD;
        var track = net.minecraft.world.level.block.Blocks.RAIL.defaultBlockState()
                .setValue(RailBlock.SHAPE, RailShape.EAST_WEST);
        for (int x = -1; x <= 1; x++) c.block(track, x, 0, .5, 1);

        for (int side = 1; side >= -1; side -= 2) {
            var face = side == 1 ? WEST : EAST;
            boolean here = from == side, drawing = side == 1;
            var terminal = SHUTTLE_DOCK.get().defaultBlockState().setValue(TransportBlock.FACING, face);
            c.block(terminal, -2 * side, 0, .5, 1);
            start(2 * side, 0, -.5f);
            var station = new ShuttleDockRenderer.State();
            station.active = true;
            station.flag = here && t < CALL ? 0xFF60DAC3 : 0xFF547284;
            station.loading = drawing;
            station.yaw = -face.toYRot();
            station.lightCoords = LIGHT;
            if (here && phase >= 0 && phase < 1) ShuttleDockRenderer.stroke(station, phase);
            ShuttleDockRenderer.render(station, c.pose(), c.out());
            c.pose().popPose();
            dock(3 * side, -.5f, face, BucketDockBlock.CANISTER | BucketDockBlock.ON_RAIL,
                    drawing, here ? t : -1);
            int moved = leg / 2 + (drawing && from < 0 || here && t >= PUMP ? 1 : 0);
            tank(3 * side, .5f, (drawing ? visits - moved : moved) / (float)visits);
            var feed = POWER_CABLE.get().defaultBlockState().setValue(PROPERTY_BY_DIRECTION.get(DOWN), true)
                    .setValue(PROPERTY_BY_DIRECTION.get(NORTH), true);
            c.block(feed, -2 * side, 0, -.5, 1);
        }

        var pose = c.pose();
        pose.pushPose();
        pose.translate(0, -.5f, -.5f);
        pose.scale(1/16f, 1/16f, 1/16f);
        c.out().submitCustomGeometry(pose, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                (p, mesh) -> ShuttleDockRenderer.wagon(p, mesh, LIGHT, -16 * cart));
        pose.popPose();
        if (phase >= 0) {
            float u = Math.min(1, phase / .62f);
            float reach = u * u * (3 - 2 * u);
            stock(BucketDockBlock.vessel(BucketDockBlock.CANISTER, from > 0),
                    cart + from * (1 - reach), .31f + .32f * (1 - reach), -.5f, 0);
        }
    }

    void water(float tick) {
        int recipe = 0;
        int cycle = BucketDockBlock.cycleTicks(recipe);
        int lap = cycle + CROSSING;
        float t = tick % lap;
        int done = (int) (tick / lap) % 8;
        for (int side = 1; side >= -1; side -= 2) {
            boolean drawing = side > 0;
            var face = drawing ? NORTH : SOUTH;
            var line = drawing ? WEST : EAST;
            dock(side, 0, face, recipe, drawing, t);
            int sent = done + (t < cycle ? 0 : 1);
            int received = ProcessWater.RESERVE_MB / 4 + sent * BucketDockBlock.volumeMb(recipe);
            tank(2 * side, 0, (drawing ? ProcessWater.RESERVE_MB - received : received) / (float)ProcessWater.RESERVE_MB);

            var belt = BELT.get().defaultBlockState().setValue(TransportBlock.FACING, line);
            c.belt(belt, line, face.getOpposite(), -side, 0, side);
            c.belt(belt, line, line.getOpposite(), 0, 0, side);
            c.belt(belt.setValue(TransportBlock.FACING, face.getOpposite()), face.getOpposite(),
                    line.getOpposite(), side, 0, side);
            if (t < cycle) continue;
            float u = (t - cycle) / BeltTransfer.STANDARD_TICKS;
            float x, z, yaw = -face.toYRot();
            if (u < 1) {
                float arc = ConveyorMotion.turn(u);
                x = 1 - ConveyorMotion.cornerOffset(1 - arc);
                z = -1 + ConveyorMotion.cornerOffset(arc);
                yaw += 90 * arc;
            } else if (u < 2) {
                x = 1.5f - u;
                z = -1;
                yaw += 90;
            } else {
                float arc = ConveyorMotion.turn(u - 2);
                x = -1 + ConveyorMotion.cornerOffset(arc);
                z = -1 + ConveyorMotion.cornerOffset(1 - arc);
                yaw += 90 * (1 + arc);
            }
            stock(BucketDockBlock.vessel(recipe, drawing), x * side,
                    ConveyorMotion.DECK - .495f, z * side, yaw);
        }
        // Both inner power sockets share one vertical feed through the plinth.
        var spur = POWER_CABLE.get().defaultBlockState().setValue(PROPERTY_BY_DIRECTION.get(WEST), true)
                .setValue(PROPERTY_BY_DIRECTION.get(EAST), true).setValue(PROPERTY_BY_DIRECTION.get(DOWN), true);
        c.block(spur, 0, 0, 0, 1);
    }

    void crossing(float tick) {
        float period = SPAN.strokes() * RopeSpan.PERIOD + 12;
        float t = tick % period;
        boolean returning = (int) (tick / period) % 2 != 0;
        /// The feeding mouth must face the arriving belt, away from the drive.
        /// Route a charged buffer up into the drive instead of floating both over the deck.
        var battery = POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING, EAST)
                .setValue(PowerAccumulatorBlock.CHARGE, PowerAccumulatorBlock.CAPACITY);
        var cable = POWER_CABLE.get().defaultBlockState()
                .setValue(PROPERTY_BY_DIRECTION.get(WEST), true).setValue(PROPERTY_BY_DIRECTION.get(UP), true);
        c.block(battery, 2, -.5, 0, 1);
        c.block(cable, 1, -.5, 0, 1);
        var loader = ROPE_LOADER.get().defaultBlockState().setValue(RopeLoaderBlock.FACING, WEST);
        c.block(loader, 2, .5, 0, 1);
        c.block(WORKS_CRATE.get().defaultBlockState().setValue(BarrelBlock.FACING, UP), -2, -.5, 0, 1);
        bridge(t, returning, -1, 0, Items.COPPER_INGOT, 8, period - 5, false);
    }

    private void bridge(float t, boolean returning, float origin, float z, Item article, int quantity, float landing, boolean toHub) {
        float stroke = Math.clamp((t - (toHub ? CableFeed.FEED_TICKS : 6)) / RopeSpan.PERIOD, 0, SPAN.strokes());
        for (int side = 1; side >= -1; side -= 2) {
            boolean drive = side == 1;
            var face = drive ? EAST : WEST;
            float x = drive ? origin : origin + SPAN.run();
            var block = ROPEWAY_STATION.get().defaultBlockState().setValue(RopewayStationBlock.FACING, face);
            c.block(block, -x, .5, -z, 1);
            var s = new RopewayStationRenderer.State();
            s.active = s.cabin = s.drawLead = s.detail = s.close = true;
            s.eye = new SolidView(-side * (eye.z - z) * 16, (eye.y - .5) * 16, side * (eye.x - x) * 16);
            s.yaw = -face.toYRot();
            s.stationLight = s.cabinLight = s.terminalLight = LIGHT;
            s.drive = s.clearLine = drive;
            s.span = SPAN;
            s.ceiling = 10_000;
            s.flag = (t < landing ? RunLight.WORK : RunLight.IDLE).still();
            double distance = SPAN.distance(stroke);
            s.z = (float) distance * 16;
            s.y = (float) SPAN.height(distance) * 16;
            s.drop = (float) SPAN.drop(stroke) * 16;
            s.angle = (float) SPAN.rockDegrees(stroke);
            s.x = returning ? -GondolaRig.LANE : GondolaRig.LANE;
            s.amber = returning != drive;
            double run = returning ? SPAN.run() - distance : distance;
            s.arm = (float) Math.toDegrees(16 * run / GondolaRig.DRUM) % 360;
            s.takeUp = (float) Math.sin(Math.PI * run / SPAN.run()) * GondolaRig.SLACK;
            s.openFloor = drive && t >= landing && t < landing + 5;
            s.freight = drive && t < landing;
            if (s.freight) {
                s.item = icons.icon(article, Minecraft.getInstance().level);
                s.latch = Math.ceilDiv(quantity, 4);
                s.loading = CableFeed.slide((long) t, t % 1);
                RopewayStationRenderer.load(s, article, quantity, 0, returning, quantity);
            }
            start(x, .5f, z);
            RopewayStationRenderer.display(s, c.pose(), c.out());
            c.pose().popPose();
            if (s.openFloor && !toHub)
                stock(article, x + SPAN.run(), .22f - .093f * (t - landing), z - s.x / 16, 90);
        }
    }

    /// One item at a time, requested by the receiving analyzer. The last
    /// sample stays on the bench while the next one crosses the river.
    /// One passing copper cart, two actual eight-item transfers and a
    /// second visit where the depot has enough and the arm never moves.
    void siding(float tick) {
        float cycle = 52 + 2 * RailBill.PERIOD;
        float t = tick % (cycle + 48);
        boolean servicing = t < cycle;
        float work = t - 14;
        boolean active = servicing && work >= 0 && work < 2 * RailBill.PERIOD;
        float car = servicing ? Math.clamp(work / 6f, -2, 0) + Math.clamp((work - 2 * RailBill.PERIOD) / 6f, 0, 2)
                : Math.clamp((t - cycle - 12) / 6f, -2, 2);
        var normal = net.minecraft.world.level.block.Blocks.RAIL.defaultBlockState()
                .setValue(RailBlock.SHAPE, RailShape.EAST_WEST);
        var sensor = net.minecraft.world.level.block.Blocks.DETECTOR_RAIL.defaultBlockState()
                .setValue(DetectorRailBlock.SHAPE, RailShape.EAST_WEST).setValue(DetectorRailBlock.POWERED, Math.abs(car) < .72f);
        for (int i = -2; i <= 2; i++) c.block(i == 0 ? sensor : normal, i, -.5, 1, 1);
        c.block(SHUTTLE_DOCK.get().defaultBlockState().setValue(TransportBlock.FACING, NORTH), 0, -.5, 0, 1);
        c.block(WAYSIDE_LOADER.get().defaultBlockState().setValue(TransportBlock.FACING, NORTH), 0, .5, 0, 1);
        c.block(WORKS_CRATE.get().defaultBlockState(), 0, -.5, -1, 1);
        c.block(POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING, EAST)
                .setValue(PowerAccumulatorBlock.CHARGE, PowerAccumulatorBlock.CAPACITY), 1, -.5, 0, 1);
        float progress = active ? (work % RailBill.PERIOD) / RailBill.PERIOD : 0;
        float travel = ShuttleDockRenderer.siding(c, car, progress, active, servicing, LIGHT);
        var copper = net.minecraft.world.item.Items.COPPER_INGOT;
        if (active && progress > .62f) stock(copper, 0, -.02f + .14f * travel, -(travel * 17f - 1.5f) / 16f, 0);
        if (!servicing || work < 2 * RailBill.PERIOD - 3.8f) stock(copper, -car, -.18f, -1, 0);
        if (!servicing || work > RailBill.PERIOD - 1) stock(copper, 0, .02f, 1, 0);
    }

    /// The first wagon must run out of the four-rail sight section before
    /// the waiting train is released. Nothing on the mast drives a wagon.
    void semaphore(float tick) {
        float frame = tick % 76;
        float front = 1 + Math.clamp((frame - 15) * .15f, 0, 2);
        float rear = -2 + Math.clamp((frame - 35) * .138f, 0, 5);
        var rail = net.minecraft.world.level.block.Blocks.RAIL.defaultBlockState()
                .setValue(RailBlock.SHAPE, RailShape.EAST_WEST);
        for (int x = -2; x <= 3; x++) c.block(rail, x, 0, 0, 1);
        c.block(SHUTTLE_DOCK.get().defaultBlockState().setValue(TransportBlock.FACING, WEST), -3, 0, 0, 1);
        c.block(DISPATCH_MAST.get().defaultBlockState().setValue(TransportBlock.FACING, WEST), -3, 1, 0, 1);
        c.block(POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING, NORTH)
                .setValue(PowerAccumulatorBlock.CHARGE, PowerAccumulatorBlock.CAPACITY), -3, 0, 1, 1);
        start(3, 0, 0);
        var station = new ShuttleDockRenderer.State();
        station.active = station.loading = true;
        station.yaw = -WEST.toYRot();
        station.lightCoords = LIGHT;
        station.span = 1;
        station.aspect = frame < 35 ? 1 : frame < 45 ? 3 : 0;
        station.lift = (float)Math.sin(Math.PI * Math.clamp((frame - 35) / 10, 0, 1));
        station.latch = 1.75f * station.lift;
        station.flag = frame < 35 ? 0xFFDF553D : 0xFF60DAC3;
        ShuttleDockRenderer.render(station, c.pose(), c.out());
        c.pose().popPose();
        var pose = c.pose();
        pose.pushPose();
        pose.translate(0, -.5f, -1);
        pose.scale(1/16f, 1/16f, 1/16f);
        c.out().submitCustomGeometry(pose, RenderTypes.entitySolid(LiquidMesh.SPRITE), (p, mesh) -> {
            if (frame < 33) ShuttleDockRenderer.wagon(p, mesh, LIGHT, 16 * front);
            if (frame < 72) ShuttleDockRenderer.wagon(p, mesh, LIGHT, 16 * rear);
        });
        pose.popPose();
        if (frame < 33) stock(STEEL_PLATE.get(), -front, .31f, 0, 0);
        if (frame < 72) stock(COPPER_STRIP.get(), -rear, .31f, 0, 0);
    }

    void tandem(float tick) {
        var q = io.github.tki_sor.veilmatics.simulation.TandemBill.DEFAULT;
        float time = tick % q.period() - 14;
        float car = Math.clamp(time / 6f, -2, 0) + Math.clamp((time - q.dwell()) / 6f, 0, 2);
        c.pose().pushPose();
        c.pose().translate(0, 0, -1);
        var normal = net.minecraft.world.level.block.Blocks.RAIL.defaultBlockState()
                .setValue(RailBlock.SHAPE, RailShape.EAST_WEST);
        var sensor = net.minecraft.world.level.block.Blocks.DETECTOR_RAIL.defaultBlockState()
                .setValue(DetectorRailBlock.SHAPE, RailShape.EAST_WEST).setValue(DetectorRailBlock.POWERED, Math.abs(car) < .72f);
        for (int i = -2; i <= 2; i++) c.block(i == 0 ? sensor : normal, i, -.5, 1, 1);
        ShuttleDockRenderer.wagon(c, car, LIGHT);
        for (int i = -1; i <= 1; i += 2) {
            boolean second = i > 0;
            var facing = second ? SOUTH : NORTH;
            var item = second ? Items.IRON_INGOT : Items.COPPER_INGOT;
            c.block(SHUTTLE_DOCK.get().defaultBlockState().setValue(TransportBlock.FACING, facing), 0, -.5, 1+i, 1);
            c.block(WAYSIDE_LOADER.get().defaultBlockState().setValue(TransportBlock.FACING, facing), 0, .5, 1+i, 1);
            c.block(LOADING_YOKE.get().defaultBlockState().setValue(TransportBlock.FACING, facing), 0, 1.5, 1+i, 1);
            c.block(WORKS_CRATE.get().defaultBlockState(), 0, -.5, 1+2*i, 1);
            c.block(POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING, second ? WEST : EAST)
                    .setValue(PowerAccumulatorBlock.CHARGE, PowerAccumulatorBlock.CAPACITY), -i, -.5, 1+i, 1);
            boolean active = q.moving(second, time);
            float travel = active ? q.reach(time) : 0;
            ShuttleDockRenderer.companion(c, second, active, travel, LIGHT);
            float lane = i * 3.5f / 16;
            if (q.held(second, time))
                stock(item, lane, -.02f + .14f * travel, -1-i + i * (travel * 17f - 1.5f) / 16f, 0);
            if (q.aboard(second, time) > 0) stock(item, lane - car, -.18f, -1, 0);
            if (q.depot(second, time) > 0) stock(item, 0, .02f, -1-2*i, 0);
        }
        c.pose().popPose();
    }

    void dispatch(float tick) {
        int crossing = CableFeed.FEED_TICKS + SPAN.strokes() * RopeSpan.PERIOD;
        int release = FreightHubEntity.LOAD_TICKS + FreightHubEntity.journeyTicks(1);
        int period = Math.max(crossing + release, AnalyzerPreview.SCAN);
        int turn = (int) (tick / period);
        float now = tick % period;
        boolean back = (turn & 1) != 0;
        float arrival = now - crossing;
        var item = sample(turn);

        // The dispatcher's store lies directly under its tray. The three
        // accumulators on the back row feed the winch, the hub and the lab.
        var battery = POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING, NORTH)
                .setValue(PowerAccumulatorBlock.CHARGE, PowerAccumulatorBlock.CAPACITY);
        c.block(battery, 2, -.5, -.5, 1);
        c.block(battery, -1, -.5, -.5, 1);
        c.block(battery, -3, -.5, -.5, 1);
        var cable = POWER_CABLE.get().defaultBlockState()
                .setValue(PROPERTY_BY_DIRECTION.get(SOUTH), true).setValue(PROPERTY_BY_DIRECTION.get(UP), true);
        c.block(cable, 2, -.5, .5, 1);
        c.block(WORKS_CRATE.get().defaultBlockState().setValue(BarrelBlock.FACING, UP), 3, -.5, .5, 1);
        var feeder = FREIGHT_DISPATCHER.get().defaultBlockState().setValue(FreightDispatcherBlock.FACING, EAST)
                .setValue(FreightDispatcherBlock.LOT, 0);
        c.block(feeder, 3, .5, .5, 1);
        start(-3, .5f, -.5f);
        FreightDispatcherRenderer.sample(c.pose(), c.out(), LIGHT, EAST, CableFeed.slide((long) now, now % 1), true);
        c.pose().popPose();
        bridge(now, back, -2, -.5f, item, 1, crossing, true);

        float age = arrival < 0 ? period + arrival : arrival;
        var previous = sample(arrival < 0 ? turn - 1 : turn);
        discharge(previous, age, arrival < 0 ? !back : back);
        var lab = INDUSTRIAL_ANALYZER.get().defaultBlockState().setValue(IndustrialAnalyzerBlock.FACING, NORTH);
        c.block(lab, -3, -.5, .5, 1);
        var camera = ResearchScene.observer(c);
        camera.pos = camera.pos.add(-3, .5, .5);
        start(3, -.5f, -.5f);
        AnalyzerRenderer.draw(AnalyzerPreview.stage(icons, previous, age - release), c.pose(), c.out(), camera);
        c.pose().popPose();
    }

    private static Item sample(int turn) {
        // First project: two plates for every length of cable.
        return Math.floorMod(turn, 3) == 2 ? POWER_CABLE_ITEM.get() : IRON_PLATE.get();
    }

    private void discharge(Item article, float age, boolean back) {
        int land = FreightHubEntity.LOAD_TICKS + FreightHubEntity.journeyTicks(1) - FreightGateEntity.SLIDE;
        float slide = (age - land) / FreightGateEntity.SLIDE;
        c.block(FREIGHT_HUB.get().defaultBlockState(), -1, -.5, .5, 1);
        c.block(FREIGHT_GATE.get().defaultBlockState().setValue(FreightGateBlock.FACING, EAST), -2, -.5, .5, 1);
        var hub = new FreightHubRenderer.State();
        hub.eye = new SolidView((eye.x - .5) * 16, (eye.y + 1) * 16, (eye.z + 1) * 16);
        hub.panel = (slide < 0 ? RunLight.WORK : RunLight.IDLE).still();
        hub.lightCoords = LIGHT;
        hub.pad = true;
        if (slide < 0) {
            hub.icon = icons.icon(article, Minecraft.getInstance().level);
            hub.upright = CarriedPart.upright(article, hub.icon);
            hub.x = hub.z = 8;
            hub.y = 9.02f;
            hub.height = 4.12f;
            hub.width = FreightGateRenderer.WIDTH;
            float entry = age / FreightHubEntity.LOAD_TICKS;
            if (entry < 1) {
                FreightHubRenderer.lower(hub, entry, back ? 3 : 1);
            } else {
                float travel = Math.min(.5f, (age - FreightHubEntity.LOAD_TICKS) / (land - FreightHubEntity.LOAD_TICKS));
                hub.phase = 2 * travel;
                FreightHubRenderer.corner(hub, EAST, EAST, 16 * travel);
            }
        }
        start(1, -.5f, -.5f);
        FreightHubRenderer.display(hub, c.pose(), c.out());
        c.pose().popPose();

        var gate = new FreightGateRenderer.State();
        boolean pushing = slide >= 0 && slide < 1;
        gate.signal = (pushing ? RunLight.WORK : RunLight.IDLE).still();
        gate.lightCoords = LIGHT;
        gate.angle = 180 - EAST.toYRot();
        gate.eye = SolidView.facing(eye.x - 2, eye.y + .5, eye.z + .5, 1, 0);
        if (pushing) {
            gate.cargo = icons.icon(article, Minecraft.getInstance().level);
            gate.standing = CarriedPart.upright(article, gate.cargo);
            FreightGateRenderer.align(gate, WEST, EAST, slide);
        }
        start(2, -.5f, -.5f);
        FreightGateRenderer.display(gate, c.pose(), c.out());
        c.pose().popPose();
    }

    void junction(float tick) {
        float t = tick % 56;
        boolean north = t < 28;
        var side = north ? NORTH : SOUTH;
        var bed = FREIGHT_GALLERY.get().defaultBlockState()
                .setValue(BlockStateProperties.WEST, true).setValue(BlockStateProperties.NORTH, true)
                .setValue(BlockStateProperties.SOUTH, true);
        c.block(bed, -1, 0, 0, 1);
        c.block(FREIGHT_HUB.get().defaultBlockState(), 0, 0, 0, 1);
        belt(-1, 0, 0, EAST);
        for (var dir : new Direction[]{NORTH, SOUTH}) {
            var port = FREIGHT_GATE.get().defaultBlockState().setValue(FreightGateBlock.FACING, dir);
            c.block(port, -1, 0, -dir.getStepZ(), 1);
        }
        float travel = (t % 28) / 8 - 1.5f;
        var material = north ? IRON_PLATE.get() : COPPER_STRIP.get();
        var s = new FreightHubRenderer.State();
        s.eye = new SolidView((eye.x + .5) * 16, (eye.y + .5) * 16, (eye.z + .5) * 16);
        s.panel = (travel < -.5f ? RunLight.IDLE : RunLight.WORK).still();
        s.lightCoords = LIGHT;
        s.pad = true;
        s.icon = icons.icon(material, Minecraft.getInstance().level);
        if (s.icon == null) return;
        s.upright = CarriedPart.upright(material, s.icon);
        s.x = s.z = 8;
        s.y = 9.02f;
        s.width = 6.75f;
        s.height = 4.12f;
        if (travel < 0) {
            FreightHubRenderer.belt(s, WEST, Math.max(0, 2 * travel + 1));
            if (travel < -.5f) s.x = -16 + (s.x + 16) * (travel + 1.5f);
        } else {
            s.x += 16;
            s.phase = 1 - Math.abs(travel % 1 * 2 - 1);
            FreightHubRenderer.corner(s, EAST, side, (travel - 1) * 16);
        }
        start(0, 0, 0);
        FreightHubRenderer.display(s, c.pose(), c.out());
        c.pose().popPose();
    }
}
