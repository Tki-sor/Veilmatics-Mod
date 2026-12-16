package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.simulation.SolarArc;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Build the proposed arm in a real sky column. This test does not replace
/// client checks of projection, optical highlights and weather transitions.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class SunFieldSurveyTest {
    private static final Identifier TEST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "solar_field_survey");
    private static final Identifier SITE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");

    private SunFieldSurveyTest() {}

    @SubscribeEvent
    public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> registry.register(TEST, SunFieldSurveyTest::check));
    }

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        var data = new TestData<>(event.registerEnvironment(TEST), SITE, 60, 0, true);
        event.registerTest(TEST, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, TEST), data));
    }

    private static void check(GameTestHelper t) {
        var level = t.getLevel();
        // workshop_test is five blocks high. At y=1 the fourth-level ray
        // would meet the game-test enclosure rather than open air.
        var foot = new BlockPos(3, 0, 5);
        var receiver = t.absolutePos(foot);
        var seat = foot.east(6);
        var panel = t.absolutePos(seat);
        int east = 2, west = SolarArc.opposite(east);
        t.setBlock(foot, SUNWELL.get());
        t.setBlock(foot.above(), SUN_RISER.get());
        t.setBlock(foot.above(2), SUN_CROWN.get());
        t.assertValueEqual(SolarField.aim(level, panel, west), 0, "Two levels miss an outer plate");
        // Read from a tile in the aisle. No changes to the template floor.
        var apron = receiver.offset(8, -1, 1);
        var tile = AzimuthTileBlock.align(level, apron, AZIMUTH_TILE.get().defaultBlockState(),
                net.minecraft.core.Direction.NORTH);
        var mark = AzimuthTileBlock.mark(tile);
        t.assertTrue(mark.ray() == east && mark.step() == 6, "One graduation per seat");
        var elevated = AzimuthTileBlock.survey(level, apron, tile);
        t.assertTrue(elevated.finding() == AzimuthTileBlock.Finding.WAIT
                && elevated.height() == 3 && panel.equals(elevated.seat()), "Raise the crown to reach this socket");
        t.setBlock(foot.above(2), SUN_RISER.get());
        t.setBlock(foot.above(3), SUN_CROWN.get());
        t.assertValueEqual(SolarField.aim(level, panel, west), 3 << 4 | 6, "Mark the new seat before placement");
        t.assertValueEqual(SolarField.condition(level, panel), 0, "Direct sky");
        t.assertTrue(SolarField.clear(level, receiver, 3, east, 6), "The empty position is available");
        t.assertValueEqual(AzimuthTileBlock.survey(level, apron, tile).finding(), AzimuthTileBlock.Finding.EMPTY,
                "Free dial index");
        t.setBlock(seat, HELIOSTAT.get().defaultBlockState().setValue(HeliostatBlock.AIM, west));
        t.assertValueEqual(SolarField.inspect(level, receiver).plates(), 1, "A real panel matches the preview");
        var connected = AzimuthTileBlock.survey(level, apron, tile);
        t.assertTrue(connected.finding() == (SolarField.irradiance(level, receiver) == 0
                ? AzimuthTileBlock.Finding.WAIT : AzimuthTileBlock.Finding.READY), "Dial reads the installed socket");
        t.setBlock(seat.above(3), Blocks.STONE);
        t.assertValueEqual(SolarField.condition(level, panel), SolarArc.SHADED, "Roof blocks sunlight");
        t.assertValueEqual(SolarField.inspect(level, receiver).plates(), 0, "No use of a shaded dish");
        t.setBlock(seat.above(3), Blocks.GLASS);
        t.assertValueEqual(SolarField.condition(level, panel), 0, "Clear roof");
        var wall = foot.east().above(2);
        t.setBlock(wall, Blocks.STONE);
        t.assertTrue(t.absolutePos(wall).equals(SolarField.obstruction(level, receiver, 3, east, 6)),
                "Point at the occluder, not the receiver or the mirror");
        t.assertValueEqual(SolarField.inspect(level, receiver).issues(), SolarArc.BLOCKED, "Broken return path");
        t.assertTrue(t.absolutePos(wall).equals(AzimuthTileBlock.survey(level, apron, tile).stop()),
                "Dial identifies the real obstruction");
        var obstruction = SolarField.obstruction(level, receiver, 4, east, 6);
        t.assertTrue(obstruction == null, "Preview raising the crown over the wall; blocked at " + obstruction);
        t.setBlock(foot.above(3), SUN_RISER.get());
        t.setBlock(foot.above(4), SUN_CROWN.get());
        t.assertValueEqual(SolarField.inspect(level, receiver).plates(), 1, "The same arm uses the higher path");
        t.setBlock(seat.north(), Blocks.REDSTONE_BLOCK);
        t.assertValueEqual(SolarField.inspect(level, receiver).issues(), SolarArc.PARKED, "Individual shutter");
        t.setBlock(seat.north(), Blocks.AIR);
        t.setBlock(foot.east(3), SUNWELL.get());
        t.assertValueEqual(SolarField.aim(level, panel, west), 0, "An intervening unfinished well owns the arm");
        t.assertValueEqual(SolarField.inspect(level, receiver).plates(), 0, "No double counting");

        t.assertTrue(receiver.east(3).equals(AzimuthTileBlock.survey(level, apron, tile).stop()),
                "A nearer well shadows the plate");
        var cap = receiver.above(4);
        int[] watts = {0, 32, 2_500, 6_000, 8_000, 12_288, 0};
        int[] expected = {0, 5, 8, 11, 14, 14, 0};
        for (int i = 0; i < watts.length; ++i) {
            SunRiserBlock.glow(level, cap, watts[i]);
            t.assertValueEqual(SunRiserBlock.Crown.brightness(level.getBlockState(cap)), expected[i],
                    "Receiver brightness for " + watts[i] + " W intercepted");
        }
        t.succeed();
    }
}
