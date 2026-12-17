package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION;

import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer.Canvas;
import io.github.tki_sor.veilmatics.research.ResearchView;
import io.github.tki_sor.veilmatics.server.IndustrialAnalyzerBlock;
import io.github.tki_sor.veilmatics.server.PowerAccumulatorBlock;
import io.github.tki_sor.veilmatics.server.SampleCarouselEntity;
import io.github.tki_sor.veilmatics.server.SampleCarouselEntity.Carriage;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;

/// Two branches share a head but not a clock. The sample going upstairs
/// travels one extra segment and arrives four ticks later than its twin.
final class SampleRailPreview {
    private static final int STROKE = SampleCarouselEntity.travelTicks(1);
    private static final int PERIOD = AnalyzerPreview.SCAN / 2;
    private static final Carriage SHORT = route(WEST, WEST);
    private static final Carriage TALL = route(EAST, UP, EAST);
    private static final BlockState ACROSS = link(WEST, EAST);
    private static final BlockState LIFT = link(WEST, UP);
    private static final BlockState EXIT = link(DOWN, EAST);

    private static BlockState link(Direction a, Direction b) {
        return SAMPLE_TRACK.get().defaultBlockState().setValue(PROPERTY_BY_DIRECTION.get(a), true)
                .setValue(PROPERTY_BY_DIRECTION.get(b), true);
    }

    private static Carriage route(Direction... path) {
        long code = 0;
        for (int i = 0; i < path.length; i++) code |= (1L + path[i].get3DDataValue()) << (3 * i);
        return new Carriage(code, 0);
    }

    private static Carriage path(int slot) {
        return (slot & 1) == 0 ? SHORT : TALL;
    }

    private static int arrival(int slot) {
        return STROKE + slot * PERIOD + (path(slot).edges() - 1) * Carriage.TICKS;
    }

    private static Item sample(int slot) {
        return (slot & 1) == 0 ? LOAD_SPECIMEN.get() : INDUCTION_SPECIMEN.get();
    }

    static void draw(Canvas c, float tick, DeckIcons icons) {
        float t = tick % (arrival(3) + AnalyzerPreview.SCAN + 4);
        c.block(SAMPLE_CAROUSEL.get().defaultBlockState(), 0, -.5, 0, 1);
        c.block(ACROSS, 1, -.5, 0, 1);
        c.block(LIFT, -1, -.5, 0, 1);
        c.block(EXIT, -1, .5, 0, 1);
        c.block(PIER_COLUMN.get().defaultBlockState(), -2, -.5, 0, 1);
        c.block(PIER_COLUMN.get().defaultBlockState(), -3, -.5, 0, 1);
        station(c, icons, 0, t);
        station(c, icons, 1, t);

        int index = Math.min(3, (int) (t / PERIOD));
        float local = t - index * PERIOD;
        var disk = new SampleCarouselRenderer.State();
        disk.blockPos = BlockPos.ZERO;
        disk.lightCoords = LightCoordsUtil.FULL_BRIGHT;
        disk.active = local < STROKE ? index : -1;
        disk.quarters = 2 + index + SampleCarouselEntity.rotation(1, local);
        float extend = Math.clamp((local - STROKE + 3) / 3, 0, 1);
        disk.extension = extend * extend * (3 - 2 * extend);
        disk.lamp = (t < arrival(3) ? RunLight.WORK : RunLight.IDLE).still();
        for (int i = index; i < 4; i++) {
            if (t >= arrival(i)) continue;
            disk.kinds[i] = sample(i);
            disk.loads[i] = icons.icon(disk.kinds[i], Minecraft.getInstance().level);
            if (i == index && local >= STROKE) {
                disk.routed[i] = true;
                SampleCarouselRenderer.slide(disk, i, path(i), local - STROKE);
            }
        }
        var p = c.pose();
        p.pushPose();
        p.rotateDegrees(Axis.YP, 180);
        p.translate(-.5f, -1, -.5f);
        var camera = ResearchScene.observer(c);
        camera.pos = camera.pos.add(0, .5, 0);
        SampleCarouselRenderer.draw(disk, p, c.out(), camera);
        p.popPose();
    }

    private static void station(Canvas c, DeckIcons icons, int branch, float tick) {
        int x = branch == 0 ? -2 : 2;
        float y = branch - .5f;
        int received = tick >= arrival(branch + 2) ? 2 : tick >= arrival(branch) ? 1 : 0;
        int slot = received == 2 ? branch + 2 : branch;
        float work = tick - arrival(slot);
        int charge = (2 - received) * ResearchView.SAMPLE_J / Electrical.STORAGE_STEP_J;
        c.block(POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING, x < 0 ? EAST : WEST)
                .setValue(PowerAccumulatorBlock.CHARGE, charge), -1.5 * x, y, 0, 1);
        c.block(INDUSTRIAL_ANALYZER.get().defaultBlockState().setValue(IndustrialAnalyzerBlock.FACING, NORTH),
                -x, y, 0, 1);
        var scope = AnalyzerPreview.stage(icons, sample(slot), work);
        var camera = ResearchScene.observer(c);
        camera.pos = camera.pos.subtract(x, y, 0);
        var p = c.pose();
        p.pushPose();
        p.rotateDegrees(Axis.YP, 180);
        p.translate(x - .5f, y - .5f, -.5f);
        AnalyzerRenderer.draw(scope, p, c.out(), camera);
        p.popPose();
    }
}
