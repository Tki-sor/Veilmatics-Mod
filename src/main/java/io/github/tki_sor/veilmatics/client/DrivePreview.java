package io.github.tki_sor.veilmatics.client;

import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer.Canvas;
import io.github.tki_sor.veilmatics.server.ElectricMotorBlock;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock;
import io.github.tki_sor.veilmatics.server.MoonResonatorBlock;
import io.github.tki_sor.veilmatics.server.PowerAccumulatorBlock;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.simulation.ConveyorMotion;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.MoonCycle;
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

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

/// A test stand at the same pitch as the in-world machines. One clock drives
/// stock, linkage and tooling, so studying a stroke never requires a live factory.
final class DrivePreview {
    private static final int LIGHT = LightCoordsUtil.FULL_BRIGHT;
    private DrivePreview() {}

    static void coupling(Canvas c, float tick, DeckIcons icons) {
        float t = tick % 60;
        int step = Math.min(PressRule.READY, (int) t / PressRule.STEP_TICKS + 1);
        float age = t - (step - 1) * PressRule.STEP_TICKS;
        int charge = MotorTravel.STEPS - 2 * step;
        var motor = ELECTRIC_MOTOR.get().defaultBlockState().setValue(ElectricMotorBlock.FACING, Direction.EAST)
                .setValue(ElectricMotorBlock.WORK, charge);
        var shaft = SHAFT.get().defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X);
        var press = MECHANICAL_PRESS.get().defaultBlockState().setValue(MechanicalPressBlock.PROGRESS, t < 54 ? step : 0);
        c.block(motor, 1, 0, 0, 1);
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
        var head = new PressWorks.Head(.5f, -.5f, -.5f, depth, LIGHT, step, crown, pin, true,
                RunLight.WORK.still(), Direction.NORTH, -1);
        var eye = ResearchScene.observer(c).pos.add(.5, -.5, -.5);
        var poses = c.pose();
        poses.pushPose();
        poses.rotateDegrees(Axis.YP, 180);
        c.out().submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (p, sink) -> {
            var motorPose = p.copy();
            motorPose.translate(-1, 0, 0);
            MotorWorks.display(motorPose, sink, eye, angle, engaged, rack, t < 45);
            head.draw(p, sink);
        });
        if (t >= 54) {
            var icon = icons.icon(IRON_PLATE.get(), Minecraft.getInstance().level);
            poses.pushPose();
            poses.translate(1, -.22f, -.15f - .14f * (t - 54));
            if (icon != null) CarriedPart.rest(icon, poses, c.out(), LIGHT, .5f, .1f);
            poses.popPose();
        }
        poses.popPose();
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
            case "moon_resonator" -> {
                int pulse = MoonCycle.STEPS_PER_PULSE;
                int step = ((int) (tick / 10 + 1) * pulse) % MoonCycle.RESONANCE_STEPS;
                var state = MOON_RESONATOR.get().defaultBlockState().setValue(MoonResonatorBlock.PROGRESS, step);
                c.block(state, .5, 0, 0, 1);
                s.resonator = true;
                s.slideLamp = RunLight.WORK.still();
                s.contactZ = ResonanceWorks.position(step, pulse, tick % 10);
                moving(c, s, -.5f, 0, 0);
                var rotor = new HydroKinetics.State();
                rotor.blockPos = s.blockPos;
                rotor.lightCoords = LIGHT;
                rotor.show = rotor.close = rotor.live = rotor.armature = true;
                rotor.eye = s.eye;
                rotor.turns = tick / 30;
                rotor.gear = (int) (Electrical.CELL_BATCH_J * (1 - tick % 80 / 80));
                c.block(MOON_CELL_GENERATOR.get().defaultBlockState(), -.5, 0, 0, 1);
                moving(c, rotor, .5f, 0, 0);
            }
            case "roll_stand" -> {
                var belt = BELT.get().defaultBlockState().setValue(TransportBlock.FACING, Direction.NORTH);
                for (int z = -1; z <= 1; z++) c.belt(belt, Direction.NORTH, Direction.SOUTH, 0, -.34, -z);
                c.block(ROLL_STAND.get().defaultBlockState(), 0, .66, 0, 1);
                float t = tick % 48 / 16;
                var world = Minecraft.getInstance().level;
                var stock = icons.icon(Items.COPPER_INGOT, world);
                var icon = t < 1.52f ? stock : icons.icon(COPPER_STRIP.get(), world);
                if (icon != null) {
                    c.pose().pushPose();
                    c.pose().rotateDegrees(Axis.YP, 180);
                    c.pose().translate(0, ConveyorMotion.DECK - .836f, 1.5f - t);
                    CarriedPart.rest(icon, c.pose(), c.out(), LIGHT, .5f, .1f);
                    c.pose().popPose();
                }
                s.rolls = true;
                s.rollBite = t > 1 && t < 2 ? t - 1 : 0;
                s.rollSurface = RollWorks.surface(stock);
                moving(c, s, 0, .66f, 0);
            }
        }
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
