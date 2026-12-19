package io.github.tki_sor.veilmatics.client;

import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer.Canvas;
import io.github.tki_sor.veilmatics.server.ElectricMotorBlock;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock;
import io.github.tki_sor.veilmatics.server.MoonCellGeneratorBlock;
import io.github.tki_sor.veilmatics.server.MoonResonatorBlock;
import io.github.tki_sor.veilmatics.server.SurplusCoilBlock;
import io.github.tki_sor.veilmatics.server.PowerAccumulatorBlock;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.simulation.BeltTransfer;
import io.github.tki_sor.veilmatics.simulation.ConveyorMotion;
import io.github.tki_sor.veilmatics.simulation.CrankTravel;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.MoonCycle;
import io.github.tki_sor.veilmatics.simulation.PhaseWheel;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import io.github.tki_sor.veilmatics.simulation.press.MotorTravel;
import io.github.tki_sor.veilmatics.simulation.press.PressRule;
import io.github.tki_sor.veilmatics.simulation.press.PressStroke;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

/// A test stand at the same pitch as the in-world machines. One clock drives
/// stock, linkage and tooling, so studying a stroke never requires a live factory.
final class DrivePreview {
    private static final int LIGHT = LightCoordsUtil.FULL_BRIGHT;
    private DrivePreview() {}

    /// The boiler engine and electric drive pay the same two teeth per
    /// press stroke. Neither should turn during the unpaid hand-off.
    static void coupling(Canvas c, float tick, DeckIcons icons, boolean steam) {
        int cycle = PressRule.cycleTicks(false);
        float t = tick % cycle;
        boolean driving = t < PressRule.READY * PressRule.STEP_TICKS;
        int step = Math.min(PressRule.READY, (int) t / PressRule.STEP_TICKS + 1);
        float age = t - (step - 1) * PressRule.STEP_TICKS;
        int charge = MotorTravel.STEPS - 2 * step;

        var shaft = SHAFT.get().defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X);
        var press = MECHANICAL_PRESS.get().defaultBlockState()
                .setValue(MechanicalPressBlock.PROGRESS, driving ? step : 0);
        if (steam) {
            int turns = (int) (tick / cycle) * PressRule.READY + step;
            crank(c, turns, age, driving);
        } else {
            var motor = ELECTRIC_MOTOR.get().defaultBlockState().setValue(ElectricMotorBlock.FACING, Direction.EAST)
                    .setValue(ElectricMotorBlock.WORK, charge);
            c.block(motor, 1, 0, 0, 1);
        }
        var belt = BELT.get().defaultBlockState().setValue(TransportBlock.FACING, Direction.NORTH);
        c.belt(belt, Direction.NORTH, Direction.SOUTH, -1, 0, -1);
        c.belt(belt, Direction.NORTH, Direction.SOUTH, -1, 0, 1);
        c.block(shaft, 0, 0, 0, 1);
        c.block(press, -1, 0, 0, 1);
        float angle = MotorTravel.degrees(charge + 2, 2, age);
        float rack = MotorTravel.rack(charge, 2, age);
        float engaged = MotorTravel.engagement(step == 1 ? 0 : 1, 2, age);
        float dest = PressStroke.extension(0, step - 1, 1);
        float delta = age / PressRule.STEP_TICKS;
        float depth = PressStroke.extension(dest, step, delta);
        float crown = PressStroke.crown(step, depth, delta < 1);
        float pin = step == PressRule.READY ? -1 : PressStroke.pilot(step, 0, depth, delta);
        var head = new PressWorks.Head(.5f, -.5f, -.5f, depth, LIGHT, driving ? step : 0, crown, pin, driving,
                (driving ? RunLight.WORK : RunLight.IDLE).still(), Direction.NORTH, -1);
        var eye = ResearchScene.observer(c).pos.add(.5, -.5, -.5);
        var poses = c.pose();
        poses.pushPose();
        poses.rotateDegrees(Axis.YP, 180);
        c.out().submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (p, sink) -> {
            if (!steam) {
                var motorPose = p.copy();
                motorPose.translate(-1, 0, 0);
                MotorWorks.display(motorPose, sink, eye, angle, engaged, rack, driving);
            }
            head.draw(p, sink);
        });
        float release = (t + PressRule.STEP_TICKS) % cycle;
        if (release < BeltTransfer.STANDARD_TICKS) {
            float position = ConveyorMotion.discharge(release / BeltTransfer.STANDARD_TICKS, false);
            float height = ConveyorMotion.DIE + ConveyorMotion.ejectLift(position, .25f);
            parcel(c, icons, IRON_PLATE.get(), -.5f - position, height);
        }
        float arrival = 1 - (cycle - t) / BeltTransfer.STANDARD_TICKS;
        if (arrival >= 0) parcel(c, icons, Items.IRON_INGOT, 1.5f - arrival, ConveyorMotion.DECK);
        poses.popPose();
    }

    private static void parcel(Canvas c, DeckIcons icons, net.minecraft.world.item.Item item, float z, float h) {
        var icon = icons.icon(item, Minecraft.getInstance().level);
        if (icon == null) return;
        var poses = c.pose();
        poses.pushPose();
        poses.translate(1, h - .495f, z);
        CarriedPart.rest(icon, poses, c.out(), LIGHT, .48f, .1f);
        poses.popPose();
    }

    private static void crank(Canvas c, int strokes, float age, boolean engaged) {
        var s = new VesselRenderer.State();
        s.facing = Direction.EAST;
        s.blockPos = BlockPos.ZERO;
        s.lightCoords = LIGHT;
        s.kind = VesselRenderer.State.CRANK;
        s.outlets = 2 | 3 << 3; // shaft forward, steam behind
        s.shaftAngle = CrankTravel.angle(CrankTravel.advance((strokes - 1) * 2 % CrankTravel.TEETH, 2, false), age);
        int fuel = CrankTravel.GAUGE_J;
        int spent = (strokes - 1) * 2 * CrankTravel.TOOTH_J % fuel;
        s.level = (fuel - spent - 2 * CrankTravel.TOOTH_J) / (float) fuel;
        if (s.level < 0) s.level += 1;
        s.pilot = (engaged ? RunLight.WORK : RunLight.IDLE).still();
        c.block(STEAM_ENGINE.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, s.facing),
                1, 0, 0, 1);
        var poses = c.pose();
        poses.pushPose();
        poses.rotateDegrees(Axis.YP, 180);
        poses.translate(-1.5f, -.5f, -.5f);
        CrankWorks.submit(s, poses, c.out(), ResearchScene.observer(c));
        poses.popPose();
    }

    /// The shaft occupies the back connection; bucket feed is routed to the open top.
    /// A slice through the river shows the paddle race and the source under the pump.
    static void pumping(Canvas c, float tick) {
        var observer = ResearchScene.observer(c).pos;
        var eye = observer.subtract(.5, .5, .5);
        var axle = Direction.Axis.X;
        c.block(WATER_WHEEL.get().defaultBlockState().setValue(BlockStateProperties.AXIS, axle), 1.5, 0, 0, 1);
        c.block(SHAFT.get().defaultBlockState().setValue(BlockStateProperties.AXIS, axle), .5, 0, 0, 1);
        c.block(RIVER_PUMP.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST),
                -.5, 0, 0, 1);
        c.block(SURGE_TANK.get().defaultBlockState(), -1.5, 0, 0, 1);

        float age = tick % ProcessWater.PUMP_TICKS;
        var wheel = new HydroKinetics.State();
        wheel.blockPos = BlockPos.ZERO;
        wheel.lightCoords = LIGHT;
        wheel.show = wheel.close = wheel.wheel = true;
        wheel.yaw = 90;
        wheel.turns = age / ProcessWater.PUMP_TICKS;
        wheel.eye = MillWheel.eye(axle, eye.x + 1.5, eye.y, eye.z, wheel.turns);
        moving(c, wheel, -1.5f, 0, 0);

        var pump = new HydroKinetics.State();
        pump.blockPos = BlockPos.ZERO;
        pump.lightCoords = LIGHT;
        pump.show = pump.close = true;
        pump.yaw = -90;
        pump.eye = SolidView.facing(eye.x - .5, eye.y, eye.z, 1, 0);
        pump.lamp = ProcessBuffer.RUNNING;
        pump.waterLens = RunLight.WORK.still();
        pump.head = pump.turns = wheel.turns;
        pump.discharge = Math.max(0, 1 - age / PowerWindow.TICKS);
        pump.releaseMb = pump.discharge > 0 ? ProcessWater.PUMP_MB : 0;
        moving(c, pump, .5f, 0, 0);

        var pose = c.pose();
        pose.pushPose();
        pose.rotateDegrees(Axis.YP, 180);
        var metal = RenderTypes.entitySolid(LiquidMesh.SPRITE);
        c.out().submitCustomGeometry(pose, metal, (p, sink) -> {
            LiquidMesh.volume(p, sink, LIGHT, -2, -.73f, -.62f, 1, -.5f, .62f, 0xff407f9b, 0xff2a586b, 0xff132836);
            LiquidMesh.volume(p, sink, LIGHT, 1, -.73f, -.5f, 2, -.5f, .5f, 0xff536c70, 0xff304450, 0xff1b323d);
            for (int i = 0; i < 5; i++) {
                float x = -1.93f + .186f * i;
                float z = .6f - (tick / 18 + .61f * i) % 1.33f;
                LiquidMesh.cap(p, sink, LIGHT, x, -.497f, Math.max(-.619f, z), x + .045f,
                        Math.min(.619f, z + .14f), 0xff72b2bd);
            }
        });
        pose.translate(1, -.5f, -.5f);
        var local = new SolidView(observer.x - 1.5, observer.y, observer.z);
        float reserve = .625f - pump.discharge * ProcessWater.PUMP_MB / ProcessWater.RESERVE_MB;
        c.out().submitCustomGeometry(pose, metal, (p, sink) ->
                ReserveWindow.draw(local, p, sink, LIGHT, reserve, 0, true, false));
        pose.popPose();
    }

    static void power(Canvas c, float tick) {
        float t = tick % 160;
        int charge = Math.min(8, Math.round(Math.min(t, 160 - t) / 10));
        c.block(POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.CHARGE, charge),
                0, 0, 0, 1);
    }

    static void shaft(Canvas c, String model, float tick, DeckIcons icons) {
        var s = new HydroKinetics.State();
        s.blockPos = BlockPos.ZERO;
        s.lightCoords = LIGHT;
        s.show = s.close = s.live = true;
        s.filingAge = -1;
        s.turns = tick / 20;
        s.hoistLens = s.rollBearing = RunLight.WORK.still();
        var eye = ResearchScene.observer(c).pos.subtract(.5, .5, .5);
        s.eye = new SolidView(eye.x * 16, eye.y * 16, eye.z * 16);
        switch (model) {
            case "powered_mine" -> {
                c.block(POWERED_MINE.get().defaultBlockState(), 0, 0, 0, 1);
                s.mine = true;
                s.turns = tick % 48 / 48;
                s.discharge = Math.clamp((s.turns - .65f) / .3f, 0, 1);
                s.ore = s.turns >= .42f && s.turns < .95f ? 1 : 0;
                moving(c, s, 0, 0, 0);
            }
            case "moon_resonator", "moon_cell_generator", "moon_carousel", "surplus_coil" ->
                    exchange(c, tick, s, model.equals("surplus_coil"));
            case "roll_stand" -> {
                var belt=BELT.get().defaultBlockState().setValue(TransportBlock.FACING,Direction.NORTH);
                var frame=ROLL_STAND.get().defaultBlockState().setValue(io.github.tki_sor.veilmatics.server.RollStandBlock.FITTED,true);
                for(int z=-2;z<=2;z++){
                    if(Math.abs(z)==1)c.rollingBed(belt,Direction.NORTH,0,-.34,-z);
                    else c.belt(belt,Direction.NORTH,Direction.SOUTH,0,-.34,-z);
                }
                float t=(tick%80)/16f;
                for(int pass=0;pass<2;pass++){
                    // Every submitted roll retains its own state until the geometry collector flushes.
                    var stand=new HydroKinetics.State();
                    stand.blockPos=s.blockPos;stand.lightCoords=s.lightCoords;stand.show=stand.close=stand.rolls=true;
                    stand.live=true;stand.filingAge=-1;stand.eye=s.eye;stand.rollBearing=s.rollBearing;stand.turns=s.turns;
                    float start=1+pass*2;int gridZ=1-pass*2;
                    stand.rollGap=pass==0?2:0;stand.gear=pass;stand.rollStock=t>=start&&t<start+1?1:0;
                    stand.rollPass=Math.clamp(t-start,0,1);
                    var head=frame.setValue(io.github.tki_sor.veilmatics.server.RollStandBlock.FINISH,pass==1);
                    c.block(head,0,.66,-gridZ,1);
                    for(int slot=1;slot<=io.github.tki_sor.veilmatics.server.RollCastingBlock.COUNT;slot++){
                        var at=io.github.tki_sor.veilmatics.server.RollCastingBlock.offset(Direction.NORTH,slot);
                        // The first stand owns the overlapping anchor toes between two close castings.
                        if(pass==1&&slot>=8&&at.getZ()==1)continue;
                        c.block(io.github.tki_sor.veilmatics.server.RollCastingBlock.part(head,slot),
                                -at.getX(),.66+at.getY(),-gridZ-at.getZ(),1);
                    }
                    moving(c,stand,0,.66f,gridZ);
                }
                // Mirrors the real two-pass iron route; copper strips leave before the finishing stand.
                if(t<1 || t>=2&&t<3 || t>=4){
                    var item=t<1?Items.IRON_INGOT:t<3?IRON_BLANK.get():IRON_PLATE.get();
                    var icon=icons.icon(item,Minecraft.getInstance().level);
                    if(icon!=null){
                        c.pose().pushPose();c.pose().rotateDegrees(Axis.YP,180);
                        c.pose().translate(0,ConveyorMotion.DECK-.836f,2.5f-t);
                        CarriedPart.rest(icon,c.pose(),c.out(),LIGHT,.5f,.1f);c.pose().popPose();
                    }
                }
            }
        }
    }

    /// A charged cell on the east side and three spent cells. Charging from the
    /// west and withdrawing from the east returns this exact wheel after two clicks.
    private static final int READY = PhaseWheel.index(0x2F, 3, true, false);
    private static final int RETURNED = PhaseWheel.index(READY, 1, false, false);

    private static void exchange(Canvas c, float tick, HydroKinetics.State slide, boolean surplus) {
        int pulse = MoonCycle.STEPS_PER_PULSE;
        int period = MoonCycle.RESONANCE_STEPS / pulse * PowerWindow.TICKS;
        /// Pause on a winding boundary after the last discharge. A working
        /// machine wins the next three windows; neither the ratchet nor the
        /// in-flight cell replays the last pulse when spare power returns.
        int holdAt = (MoonCellGeneratorBlock.PULSES_PER_CELL + 1) * PowerWindow.TICKS;
        int rest = surplus ? 3 * PowerWindow.TICKS : 0;
        float lap = tick % (period + rest);
        boolean yielding = lap >= holdAt && lap < holdAt + rest;
        float t = yielding ? holdAt : lap >= holdAt + rest ? lap - rest : lap;
        int step = (int) (t / PowerWindow.TICKS) * pulse;
        var camera = ResearchScene.observer(c).pos;
        var eye = camera.subtract(.5, .5, .5);
        var resonator = MOON_RESONATOR.get().defaultBlockState()
                .setValue(MoonResonatorBlock.FACING, Direction.WEST).setValue(MoonResonatorBlock.PROGRESS, step);
        c.block(resonator, 1, 0, 0, 1);
        if (surplus) {
            c.block(SURPLUS_COIL.get().defaultBlockState().setValue(SurplusCoilBlock.FACING, Direction.SOUTH)
                    .setValue(SurplusCoilBlock.LIT, !yielding), 1, 0, 1, 1);
            c.block(POWER_CABLE.get().defaultBlockState().setValue(BlockStateProperties.NORTH, true)
                    .setValue(BlockStateProperties.DOWN, true), 1, 0, -1, 1);
        }
        slide.resonator = true;
        slide.live = !yielding;
        slide.yaw = 90;
        slide.eye = SolidView.facing(eye.x + 1, eye.y, eye.z, -1, 0).relativeTo(8, 8, 8);
        slide.slideLamp = yielding ? null : RunLight.WORK.still();
        slide.contactZ = ResonanceWorks.position(step, pulse, t % PowerWindow.TICKS);
        moving(c, slide, -1, 0, 0);

        /// The winding takes one cartridge, not a new one every pulse. Wait until
        /// the pawl settles, then draw five 4 kJ installments and coast to rest.
        float load = t - PowerWindow.TICKS;
        var wheel = new MoonCarouselRenderer.State();
        wheel.seats = load < 0 ? READY : RETURNED;
        wheel.lightCoords = LIGHT;
        wheel.close = true;
        float f = Math.min(1, (load < 0 ? t : load) / PhaseWheel.RATCHET_TICKS);
        MoonCarouselRenderer.pose(wheel, f, camera, BlockPos.ZERO);
        c.block(MOON_CAROUSEL.get().defaultBlockState(), 0, 0, 0, 1);
        var p = c.pose();
        p.pushPose();
        p.rotateDegrees(Axis.YP, 180);
        p.translate(-.5f, -.5f, -.5f);
        MoonCarouselRenderer.draw(wheel, p, c.out());
        p.popPose();

        int batch = MoonCellGeneratorBlock.PULSES_PER_CELL;
        boolean live = load >= 0 && load < PowerWindow.TICKS * batch;
        int reserve = live ? (batch - 1 - (int) (load / PowerWindow.TICKS)) * Electrical.STORAGE_STEP_J : 0;
        float tail = live ? (1 - load % PowerWindow.TICKS / PowerWindow.TICKS) * Electrical.STORAGE_STEP_J : 0;
        armature(c, eye, Direction.EAST, reserve, tail);
    }

    /// As on the live armature, the lamp reads the paid delivery and the
    /// rotor finishes its last fractional turn during the current window.
    static void armature(Canvas c, Vec3 eye, Direction face, int joules, float tail) {
        int side = face.getStepX();
        var rotor = new HydroKinetics.State();
        rotor.blockPos = BlockPos.ZERO;
        rotor.lightCoords = LIGHT;
        rotor.show = rotor.close = rotor.armature = true;
        rotor.yaw = -90 * side;
        rotor.eye = SolidView.facing(eye.x - 1, eye.y, eye.z, side, 0).relativeTo(8, 8, 8);
        rotor.live = tail > 0;
        rotor.turns = -(joules + tail) / Electrical.CELL_BATCH_J;
        rotor.gear = joules;
        var generator = MOON_CELL_GENERATOR.get().defaultBlockState()
                .setValue(MoonCellGeneratorBlock.FACING, face)
                .setValue(MoonCellGeneratorBlock.CHARGE, joules / Electrical.STORAGE_STEP_J);
        c.block(generator, -1, 0, 0, 1);
        moving(c, rotor, 1, 0, 0);
    }

    private static void moving(Canvas c, HydroKinetics.State s, float x, float y, float z) {
        var p = c.pose();
        p.pushPose();
        p.rotateDegrees(Axis.YP, 180);
        p.translate(x - .5f, y - .5f, z - .5f);
        HydroKinetics.draw(s, p, c.out());
        p.popPose();
    }
}
