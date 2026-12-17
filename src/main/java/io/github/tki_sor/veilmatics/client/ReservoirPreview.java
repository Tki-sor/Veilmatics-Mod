package io.github.tki_sor.veilmatics.client;

import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.server.CisternValveBlock;
import io.github.tki_sor.veilmatics.simulation.CisternBalance;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.CISTERN;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.CISTERN_VALVE;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.SURGE_TANK;
import static io.github.tki_sor.veilmatics.simulation.ProcessWater.BUCKET_MB;
import static io.github.tki_sor.veilmatics.simulation.ProcessWater.RESERVE_MB;

/// An L-shaped extension and a single upper compartment. Only the service
/// tank and the last chamber trade water when the reserve marker changes.
final class ReservoirPreview {
    private static final BlockPos CORNER = BlockPos.ZERO.south().east();
    private static final BlockPos[] BANK = {BlockPos.ZERO, BlockPos.ZERO.east(), BlockPos.ZERO.south(),
            CORNER, CORNER.above()};
    private static final int FULL = RESERVE_MB;
    private static final int HIGH = FULL - BUCKET_MB;
    private static final int FIRST = CisternBalance.exchange(FULL, FULL, 0);
    private static final int SECOND = CisternBalance.exchange(FULL - FIRST, FULL, 0);
    private final BlockModelRenderState[] decks = new BlockModelRenderState[BANK.length];

    private static final BlockPos FILL = BlockPos.ZERO.east().north(), DRAW = BlockPos.ZERO.south().west();
    private final boolean fitted;

    ReservoirPreview(boolean fitted) {
        this.fitted = fitted;
        var set = Minecraft.getInstance().getModelManager().getBlockStateModelSet();
        if (!(set.get(CISTERN.get().defaultBlockState()) instanceof CisternShell shell)) return;
        for (int i = 1; i < BANK.length; i++) {
            var model = new BlockModelRenderState();
            shell.assemble(BANK[i], this::at, model.setupModel(new Matrix4f(), false));
            decks[i] = model;
        }
    }

    private BlockState at(BlockPos pos) {
        if (fitted && FILL.equals(pos)) return CISTERN_VALVE.get().defaultBlockState();
        if (fitted && DRAW.equals(pos)) return CISTERN_VALVE.get().defaultBlockState()
                .setValue(CisternValveBlock.FACING, Direction.WEST).setValue(CisternValveBlock.OUTLET, true);
        if (pos.equals(BlockPos.ZERO)) return SURGE_TANK.get().defaultBlockState();
        for (int i = 1; i < BANK.length; i++) {
            if (BANK[i].equals(pos)) return CISTERN.get().defaultBlockState();
        }
        return Blocks.AIR.defaultBlockState();
    }

    void draw(BenchRenderer.Canvas c, float tick) {
        // Two strokes at the real exchange cadence. Total water never changes.
        float elapsed = tick % 100;
        boolean returnFlow = elapsed >= 50;
        float t = (elapsed % 50 - 4) / CisternBalance.INTERVAL;
        float moved = FIRST * Math.clamp(t, 0f, 1f) + SECOND * Math.clamp(t - 1, 0f, 1f);
        if (returnFlow) moved = FIRST + SECOND - moved;
        var camera = ResearchScene.observer(c).pos;
        var eye = new SolidView(camera.x, camera.y, camera.z);
        float center = fitted ? 0 : .5f;
        if (fitted) {
            c.block(at(FILL), -FILL.getX(), -.5, -FILL.getZ(), 1);
            c.block(at(DRAW), -DRAW.getX(), -.5, -DRAW.getZ(), 1);
        }
        for (int i = 0; i < BANK.length; i++) {
            var cell = BANK[i];
            float x = cell.getX() - center, y = cell.getY() - .5f, z = cell.getZ() - center;
            if (decks[i] == null) c.block(at(cell), -x, y, -z, 1);
            else c.block(decks[i], -x, y, -z, 1);
            boolean service = i == 0;
            float level = service ? 1 - moved / FULL : cell.getY() == 0 ? 1 : .5f + moved / FULL;
            float mark = returnFlow ? (float) HIGH / FULL : 0;
            var local = eye.relativeTo(x, y, z);
            var pose = c.pose();
            pose.pushPose();
            pose.rotateDegrees(Axis.YP, 180);
            pose.translate(x - .5f, y - .5f, z - .5f);
            c.out().submitCustomGeometry(pose, RenderTypes.entitySolid(LiquidMesh.SPRITE), (frame, sink) -> {
                int light = LightCoordsUtil.FULL_BRIGHT;
                if (service) ReserveWindow.draw(local, frame, sink, light, level, mark, true, false);
                else CisternShell.draw(local, frame, sink, light, level, true);
            });
            pose.popPose();
        }
    }
}
