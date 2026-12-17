package io.github.tki_sor.veilmatics.client;

import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer.Canvas;
import io.github.tki_sor.veilmatics.server.BridgeCraneBlock;
import io.github.tki_sor.veilmatics.server.CraneRailBlock;
import io.github.tki_sor.veilmatics.server.FreightDispatcherBlock;
import io.github.tki_sor.veilmatics.server.FreightGateBlock;
import io.github.tki_sor.veilmatics.server.FreightGateEntity;
import io.github.tki_sor.veilmatics.server.FreightHubEntity;
import io.github.tki_sor.veilmatics.server.IndustrialAnalyzerBlock;
import io.github.tki_sor.veilmatics.server.PickerArmBlock;
import io.github.tki_sor.veilmatics.server.PowerAccumulatorBlock;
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
        CarriedPart.rest(icon, p, c.out(), LIGHT, .42f, .13f);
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
