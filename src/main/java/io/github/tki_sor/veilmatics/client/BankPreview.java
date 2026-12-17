package io.github.tki_sor.veilmatics.client;

import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer.Canvas;
import io.github.tki_sor.veilmatics.server.MoonInfuserBlock;
import io.github.tki_sor.veilmatics.simulation.MoonCycle;
import io.github.tki_sor.veilmatics.simulation.PhaseWheel;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.Vec3;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.WEST;

/// Fold the charger behind the two-level lab. The near three cells are
/// already full, so the charge crosses the rear shelf. A second changer,
/// seated on the front shelf, takes the charge from that same socket.
final class BankPreview {
    private static final int LIGHT = LightCoordsUtil.FULL_BRIGHT;
    private static final int NIGHT = MoonCycle.cellChargeTicks();
    static final int HANDOFF = NIGHT + PowerWindow.TICKS;
    private static final int BEFORE = 0x2B;
    private static final int FULL = PhaseWheel.transfer(BEFORE, 3, true);
    private static final int AFTER = PhaseWheel.transfer(FULL, 3, false);

    private BankPreview() {}

    static void draw(Canvas c, float tick, AnalyzerPreview bench) {
        float t = tick % (HANDOFF + bench.duration());
        float charge = t - NIGHT, delivery = t - HANDOFF;
        var camera = ResearchScene.observer(c);
        var eye = camera.pos;
        collector(c, t);
        wheel(c, eye, 0, 0, .5f, charge);
        shelf(c, eye, .5f, 0x77, 0x77, -1);
        if (delivery >= 0) shelf(c, eye, -.5f, FULL, AFTER, delivery);
        else shelf(c, eye, -.5f, BEFORE, charge < 0 ? BEFORE : FULL, charge);
        wheel(c, eye, 1, 1, -.5f, delivery);

        var pose = c.pose();
        pose.pushPose();
        pose.translate(.5f, 0, .5f);
        camera.pos = eye.add(.5, 0, .5);
        bench.dual(c, delivery, PHASE_LENS.get().defaultBlockState(), camera);
        pose.popPose();
    }

    private static void collector(Canvas c, float t) {
        int stored = t < NIGHT ? (int) t / MoonCycle.STEP : 0;
        c.block(MOON_INFUSER.get().defaultBlockState().setValue(MoonInfuserBlock.FACING, WEST)
                .setValue(MoonInfuserBlock.CHARGE, stored), 1, 0, -.5f, 1);
        if (t >= NIGHT + MoonCycle.STEP) return;
        var state = new VesselRenderer.State();
        state.blockPos = BlockPos.ZERO;
        state.lightCoords = LIGHT;
        state.facing = WEST;
        state.mark = stored;
        state.active = true;
        state.recipe = t < NIGHT ? 0 : MoonInfuserBlock.FILL_CELL;
        state.time = t % MoonCycle.STEP;
        var camera = ResearchScene.observer(c);
        camera.pos = camera.pos.add(1, 0, -.5);
        var pose = c.pose();
        pose.pushPose();
        pose.rotateDegrees(Axis.YP, 180);
        pose.translate(-1.5f, -.5f, 0);
        InfusionWorks.submit(state, pose, c.out(), camera);
        pose.popPose();
    }

    private static float progress(float age) {
        return age < 0 ? 1 : Math.min(1, age / PhaseWheel.RATCHET_TICKS);
    }

    private static void wheel(Canvas c, Vec3 eye, int x, int y, float z, float age) {
        c.block(MOON_CAROUSEL.get().defaultBlockState(), -x, y, -z, 1);
        var wheel = new MoonCarouselRenderer.State();
        wheel.lightCoords = LIGHT;
        wheel.close = true;
        MoonCarouselRenderer.pose(wheel, progress(age), eye.subtract(x, y, z), BlockPos.ZERO);
        var pose = c.pose();
        pose.pushPose();
        pose.rotateDegrees(Axis.YP, 180);
        pose.translate(x-.5f, y-.5f, z-.5f);
        MoonCarouselRenderer.draw(wheel, pose, c.out());
        pose.popPose();
    }

    private static void shelf(Canvas c, Vec3 eye, float z, int before, int seats, float age) {
        c.block(CELL_RACK.get().defaultBlockState(), -1, 0, -z, 1);
        var state = new CellRackRenderer.State();
        state.lightCoords = LIGHT;
        state.close = true;
        state.eye = new SolidView((eye.x-1.5)*16, eye.y*16, (eye.z-z-.5)*16);
        state.seats = seats;
        state.previous = before;
        state.stroke = progress(age);
        var pose = c.pose();
        pose.pushPose();
        pose.rotateDegrees(Axis.YP, 180);
        pose.translate(.5f, -.5f, z-.5f);
        CellRackRenderer.draw(state, pose, c.out());
        // The catalog renders bare block models, outside a chunk. Bridge
        // the two seams the world normally bakes from neighbor states.
        if (z > 0) {
            pose.translate(.5f, 0, .5f);
            pose.scale(1f/16, 1f/16, 1f/16);
            c.out().submitCustomGeometry(pose, RenderTypes.entitySolid(LiquidMesh.SPRITE), (p, v) -> {
                LiquidMesh.solid(state.eye,p,v,LIGHT,-2.5f,1,-9.5f,2.5f,3.9f,-6.5f,0xFF4E7686,0xFF405F67,0xFF192F3B);
                LiquidMesh.solid(state.eye,p,v,LIGHT,-1.2f,3.9f,-9.3f,1.2f,4.3f,-6.7f,0xFFDA985E,0xFF935537,0xFF54322E);
                LiquidMesh.solid(state.eye,p,v,LIGHT,-8.8f,1.6f,-2.48f,-6.6f,4.1f,2.48f,0xFF314C57,0xFF203541,0xFF132632);
                LiquidMesh.solid(state.eye,p,v,LIGHT,-8.8f,4.1f,-1.38f,-6.5f,4.7f,1.38f,0xFFDA985E,0xFF935537,0xFF54322E);
            });
        }
        pose.popPose();
    }
}
