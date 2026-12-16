package io.github.tki_sor.veilmatics.gametest;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static io.github.tki_sor.veilmatics.server.MoonInfuserBlock.*;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock;
import io.github.tki_sor.veilmatics.server.EnergyBuffer;
import io.github.tki_sor.veilmatics.server.MachinePorts;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.TransportBlockEntity;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.MoonCycle;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Use a roof, not a time command: the only source is the initial eight charges.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class LunarRelayGameTests {
    private static final BlockPos CENTER = new BlockPos(6, 2, 6);
    private static final Identifier LINE = id("moon_relay_line");
    private static final Identifier TOOL = id("moon_relay_route");
    private static final Identifier HOLD = id("moon_relay_hold");

    private LunarRelayGameTests() {}

    private static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, name);
    }

    @SubscribeEvent public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            registry.register(LINE, LunarRelayGameTests::line);
            registry.register(TOOL, LunarRelayGameTests::route);
            registry.register(HOLD, LunarRelayGameTests::hold);
        });
    }

    @SubscribeEvent public static void registerTests(RegisterGameTestsEvent event) {
        var group = event.registerEnvironment(LINE);
        for (var id : List.of(LINE, TOOL, HOLD)) {
            var data = new TestData<>(group, id("workshop_test"), 640, 0, true);
            event.registerTest(id, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, id), data));
        }
    }

    private static ProcessBuffer buffer(GameTestHelper t, BlockPos pos) {
        return t.getBlockEntity(pos, ProcessBuffer.class);
    }

    private static void infuse(GameTestHelper t, BlockPos pos, Direction face, int energy) {
        t.setBlock(pos.above(), Blocks.STONE);
        t.setBlock(pos, MOON_INFUSER.get().defaultBlockState().setValue(FACING, face).setValue(CHARGE, energy));
    }

    private static BarrelBlockEntity store(GameTestHelper t, BlockPos pos) {
        t.setBlock(pos, Blocks.BARREL);
        return t.getBlockEntity(pos, BarrelBlockEntity.class);
    }

    private static void belt(GameTestHelper t, BlockPos pos, Direction output) {
        t.setBlock(pos, BELT.get().defaultBlockState().setValue(TransportBlock.FACING, output));
    }

    private static void route(GameTestHelper t, BlockPos pos, MachinePorts.Role role, Direction side) {
        var state = t.getBlockState(pos);
        var site = t.absolutePos(pos);
        var ports = MachinePorts.resolve(t.getLevel(), site, state).with(role, side);
        t.assertTrue(ports.write(t.getLevel(), site, state), "未能改接 " + role + " → " + side);
    }

    private static int cargo(GameTestHelper t, BlockPos pos, Item expected) {
        var load = t.getBlockEntity(pos, TransportBlockEntity.class).cargo();
        t.assertTrue(load.isEmpty() || load.is(expected), "在途货种 " + pos);
        return load.getCount();
    }

    private static void reopen(GameTestHelper t, BlockPos pos) {
        var level = t.getLevel();
        var at = t.absolutePos(pos);
        var old = level.getBlockEntity(at);
        var nbt = old.saveWithFullMetadata(level.registryAccess());
        var restored = BlockEntity.loadStatic(at, level.getBlockState(at), nbt, level.registryAccess());
        t.assertTrue(restored != null && restored != old, "原位重新读取方块实体");
        level.setBlockEntity(restored);
        t.assertTrue(level.getBlockEntity(at) == restored, "载入的新方块实体已接管该工位");
    }

    /// A charging head hands a full cell straight to the neighbouring steel table.
    /// The return lane is intentionally blocked before commissioning.
    private static void line(GameTestHelper t) {
        var head = CENTER.west();
        infuse(t, head, Direction.EAST, MoonCycle.CAPACITY);
        infuse(t, CENTER, Direction.NORTH, 0);
        belt(t, head.west(), Direction.EAST);
        var empty = store(t, head.west(2));
        empty.setItem(0, new ItemStack(MOON_CELL.get()));
        belt(t, CENTER.south(), Direction.NORTH);
        var supply = store(t, CENTER.south(2));
        supply.setItem(0, new ItemStack(IRON_PLATE.get(), 3));
        belt(t, CENTER.north(), Direction.NORTH);
        var output = store(t, CENTER.north(2));
        t.setBlock(CENTER.east(), Blocks.STONE);
        var returned = store(t, CENTER.east(2));

        t.startSequence().thenWaitUntil(() -> {
            var unit = buffer(t, CENTER);
            t.assertValueEqual(unit.mode(), ProcessBuffer.JAMMED, "退匣堵住");
            t.assertValueEqual(unit.faultPort(), BYPRODUCT, "退匣口");
        }).thenExecute(() -> {
            t.assertTrue(empty.isEmpty(), "空匣已送往采月机");
            t.assertBlockProperty(head, CHARGE, 0);
            t.assertBlockProperty(CENTER, CHARGE, 0);
            t.assertBlockProperty(CENTER, PROGRESS, 0);
            t.assertValueEqual(buffer(t, CENTER).staged(CELL, CHARGED_MOON_CELL.get()), 1, "暂收整匣");
            t.assertValueEqual(buffer(t, CENTER).staged(FEED, IRON_PLATE.get()), 1, "钢坯未扣");
            reopen(t, CENTER);
            t.assertValueEqual(buffer(t, CENTER).staged(CELL, CHARGED_MOON_CELL.get()), 1, "满匣读回");
            belt(t, CENTER.east(), Direction.EAST);
        }).thenWaitUntil(() -> t.assertValueEqual(output.countItem(MOON_STEEL.get()), 3, "三板成钢"))
                .thenExecuteAfter(50, () -> {
                    t.assertValueEqual(returned.countItem(MOON_CELL.get()), 1, "一空匣退到东侧");
                    t.assertTrue(supply.isEmpty(), "三张原料都交付");
                    t.assertValueEqual(buffer(t, CENTER).staged(CELL, CHARGED_MOON_CELL.get()), 0, "满匣只取一次");
                    t.assertBlockProperty(CENTER, CHARGE, MoonCycle.CAPACITY - 3);
                    t.assertBlockProperty(CENTER, PROGRESS, 0);
                    t.assertValueEqual(output.countItem(MOON_STEEL.get()), 3, "不重复出料");
                }).thenSucceed();
    }

    /// Reassign a west-facing table to take an iron plate on its left and feed a
    /// neighbouring assembler on its right. No intermediate crates, no moonlight.
    private static void route(GameTestHelper t) {
        infuse(t, CENTER, Direction.WEST, 1);
        route(t, CENTER, FEED, Direction.SOUTH);
        route(t, CENTER, PRODUCT, Direction.NORTH);
        belt(t, CENTER.south(), Direction.NORTH);
        var input = store(t, CENTER.south(2));
        input.setItem(0, new ItemStack(IRON_PLATE.get()));
        var machine = CENTER.north();
        t.setBlock(machine, ARCANE_ASSEMBLER.get().defaultBlockState()
                .setValue(ElectricWorkshopBlock.ASSEMBLY_RECIPE, 4));
        store(t, machine.above()).setItem(0, new ItemStack(ETCHED_CRYSTAL.get()));
        var result = store(t, machine.north());
        t.assertTrue(EnergyBuffer.storeJ(t.getLevel(), t.absolutePos(machine), t.getBlockState(machine),
                Electrical.ASSEMBLY_J), "仅预存一份装配电力");
        t.startSequence().thenWaitUntil(() -> t.assertValueEqual(result.countItem(ARCANE_CHIP.get()), 1, "相邻接力"))
                .thenExecuteAfter(60, () -> {
                    t.assertTrue(input.isEmpty(), "原料入带");
                    t.assertBlockProperty(CENTER, CHARGE, 0);
                    t.assertBlockProperty(CENTER, PROGRESS, 0);
                    t.assertValueEqual(buffer(t, CENTER).staged(PRODUCT, MOON_STEEL.get()), 0, "成品已交");
                    t.assertValueEqual(buffer(t, machine).staged(FEED, MOON_STEEL.get()), 0, "原料已投");
                    t.assertValueEqual(buffer(t, machine).joules(), 0, "只扣一次电量");
                    t.assertValueEqual(result.countItem(ARCANE_CHIP.get()), 1, "无额外芯片");
                }).thenSucceed();
    }

    /// A full line may have a completed plate on the belt and one in the
    /// machine. Turn the product outlet while both exist; neither may vanish.
    private static void hold(GameTestHelper t) {
        infuse(t, CENTER, Direction.NORTH, MoonCycle.CAPACITY);
        var stock = store(t, CENTER.south());
        stock.setItem(0, new ItemStack(IRON_PLATE.get(), 4));
        belt(t, CENTER.north(), Direction.NORTH);
        var old = store(t, CENTER.north(2));
        for (int i = 0; i < old.getContainerSize(); ++i) old.setItem(i, new ItemStack(Items.STONE, 64));
        var newOut = store(t, CENTER.west(2));
        belt(t, CENTER.west(), Direction.WEST);
        t.startSequence().thenExecuteAfter(180, () -> {
            t.assertValueEqual(buffer(t, CENTER).mode(), ProcessBuffer.JAMMED, "北线满载");
            t.assertValueEqual(buffer(t, CENTER).faultPort(), PRODUCT, "只标出魔钢出口");
            t.assertBlockProperty(CENTER, PROGRESS, MoonCycle.READY);
            int held = buffer(t, CENTER).staged(PRODUCT, MOON_STEEL.get());
            int inTransit = cargo(t, CENTER.north(), MOON_STEEL.get());
            t.assertValueEqual(inTransit, 1, "原带仍有一块钢");
            t.assertValueEqual(stock.countItem(IRON_PLATE.get()) + inTransit + held + 1, 4, "原料、成品、在途守恒");
            t.assertBlockProperty(CENTER, CHARGE, MoonCycle.CAPACITY - 1 - held - inTransit);
            route(t, CENTER, PRODUCT, Direction.WEST);
            reopen(t, CENTER);
        }).thenWaitUntil(() -> t.assertValueEqual(newOut.countItem(MOON_STEEL.get()), 3, "剩余三件转向西线"))
                .thenExecute(old::clearContent)
                .thenExecuteAfter(80, () -> {
                    t.assertValueEqual(old.countItem(MOON_STEEL.get()), 1, "北线交付最后的在途件");
                    t.assertValueEqual(newOut.countItem(MOON_STEEL.get()), 3, "西线不多领");
                    t.assertValueEqual(cargo(t, CENTER.north(), MOON_STEEL.get()), 0, "原线清空");
                    t.assertBlockProperty(CENTER, CHARGE, MoonCycle.CAPACITY - 4);
                    t.assertBlockProperty(CENTER, PROGRESS, 0);
                    t.assertTrue(stock.isEmpty(), "四块原板用尽");
                }).thenSucceed();
    }
}
