package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import io.github.tki_sor.veilmatics.simulation.PhaseWheel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class MoonCarouselTest {
    private static final Identifier TEST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "moon_carousel");
    private static final Identifier TEMPLATE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");
    private MoonCarouselTest() {}

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> registry.register(TEST, MoonCarouselTest::check));
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var data = new TestData<>(event.registerEnvironment(TEST), Level.OVERWORLD, TEMPLATE, 100,
                5, true, Rotation.NONE, false, 1, 1, true, 0);
        event.registerTest(TEST, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, TEST), data));
    }

    private static void check(GameTestHelper test) {
        var level = test.getLevel();
        var wheel = new BlockPos(5, 2, 5);
        var pos = test.absolutePos(wheel);
        var source = wheel.north();
        var generator = wheel.south();
        var load = test.absolutePos(generator);
        var machine = MOON_INFUSER.get().defaultBlockState().setValue(MoonInfuserBlock.FACING, Direction.NORTH);
        test.setBlock(wheel, MOON_CAROUSEL.get());
        test.setBlock(generator, MOON_CELL_GENERATOR.get().defaultBlockState()
                .setValue(MoonCellGeneratorBlock.FACING, Direction.SOUTH));
        test.setBlock(source, machine.setValue(MoonInfuserBlock.CHARGE, MoonInfuserBlock.moonChargeCapacity()));
        test.setBlock(source.above(), Blocks.STONE);
        var rotor = (MoonCarouselBlock.Rotor) level.getBlockEntity(pos);
        test.tickBlock(source);
        test.assertBlockProperty(source, MoonInfuserBlock.CHARGE, 8);
        var named = MOON_CELL.get().getDefaultInstance();
        named.set(DataComponents.CUSTOM_NAME, Component.literal("A"));
        test.assertFalse(MoonCarouselBlock.mount(level, pos, 1, named, null), "Named cell stayed on its belt");
        var empty = MOON_CELL.get().getDefaultInstance();
        test.assertTrue(MoonCarouselBlock.mount(level, pos, 0, empty, null) && empty.isEmpty(), "Mounted one real cell");
        var old = MoonCarouselBlock.prepare(level, pos, pos.north(), true);
        test.assertTrue(old != null && old.valid() && rotor.seats() == 1, "A dry run does not change the wheel");
        test.setBlock(wheel.above(), Blocks.REDSTONE_BLOCK);
        test.tickBlock(source);
        test.assertBlockProperty(source, MoonInfuserBlock.CHARGE, 0);
        test.assertTrue(!old.valid() && PhaseWheel.full(rotor.seats(), 1), "Locked wheel still charges and turns");
        test.assertFalse(MoonCellGeneratorBlock.canDraw(level, load, Direction.SOUTH), "Cannot draw on the same stroke");
        test.runAfterDelay(7, () -> {
            test.assertFalse(MoonCellGeneratorBlock.canDraw(level, load, Direction.SOUTH), "Reserve hold blocks release");
            test.setBlock(wheel.above(), Blocks.AIR);
            test.assertTrue(MoonCellGeneratorBlock.canDraw(level, load, Direction.SOUTH), "Release proved");
            test.assertTrue(PhaseWheel.full(rotor.seats(), 1), "Probing did not discharge the wheel");
            test.assertTrue(MoonCellGeneratorBlock.draw(level, load, Direction.SOUTH), "One true delivery");
            test.assertBlockProperty(generator, MoonCellGeneratorBlock.CHARGE, 4);
            test.assertTrue(rotor.seats() == 4, "A single empty cell remains after withdrawal");
            test.assertFalse(MoonCarouselBlock.mount(level, pos, 1, new ItemStack(MOON_CELL.get()), null),
                    "The moving wheel is interlocked");
        });
        test.runAfterDelay(14, () -> {
            var forge = wheel.east();
            var cell = CHARGED_MOON_CELL.get().getDefaultInstance();
            test.assertTrue(MoonCarouselBlock.mount(level, pos, 1, cell, null), "Install a second cartridge");
            test.setBlock(forge, machine);
            test.setBlock(forge.above(), Blocks.STONE);
            test.setBlock(forge.south(), Blocks.BARREL);
            test.setBlock(forge.north(), Blocks.STONE);
            var input = MechanicalPressBlock.inventory(level, test.absolutePos(forge.south()));
            input.setItem(0, IRON_PLATE.get().getDefaultInstance());
            test.tickBlock(forge);
            test.assertTrue(PhaseWheel.charged(rotor.seats()) == 1, "Blocked steel outlet cannot take a cartridge");
            test.setBlock(forge.north(), Blocks.BARREL);
            test.tickBlock(forge);
            test.assertBlockProperty(forge, MoonInfuserBlock.CHARGE, 8);
            test.assertTrue(PhaseWheel.charged(rotor.seats()) == 0 && PhaseWheel.cells(rotor.seats()) == 2,
                    "Two returns, no duplicate shell");
            test.tickBlock(forge);
            test.assertTrue(input.getItem(0).isEmpty(), "Accept the actual plate after the exchange");
            test.assertBlockProperty(forge, MoonInfuserBlock.CHARGE, 7);
            test.succeed();
        });
    }
}
