package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.RAIN_CROWN;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.RAIN_TROUGH;

import io.github.tki_sor.veilmatics.simulation.RainDeck;
import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Rotation;

/// Rotate a true 25-cell spiral on the game server. A neighbour at a
/// different height must never be mistaken for the cut one below it.
final class RoofServiceCheck {
    private RoofServiceCheck() {}

    private static Direction direction(BlockPos start, BlockPos end) {
        for (var side : Direction.Plane.HORIZONTAL) if (start.relative(side).equals(end)) return side;
        throw new AssertionError("Discontinuous spiral");
    }

    static void verify(GameTestHelper t) {
        var center = t.absolutePos(new BlockPos(6, 1, 5));
        var level = t.getLevel();
        var crown = RAIN_CROWN.get().defaultBlockState();
        var tray = RAIN_TROUGH.get().defaultBlockState();
        for (var turn : Rotation.values()) {
            var chain = new ArrayList<BlockPos>();
            var p = center.offset(new BlockPos(-2, 0, -2).rotate(turn));
            chain.add(p);
            var face = turn.rotate(Direction.EAST);
            for (int run : new int[]{4, 4, 4, 3, 3, 2, 2, 1, 1}) {
                for (int n = 0; n < run; n++) {
                    p = p.relative(face);
                    chain.add(p);
                }
                face = face.getClockWise();
            }
            t.assertValueEqual(chain.size(), RainDeck.AREA, "all tile addresses");
            t.assertValueEqual(p, center, "spiral reaches crown");
            level.setBlockAndUpdate(center, crown);
            for (int i = 0; i < chain.size() - 1; i++) {
                var here = chain.get(i);
                level.setBlockAndUpdate(here, tray.setValue(RainTroughBlock.FACING, direction(here, chain.get(i + 1))));
            }
            int last = chain.size() - 1;
            for (int i = 0; i < chain.size(); i++) {
                var row = RainTroughBlock.trace(level, chain.get(i));
                t.assertValueEqual(row.end(), RainTroughBlock.End.CROWN, "actual drainage " + turn);
                t.assertValueEqual(row.length(), last - i, "remaining turns");
                t.assertValueEqual(row.at(), center, "same drain");
                for (int j = 0; j < row.length(); j++)
                    t.assertValueEqual(chain.get(i+j).relative(row.step(j)), chain.get(i+j+1), "displayed hop");
            }

            // This is the only injected moisture: exercise stale-film
            // clearing without setting the weather for unrelated tests.
            for (int i = 0; i < last; i++) RainTroughBlock.film(level, chain.get(i), 1, 0);
            var cut = chain.get(8);
            var before = chain.get(7);
            var old = level.getBlockState(cut).setValue(RainTroughBlock.ROUTE, 0);
            level.setBlockAndUpdate(cut.above(), old);
            level.removeBlock(cut, false);
            var run = RainTroughBlock.trace(level, chain.getFirst());
            t.assertValueEqual(run.end(), RainTroughBlock.End.GAP, "not the raised neighbour");
            t.assertValueEqual(run.length(), 8, "first gap");
            t.assertValueEqual(run.at(), cut, "repair address");
            for (int i = 0; i < last; i++) if (i != 8)
                t.assertValueEqual(level.getBlockState(chain.get(i)).getValue(RainTroughBlock.ROUTE),
                        i < 8 ? 0 : 1, "shed only disconnected runoff");
            level.removeBlock(cut.above(), false);
            level.setBlockAndUpdate(cut, old.setValue(RainTroughBlock.FACING, direction(cut, before)));
            run = RainTroughBlock.trace(level, chain.getFirst());
            t.assertValueEqual(run.end(), RainTroughBlock.End.LOOP, "find first return");
            t.assertValueEqual(run.at(), before, "turning cell");
            t.assertValueEqual(run.length(), 9, "not a timeout");
            level.setBlockAndUpdate(cut, old);
            var outside = chain.getFirst().relative(turn.rotate(Direction.WEST));
            level.setBlockAndUpdate(outside, tray.setValue(RainTroughBlock.FACING, turn.rotate(Direction.EAST)));
            t.assertValueEqual(RainTroughBlock.trace(level, outside).end(), RainTroughBlock.End.LIMIT, "out of bay");
            t.assertValueEqual(RainTroughBlock.drain(level, chain.getFirst()), center, "repair path");
            level.removeBlock(outside, false);
        }
        t.succeed();
    }
}
