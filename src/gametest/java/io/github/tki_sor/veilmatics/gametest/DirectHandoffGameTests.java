package io.github.tki_sor.veilmatics.gametest;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;

import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.TransportBlockEntity;
import io.github.tki_sor.veilmatics.server.EnergyBuffer;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock;
import io.github.tki_sor.veilmatics.server.MachinePorts;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.SteamGeneratorBlock;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.List;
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

/// Real storage, real belts and a single furnace load. Count the stock
/// on both sides of a stalled port as well as the objects still in flight.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class DirectHandoffGameTests {
    private static final BlockPos CELL_POS = new BlockPos(6, 2, 6);
    private static final BlockPos BOILER = CELL_POS.west(3);
    private static final Identifier JAM = id("direct_copper_jam");
    private static final Identifier PEER = id("direct_crystal_to_assembler");
    private static final Identifier SWAP = id("direct_relocate_outlet");
    private static final Identifier QUAD = id("direct_assembly_trays");
    private static final Identifier SHARED = id("direct_shared_container");

    private DirectHandoffGameTests() {}

    private static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, name);
    }

    @SubscribeEvent public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            registry.register(JAM, DirectHandoffGameTests::jam);
            registry.register(PEER, DirectHandoffGameTests::peers);
            registry.register(SWAP, DirectHandoffGameTests::swap);
            registry.register(QUAD, DirectHandoffGameTests::quad);
            registry.register(SHARED, DirectHandoffGameTests::shared);
        });
    }

    @SubscribeEvent public static void registerTests(RegisterGameTestsEvent event) {
        var group = event.registerEnvironment(JAM);
        for (var id : List.of(JAM, PEER, SWAP, QUAD, SHARED)) {
            var data = new TestData<>(group, id("workshop_test"), 720, 0, true);
            event.registerTest(id, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, id), data));
        }
    }

    private static BarrelBlockEntity store(GameTestHelper t, BlockPos pos) {
        t.setBlock(pos, Blocks.BARREL);
        return t.getBlockEntity(pos, BarrelBlockEntity.class);
    }

    private static void belt(GameTestHelper t, BlockPos pos, Direction output) {
        t.setBlock(pos, BELT.get().defaultBlockState().setValue(TransportBlock.FACING, output));
    }

    private static void workshop(GameTestHelper t) {
        store(t, BOILER.west()).setItem(0, new ItemStack(Items.WATER_BUCKET));
        store(t, BOILER.above()).setItem(0, new ItemStack(Items.COAL));
        t.setBlock(BOILER, STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING, Direction.EAST));
        t.setBlock(BOILER.east(), POWER_CABLE.get());
        t.setBlock(CELL_POS.west(), POWER_CABLE.get());
        t.setBlock(CELL_POS, ELECTROLYSIS_CELL.get());
    }

    private static void charge(GameTestHelper t) {
        var level = t.getLevel();
        var socket = level.getCapability(Capabilities.Fluid.BLOCK, t.absolutePos(CELL_POS), Direction.DOWN);
        t.assertTrue(socket != null, "进水面未连接");
        try (var tx = Transaction.openRoot()) {
            t.assertValueEqual(socket.insert(0, FluidResource.of(Fluids.WATER), 1_000, tx), 1_000, "注入一桶工艺水");
            tx.commit();
        }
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

    private static int water(GameTestHelper t) {
        return ProcessBuffer.water(t.getLevel(), t.absolutePos(CELL_POS));
    }

    private static int stored(GameTestHelper t) {
        return EnergyBuffer.storedJ(t.getLevel(), t.absolutePos(BOILER), t.getBlockState(BOILER));
    }

    private static void jam(GameTestHelper t) {
        workshop(t);
        var c = CELL_POS;
        var copper = store(t, c.south(2));
        copper.setItem(0, new ItemStack(Items.COPPER_INGOT, 4));
        belt(t, c.south(), Direction.NORTH);
        var shards = store(t, c.above(2));
        shards.setItem(0, new ItemStack(Items.AMETHYST_SHARD, 4));
        t.setBlock(c.above(), CHUTE.get());
        var products = store(t, c.north(2));
        belt(t, c.north(), Direction.NORTH);
        var waste = store(t, c.east(2));
        for (int i = 0; i < waste.getContainerSize(); ++i) waste.setItem(i, new ItemStack(Items.STONE, 64));
        belt(t, c.east(), Direction.EAST);
        charge(t);
        t.startSequence()
                .thenExecuteAfter(180, () -> {
                    var trays = t.getBlockEntity(c, ProcessBuffer.class);
                    t.assertValueEqual(cargo(t, c.east(), Items.COPPER_NUGGET), 1, "堵点落在副产物带");
                    t.assertValueEqual(products.countItem(ETCHED_CRYSTAL.get()), 1, "下游满载只生产一批");
                    t.assertValueEqual(water(t), 750, "堵料不重复扣水");
                    t.assertValueEqual(stored(t), 28_000, "堵料不重复取电");
                    t.assertValueEqual(copper.countItem(Items.COPPER_INGOT) + trays.staged(FEED, Items.COPPER_INGOT)
                            + cargo(t, c.south(), Items.COPPER_INGOT), 3, "原料铜守恒");
                    t.assertValueEqual(shards.countItem(Items.AMETHYST_SHARD) + trays.staged(REAGENT, Items.AMETHYST_SHARD)
                            + cargo(t, c.above(), Items.AMETHYST_SHARD), 3, "辅料晶体守恒");
                    waste.clearContent();
                })
                .thenExecuteAfter(200, () -> {
                    t.assertValueEqual(products.countItem(ETCHED_CRYSTAL.get()), 4, "复工后所有晶片到仓");
                    t.assertValueEqual(waste.countItem(Items.COPPER_NUGGET), 4, "复工后所有铜粒到仓");
                    t.assertValueEqual(water(t), 0, "四次耗水");
                    t.assertValueEqual(stored(t), 16_000, "四次用电");
                    t.assertItemEntityNotPresent(Items.COPPER_NUGGET);
                    t.assertItemEntityNotPresent(ETCHED_CRYSTAL.get());
                })
                .thenSucceed();
    }

    private static void peers(GameTestHelper t) {
        workshop(t);
        var c = CELL_POS;
        var a = c.north();
        route(t, c, REAGENT, Direction.SOUTH);
        var stock = store(t, c.south(2));
        for (int i = 0; i < 4; ++i) {
            stock.setItem(2 * i, new ItemStack(Items.COPPER_INGOT));
            stock.setItem(2 * i + 1, new ItemStack(Items.AMETHYST_SHARD));
        }
        belt(t, c.south(), Direction.NORTH);
        var nuggets = store(t, c.east());
        t.setBlock(a, ARCANE_ASSEMBLER.get());
        route(t, a, REAGENT, Direction.SOUTH);
        route(t, a, FEED, Direction.EAST);
        t.setBlock(a.west(), POWER_CABLE.get());
        var steel = store(t, a.east(2));
        steel.setItem(0, new ItemStack(MOON_STEEL.get(), 4));
        belt(t, a.east(), Direction.WEST);
        var chips = store(t, a.north(2));
        belt(t, a.north(), Direction.NORTH);
        charge(t);
        t.startSequence().thenExecuteAfter(440, () -> {
            t.assertValueEqual(chips.countItem(ARCANE_CHIP.get()), 4, "四片蚀刻晶片直供装配机");
            t.assertValueEqual(nuggets.countItem(Items.COPPER_NUGGET), 4, "保留原副产桶");
            t.assertTrue(steel.isEmpty() && stock.isEmpty(), "接力带送完原料");
            t.assertValueEqual(water(t), 0, "四槽水");
            t.assertValueEqual(stored(t), 0, "一炉八批");
            t.assertValueEqual(t.getBlockEntity(a, ProcessBuffer.class).staged(REAGENT, ETCHED_CRYSTAL.get()), 0, "装配机无滞留晶片");
            t.assertItemEntityNotPresent(ETCHED_CRYSTAL.get());
        }).thenSucceed();
    }

    private static void shared(GameTestHelper t) {
        workshop(t);
        var c = CELL_POS;
        route(t, c, BYPRODUCT, Direction.NORTH);
        var stock = store(t, c.south());
        stock.setItem(0, new ItemStack(Items.COPPER_INGOT));
        store(t, c.above()).setItem(0, new ItemStack(Items.AMETHYST_SHARD));
        var shared = store(t, c.north());
        for (int i = 1; i < shared.getContainerSize(); ++i) shared.setItem(i, new ItemStack(Items.STONE, 64));
        charge(t);
        t.startSequence().thenExecuteAfter(70, () -> {
            t.assertValueEqual(water(t), 1_000, "同一仓只剩一格不可签收两种货物");
            t.assertValueEqual(stock.countItem(Items.COPPER_INGOT), 1, "未收料");
            t.assertValueEqual(shared.countItem(ETCHED_CRYSTAL.get()), 0, "未出料");
            shared.setItem(1, ItemStack.EMPTY);
        }).thenExecuteAfter(80, () -> {
            t.assertValueEqual(shared.countItem(ETCHED_CRYSTAL.get()), 1, "合仓收主产物");
            t.assertValueEqual(shared.countItem(Items.COPPER_NUGGET), 1, "合仓收副产物");
            t.assertValueEqual(water(t), 750, "合仓耗水一批");
            t.assertValueEqual(stored(t), 28_000, "合仓取电一批");
        }).thenSucceed();
    }

    private static void quad(GameTestHelper t) {
        var a = CELL_POS;
        t.setBlock(a, ARCANE_ASSEMBLER.get().defaultBlockState().setValue(ElectricWorkshopBlock.ASSEMBLY_RECIPE, 4));
        route(t, a, POWER, Direction.EAST);
        route(t, a, BYPRODUCT, Direction.WEST);
        var stock = store(t, a.south(2));
        stock.setItem(0, new ItemStack(MOON_STEEL.get(), 8));
        belt(t, a.south(), Direction.NORTH);
        var aux = store(t, a.above(2));
        aux.setItem(0, new ItemStack(MOON_DRIVE.get()));
        aux.setItem(1, new ItemStack(ETCHED_CRYSTAL.get(), 8));
        t.setBlock(a.above(), CHUTE.get());
        var full = store(t, a.east(2));
        full.setItem(0, new ItemStack(CHARGED_MOON_CELL.get(), 2));
        belt(t, a.east(), Direction.WEST);
        var returns = store(t, a.west());
        var chips = store(t, a.north(2));
        for (int i = 0; i < chips.getContainerSize(); ++i) chips.setItem(i, new ItemStack(Items.STONE, 64));
        belt(t, a.north(), Direction.NORTH);
        t.startSequence().thenExecuteAfter(240, () -> {
            var tray = t.getBlockEntity(a, ProcessBuffer.class);
            t.assertValueEqual(tray.staged(PRODUCT, ARCANE_CHIP.get()), 3, "四联批次仅首粒上带，后三粒留在出料口");
            t.assertValueEqual(cargo(t, a.north(), ARCANE_CHIP.get()), 1, "首粒在途");
            t.assertValueEqual(returns.countItem(MOON_CELL.get()), 1, "堵料仅退第一匣");
            t.assertValueEqual(full.countItem(CHARGED_MOON_CELL.get())
                    + cargo(t, a.east(), CHARGED_MOON_CELL.get()) + tray.staged(CELL, CHARGED_MOON_CELL.get()), 1, "次匣仍满");
            chips.clearContent();
        }).thenExecuteAfter(240, () -> {
            var tray = t.getBlockEntity(a, ProcessBuffer.class);
            t.assertValueEqual(chips.countItem(ARCANE_CHIP.get()), 8, "两批全部出带");
            t.assertValueEqual(returns.countItem(MOON_CELL.get()), 2, "两匣均已返还");
            t.assertValueEqual(tray.staged(REAGENT, MOON_DRIVE.get()), 1, "保留一副驱动器");
            t.assertValueEqual(tray.staged(REAGENT, ETCHED_CRYSTAL.get()), 0, "晶片不重复消费");
            t.assertValueEqual(tray.staged(FEED, MOON_STEEL.get()), 0, "月钢未留在料口");
            t.assertTrue(full.isEmpty() && stock.isEmpty() && aux.isEmpty(), "所有材料送完");
        }).thenSucceed();
    }

    private static void swap(GameTestHelper t) {
        workshop(t);
        var c = CELL_POS;
        var stock = store(t, c.south());
        stock.setItem(0, new ItemStack(Items.COPPER_INGOT, 3));
        var shards = store(t, c.above());
        shards.setItem(0, new ItemStack(Items.AMETHYST_SHARD, 3));
        var old = store(t, c.north());
        var waste = store(t, c.east());
        charge(t);
        t.startSequence().thenWaitUntil(() -> t.assertValueEqual(old.countItem(ETCHED_CRYSTAL.get()), 1, "原桶首件"))
                .thenExecute(() -> {
                    t.setBlock(c.north(), Blocks.AIR);
                    belt(t, c.north(), Direction.SOUTH);
                    store(t, c.north(2));
                })
                .thenExecuteAfter(60, () -> {
                    t.assertValueEqual(water(t), 750, "反向皮带不能接成品");
                    t.assertValueEqual(stored(t), 28_000, "改造时不空烧");
                    belt(t, c.north(), Direction.NORTH);
                })
                .thenExecuteAfter(150, () -> {
                    var box = t.getBlockEntity(c.north(2), BarrelBlockEntity.class);
                    t.assertValueEqual(box.countItem(ETCHED_CRYSTAL.get()), 2, "完成改造后仅再交付两片");
                    t.assertValueEqual(waste.countItem(Items.COPPER_NUGGET), 3, "旧线副产未丢");
                    t.assertValueEqual(water(t), 250, "铜和水精确结算");
                    t.assertValueEqual(stored(t), 20_000, "仅三批用电");
                }).thenSucceed();
    }
}
