package io.github.tki_sor.veilmatics.gametest;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.ElectricMotorBlock;
import io.github.tki_sor.veilmatics.server.ImpulseTurbineBlock;
import io.github.tki_sor.veilmatics.server.SteamDrumBlock;
import io.github.tki_sor.veilmatics.server.SteamDuctBlock;
import io.github.tki_sor.veilmatics.server.PowerCableBlock;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.SteamGeneratorBlock;
import io.github.tki_sor.veilmatics.simulation.Expansion;
import io.github.tki_sor.veilmatics.simulation.PressureBank;
import io.github.tki_sor.veilmatics.simulation.SteamTrial;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class SteamHeaderGameTests {
    private static final Identifier ID = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "steam_header_shave_peak");

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> registry.register(ID, SteamHeaderGameTests::twinLoad));
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var structure = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "press_test");
        var data = new TestData<>(event.registerEnvironment(ID), structure, 245, 0, true);
        event.registerTest(ID, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, ID), data));
    }

    /// A four-way header: the south drum is charged from the west.
    /// The two other spurs each need 40 kJ over a five-second shift.
    private static void twinLoad(GameTestHelper test) {
        var tee = new BlockPos(2, 1, 2);
        var level = test.getLevel();
        var center = test.absolutePos(tee);
        var waterPos = tee.west(2);
        var fuelPos = tee.west().above();
        test.setBlock(waterPos, Blocks.BARREL);
        test.setBlock(fuelPos, Blocks.BARREL);
        var water = test.getBlockEntity(waterPos, BarrelBlockEntity.class);
        var fuel = test.getBlockEntity(fuelPos, BarrelBlockEntity.class);
        water.setItem(0, new ItemStack(Items.WATER_BUCKET));
        water.setItem(1, new ItemStack(Items.WATER_BUCKET));
        fuel.setItem(0, new ItemStack(Items.COAL, 2));

        test.setBlock(tee, ContentRegistry.STEAM_DUCT.get().defaultBlockState());
        test.setBlock(tee.west(), ContentRegistry.STEAM_GENERATOR.get().defaultBlockState()
                .setValue(SteamGeneratorBlock.FACING, Direction.EAST));
        test.setBlock(tee.south(), ContentRegistry.STEAM_DRUM.get().defaultBlockState()
                .setValue(SteamDrumBlock.FACING, Direction.SOUTH).setValue(SteamDrumBlock.POLICY, PressureBank.CHARGE));
        for (Direction out : new Direction[]{Direction.NORTH, Direction.EAST}) {
            test.setBlock(tee.relative(out), ContentRegistry.IMPULSE_TURBINE.get().defaultBlockState()
                    .setValue(ImpulseTurbineBlock.FACING, out));
            test.setBlock(tee.relative(out, 2), ContentRegistry.ELECTRIC_MOTOR.get().defaultBlockState()
                    .setValue(ElectricMotorBlock.FACING, out));
        }
        var drum = test.getBlockEntity(tee.south(), ProcessBuffer.class);
        level.scheduleTick(center.south(), ContentRegistry.STEAM_DRUM.get(), 1);
        var steps = test.startSequence();
        steps.thenExecuteAfter(85, () -> {
            test.assertValueEqual(PressureBank.read(drum.recipe()).energyJ(), Expansion.BATCH_J, "stored high steam");
            test.assertValueEqual(fuel.getItem(0).getCount(), 1, "exactly one fire stowed");
            var duct = level.getBlockState(center);
            level.setBlockAndUpdate(center.south(), level.getBlockState(center.south())
                    .setValue(SteamDrumBlock.POLICY, PressureBank.DRAIN));
            level.setBlockAndUpdate(center, duct.setValue(SteamDuctBlock.CLOSED, true));
            test.assertValueEqual(PowerCableBlock.transfer(level, center.east(2), Direction.WEST, 4000, 4000, true),
                    0, "shut valve isolates both sources");
            level.setBlockAndUpdate(center, duct);
            test.assertValueEqual(PowerCableBlock.transfer(level, center.east(2), Direction.WEST, 4000, 4000, false),
                    4000, "reopened valve exposes stored charge");
            test.assertValueEqual(PressureBank.read(drum.recipe()).energyJ(), Expansion.BATCH_J, "probes don't debit");
        });
        var trial = new SteamTrial(SteamTrial.initial(8), true);
        for (int step = 0; step < 10; step++) {
            var expected = trial.trace(step);
            steps.thenExecuteAfter(step == 0 ? 1 : 10, () -> {
                test.assertValueEqual(PowerCableBlock.transfer(level, center.east(2), Direction.WEST, 4000, 4000, true),
                        expected.aJ(), "east line takes rated share");
                test.assertValueEqual(PowerCableBlock.transfer(level, center.north(2), Direction.SOUTH, 4000, 4000, true),
                        expected.bJ(), "north line takes rated share");
                test.assertValueEqual(PressureBank.read(drum.recipe()).energyJ(), expected.reserveJ(),
                        "the working plant and its cutaway use the same valve order");
                test.assertValueEqual(test.getBlockEntity(tee.east(), ProcessBuffer.class).joules(), expected.leftJ(),
                        "east engine carries its own reserve");
                test.assertValueEqual(test.getBlockEntity(tee.north(), ProcessBuffer.class).joules(), expected.rightJ(),
                        "north engine carries its own reserve");
            });
        }
        steps.thenExecuteAfter(11, () -> {
            test.assertValueEqual(PressureBank.read(drum.recipe()).energyJ(), 0, "empty drum");
            test.assertValueEqual(level.getBlockState(center.west()).getValue(SteamGeneratorBlock.CHARGE), 0, "empty boiler");
            test.assertTrue(fuel.isEmpty(), "exactly two fuels burned");
            test.assertTrue(water.getItem(0).is(Items.BUCKET) && water.getItem(1).is(Items.BUCKET),
                    "two empty buckets returned");
            for (Direction out : new Direction[]{Direction.EAST, Direction.NORTH}) {
                var turbine = test.getBlockEntity(tee.relative(out), ProcessBuffer.class);
                test.assertValueEqual(turbine.joules(), 0, "no stranded steam");
                test.assertValueEqual(PowerCableBlock.transfer(level, center.relative(out, 2),
                        out.getOpposite(), 4000, 4000, true), 0, "no third fire");
            }
        }).thenSucceed();
    }
}
