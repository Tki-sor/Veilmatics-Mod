package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.SheetMetal.*;

import com.mojang.blaze3d.platform.Transparency;
import io.github.tki_sor.veilmatics.server.PoweredMineBlock;
import java.util.List;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.neoforged.neoforge.client.event.ModelEvent;
import org.jspecify.annotations.Nullable;

/// The two arms on a drill's rear gate close around the adjacent shaft.
/// Bake inside the shaft cell: the feed head may straddle a chunk boundary
/// and a removed shaft must never leave a floating extension in its place.
final class MineCoupling {
    private static final Direction[] HEAD = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    private final Part collar;
    private final Part[] forks = new Part[HEAD.length];

    static @Nullable MineCoupling bake(ModelEvent.ModifyBakingResult event) {
        var metal = Ink.find(event, "works_enamel", Transparency.NONE);
        return metal == null ? null : new MineCoupling(new SheetMetal(metal, metal));
    }

    private MineCoupling(SheetMetal die) {
        collar = die.press(0, m -> {
            solid(m, NAVY, STEEL, 8.125f, 11.75f, 5.25f, 5.25f, 10.75f, 10.75f);
            solid(m, BRONZE, COPPER, 11.75f, 12.5f, 5, 5, 11, 11);
            solid(m, SLATE, ZINC, 12.5f, 13, 5.625f, 5.625f, 10.375f, 10.375f);
        });
        for (int turn = 0; turn < HEAD.length; turn++) forks[turn] = die.press(turn, MineCoupling::fork);
    }

    int flags() { return collar.materialFlags() | forks[0].materialFlags(); }

    void collect(BlockAndTintGetter world, BlockPos pos, List<BlockStateModelPart> parts) {
        boolean seated = false;
        for (int turn = 0; turn < HEAD.length; turn++) {
            var side = HEAD[turn];
            var head = world.getBlockState(pos.relative(side));
            if (!(head.getBlock() instanceof PoweredMineBlock) || !head.getValue(PoweredMineBlock.REAR_BORE)
                    || head.getValue(PoweredMineBlock.FACING) != side) continue;
            if (!seated) parts.add(collar);
            seated = true;
            parts.add(forks[turn]);
        }
    }

    /// The lips start at the gate's exact shoulder spacing. Keep the ends
    /// inside their own quadrant so two drills sharing a post never overlap.
    private static void fork(SheetMetal m) {
        solid(m, INK, SLATE, 8.375f, 9.75f, 5.375f, 0, 10.625f, 5.25f);
        solid(m, SLATE, ZINC, 9.75f, 11.5f, 4.625f, 0, 6.375f, 2.25f);
        solid(m, SLATE, ZINC, 9.75f, 11.5f, 9.625f, 0, 11.375f, 2.25f);
        solid(m, BRONZE, COPPER, 9.75f, 11.625f, 5.375f, 2.25f, 10.625f, 5.25f);
        m.face(BRASS, 11.6875f, 5.375f, 2.25f, 10.625f, 3);
        m.face(OXIDE, 11.6875f, 6.75f, 3.5f, 9.25f, 4.5f);
    }

    private static void solid(SheetMetal m, int edge, int top, float low, float high,
                              float x0, float z0, float x1, float z1) {
        m.raised(edge, top, low, high, x0, z0, x1, z1);
        m.enamel(INK, m.at(x0, low, z0), m.at(x1, low, z0), m.at(x1, low, z1), m.at(x0, low, z1));
    }
}
