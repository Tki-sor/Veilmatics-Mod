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
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import java.util.List;

import static net.minecraft.core.Direction.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// One press, one empty splitter, two marked cells. The offset between
/// rows keeps both sets of copper and shaft bins physically independent.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class SharedPressTest {
    private static final Identifier TEST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "valley_shared_press");
    private static final Identifier SLIDE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "valley_dispatch");
    private static final Identifier SITE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");

    private SharedPressTest() {}

    @SubscribeEvent
    public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            registry.register(TEST, SharedPressTest::check);
            registry.register(SLIDE, SharedPressTest::dispatch);
        });
    }

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        var data = new TestData<>(event.registerEnvironment(TEST), SITE, 800, 0, true);
        event.registerTest(TEST, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, TEST), data));
        event.registerTest(SLIDE, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, SLIDE),
                new TestData<>(event.registerEnvironment(SLIDE), SITE, 80, 0, true)));
    }

    private static final int ENERGY = 32_000;

    private static void belt(ServerLevel level, BlockPos p, Direction to) {
        level.setBlockAndUpdate(p, BELT.get().defaultBlockState().setValue(TransportBlock.FACING, to));
    }

    private static void charge(GameTestHelper t, BlockPos p, Direction facing) {
        var level = t.getLevel();
        var state = POWER_ACCUMULATOR.get().defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, facing).setValue(PowerAccumulatorBlock.CHARGE, 1);
        level.setBlockAndUpdate(p, state);
        t.assertTrue(EnergyBuffer.storeJ(level, p, state, ENERGY), "Charge an independent feed");
    }

    private static Container bin(ServerLevel level, BlockPos p) { return (Container) level.getBlockEntity(p); }

    private static List<ModuleForecast.Bottleneck> checkShape(GameTestHelper t, FakePlayer actor,
                                                               BlockPos first, BlockPos last) {
        var plan = ModuleDrawing.capture(actor, first, last);
        var product = Item.getId(TRANSFER_TRAY_ITEM.get());
        t.assertValueEqual(plan.rated.getOrDefault(product, -1).intValue(), 240_000, "Two independent nameplates");
        var lines = ModuleForecast.evaluate(t.getLevel(), plan);
        t.assertValueEqual(lines.size(), 2, "Two receivers, even with a common press");
        return ModuleForecast.group(lines, i -> plan.parts.get(i).shape().is(MECHANICAL_PRESS.get()));
    }

    private static void speed(ServerLevel level, BlockPos belt, boolean fast) {
        level.setBlockAndUpdate(belt, level.getBlockState(belt).setValue(TransportBlock.UPGRADED, fast));
    }

    private static void dispatch(GameTestHelper t) {
        var level = t.getLevel();
        var bed = t.absolutePos(new BlockPos(6, 2, 5));
        var actor = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "roller"));
        actor.setPos(Vec3.atBottomCenterOf(bed.south()));
        WorkshopReach.update(actor.getAttribute(Attributes.BLOCK_INTERACTION_RANGE), true);
        FittingWing.place(level, bed, 0, true);
        level.setBlockAndUpdate(bed.west(2), WORKS_CRATE.get().defaultBlockState());
        belt(level, bed.west(), EAST);
        speed(level, bed.west(), true);
        ((TransportBlockEntity)level.getBlockEntity(bed.west())).toggleIntakeMark(level, new ItemStack(IRON_PLATE.get()));

        var first = bed.west(2).north(3);
        var last = bed.east(2).south(3);
        var end = bed.east(2);
        var copper = bed.north(2);
        belt(level, end, EAST);
        var slow = ModuleForecast.evaluate(level, ModuleDrawing.capture(actor, first, last)).getFirst();
        t.assertValueEqual(slow.materialId(), Item.getId(Items.COPPER_INGOT), "Slow copper beats the single chute");
        t.assertValueEqual(slow.ceilingMilli(), 75_000, "Copper mouth limits the other two lanes");

        speed(level, copper, true);
        for (boolean fast : new boolean[]{false, true}) {
            speed(level, end, fast);
            var plan = ModuleDrawing.capture(actor, first, last);
            var roll = ModuleForecast.evaluate(level, plan).getFirst();
            t.assertValueEqual(roll.materialId(), Item.getId(TRANSFER_TRAY_ITEM.get()), "The two-piece output now binds");
            t.assertValueEqual(roll.ceilingMilli(), 80_000, "The table, not the rubber, meters out the second tray");
            t.assertTrue(plan.parts.get(roll.limiting()).offset().equals(end.subtract(first)), "Highlight the actual slide");
        }

        level.setBlockAndUpdate(end, WORKS_CRATE.get().defaultBlockState());
        var direct = ModuleDrawing.capture(actor, first, last);
        t.assertTrue(ModuleForecast.evaluate(level, direct).isEmpty(), "Direct storage accepts both at once");
        t.assertValueEqual(direct.rated.getOrDefault(Item.getId(TRANSFER_TRAY_ITEM.get()), 0).intValue(),
                120_000, "No external slide charged to the paired table");
        t.succeed();
    }

    private static void check(GameTestHelper t) {
        var level = t.getLevel();
        var press = t.absolutePos(new BlockPos(2, 2, 5));
        var north = press.offset(6, 0, -2);
        var south = press.offset(8, 0, 2);
        var split = press.east(2);
        var actor = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "millwright"));
        actor.setPos(Vec3.atBottomCenterOf(press.east(4)));
        WorkshopReach.update(actor.getAttribute(Attributes.BLOCK_INTERACTION_RANGE), true);
        for (var cell : List.of(north, south)) FittingWing.place(level, cell, 2, true);
        var ram = MECHANICAL_PRESS.get().defaultBlockState().setValue(MechanicalPressBlock.FACING, EAST);
        level.setBlockAndUpdate(press, ram);
        level.setBlockAndUpdate(press.west(), WORKS_CRATE.get().defaultBlockState());
        var shaft = SHAFT.get().defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Z);
        level.setBlockAndUpdate(press.south(), shaft);
        level.setBlockAndUpdate(press.south(2), shaft);
        level.setBlockAndUpdate(press.south(3), ELECTRIC_MOTOR.get().defaultBlockState().setValue(ElectricMotorBlock.FACING, NORTH));
        belt(level, press.east(), EAST);
        level.setBlockAndUpdate(split, SPLITTER.get().defaultBlockState().setValue(TransportBlock.FACING, EAST));
        for (var d : List.of(NORTH, SOUTH)) {
            belt(level, split.relative(d), d);
            var corner = split.relative(d, 2);
            int armX = (d == NORTH ? north : south).getX() - 1;
            for (var p = corner; p.getX() < armX; p = p.east()) belt(level, p, EAST);
        }

        var first = press.west().north(5);
        var last = south.south(3).east(2);
        var normal = checkShape(t, actor, first, last);
        t.assertTrue(normal.size() == 1 && normal.getFirst().shared(), "Two arms share one press: " + normal);
        var group = normal.getFirst();
        t.assertValueEqual(group.first().materialId(), Item.getId(IRON_PLATE.get()), "Both require iron plate");
        t.assertValueEqual(group.ratedMilli(), 240_000, "Nominal total remains distinct");
        t.assertValueEqual(group.ceilingMilli(), 24_000, "Do not promise the same plates twice");
        level.setBlockAndUpdate(press, ram.setValue(MechanicalPressBlock.UPGRADED, true));
        var fast = checkShape(t, actor, first, last);
        t.assertTrue(fast.size() == 1 && fast.getFirst().ceilingMilli() == 48_000, "Fast press feeds both arms");
        level.setBlockAndUpdate(press, ram);

        // A new route into the splitter invalidates the exclusivity proof;
        // lookup must not fall back to the stock currently in the source box.
        level.setBlockAndUpdate(split.above(), CHUTE.get().defaultBlockState());
        var mixed = checkShape(t, actor, first, last.above());
        t.assertTrue(mixed.size() == 2 && mixed.stream().noneMatch(ModuleForecast.Bottleneck::shared),
                "Open top feed: do not cap both arms to this press");
        level.setBlockAndUpdate(split.above(), Blocks.AIR.defaultBlockState());

        var splitNode = (TransportBlockEntity)level.getBlockEntity(split);
        splitNode.setFilter(new ItemStack(Items.COPPER_INGOT));
        var sampled = checkShape(t, actor, first, last);
        t.assertValueEqual(sampled.size(), 2, "A keyed diverter is not a plain splitter");
        splitNode.setFilter(ItemStack.EMPTY);
        // Reuse the same cell with a retrofit instead of a replacement
        // splitter. A clip facing the wrong side must not create a path.
        belt(level, split, EAST);
        level.setBlockAndUpdate(split.south(), Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(split.south(2), Blocks.AIR.defaultBlockState());
        belt(level, split.east(), SOUTH);
        belt(level, split.east().south(), SOUTH);
        var head = SPUR_ARM.get().defaultBlockState().setValue(SpurArmBlock.FACING, NORTH);
        level.setBlockAndUpdate(split.above(), head);
        var clip = checkShape(t, actor, first, last.above());
        t.assertTrue(clip.size() == 1 && clip.getFirst().shared() && clip.getFirst().ceilingMilli() == 24_000,
                "Clip-on fork draws from the very same press: " + clip);
        var cropped = checkShape(t, actor, first, last);
        t.assertTrue(cropped.size() == 2, "A fork above the copied layer is not part of the new line");
        level.setBlockAndUpdate(split.above(), head.setValue(SpurArmBlock.FACING, SOUTH));
        t.assertValueEqual(checkShape(t, actor, first, last.above()).size(), 2, "A fork must face the offshoot");
        level.setBlockAndUpdate(split.above(), head);
        charge(t, north.west(2).below(), EAST);
        charge(t, south.west(2).below(), EAST);
        charge(t, press.south(4), NORTH);
        var iron = bin(level, press.west());
        iron.setItem(0, new ItemStack(Items.IRON_INGOT, 8));
        iron.setChanged();
        t.startSequence().thenWaitUntil(() -> {
            for (var cell : List.of(north, south))
                t.assertValueEqual(bin(level, cell.east(2)).countItem(TRANSFER_TRAY_ITEM.get()), 4,
                        "Branch at " + cell + ", remaining iron " + iron.countItem(Items.IRON_INGOT));
        }).thenExecuteAfter(40, () -> {
            t.assertTrue(iron.isEmpty(), "Eight ingots charged once");
            for (var cell : List.of(north, south)) {
                var battery = cell.west(2).below();
                t.assertTrue(bin(level, cell.north(3)).isEmpty() && bin(level, cell.south(3)).isEmpty(), "No surplus feed");
                t.assertValueEqual(bin(level, cell.east(2)).countItem(TRANSFER_TRAY_ITEM.get()), 4, "No repeat delivery");
                t.assertValueEqual(ENERGY - EnergyBuffer.storedJ(level, battery, level.getBlockState(battery)),
                        5_600, "Four arm cycles and two complete kits");
            }
        }).thenSucceed();
    }
}
