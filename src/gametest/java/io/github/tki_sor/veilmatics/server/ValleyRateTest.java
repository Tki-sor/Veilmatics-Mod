package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.Container;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import com.mojang.authlib.GameProfile;
import java.util.UUID;

import static net.minecraft.core.Direction.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// The short copy uses the valley's real locator, die, bin marks, motor
/// and shaft direction but omits the cable layer, crane and return loop.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class ValleyRateTest {
    private static final Identifier TEST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "valley_rate");
    private static final Identifier SITE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");

    private ValleyRateTest() {}

    @SubscribeEvent
    public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> registry.register(TEST, ValleyRateTest::check));
    }

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        var data = new TestData<>(event.registerEnvironment(TEST), SITE, 60, 0, true);
        event.registerTest(TEST, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, TEST), data));
    }

    private static void check(GameTestHelper t) {
        var level = t.getLevel();
        var locator = t.absolutePos(new BlockPos(10, 2, 5));
        var press = locator.west(8);
        var plate = Item.getId(IRON_PLATE.get());
        var tray = Item.getId(TRANSFER_TRAY_ITEM.get());
        var actor = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "estimator"));
        actor.setPos(Vec3.atBottomCenterOf(locator.north(2).west(4)));
        WorkshopReach.update(actor.getAttribute(Attributes.BLOCK_INTERACTION_RANGE), true);
        FittingWing.place(level, locator, 0, true);
        level.setBlockAndUpdate(press, MECHANICAL_PRESS.get().defaultBlockState().setValue(MechanicalPressBlock.FACING, EAST));
        var shaft = SHAFT.get().defaultBlockState().setValue(BlockStateProperties.AXIS, net.minecraft.core.Direction.Axis.Z);
        level.setBlockAndUpdate(press.south(), shaft);
        level.setBlockAndUpdate(press.south(2), shaft);
        level.setBlockAndUpdate(press.south(3), ELECTRIC_MOTOR.get().defaultBlockState().setValue(ElectricMotorBlock.FACING, NORTH));
        for (int x = 1; x <= 6; x++) level.setBlockAndUpdate(press.east(x),
                BELT.get().defaultBlockState().setValue(TransportBlock.FACING, EAST));

        var north = (TransportBlockEntity)level.getBlockEntity(locator.north(2));
        var south = (TransportBlockEntity)level.getBlockEntity(locator.south(2));
        var crate = (Container)level.getBlockEntity(locator.north(3));
        t.assertTrue(north.intakeMark() == Items.COPPER_INGOT && south.intakeMark() == SHAFT_ITEM.get(),
                "First belts remember keys with both source bins empty");
        var start = press.north(3);
        var end = locator.east(2).south(3);
        var group = ModuleDrawing.capture(actor, start, end);
        t.assertValueEqual(group.drawWatts, 4000, "1600 W press + 400 W arm + two 1 kW tables");
        t.assertValueEqual(group.rated.getOrDefault(plate, -1).intValue(), 24_000, "Raw press output");
        t.assertValueEqual(group.rated.getOrDefault(tray, -1).intValue(), 120_000, "Raw paired table output");
        var forecast = ModuleForecast.evaluate(level, group);
        t.assertValueEqual(forecast.size(), 1, "One constrained line");
        var line = forecast.getFirst();
        t.assertValueEqual(line.ceilingMilli(), 24_000, "Two plates required for each pair of trays");
        t.assertValueEqual(line.materialId(), plate, "Iron, not either bulk feed, is the constraint");
        t.assertTrue(group.parts.get(line.limiting()).shape().is(MECHANICAL_PRESS.get()), "Trace to press");
        level.setBlockAndUpdate(press, level.getBlockState(press).setValue(MechanicalPressBlock.UPGRADED, true));
        var boosted = ModuleForecast.evaluate(level, ModuleDrawing.capture(actor, start, end)).getFirst();
        t.assertValueEqual(boosted.ceilingMilli(), 48_000, "Upgraded press, not nameplate multiplication");
        level.setBlockAndUpdate(press, level.getBlockState(press).setValue(MechanicalPressBlock.UPGRADED, false));

        // An unmarked belt can draw any eligible material. The static
        // forecast must not conclude that this bin contains only copper.
        north.toggleIntakeMark(level, new ItemStack(Items.COPPER_INGOT));
        south.toggleIntakeMark(level, new ItemStack(SHAFT_ITEM.get()));
        crate.setItem(0, new ItemStack(Items.COPPER_INGOT, 12));
        var generic = ModuleForecast.evaluate(level, ModuleDrawing.capture(actor, start, end)).getFirst();
        t.assertValueEqual(generic.ceilingMilli(), 69_600, "(24 + 75 + 75) * 2 / 5, no hidden sampling");
        t.assertValueEqual(generic.materialId(), 0, "Do not infer a dedicated item from bin contents");
        t.assertValueEqual(ModuleForecast.evaluate(level, group).getFirst().ceilingMilli(), 24_000,
                "Captured layout keeps its original public keys after source retuning");

        north.toggleIntakeMark(level, new ItemStack(Items.COPPER_INGOT));
        crate.setItem(0, new ItemStack(Items.GOLD_INGOT, 4));
        crate.setItem(1, new ItemStack(Items.COPPER_INGOT, 2));
        north.advance(level, SOUTH);
        t.assertTrue(north.cargo().is(Items.COPPER_INGOT), "The tag controls the actual pickup, not just the estimate");
        t.assertValueEqual(crate.countItem(Items.GOLD_INGOT), 4, "Do not remove the leading wrong material");
        t.assertValueEqual(crate.countItem(Items.COPPER_INGOT), 1, "One matching unit is now on the belt");
        north.toggleIntakeMark(level, new ItemStack(Items.COPPER_INGOT));
        t.assertTrue(north.intakeMark() == Items.COPPER_INGOT, "Cannot relabel a loaded belt");
        t.succeed();
    }
}
