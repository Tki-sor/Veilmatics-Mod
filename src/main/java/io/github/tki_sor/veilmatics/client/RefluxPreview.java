package io.github.tki_sor.veilmatics.client;

import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer.Canvas;
import io.github.tki_sor.veilmatics.server.MakeupValveBlock;
import io.github.tki_sor.veilmatics.server.PipeStandBlock;
import io.github.tki_sor.veilmatics.server.PlatingBathBlock;
import io.github.tki_sor.veilmatics.server.RefluxStillBlock;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import io.github.tki_sor.veilmatics.simulation.Reflux;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.block.state.BlockState;

import static net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION;

/// Runoff passes behind the bath. A separate clean line in front returns to
/// its normal west intake. Move the substrate feed to the top in this layout.
final class RefluxPreview {
    private static final int LIGHT = LightCoordsUtil.FULL_BRIGHT;
    private RefluxPreview() {}

    static void draw(Canvas c, float tick, int stages, float base, boolean regulated) {
        // World X runs west to east, from the pump toward the bath. The
        // preview canvas views block states from the other side.
        c.block(ContentRegistry.REFLUX_STILL.get().defaultBlockState().setValue(RefluxStillBlock.FACING, Direction.EAST),
                1, base, .5, 1);
        c.block(joined(ContentRegistry.FLUID_PIPE.get().defaultBlockState(), Direction.WEST, Direction.EAST),
                0, base, .5, 1);
        if (regulated) {
            c.block(ContentRegistry.MAKEUP_VALVE.get().defaultBlockState()
                    .setValue(MakeupValveBlock.SEAT, PipeStandBlock.Seat.SPAN), 0, base + 1, .5, 1);
        }
        var drum = ContentRegistry.WASH_GALLERY.get().defaultBlockState();
        c.block(joined(drum, Direction.NORTH, Direction.EAST), 1, base, -.5, 1);
        c.block(joined(drum, Direction.NORTH, Direction.WEST), -1, base, -.5, 1);
        for (int r = 0; r < stages; r++) {
            var section = r == 0 ? joined(drum, Direction.EAST, Direction.WEST)
                    : drum.setValue(PROPERTY_BY_DIRECTION.get(Direction.DOWN), true);
            if (r + 1 < stages) section = section.setValue(PROPERTY_BY_DIRECTION.get(Direction.UP), true);
            c.block(section, 0, base + r, -.5, 1);
        }

        // One real bath consumes 500 mB. The tower wakes one transfer window
        // later and returns only 200 or 400 mB. No continuous free-water loop.
        int recovered = Reflux.capture(PlatingBathBlock.WATER_MB, stages, 0);
        float elapsed = tick % PlatingBathBlock.CYCLE - PowerWindow.TICKS;
        float sent = Math.clamp(elapsed * Reflux.STROKE_MB / PowerWindow.TICKS, 0, recovered);
        var state = new HydroKinetics.State();
        state.blockPos = BlockPos.ZERO;
        state.lightCoords = LIGHT;
        state.show = state.close = state.reflux = true;
        state.yaw = -90;
        state.turns = ((int)(tick / PlatingBathBlock.CYCLE) * recovered + sent) / (2f * Reflux.STROKE_MB);
        state.releaseMb = recovered - (int)sent;
        boolean working = elapsed >= 0 && sent < recovered;
        state.waterLens = working ? RunLight.WORK.still() : RunLight.IDLE.still();
        var eye = ResearchScene.observer(c).pos.subtract(-.5, .5 + base, 0);
        state.eye = new SolidView(eye.z * 16, eye.y * 16, -eye.x * 16);
        var pose = c.pose();
        pose.pushPose();
        pose.rotateDegrees(Axis.YP, 180);
        pose.translate(-1.5, base - .5, -1);
        HydroKinetics.draw(state, pose, c.out());
        pose.translate(1.5, .5, .5);
        c.out().submitCustomGeometry(pose, RenderTypes.entitySolid(LiquidMesh.SPRITE), (frame, out) -> {
            // Static mating shoes are normally chunk-baked from neighbors.
            for (int side = -1; side <= 1; side += 2) {
                float x = side * .541f;
                LiquidMesh.volume(frame, out, LIGHT, x-.068f,-.12f,-.12f, x+.068f,.12f,.12f,
                        0xffb78753,0xff7a482c,0xff392b25);
                LiquidMesh.volume(frame, out, LIGHT, side-.12f,-.12f,.396f, side+.12f,.12f,.518f,
                        0xff647d88,0xff45606c,0xff25353d);
            }
            float surface = working ? .061f : -.012f;
            LiquidMesh.volume(frame, out, LIGHT, -.482f,-.067f,-.068f, .482f,surface,.068f,
                    0xff66bdc9,0xff338196,0xff1c4c66);
            if (working) {
                float x = (elapsed % PowerWindow.TICKS) / PowerWindow.TICKS - .5f;
                LiquidMesh.cap(frame, out, LIGHT, Math.max(-.475f, x-.09f), surface+.002f,-.057f,
                        Math.min(.475f, x+.09f),.057f,0xff9ce0dc);
            }
        });
        pose.popPose();
    }

    private static BlockState joined(BlockState state, Direction a, Direction b) {
        return state.setValue(PROPERTY_BY_DIRECTION.get(a), true).setValue(PROPERTY_BY_DIRECTION.get(b), true);
    }
}
