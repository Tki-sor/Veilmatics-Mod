package io.github.tki_sor.veilmatics.gametest;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static net.minecraft.core.Direction.*;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.ConveyorRoute;
import io.github.tki_sor.veilmatics.server.MachinePorts;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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

/// Read-only route from a live, rewired workshop. Match turns and ramps in either
/// direction, without mistaking sibling lines or an overhead conveyor for a connection.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class ConveyorSurveyGameTest {
    private static final Identifier ID = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "survey_material_routes");

    private ConveyorSurveyGameTest() {}

    @SubscribeEvent public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> registry.register(ID, ConveyorSurveyGameTest::routes));
    }

    @SubscribeEvent public static void registerTests(RegisterGameTestsEvent event) {
        var group = event.registerEnvironment(ID);
        var map = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");
        event.registerTest(ID, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, ID),
                new TestData<>(group, map, 80, 0, true)));
    }

    private static void belt(GameTestHelper t, BlockPos pos, Direction output, TransportBlock.Slope slope) {
        t.setBlock(pos, BELT.get().defaultBlockState().setValue(TransportBlock.FACING, output)
                .setValue(TransportBlock.SLOPE, slope));
    }

    private static Map<BlockPos, Integer> scan(GameTestHelper t, BlockPos selected, MachinePorts ports) {
        var trace = new HashMap<BlockPos, Integer>();
        for (var step : ConveyorRoute.survey(t.getLevel(), t.absolutePos(selected), ports)) {
            var previous = trace.put(step.pos().subtract(t.absolutePos(BlockPos.ZERO)), step.distance());
            t.assertTrue(previous == null, "A segment was visited twice");
        }
        return trace;
    }

    private static void routes(GameTestHelper t) {
        var site = new BlockPos(4, 2, 5);
        t.setBlock(site, ELECTROLYSIS_CELL.get());
        var absolute = t.absolutePos(site);
        var state = t.getBlockState(site);
        var ports = MachinePorts.resolve(t.getLevel(), absolute, state)
                .with(PRODUCT, EAST).with(BYPRODUCT, NORTH).with(REAGENT, SOUTH);
        t.assertTrue(ports.write(t.getLevel(), absolute, state), "Could not configure selected machine");
        ports = MachinePorts.resolve(t.getLevel(), absolute, state);

        var feed = site.south();
        var by = site.north();
        var rise = site.east();
        var crest = site.east(2).above();
        var fall = site.east(2).south();
        var turn = fall.south();
        var split = turn.east();
        var left = split.north();
        var right = split.south();
        var branch = split.east();
        belt(t, feed, NORTH, TransportBlock.Slope.FLAT);
        belt(t, by, EAST, TransportBlock.Slope.FLAT);
        belt(t, rise, EAST, TransportBlock.Slope.UP);
        belt(t, crest, SOUTH, TransportBlock.Slope.FLAT);
        belt(t, fall, SOUTH, TransportBlock.Slope.DOWN);
        belt(t, turn, EAST, TransportBlock.Slope.FLAT);
        t.setBlock(split, SPLITTER.get().defaultBlockState().setValue(TransportBlock.FACING, EAST));
        belt(t, left, NORTH, TransportBlock.Slope.FLAT);
        belt(t, right, SOUTH, TransportBlock.Slope.FLAT);
        belt(t, branch, EAST, TransportBlock.Slope.FLAT);
        belt(t, site.east(2), NORTH, TransportBlock.Slope.FLAT);
        belt(t, branch.north(), EAST, TransportBlock.Slope.FLAT);

        t.assertTrue(scan(t, site, null).isEmpty(), "Unknown wiring cannot be guessed");
        var full = Map.of(feed, -1, by, 1, rise, 1, crest, 2, fall, 3, turn, 4, split, 5, left, 6, right, 6, branch, 6);
        t.assertValueEqual(scan(t, site, ports), full, "Configured product/bypass/intake routes");
        for (var step : ConveyorRoute.survey(t.getLevel(), absolute, ports)) {
            if (step.pos().equals(t.absolutePos(by))) t.assertTrue(step.lane() == BYPRODUCT, "Separate byproduct lane");
            else if (step.distance() > 0) t.assertTrue(step.lane() == PRODUCT, "Keep product through turns");
        }
        for (var step : ConveyorRoute.survey(t.getLevel(), t.absolutePos(branch), null))
            t.assertTrue(step.lane() == null, "Don't infer unseen machine assignments from a belt");
        var isolated = Map.of(rise, -5, crest, -4, fall, -3, turn, -2, split, -1, branch, 0);
        t.assertValueEqual(scan(t, branch, null), isolated, "Don't escape through a sibling turn or crossing");
        t.setBlock(fall.above(), Blocks.STONE);
        t.assertValueEqual(scan(t, site, ports), Map.of(feed, -1, by, 1, rise, 1, crest, 2),
                "A filled landing must break the grade change");
        t.setBlock(fall.above(), Blocks.AIR);
        t.setBlock(crest, Blocks.AIR);
        t.assertValueEqual(scan(t, site, ports), Map.of(feed, -1, by, 1, rise, 1),
                "Don't guess that an ordinary belt below the exit is a down-ramp");
        belt(t, rise, EAST, TransportBlock.Slope.FLAT);
        belt(t, site.east(2), WEST, TransportBlock.Slope.FLAT);
        t.assertValueEqual(scan(t, site, ports), Map.of(feed, -1, by, 1, rise, 1),
                "Two facing belts cannot exchange");
        t.setBlock(rise, Blocks.AIR);
        belt(t, rise.below(), EAST, TransportBlock.Slope.DOWN);
        t.assertValueEqual(scan(t, site, ports), Map.of(feed, -1, by, 1, rise.below(), 1),
                "A machine can feed a lower, correctly oriented down-ramp");
        t.setBlock(site, STEAM_GENERATOR.get());
        state = t.getBlockState(site);
        var stove = MachinePorts.resolve(t.getLevel(), absolute, state).with(FUEL, SOUTH);
        t.assertTrue(stove.write(t.getLevel(), absolute, state), "Configure a boiler's fuel hatch");
        t.assertValueEqual(scan(t, site, stove), Map.of(feed, -1), "Follow the fuel feed, never a water or power outlet");
        var fuel = ConveyorRoute.survey(t.getLevel(), absolute, stove);
        t.assertTrue(fuel.size() == 1 && fuel.getFirst().lane() == FUEL, "Boiler lane label");
        t.assertTrue(scan(t, site, ports).isEmpty(), "Do not reuse the removed machine's ports");
        t.succeed();
    }
}
