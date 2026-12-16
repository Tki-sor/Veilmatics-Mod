package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.RAIN_CROWN;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.RAIN_TROUGH;

import io.github.tki_sor.veilmatics.simulation.CanopyTrial;
import io.github.tki_sor.veilmatics.simulation.RainDeck;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.Blocks;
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

    /// A receipt must sketch this bay, not the symmetrically pre-wired
    /// lesson. Byte checks are independent of game time or weather.
    private static CanopyTrial.Settings inspect(GameTestHelper t, BlockPos center, int linked) {
        var survey = RainSurvey.take(t.getLevel(), center.below(), 0);
        t.assertTrue(survey != null, "crown can be surveyed");
        var bytes = new FriendlyByteBuf(Unpooled.buffer());
        try {
            survey.write(bytes);
            t.assertValueEqual(bytes.readableBytes(), 17, "single compact sheet");
            var replay = RainSurvey.read(bytes);
            t.assertTrue(replay != null && replay.plan().equals(survey.plan())
                    && replay.signal() == survey.signal(), "same aperture after transport");
            var plan = replay.plan().withWater(15000);
            var trial = new CanopyTrial(plan);
            t.assertValueEqual(trial.attached(), linked, "pointed rain follows real spouts");
            t.assertValueEqual(trial.exposed(), replay.working(), "shade and turns agree");
            t.assertValueEqual(trial.at(0).volume(), 15000, "trial water belongs to this view only");
            t.assertTrue(RainSurvey.read(bytes) == null, "empty menu (no roof)");
            bytes.readerIndex(0);
            bytes.setInt(13, RainDeck.HUB);
            t.assertTrue(RainSurvey.read(bytes) == null, "missing hub cannot bear a survey");
            return plan;
        } finally {
            bytes.release();
        }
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
            var covered = chain.get(16).above();
            level.setBlockAndUpdate(covered, Blocks.STONE.defaultBlockState());
            var start = inspect(t, center, 25);
            t.assertTrue(start.shaded(RainDeck.index(covered.getX()-center.getX(),covered.getZ()-center.getZ())),
                    "real obstruction above the gutter");
            level.removeBlock(covered, false);
            level.setBlockAndUpdate(center, crown.setValue(RainCrownBlock.PHASE, RainCrownBlock.Phase.SHUT));
            t.assertTrue(inspect(t,center,25).latched(), "manual lid");
            level.setBlockAndUpdate(center, crown);
            level.setBlockAndUpdate(center.above(), Blocks.REDSTONE_BLOCK.defaultBlockState());
            t.assertTrue(inspect(t,center,25).latched(), "powered lid");
            level.removeBlock(center.above(), false);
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
            var cutSheet = inspect(t, center, 16);
            int aperture = RainDeck.index(cut.getX() - center.getX(),cut.getZ() - center.getZ());
            t.assertTrue(cutSheet.missing(aperture), "no tile at this height");
            var patched = new CanopyTrial(cutSheet.turn(aperture));
            t.assertValueEqual(patched.attached(), 25, "choose a working neighbour");
            t.assertTrue(level.isEmptyBlock(cut) && cutSheet.missing(aperture), "paper patch only");
            for (int i = 0; i < last; i++) if (i != 8)
                t.assertValueEqual(level.getBlockState(chain.get(i)).getValue(RainTroughBlock.ROUTE),
                        i < 8 ? 0 : 1, "shed only disconnected runoff");
            level.removeBlock(cut.above(), false);
            level.setBlockAndUpdate(cut, old.setValue(RainTroughBlock.FACING, direction(cut, before)));
            run = RainTroughBlock.trace(level, chain.getFirst());
            t.assertValueEqual(run.end(), RainTroughBlock.End.LOOP, "find first return");
            t.assertValueEqual(run.at(), before, "turning cell");
            t.assertValueEqual(run.length(), 9, "not a timeout");
            var loop = inspect(t,center,16);
            t.assertTrue(!loop.missing(aperture) && new CanopyTrial(loop).fault(aperture),
                    "broken return is a turn, not a gap");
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
