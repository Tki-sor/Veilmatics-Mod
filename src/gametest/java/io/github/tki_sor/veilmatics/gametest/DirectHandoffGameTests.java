package io.github.tki_sor.veilmatics.gametest;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static io.github.tki_sor.veilmatics.simulation.Electrical.ASSEMBLY_J;

import com.mojang.authlib.GameProfile;
import java.util.OptionalInt;
import java.util.UUID;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock;
import io.github.tki_sor.veilmatics.simulation.press.PressRule;
import io.github.tki_sor.veilmatics.server.AlloyFurnaceBlock;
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
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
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
    private static final Identifier SALVAGE = id("direct_strip_and_return");
    private static final Identifier RACE = id("direct_contested_intake");
    private static final Identifier CORNER = id("direct_corner_slope");
    private static final Identifier MERGE = id("direct_single_lane");
    private static final Identifier REFIT = id("direct_inlet_retrofit");
    private static final Identifier RETURN = id("direct_nugget_bank");
    private static final Identifier FIREBOX = id("direct_furnace_belt");
    private static final Identifier CONDENSE = id("direct_furnace_reclaim");
    private static final Identifier POT = id("direct_firebox_cauldron");

    private static final Identifier REFUEL = id("direct_refit_charcoal");

    private static final Identifier THERMAL = id("direct_alloy_relay");

    private static final Identifier QUENCH = id("direct_alloy_temper");

    private static final Identifier POCKETS = id("direct_shared_reclaim");

    private static final Identifier RISER = id("direct_vertical_bank");

    private static final Identifier SIDE_RACE = id("direct_mixed_inlet");

    private static final Identifier PRESS_RACE = id("direct_press_merge");

    private static final Identifier CONSOLIDATED = id("direct_shared_crate");

    private static final Identifier LATE_STOCK = id("direct_shared_refill");

    private static final Identifier SHARED_CELLS = id("direct_shared_cell_cache");

    private static final Identifier MIXED_SMELT = id("direct_shared_smelter");

    private static final Identifier MIXED_FIRE = id("direct_shared_firebox");

    private static final Identifier MIXED_CHUTE = id("direct_shared_chute");

    private static final Identifier MIXED_MOON = id("direct_shared_moon_shift");

    private static final Identifier BLOCKED_TRACK = id("direct_blocked_track");

    private static final Identifier BLOCKED_CHUTE = id("direct_blocked_chute");

    private static final Identifier CARGO_SPLIT = id("direct_partial_rewire");

    private static final Identifier FULL_BOX = id("direct_stock_capacity");

    private static final Identifier AUX_TABLE = id("direct_parts_feed");

    private static final Identifier AUX_TOOL = id("direct_parts_spare");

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
            registry.register(SALVAGE, DirectHandoffGameTests::salvage);
            registry.register(RACE, DirectHandoffGameTests::race);
            registry.register(CORNER, DirectHandoffGameTests::corner);
            registry.register(MERGE, DirectHandoffGameTests::merge);
            registry.register(REFIT, DirectHandoffGameTests::refit);
            registry.register(RETURN, DirectHandoffGameTests::ingot);
            registry.register(FIREBOX, DirectHandoffGameTests::firebox);
            registry.register(CONDENSE, DirectHandoffGameTests::condense);
            registry.register(POT, DirectHandoffGameTests::cauldron);
            registry.register(REFUEL, DirectHandoffGameTests::refuel);
            registry.register(THERMAL, DirectHandoffGameTests::alloyRelay);
            registry.register(QUENCH, DirectHandoffGameTests::alloyTemper);
            registry.register(POCKETS, DirectHandoffGameTests::sharedReclaim);
            registry.register(RISER, DirectHandoffGameTests::stackedLine);
            registry.register(SIDE_RACE, DirectHandoffGameTests::mixedRace);
            registry.register(PRESS_RACE, DirectHandoffGameTests::pressRace);
            registry.register(CONSOLIDATED, DirectHandoffGameTests::sharedCrate);
            registry.register(LATE_STOCK, DirectHandoffGameTests::sharedRefill);
            registry.register(SHARED_CELLS, DirectHandoffGameTests::sharedCellCache);
            registry.register(MIXED_SMELT, DirectHandoffGameTests::sharedSmelter);
            registry.register(MIXED_FIRE, DirectHandoffGameTests::sharedFirebox);
            registry.register(MIXED_CHUTE, DirectHandoffGameTests::sharedChute);
            registry.register(MIXED_MOON, DirectHandoffGameTests::sharedMoonShift);
            registry.register(BLOCKED_TRACK, DirectHandoffGameTests::blockedTrack);
            registry.register(BLOCKED_CHUTE, DirectHandoffGameTests::blockedChute);
            registry.register(CARGO_SPLIT, DirectHandoffGameTests::partialRewire);
            registry.register(FULL_BOX, DirectHandoffGameTests::stockCapacity);
            registry.register(AUX_TABLE, DirectHandoffGameTests::partsFeed);
            registry.register(AUX_TOOL, DirectHandoffGameTests::partsSpare);
        });
    }

    @SubscribeEvent public static void registerTests(RegisterGameTestsEvent event) {
        var group = event.registerEnvironment(JAM);
        for (var id : List.of(JAM, PEER, SWAP, QUAD, SHARED, SALVAGE, RACE, CORNER, MERGE, REFIT, RETURN, FIREBOX, CONDENSE, POT, REFUEL, THERMAL, QUENCH, POCKETS, RISER, SIDE_RACE, PRESS_RACE, CONSOLIDATED, LATE_STOCK, SHARED_CELLS, MIXED_SMELT, MIXED_FIRE, MIXED_CHUTE, MIXED_MOON, BLOCKED_TRACK, BLOCKED_CHUTE, CARGO_SPLIT, FULL_BOX, AUX_TABLE, AUX_TOOL)) {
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
                    reopen(t, c);
                    reopen(t, c.east());
                    t.assertValueEqual(cargo(t, c.east(), Items.COPPER_NUGGET), 1, "读盘后副产物仍在带上");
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

    private static void auditChips(GameTestHelper t, BlockPos station, BarrelBlockEntity chips, boolean quad) {
        var ledger = new WorkshopLedger(ARCANE_CHIP.get(), quad ? 4 : 1, quad ? 0 : ASSEMBLY_J);
        t.onEachTick(() -> {
            var tray = t.getBlockEntity(station, ProcessBuffer.class);
            int total = chips.countItem(ARCANE_CHIP.get()) + cargo(t, station.north(), ARCANE_CHIP.get())
                    + tray.staged(PRODUCT, ARCANE_CHIP.get());
            ledger.audit(t, tray, total);
        });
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
        auditChips(t, a, chips, false);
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

    private static void salvage(GameTestHelper t) {
        var c = CELL_POS;
        t.setBlock(c, ELECTROLYSIS_CELL.get());
        var feed = store(t, c.south(2));
        feed.setItem(0, new ItemStack(Items.COPPER_INGOT, 2));
        var sample = new ItemStack(Items.COPPER_INGOT);
        sample.set(DataComponents.CUSTOM_NAME, Component.literal("Template"));
        feed.setItem(1, sample);
        belt(t, c.south(), Direction.NORTH);
        t.startSequence().thenExecuteAfter(100, () -> {
            var buffer = t.getBlockEntity(c, ProcessBuffer.class);
            t.assertValueEqual(buffer.staged(FEED, Items.COPPER_INGOT), 1, "一份工位备料");
            t.assertValueEqual(cargo(t, c.south(), Items.COPPER_INGOT), 1, "下一份在途");
            t.assertTrue(ItemStack.matches(feed.getItem(1), sample), "样品原样留仓");
            reopen(t, c);
            t.getLevel().destroyBlock(t.absolutePos(c.south()), true);
            t.assertItemEntityCountIs(Items.COPPER_INGOT, c.south(), 2, 1);
            var after = t.getBlockEntity(c, ProcessBuffer.class);
            t.assertValueEqual(after.staged(FEED, Items.COPPER_INGOT), 1, "拆带不动机内原料");
            t.getLevel().destroyBlock(t.absolutePos(c), true);
            t.assertItemEntityCountIs(Items.COPPER_INGOT, c, 3, 2);
        }).thenSucceed();
    }

    /// A chute and a belt cannot sign for the same raw material twice. Reassigning
    /// the inlet changes the next delivery, not the owner of already staged goods.
    private static void race(GameTestHelper t) {
        workshop(t);
        var c = CELL_POS;
        route(t, c, REAGENT, Direction.EAST);
        route(t, c, BYPRODUCT, Direction.DOWN);
        t.setBlock(c.above(), CHUTE.get());
        store(t, c.above(2)).setItem(0, new ItemStack(Items.COPPER_INGOT));
        belt(t, c.south(), Direction.NORTH);
        store(t, c.south(2)).setItem(0, new ItemStack(Items.COPPER_INGOT));
        var shards = store(t, c.east());
        var crystals = store(t, c.north());
        var residue = store(t, c.below());
        charge(t);
        t.startSequence().thenExecuteAfter(80, () -> {
            t.assertValueEqual(cargo(t, c.above(), Items.COPPER_INGOT), 1, "未选中的入口不得塞入原料");
            t.assertValueEqual(t.getBlockEntity(c, ProcessBuffer.class).staged(FEED, Items.COPPER_INGOT), 1, "已选入口单份签收");
            route(t, c, FEED, Direction.UP);
        }).thenExecuteAfter(40, () -> {
            t.assertValueEqual(cargo(t, c.above(), Items.COPPER_INGOT), 1, "重新选面也不能覆盖已经入机的原料");
            shards.setItem(0, new ItemStack(Items.AMETHYST_SHARD, 2));
        }).thenExecuteAfter(160, () -> {
            t.assertValueEqual(crystals.countItem(ETCHED_CRYSTAL.get()), 2, "换面两件均签收");
            t.assertValueEqual(residue.countItem(Items.COPPER_NUGGET), 2, "两份副产物均到仓");
            t.assertValueEqual(water(t), 500, "两批用水");
            t.assertValueEqual(stored(t), 24_000, "两批用电");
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
        route(t, a, POWER, Direction.DOWN);
        route(t, a, MEDIUM, Direction.EAST);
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
        auditChips(t, a, chips, true);
        t.startSequence().thenExecuteAfter(240, () -> {
            var tray = t.getBlockEntity(a, ProcessBuffer.class);
            t.assertValueEqual(tray.staged(PRODUCT, ARCANE_CHIP.get()), 3, "四联批次仅首粒上带，后三粒留在出料口");
            t.assertValueEqual(cargo(t, a.north(), ARCANE_CHIP.get()), 1, "首粒在途");
            t.assertValueEqual(returns.countItem(MOON_CELL.get()), 1, "堵料仅退第一匣");
            var view = (MachinePortsMenu) fitter(t).containerMenu;
            t.assertTrue(view.staged(POWER, 0).isEmpty() && view.staged(CELL, 0).isEmpty(), "电线与隐藏别名不借用满匣入口");
            t.assertTrue(view.staged(MEDIUM, 0).is(CHARGED_MOON_CELL.get()), "后续满匣随独立口显示");
            t.assertValueEqual(view.inputLimit(MEDIUM, 0), 1, "满匣入口仅保留一匣");
            t.assertValueEqual(view.inputLimit(FEED, 0), 4, "四联原料口最多保留一批");
            t.assertValueEqual(view.outletWait(PRODUCT), MachinePortsMenu.OutletWait.BELT, "待发三件确在等带面腾空");
            t.assertValueEqual(view.outletWait(BYPRODUCT), MachinePortsMenu.OutletWait.QUEUED, "空匣出口不受影响");
            t.assertValueEqual(tray.staged(MEDIUM, CHARGED_MOON_CELL.get()), 1, "机上保有一匣");
            t.assertValueEqual(full.countItem(CHARGED_MOON_CELL.get())
                    + cargo(t, a.east(), CHARGED_MOON_CELL.get()) + tray.staged(CELL, CHARGED_MOON_CELL.get()), 1, "次匣仍满");
            reopen(t, a);
            t.assertValueEqual(t.getBlockEntity(a, ProcessBuffer.class).staged(PRODUCT, ARCANE_CHIP.get()), 3, "读盘保留待交付三件");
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

    private static void corner(GameTestHelper t) {
        workshop(t);
        var c = CELL_POS;
        store(t, c.south()).setItem(0, new ItemStack(Items.COPPER_INGOT, 4));
        store(t, c.above()).setItem(0, new ItemStack(Items.AMETHYST_SHARD, 4));
        belt(t, c.north(), Direction.EAST);
        var crystals = store(t, c.north().east());
        t.setBlock(c.east().below(), BELT.get().defaultBlockState()
                .setValue(TransportBlock.FACING, Direction.EAST)
                .setValue(TransportBlock.SLOPE, TransportBlock.Slope.DOWN));
        var copper = store(t, c.east(2).below());
        charge(t);
        t.startSequence().thenExecuteAfter(290, () -> {
            t.assertValueEqual(crystals.countItem(ETCHED_CRYSTAL.get()), 4, "晶片在首段转角出带");
            t.assertValueEqual(copper.countItem(Items.COPPER_NUGGET), 4, "副产直接进下坡带");
            t.assertValueEqual(stored(t), 16_000, "四轮用电");
            t.assertValueEqual(water(t), 0, "四轮用水");
            t.assertItemEntityNotPresent(Items.COPPER_NUGGET);
        }).thenSucceed();
    }

    private static void merge(GameTestHelper t) {
        var outlet = CELL_POS;
        belt(t, outlet, Direction.EAST);
        var chips = store(t, outlet.east());
        for (int i = 0; i < chips.getContainerSize(); ++i) chips.setItem(i, new ItemStack(Items.STONE, 64));
        for (var d : List.of(Direction.NORTH, Direction.SOUTH)) {
            var p = outlet.relative(d);
            t.setBlock(p, ARCANE_ASSEMBLER.get().defaultBlockState().setValue(ElectricWorkshopBlock.ASSEMBLY_RECIPE, 4));
            route(t, p, FEED, d);
            route(t, p, POWER, Direction.WEST);
            route(t, p, BYPRODUCT, Direction.EAST);
            route(t, p, PRODUCT, d.getOpposite());
            store(t, p.relative(d)).setItem(0, new ItemStack(MOON_STEEL.get(), 8));
            var aux = store(t, p.above());
            aux.setItem(0, new ItemStack(MOON_DRIVE.get()));
            aux.setItem(1, new ItemStack(ETCHED_CRYSTAL.get(), 8));
            store(t, p.west()).setItem(0, new ItemStack(CHARGED_MOON_CELL.get(), 2));
            store(t, p.east());
        }
        t.startSequence().thenExecuteAfter(110, () -> {
            t.assertValueEqual(cargo(t, outlet, ARCANE_CHIP.get()), 1, "一段同时只能托一粒");
            int spent = 0;
            int awaiting = 0;
            for (var d : List.of(Direction.NORTH, Direction.SOUTH)) {
                var p = outlet.relative(d);
                spent += t.getBlockEntity(p.east(), BarrelBlockEntity.class).countItem(MOON_CELL.get());
                awaiting += t.getBlockEntity(p, ProcessBuffer.class).staged(PRODUCT, ARCANE_CHIP.get());
            }
            t.assertValueEqual(awaiting + 1, 4 * spent, "两台工位争用，所有交付都必须有归属");
            chips.clearContent();
        }).thenExecuteAfter(300, () -> {
            t.assertValueEqual(chips.countItem(ARCANE_CHIP.get()), 16, "十六枚芯片通过同一出口");
            for (var d : List.of(Direction.NORTH, Direction.SOUTH)) {
                var p = outlet.relative(d);
                t.assertValueEqual(t.getBlockEntity(p.east(), BarrelBlockEntity.class).countItem(MOON_CELL.get()), 2, "各自退两匣");
                t.assertValueEqual(t.getBlockEntity(p, ProcessBuffer.class).staged(PRODUCT, ARCANE_CHIP.get()), 0, "双方均清仓");
                t.assertValueEqual(t.getBlockEntity(p.above(), BarrelBlockEntity.class).countItem(MOON_DRIVE.get()), 1, "驱动器没有丢失");
            }
            t.assertItemEntityNotPresent(ARCANE_CHIP.get());
        }).thenSucceed();
    }

    private static void refit(GameTestHelper t) {
        var a = CELL_POS;
        t.setBlock(a, ARCANE_ASSEMBLER.get().defaultBlockState().setValue(ElectricWorkshopBlock.ASSEMBLY_RECIPE, 4));
        route(t, a, POWER, Direction.DOWN);
        route(t, a, MEDIUM, Direction.EAST);
        route(t, a, BYPRODUCT, Direction.WEST);
        store(t, a.south(2)).setItem(0, new ItemStack(MOON_STEEL.get(), 2));
        belt(t, a.south(), Direction.NORTH);
        var aux = store(t, a.above(2));
        aux.setItem(0, new ItemStack(MOON_DRIVE.get()));
        aux.setItem(1, new ItemStack(ETCHED_CRYSTAL.get()));
        t.setBlock(a.above(), CHUTE.get());
        var full = store(t, a.east());
        full.setItem(0, new ItemStack(CHARGED_MOON_CELL.get()));
        var returns = store(t, a.west());
        var chips = store(t, a.north());
        t.startSequence().thenExecuteAfter(120, () -> {
            var tray = t.getBlockEntity(a, ProcessBuffer.class);
            t.assertValueEqual(tray.staged(FEED, MOON_STEEL.get()), 2, "机内半批月钢");
            t.assertValueEqual(tray.staged(REAGENT, ETCHED_CRYSTAL.get()), 1, "机内一片晶片");
            t.assertValueEqual(tray.staged(REAGENT, MOON_DRIVE.get()), 1, "机内保留驱动器");
            t.assertValueEqual(full.countItem(CHARGED_MOON_CELL.get()), 1, "不足整批不换匣");
            store(t, a.south()).setItem(0, new ItemStack(MOON_STEEL.get(), 2));
            store(t, a.above()).setItem(0, new ItemStack(ETCHED_CRYSTAL.get(), 3));
        }).thenExecuteAfter(110, () -> {
            var tray = t.getBlockEntity(a, ProcessBuffer.class);
            t.assertValueEqual(chips.countItem(ARCANE_CHIP.get()), 4, "两条料带改接仓储，先消耗机上存料");
            t.assertValueEqual(returns.countItem(MOON_CELL.get()), 1, "只退一匣");
            t.assertValueEqual(tray.staged(REAGENT, MOON_DRIVE.get()), 1, "驱动器仍在");
            t.assertValueEqual(tray.staged(REAGENT, ETCHED_CRYSTAL.get()), 0, "辅料口用尽");
            t.assertValueEqual(tray.staged(FEED, MOON_STEEL.get()), 0, "进料口用尽");
            t.assertTrue(t.getBlockEntity(a.south(), BarrelBlockEntity.class).isEmpty()
                    && t.getBlockEntity(a.above(), BarrelBlockEntity.class).isEmpty(), "接入的两仓精确补足半批");
            t.assertItemEntityNotPresent(ETCHED_CRYSTAL.get());
            t.assertItemEntityNotPresent(MOON_STEEL.get());
        }).thenSucceed();
    }

    private static void ingot(GameTestHelper t) {
        workshop(t);
        var c = CELL_POS;
        var a = c.east();
        t.getBlockEntity(BOILER.west(), BarrelBlockEntity.class).setItem(1, new ItemStack(Items.WATER_BUCKET));
        t.getBlockEntity(BOILER.above(), BarrelBlockEntity.class).setItem(0, new ItemStack(Items.COAL, 2));
        store(t, c.south()).setItem(0, new ItemStack(Items.COPPER_INGOT, 9));
        var shards = store(t, c.above());
        shards.setItem(0, new ItemStack(Items.AMETHYST_SHARD, 8));
        var wafers = store(t, c.north());
        t.setBlock(a, ARCANE_ASSEMBLER.get().defaultBlockState().setValue(ElectricWorkshopBlock.ASSEMBLY_RECIPE, 3));
        route(t, a, FEED, Direction.WEST);
        route(t, a, POWER, Direction.NORTH);
        route(t, a, PRODUCT, Direction.EAST);
        for (var p : List.of(a.north(), a.north(2), c.north(2), c.west().north(2), c.west().north()))
            t.setBlock(p, POWER_CABLE.get());
        var die = store(t, a.above());
        die.setItem(0, new ItemStack(ETCHED_CRYSTAL.get()));
        var output = store(t, a.east());
        for (int i = 0; i < 3; ++i) charge(t);
        t.startSequence().thenExecuteAfter(430, () -> {
            var tray = t.getBlockEntity(a, ProcessBuffer.class);
            t.assertValueEqual(wafers.countItem(ETCHED_CRYSTAL.get()), 8, "第九批待料");
            t.assertValueEqual(tray.staged(FEED, Items.COPPER_NUGGET), 8, "副产口直接供给相邻回锭工位");
            t.assertValueEqual(output.countItem(Items.COPPER_INGOT), 0, "八粒不能回锭");
            t.assertValueEqual(stored(t), 0, "首炉用尽，回锭工位尚未耗电");
            reopen(t, a);
            shards.setItem(0, new ItemStack(Items.AMETHYST_SHARD));
        }).thenExecuteAfter(180, () -> {
            t.assertValueEqual(wafers.countItem(ETCHED_CRYSTAL.get()), 9, "九片晶片");
            t.assertValueEqual(t.getBlockEntity(a, ProcessBuffer.class).staged(FEED, Items.COPPER_NUGGET), 0, "九粒全部用尽");
            t.assertValueEqual(output.countItem(Items.COPPER_INGOT), 1, "九粒回一锭");
            t.assertValueEqual(die.countItem(ETCHED_CRYSTAL.get()), 1, "模具保留");
            t.assertValueEqual(water(t), 750, "九批耗水 2250 mB");
            t.assertValueEqual(stored(t), 24_000, "十批耗电 40 kJ");
            t.assertItemEntityNotPresent(Items.COPPER_NUGGET);
        }).thenSucceed();
    }

    private static void firebox(GameTestHelper t) {
        var p = BOILER;
        t.setBlock(p, STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING, Direction.EAST));
        route(t, p, FUEL, Direction.SOUTH);
        var fuel = store(t, p.south(2));
        fuel.setItem(0, new ItemStack(Items.COAL, 2));
        belt(t, p.south(), Direction.NORTH);
        var water = store(t, p.west());
        water.setItem(0, new ItemStack(Items.WATER_BUCKET));
        t.startSequence().thenExecuteAfter(100, () -> {
            var body = t.getBlockEntity(p, ProcessBuffer.class);
            t.assertValueEqual(body.staged(FUEL, Items.COAL), 1, "炉膛只收一份煤");
            t.assertValueEqual(cargo(t, p.south(), Items.COAL), 1, "第二份煤停在带上");
            t.assertTrue(fuel.isEmpty(), "上游煤已离仓");
            t.assertValueEqual(water.countItem(Items.WATER_BUCKET), 1, "空载不耗水");
            reopen(t, p);
            var server = t.getLevel();
            var at = t.absolutePos(p);
            t.assertTrue(!SteamGeneratorBlock.draw(server, at, Direction.NORTH), "错面不耗燃料");
            t.assertTrue(SteamGeneratorBlock.canDraw(server, at, Direction.EAST), "应能预览皮带供煤");
            t.assertValueEqual(t.getBlockEntity(p, ProcessBuffer.class).staged(FUEL, Items.COAL), 1, "预览不提前扣煤");
            t.assertTrue(SteamGeneratorBlock.draw(server, at, Direction.EAST), "按需点火");
            t.assertValueEqual(water.countItem(Items.BUCKET), 1, "退回一只水桶");
            t.assertValueEqual(t.getBlockEntity(p, ProcessBuffer.class).staged(FUEL, Items.COAL), 0, "首份煤已用");
        }).thenExecuteAfter(70, () -> {
            t.assertValueEqual(cargo(t, p.south(), Items.COAL), 0, "带上煤已进膛");
            t.assertValueEqual(t.getBlockEntity(p, ProcessBuffer.class).staged(FUEL, Items.COAL), 1, "炉内余料可回收");
            t.assertValueEqual(stored(t), 28_000, "未偷偷烧掉第二份燃料");
            t.getLevel().destroyBlock(t.absolutePos(p), true);
            t.assertItemEntityCountIs(Items.COAL, p, 2, 1);
        }).thenSucceed();
    }

    private static void condense(GameTestHelper t) {
        var p = BOILER;
        t.setBlock(p, STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING, Direction.EAST));
        t.setBlock(p.above(), CHUTE.get());
        var fuel = store(t, p.above(2));
        fuel.setItem(0, new ItemStack(ETCHED_CRYSTAL.get()));
        fuel.setItem(1, new ItemStack(Items.CHARCOAL));
        var prime = store(t, p.west());
        prime.setItem(0, new ItemStack(Items.WATER_BUCKET));
        t.startSequence().thenExecuteAfter(130, () -> {
            var server = t.getLevel();
            var at = t.absolutePos(p);
            var body = t.getBlockEntity(p, ProcessBuffer.class);
            t.assertValueEqual(body.staged(FUEL, ETCHED_CRYSTAL.get()), 1, "晶片经滑道进入回水座");
            t.assertValueEqual(body.staged(FUEL, Items.CHARCOAL), 1, "木炭进入炉膛");
            t.assertTrue(!SteamGeneratorBlock.draw(server, at, Direction.EAST), "缺冷却不点火");
            t.assertValueEqual(body.staged(FUEL, Items.CHARCOAL), 1, "缺冷却仍有木炭");
            t.setBlock(p.below(), Blocks.WATER);
            t.assertTrue(SteamGeneratorBlock.draw(server, at, Direction.EAST), "补冷却后回水点火");
            t.assertValueEqual(body.staged(FUEL, Items.CHARCOAL), 0, "只用一份木炭");
            t.assertValueEqual(body.staged(FUEL, ETCHED_CRYSTAL.get()), 1, "晶片持续保留");
            t.assertValueEqual(prime.countItem(Items.WATER_BUCKET), 1, "引水保留");
            t.assertValueEqual(stored(t), 28_000, "仅一次点火");
        }).thenSucceed();
    }

    private static void cauldron(GameTestHelper t) {
        var p = BOILER;
        t.setBlock(p, STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING, Direction.EAST));
        route(t, p, FUEL, Direction.NORTH);
        belt(t, p.north(), Direction.SOUTH);
        store(t, p.north(2)).setItem(0, new ItemStack(Items.COAL));
        t.setBlock(p.west(), Blocks.WATER_CAULDRON.defaultBlockState()
                .setValue(net.minecraft.world.level.block.LayeredCauldronBlock.LEVEL, 3));
        t.startSequence().thenExecuteAfter(80, () -> {
            var at = t.absolutePos(p);
            t.assertTrue(SteamGeneratorBlock.draw(t.getLevel(), at, Direction.EAST), "炉膛煤可配满锅水点火");
            t.assertTrue(t.getBlockState(p.west()).is(Blocks.CAULDRON), "原位退空锅");
            t.assertValueEqual(t.getBlockEntity(p, ProcessBuffer.class).staged(FUEL, Items.COAL), 0, "炉内煤已用");
            t.assertValueEqual(stored(t), 28_000, "仅一次点火");
        }).thenSucceed();
    }

    private static void refuel(GameTestHelper t) {
        var p = BOILER;
        t.setBlock(p, STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING, Direction.EAST));
        t.setBlock(p.above(), CHUTE.get());
        store(t, p.above(2)).setItem(0, new ItemStack(ETCHED_CRYSTAL.get()));
        var prime = store(t, p.west());
        prime.setItem(0, new ItemStack(Items.WATER_BUCKET));
        t.setBlock(p.below(), Blocks.WATER);
        t.startSequence().thenExecuteAfter(100, () -> {
            var body = t.getBlockEntity(p, ProcessBuffer.class);
            t.assertValueEqual(body.staged(FUEL, ETCHED_CRYSTAL.get()), 1, "先装回水晶片");
            t.setBlock(p.above(), Blocks.FURNACE);
            var furnace = t.getBlockEntity(p.above(), net.minecraft.world.level.block.entity.FurnaceBlockEntity.class);
            int result = net.minecraft.world.inventory.AbstractFurnaceMenu.RESULT_SLOT;
            furnace.setItem(result, new ItemStack(Items.CHARCOAL, 2));
            var server = t.getLevel();
            var at = t.absolutePos(p);
            t.assertTrue(SteamGeneratorBlock.draw(server, at, Direction.EAST), "拆除滑道后旧式炉底供料仍可用");
            t.assertValueEqual(furnace.getItem(result).getCount(), 1, "只取炉底木炭一块");
            t.assertValueEqual(body.staged(FUEL, ETCHED_CRYSTAL.get()), 1, "换炉不丢晶片");
            t.assertValueEqual(prime.countItem(Items.WATER_BUCKET), 1, "换炉不破坏回水");
            t.assertValueEqual(stored(t), 28_000, "只送出 4 kJ");
        }).thenSucceed();
    }

    private static FakePlayer fitter(GameTestHelper t) {
        var actor = new FakePlayer(t.getLevel(), new GameProfile(UUID.randomUUID(), "fitter")) {
            @Override public OptionalInt openMenu(MenuProvider provider) {
                var menu = provider.createMenu(7, getInventory(), this);
                if (menu == null) return OptionalInt.empty();
                containerMenu = menu;
                return OptionalInt.of(menu.containerId);
            }
        };
        var position = t.absolutePos(CELL_POS);
        actor.setPos(Vec3.atBottomCenterOf(position.south(2)));
        t.assertTrue(MachinePortsMenu.open(actor, position), "操作员打开料口");
        return actor;
    }

    private static void alloyRelay(GameTestHelper t) {
        var p = CELL_POS;
        t.setBlock(p, ALLOY_FURNACE.get());
        route(t, p, FUEL, Direction.EAST);
        var metal = store(t, p.south(2));
        metal.setItem(0, new ItemStack(IRON_PLATE.get(), 4));
        belt(t, p.south(), Direction.NORTH);
        var heat = store(t, p.east(2));
        heat.setItem(0, new ItemStack(Items.CHARCOAL));
        belt(t, p.east(), Direction.WEST);
        t.setBlock(p.north(2), Blocks.IRON_BLOCK);
        belt(t, p.north(), Direction.NORTH);
        t.startSequence().thenExecuteAfter(200, () -> {
            t.assertValueEqual(cargo(t, p.north(), STEEL_PLATE.get()), 1, "首张钢板确实上带");
            t.assertValueEqual(t.getBlockState(p).getValue(AlloyFurnaceBlock.PROGRESS), 0, "不吞下一块坯料");
            t.assertValueEqual(t.getBlockState(p).getValue(AlloyFurnaceBlock.HEAT), 3, "堵带不耗炉热");
            reopen(t, p);
            t.assertValueEqual(t.getBlockEntity(p, ProcessBuffer.class).staged(FEED, IRON_PLATE.get()), 1, "待热坯料随炉保存");
            store(t, p.north(2));
        }).thenExecuteAfter(350, () -> {
            var out = t.getBlockEntity(p.north(2), BarrelBlockEntity.class);
            t.assertValueEqual(out.countItem(STEEL_PLATE.get()), 4, "一份木炭四块钢板");
            t.assertValueEqual(t.getBlockState(p).getValue(AlloyFurnaceBlock.HEAT), 0, "单份炉热耗尽");
            t.assertTrue(metal.isEmpty() && heat.isEmpty(), "原料正好用完");
            t.assertValueEqual(cargo(t, p.north(), STEEL_PLATE.get()), 0, "清堵后不多出钢板");
        }).thenSucceed();
    }

    private static void alloyTemper(GameTestHelper t) {
        workshop(t);
        var p = CELL_POS;
        t.setBlock(p, ALLOY_FURNACE.get());
        route(t, p, WATER, Direction.DOWN);
        route(t, p, COOLING, Direction.EAST);
        charge(t);
        store(t, p.south(2)).setItem(0, new ItemStack(IRON_PLATE.get(), 2));
        belt(t, p.south(), Direction.NORTH);
        store(t, p.above(2)).setItem(0, new ItemStack(ARCANE_CHIP.get()));
        t.setBlock(p.above(), CHUTE.get());
        store(t, p.east(2)).setItem(0, new ItemStack(ARCANE_CHIP.get()));
        belt(t, p.east(), Direction.WEST);
        var steel = store(t, p.north(2));
        belt(t, p.north(), Direction.NORTH);
        t.startSequence().thenExecuteAfter(260, () -> {
            t.assertValueEqual(steel.countItem(STEEL_PLATE.get()), 2, "一件水淬，一件自然冷却");
            t.assertValueEqual(stored(t), 24_000, "两块钢板都付满 4 kJ");
            t.assertValueEqual(water(t), 0, "只扣一次水");
            reopen(t, p);
            var body = t.getBlockEntity(p, ProcessBuffer.class);
            t.assertValueEqual(body.staged(FUEL, ARCANE_CHIP.get()), 1, "保留加热芯片");
            t.assertValueEqual(body.staged(COOLING, ARCANE_CHIP.get()), 1, "独立保留冷却芯片");
        }).thenSucceed();
    }

    private static void sharedReclaim(GameTestHelper t) {
        var p = CELL_POS;
        t.setBlock(p, ALLOY_FURNACE.get());
        var box = store(t, p.above(2));
        box.setItem(0, new ItemStack(Items.COAL));
        box.setItem(1, new ItemStack(ARCANE_CHIP.get()));
        t.setBlock(p.above(), CHUTE.get());
        t.startSequence().thenExecuteAfter(130, () -> {
            t.assertTrue(box.isEmpty(), "芯片与燃料分别收好");
            var first = fitter(t);
            var second = fitter(t);
            var a = (MachinePortsMenu) first.containerMenu;
            var b = (MachinePortsMenu) second.containerMenu;
            t.assertTrue(a.staged(FUEL, 0).is(Items.COAL) && b.staged(FUEL, 1).is(ARCANE_CHIP.get()), "各格物料不串号");
            t.assertValueEqual(a.inputLimit(FUEL, 0), 1, "燃料储位显示本格容量");
            t.assertValueEqual(b.inputLimit(FUEL, 1), 1, "控制芯片的储位与燃料独立");
            t.assertTrue(a.staged(REAGENT, 0).isEmpty() && a.pickup(REAGENT, 1) == -1, "不能通过不存在的辅料面取燃料");
            int coal = a.pickup(FUEL, 0);
            int stale = b.pickup(FUEL, 1);
            var bag = first.getInventory();
            for (int slot = 0; slot < net.minecraft.world.entity.player.Inventory.INVENTORY_SIZE; slot++)
                bag.setItem(slot, new ItemStack(Items.STONE, 64));
            t.assertFalse(a.clickMenuButton(first, coal), "满背包不掉落");
            t.assertItemEntityNotPresent(Items.COAL);
            bag.setItem(1, new ItemStack(Items.COAL, 63));
            t.assertFalse(a.clickMenuButton(second, coal), "只能操作本人面板");
            t.assertTrue(a.clickMenuButton(first, coal), "只取燃料，不拔控制芯片");
            t.assertFalse(a.clickMenuButton(first, coal), "重放旧请求无效");
            t.assertValueEqual(bag.countItem(Items.COAL), 64, "原堆叠收到一枚煤");
            t.assertTrue(a.staged(FUEL, 0).isEmpty() && a.staged(FUEL, 1).is(ARCANE_CHIP.get()), "插槽不会前移");
            t.assertFalse(b.clickMenuButton(second, stale), "另一设备面板必须先同步新状态");
            int retained = b.pickup(FUEL, 1);
            reopen(t, p);
            t.assertFalse(b.clickMenuButton(second, retained), "旧操作不得拿走重新加载的物品");
            int renewed = b.pickup(FUEL, 1);
            route(t, p, FUEL, Direction.EAST);
            t.assertFalse(b.clickMenuButton(second, renewed), "改接后先重新读取");
            t.assertTrue(b.clickMenuButton(second, b.pickup(FUEL, 1)), "只收指定芯片");
            t.assertValueEqual(second.getInventory().countItem(ARCANE_CHIP.get()), 1, "单次交接");
            t.assertValueEqual(t.getBlockEntity(p, ProcessBuffer.class).staged(FUEL, ARCANE_CHIP.get()), 0, "机内已清空");
            t.assertItemEntityNotPresent(ARCANE_CHIP.get());
        }).thenSucceed();
    }

    private static void stackedLine(GameTestHelper t) {
        workshop(t);
        var c = CELL_POS;
        var a = c.above();
        route(t, c, REAGENT, Direction.SOUTH);
        route(t, c, PRODUCT, Direction.UP);
        var materials = store(t, c.south());
        materials.setItem(0, new ItemStack(Items.COPPER_INGOT, 4));
        materials.setItem(1, new ItemStack(Items.AMETHYST_SHARD, 4));
        var nuggets = store(t, c.east(2));
        belt(t, c.east(), Direction.EAST);
        t.setBlock(a, ARCANE_ASSEMBLER.get());
        route(t, a, REAGENT, Direction.UP);
        route(t, a, FEED, Direction.EAST);
        t.setBlock(a.west(), POWER_CABLE.get());
        var steel = store(t, a.east());
        steel.setItem(0, new ItemStack(MOON_STEEL.get(), 4));
        var chips = store(t, a.north(2));
        belt(t, a.north(), Direction.NORTH);
        charge(t);
        t.startSequence().thenExecuteAfter(88, () -> {
            t.assertTrue(nuggets.isEmpty(), "错面不留副产");
            t.assertValueEqual(materials.countItem(Items.COPPER_INGOT), 4, "没对接前不投料");
            t.assertValueEqual(water(t), 1_000, "错面不扣水");
            t.assertValueEqual(stored(t), 0, "错面不烧煤");
            var view = (MachinePortsMenu) fitter(t).containerMenu;
            t.assertTrue(view.staged(PRODUCT, 0).isEmpty(), "尚未制成，不能退料");
            t.assertValueEqual(view.outletWait(PRODUCT), MachinePortsMenu.OutletWait.FACE, "未投料也能看出下机接口接反");
            t.assertValueEqual(view.outletWait(BYPRODUCT), MachinePortsMenu.OutletWait.QUEUED, "副产口不能冒领主产口故障");
            route(t, a, REAGENT, Direction.DOWN);
        }).thenExecuteAfter(402, () -> {
            t.assertValueEqual(nuggets.countItem(Items.COPPER_NUGGET), 4, "下层副产出口独立");
            t.assertValueEqual(chips.countItem(ARCANE_CHIP.get()), 4, "侧口改为底面接片，上层出芯片");
            t.assertTrue(materials.isEmpty() && steel.isEmpty(), "上下层用料精确");
            t.assertValueEqual(water(t), 0, "四批耗水");
            t.assertValueEqual(stored(t), 0, "八次取电");
            var restored = (MachinePortsMenu) fitter(t).containerMenu;
            t.assertValueEqual(restored.outletWait(PRODUCT), MachinePortsMenu.OutletWait.QUEUED, "改面恢复后旧警示清除");
            t.assertItemEntityNotPresent(ETCHED_CRYSTAL.get());
        }).thenSucceed();
    }

    private static void mixedRace(GameTestHelper t) {
        var outlet = CELL_POS;
        belt(t, outlet, Direction.EAST);
        var sink = store(t, outlet.east());
        for (int i = 0; i < sink.getContainerSize(); ++i) sink.setItem(i, new ItemStack(Items.STONE, 64));
        var p = outlet.north();
        t.setBlock(p, ARCANE_ASSEMBLER.get().defaultBlockState().setValue(ElectricWorkshopBlock.ASSEMBLY_RECIPE, 4));
        route(t, p, FEED, Direction.NORTH);
        route(t, p, PRODUCT, Direction.SOUTH);
        store(t, p.north()).setItem(0, new ItemStack(MOON_STEEL.get(), 4));
        var aux = store(t, p.above());
        aux.setItem(0, new ItemStack(MOON_DRIVE.get()));
        aux.setItem(1, new ItemStack(ETCHED_CRYSTAL.get(), 4));
        store(t, p.west()).setItem(0, new ItemStack(CHARGED_MOON_CELL.get()));
        var returns = store(t, p.east());
        var supply = store(t, outlet.south(2));
        supply.setItem(0, new ItemStack(Items.IRON_INGOT, 48));
        t.startSequence().thenExecuteAfter(110, () -> {
            var tray = t.getBlockEntity(p, ProcessBuffer.class);
            t.assertValueEqual(cargo(t, outlet, ARCANE_CHIP.get()), 1, "合流端已满");
            t.assertValueEqual(tray.staged(PRODUCT, ARCANE_CHIP.get()), 3, "仍在出料口内");
            t.setBlock(outlet.south(), BELT.get().defaultBlockState().setValue(TransportBlock.FACING, Direction.NORTH)
                    .setValue(TransportBlock.UPGRADED, true));
        }).thenExecuteAfter(32, sink::clearContent).thenExecuteAfter(142, () -> {
            var tray = t.getBlockEntity(p, ProcessBuffer.class);
            int chips = sink.countItem(ARCANE_CHIP.get()), ingots = sink.countItem(Items.IRON_INGOT);
            t.assertTrue(ingots > 1 && ingots < 48, "高速带仍在流动");
            t.assertValueEqual(chips, 4, "持续来料不能饿死对侧机台");
            t.assertValueEqual(tray.staged(PRODUCT, ARCANE_CHIP.get()), 0, "清空本批余件");
            t.assertValueEqual(returns.countItem(MOON_CELL.get()), 1, "只交出一匣");
            t.assertValueEqual(ingots + supply.countItem(Items.IRON_INGOT) + cargo(t, outlet.south(), Items.IRON_INGOT)
                    + cargo(t, outlet, Items.IRON_INGOT), 48, "核对仓内与在途的全部铁锭");
        }).thenSucceed();
    }

    private static void pressRace(GameTestHelper t) {
        var outlet = CELL_POS;
        belt(t, outlet, Direction.EAST);
        var sink = store(t, outlet.east());
        for (int i = 0; i < sink.getContainerSize(); ++i) sink.setItem(i, new ItemStack(Items.STONE, 64));
        var supply = store(t, outlet.south(2));
        supply.setItem(0, new ItemStack(Items.IRON_INGOT, 48));
        t.setBlock(outlet.south(), BELT.get().defaultBlockState().setValue(TransportBlock.FACING, Direction.NORTH)
                .setValue(TransportBlock.UPGRADED, true));
        var p = outlet.north();
        t.startSequence().thenExecuteAfter(47, () -> {
            t.assertValueEqual(cargo(t, outlet, Items.IRON_INGOT), 1, "高速支路先占合流口");
            t.setBlock(p, MECHANICAL_PRESS.get().defaultBlockState()
                    .setValue(MechanicalPressBlock.PROGRESS, PressRule.READY));
            route(t, p, PRODUCT, Direction.SOUTH);
        }).thenExecuteAfter(33, () -> {
            t.assertValueEqual(t.getBlockState(p).getValue(MechanicalPressBlock.PROGRESS), PressRule.READY, "满仓时仍在机内");
            sink.clearContent();
        }).thenExecuteAfter(72, () -> {
            t.assertValueEqual(t.getBlockState(p).getValue(MechanicalPressBlock.PROGRESS), PressRule.EMPTY, "让出窗口后交板");
            t.assertValueEqual(sink.countItem(IRON_PLATE.get()), 1, "高频来料不会挤掉压机成品");
            int ingots = sink.countItem(Items.IRON_INGOT);
            t.assertTrue(ingots > 1 && ingots < 48, "铁锭与板都可通过");
            t.assertValueEqual(ingots + supply.countItem(Items.IRON_INGOT) + cargo(t, outlet.south(), Items.IRON_INGOT)
                    + cargo(t, outlet, Items.IRON_INGOT), 48, "高速带不吞料");
            t.assertItemEntityNotPresent(IRON_PLATE.get());
        }).thenSucceed();
    }

    private static void sharedCrate(GameTestHelper t) {
        workshop(t);
        var c = CELL_POS;
        route(t, c, REAGENT, Direction.SOUTH);
        var pantry = store(t, c.south(2));
        pantry.setItem(0, new ItemStack(Items.COPPER_INGOT, 4));
        pantry.setItem(26, new ItemStack(Items.AMETHYST_SHARD, 4));
        belt(t, c.south(), Direction.NORTH);
        var products = store(t, c.north());
        var waste = store(t, c.east());
        charge(t);
        t.startSequence().thenExecuteAfter(410, () -> {
            t.assertValueEqual(products.countItem(ETCHED_CRYSTAL.get()), 4, "同面双料：整组铜和整组晶体不必交替摆格");
            t.assertValueEqual(waste.countItem(Items.COPPER_NUGGET), 4, "副产物与制片一致");
            t.assertTrue(pantry.isEmpty(), "共仓两种原料恰好取完");
            t.assertTrue(t.getBlockEntity(c.south(), TransportBlockEntity.class).cargo().isEmpty(), "末段不留货");
            t.assertValueEqual(stored(t), 16_000, "四批共取 16 kJ");
            t.assertValueEqual(water(t), 0, "一桶水出四片");
        }).thenSucceed();
    }

    private static void sharedRefill(GameTestHelper t) {
        workshop(t);
        var c = CELL_POS;
        route(t, c, REAGENT, Direction.SOUTH);
        var pantry = store(t, c.south(2));
        pantry.setItem(2, new ItemStack(Items.AMETHYST_SHARD, 3));
        belt(t, c.south(), Direction.NORTH);
        var products = store(t, c.north());
        var waste = store(t, c.east());
        charge(t);
        t.startSequence().thenExecuteAfter(112, () -> {
            var b = t.getBlockEntity(c, ProcessBuffer.class);
            t.assertValueEqual(b.staged(REAGENT, Items.AMETHYST_SHARD), 1, "先送一套辅料");
            t.assertValueEqual(pantry.countItem(Items.AMETHYST_SHARD), 2, "缺原料时下一套仍留在共仓");
            t.assertTrue(t.getBlockEntity(c.south(), TransportBlockEntity.class).cargo().isEmpty(), "留出共用末段");
            t.assertValueEqual(stored(t), 0, "不空烧");
            t.assertValueEqual(water(t), 1_000, "不空耗水");
            pantry.setItem(23, new ItemStack(Items.COPPER_INGOT, 3));
        }).thenExecuteAfter(396, () -> {
            t.assertValueEqual(products.countItem(ETCHED_CRYSTAL.get()), 3, "晚到的第二种料从末格补齐");
            t.assertValueEqual(waste.countItem(Items.COPPER_NUGGET), 3, "铜粒齐全");
            t.assertTrue(pantry.isEmpty(), "缺料再补齐后无滞留");
            t.assertValueEqual(stored(t), 20_000, "只扣三次工艺电");
            t.assertValueEqual(water(t), 250, "只扣三份工艺水");
        }).thenSucceed();
    }

    private static void sharedCellCache(GameTestHelper t) {
        var a = CELL_POS;
        t.setBlock(a, ARCANE_ASSEMBLER.get().defaultBlockState().setValue(ElectricWorkshopBlock.ASSEMBLY_RECIPE, 4));
        route(t, a, REAGENT, Direction.SOUTH);
        route(t, a, MEDIUM, Direction.SOUTH);
        var pantry = store(t, a.south(2));
        pantry.setItem(0, new ItemStack(MOON_DRIVE.get(), 2));
        pantry.setItem(2, new ItemStack(MOON_STEEL.get(), 8));
        pantry.setItem(5, new ItemStack(ETCHED_CRYSTAL.get(), 8));
        pantry.setItem(8, new ItemStack(CHARGED_MOON_CELL.get(), 2));
        belt(t, a.south(), Direction.NORTH);
        var chips = store(t, a.north());
        var returns = store(t, a.east());
        t.startSequence().thenExecuteAfter(568, () -> {
            var box = t.getBlockEntity(a, ProcessBuffer.class);
            t.assertValueEqual(chips.countItem(ARCANE_CHIP.get()), 8, "三个入口合面，收齐两批四联");
            t.assertValueEqual(returns.countItem(MOON_CELL.get()), 2, "两匣均退出");
            t.assertValueEqual(box.staged(REAGENT, MOON_DRIVE.get()), 1, "保留一只模具");
            t.assertValueEqual(pantry.countItem(MOON_DRIVE.get()), 1, "备件不顶住其余三种原料");
            t.assertValueEqual(pantry.countItem(MOON_STEEL.get()) + pantry.countItem(ETCHED_CRYSTAL.get())
                    + pantry.countItem(CHARGED_MOON_CELL.get()), 0, "只余备用模具");
            t.assertTrue(t.getBlockEntity(a.south(), TransportBlockEntity.class).cargo().isEmpty(), "没有第二只模具占线");
        }).thenSucceed();
    }

    private static void sharedSmelter(GameTestHelper t) {
        var p = CELL_POS;
        t.setBlock(p, ALLOY_FURNACE.get());
        route(t, p, FUEL, Direction.SOUTH);
        var pantry = store(t, p.south(2));
        pantry.setItem(0, new ItemStack(IRON_PLATE.get(), 4));
        belt(t, p.south(), Direction.NORTH);
        var steel = store(t, p.north());
        t.startSequence().thenExecuteAfter(92, () -> {
            t.assertValueEqual(pantry.countItem(IRON_PLATE.get()), 3, "共口已接铁板，给后来的燃料留带");
            t.assertValueEqual(cargo(t, p.south(), IRON_PLATE.get()), 0, "未提前占满送炭口");
            pantry.setItem(25, new ItemStack(Items.CHARCOAL));
        }).thenExecuteAfter(500, () -> {
            t.assertValueEqual(steel.countItem(STEEL_PLATE.get()), 4, "同口，一份后到的木炭烧成四块钢板");
            t.assertTrue(pantry.isEmpty(), "合金炉共仓领料守恒");
            t.assertValueEqual(t.getBlockState(p).getValue(AlloyFurnaceBlock.HEAT), 0, "只烧一份木炭");
        }).thenSucceed();
    }

    private static void sharedFirebox(GameTestHelper t) {
        var p = BOILER;
        t.setBlock(p, STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING, Direction.EAST));
        var fuel = store(t, p.above(2));
        fuel.setItem(0, new ItemStack(ETCHED_CRYSTAL.get(), 3));
        t.setBlock(p.above(), CHUTE.get());
        t.setBlock(p.below(), Blocks.WATER);
        var prime = store(t, p.west());
        prime.setItem(0, new ItemStack(Items.WATER_BUCKET));
        t.startSequence().thenExecuteAfter(112, () -> {
            t.assertValueEqual(fuel.countItem(ETCHED_CRYSTAL.get()), 2, "滑道不缓存第二枚常驻晶片");
            fuel.setItem(3, new ItemStack(Items.CHARCOAL, 2));
        }).thenExecuteAfter(104, () -> {
            var server = t.getLevel();
            var at = t.absolutePos(p);
            t.assertTrue(SteamGeneratorBlock.draw(server, at, Direction.EAST), "后补木炭可穿过晶片堆点火");
            t.assertValueEqual(prime.countItem(Items.WATER_BUCKET), 1, "保留引水");
            reopen(t, p);
        }).thenExecuteAfter(90, () -> {
            var body = t.getBlockEntity(p, ProcessBuffer.class);
            t.assertValueEqual(body.staged(FUEL, ETCHED_CRYSTAL.get()), 1, "读档后常驻晶片仍在");
            t.assertValueEqual(body.staged(FUEL, Items.CHARCOAL), 1, "再次装煤，不让重复晶片堵塞");
            t.assertValueEqual(fuel.countItem(ETCHED_CRYSTAL.get()), 2, "多余晶片仍在原仓");
            t.assertValueEqual(fuel.countItem(Items.CHARCOAL), 0, "另一件燃料已经入炉");
            t.assertValueEqual(stored(t), 28_000, "仅一次点火和一次取电");
        }).thenSucceed();
    }

    private static void sharedChute(GameTestHelper t) {
        workshop(t);
        var c = CELL_POS;
        route(t, c, FEED, Direction.UP);
        var pantry = store(t, c.above(2));
        pantry.setItem(0, new ItemStack(Items.AMETHYST_SHARD, 3));
        pantry.setItem(26, new ItemStack(Items.COPPER_INGOT, 3));
        t.setBlock(c.above(), CHUTE.get());
        var products = store(t, c.north());
        var waste = store(t, c.east());
        charge(t);
        t.startSequence().thenExecuteAfter(408, () -> {
            t.assertValueEqual(products.countItem(ETCHED_CRYSTAL.get()), 3, "垂直共口领料三组");
            t.assertValueEqual(waste.countItem(Items.COPPER_NUGGET), 3, "垂直共口副产物一致");
            t.assertTrue(pantry.isEmpty(), "滑道领料完毕");
            t.assertValueEqual(stored(t), 20_000, "三批共取 12 kJ");
            t.assertValueEqual(water(t), 250, "剩一片用水");
        }).thenSucceed();
    }

    private static void sharedMoonShift(GameTestHelper t) {
        var p = CELL_POS;
        t.setBlock(p, MOON_INFUSER.get());
        t.setBlock(p.above(), Blocks.IRON_BLOCK);
        route(t, p, CELL, Direction.SOUTH);
        var stock = store(t, p.south(2));
        stock.setItem(0, new ItemStack(IRON_PLATE.get(), 8));
        stock.setItem(26, new ItemStack(CHARGED_MOON_CELL.get()));
        belt(t, p.south(), Direction.NORTH);
        var moonsteel = store(t, p.north());
        var empties = store(t, p.east());
        t.startSequence().thenExecuteAfter(170, () -> {
            t.assertValueEqual(empties.countItem(MOON_CELL.get()), 1, "铁板堆之后的满匣也能入机，先退一个空匣");
            t.assertTrue(moonsteel.countItem(MOON_STEEL.get()) > 0, "室内有实际生产");
            reopen(t, p);
        }).thenExecuteAfter(450, () -> {
            var body = t.getBlockEntity(p, ProcessBuffer.class);
            t.assertTrue(stock.isEmpty(), "铁板和满匣已送完");
            t.assertValueEqual(body.staged(CELL, CHARGED_MOON_CELL.get()), 0, "满匣不重复暂存");
            t.assertValueEqual(body.staged(FEED, IRON_PLATE.get()), 0, "八张铁板正好用完");
            t.assertValueEqual(moonsteel.countItem(MOON_STEEL.get()), 8, "黑暗室内，一满匣只得八张月光魔钢");
            t.assertValueEqual(empties.countItem(MOON_CELL.get()), 1, "重载后不多退空匣");
            t.assertTrue(t.getBlockEntity(p.south(), TransportBlockEntity.class).cargo().isEmpty(), "一格带无残留");
        }).thenSucceed();
    }

    /// Simulates loading a filter saved by an earlier version or another pack.
    private static void replaceSample(GameTestHelper t, BlockPos pos, String id) {
        var level = t.getLevel();
        var at = t.absolutePos(pos);
        var nbt = level.getBlockEntity(at).saveWithFullMetadata(level.registryAccess());
        nbt.putString("filter", id);
        var restored = BlockEntity.loadStatic(at, level.getBlockState(at), nbt, level.registryAccess());
        t.assertTrue(restored instanceof TransportBlockEntity, "读回带筛样的运输段");
        level.setBlockEntity(restored);
    }

    private static void blockedTrack(GameTestHelper t) {
        workshop(t);
        var c = CELL_POS;
        var raw = store(t, c.south());
        raw.setItem(0, new ItemStack(Items.COPPER_INGOT, 2));
        store(t, c.above()).setItem(0, new ItemStack(Items.AMETHYST_SHARD, 2));
        var residue = store(t, c.east());
        var output = store(t, c.north(2));
        var first = c.north();
        charge(t);
        t.setBlock(first.above(), Blocks.IRON_BLOCK);
        t.setBlock(first, BELT.get().defaultBlockState().setValue(TransportBlock.FACING, Direction.NORTH)
                .setValue(TransportBlock.SLOPE, TransportBlock.Slope.UP));
        t.startSequence().thenExecuteAfter(72, () -> {
            var sheet = (MachinePortsMenu) fitter(t).containerMenu;
            t.assertValueEqual(sheet.outletWait(PRODUCT), MachinePortsMenu.OutletWait.COVERED, "坡带上方被占，不是方向错误");
            t.assertValueEqual(water(t), 1_000, "坡口未通不耗水");
            t.setBlock(first.above(), Blocks.AIR);
            t.setBlock(first, SPLITTER.get().defaultBlockState().setValue(TransportBlock.FACING, Direction.NORTH));
            replaceSample(t, first, "veilmatics:missing_sample");
        }).thenExecuteAfter(78, () -> {
            var sheet = (MachinePortsMenu) fitter(t).containerMenu;
            t.assertValueEqual(sheet.outletWait(PRODUCT), MachinePortsMenu.OutletWait.BAD_SPLITTER, "遗失样品，分流器尚不能接货");
            t.assertTrue(residue.isEmpty() && output.isEmpty(), "不能先发出副产或多出成品");
            t.assertValueEqual(raw.countItem(Items.COPPER_INGOT), 2, "整批原料仍在");
            t.assertValueEqual(stored(t), 0, "锁定的分流器不透支电费");
            t.assertValueEqual(water(t), 1_000, "锁定的分流器不先耗水");
            belt(t, first, Direction.NORTH);
        }).thenExecuteAfter(210, () -> {
            t.assertValueEqual(output.countItem(ETCHED_CRYSTAL.get()), 2, "改为通畅首段后交付两片");
            t.assertValueEqual(residue.countItem(Items.COPPER_NUGGET), 2, "副产物和首件同步恢复");
            t.assertValueEqual(water(t), 500, "仅实际两批用水");
            t.assertValueEqual(stored(t), 24_000, "仅实际两批用电");
        }).thenSucceed();
    }

    private static void blockedChute(GameTestHelper t) {
        workshop(t);
        var c = CELL_POS;
        route(t, c, REAGENT, Direction.SOUTH);
        var raw = store(t, c.south());
        raw.setItem(0, new ItemStack(Items.COPPER_INGOT));
        raw.setItem(1, new ItemStack(Items.AMETHYST_SHARD));
        var residue = store(t, c.east());
        charge(t);
        route(t, c, MEDIUM, Direction.NORTH);
        route(t, c, PRODUCT, Direction.DOWN);
        var gate = c.below();
        t.setBlock(gate, CHUTE.get());
        replaceSample(t, gate, "minecraft:coal");
        var output = store(t, gate.below());
        t.startSequence().thenExecuteAfter(80, () -> {
            var sheet = (MachinePortsMenu) fitter(t).containerMenu;
            t.assertValueEqual(sheet.outletWait(PRODUCT), MachinePortsMenu.OutletWait.FILTER, "煤筛不收晶片");
            t.assertValueEqual(stored(t), 0, "筛样不符不预付");
            replaceSample(t, gate, "veilmatics:etched_crystal");
            t.setBlock(gate.north(), Blocks.REDSTONE_BLOCK);
        }).thenExecuteAfter(80, () -> {
            var sheet = (MachinePortsMenu) fitter(t).containerMenu;
            t.assertValueEqual(sheet.outletWait(PRODUCT), MachinePortsMenu.OutletWait.LOCKED, "样品已纠正，滑道还被红石锁定");
            t.assertTrue(output.isEmpty() && residue.isEmpty(), "受阻不提前交另一件");
            t.assertValueEqual(water(t), 1_000, "锁道不欠水");
            t.assertValueEqual(raw.countItem(Items.COPPER_INGOT), 1, "解锁前不丢原料");
            t.setBlock(gate.north(), Blocks.AIR);
        }).thenExecuteAfter(157, () -> {
            t.assertValueEqual(output.countItem(ETCHED_CRYSTAL.get()), 1, "补对筛样再开门，晶片下落");
            t.assertValueEqual(residue.countItem(Items.COPPER_NUGGET), 1, "副产恰好一件");
            t.assertValueEqual(water(t), 750, "实耗一批水");
            t.assertValueEqual(stored(t), 28_000, "实耗一批电");
        }).thenSucceed();
    }

    private static void partialRewire(GameTestHelper t) {
        var a = CELL_POS;
        t.setBlock(a, ARCANE_ASSEMBLER.get().defaultBlockState().setValue(ElectricWorkshopBlock.ASSEMBLY_RECIPE, 4));
        route(t, a, BYPRODUCT, Direction.DOWN);
        store(t, a.south()).setItem(0, new ItemStack(MOON_STEEL.get(), 4));
        var aux = store(t, a.above());
        aux.setItem(0, new ItemStack(MOON_DRIVE.get()));
        aux.setItem(1, new ItemStack(ETCHED_CRYSTAL.get(), 4));
        store(t, a.west()).setItem(0, new ItemStack(CHARGED_MOON_CELL.get()));
        var spent = store(t, a.below());
        belt(t, a.north(), Direction.NORTH);
        var stop = store(t, a.north(2));
        for (int i = 0; i < stop.getContainerSize(); ++i) stop.setItem(i, new ItemStack(Items.STONE, 64));
        var item = ARCANE_CHIP.get();
        int capacity = item.getDefaultInstance().getMaxStackSize();
        t.startSequence().thenExecuteAfter(160, () -> {
            t.assertValueEqual(cargo(t, a.north(), item), 1, "首粒在原线路");
            t.assertValueEqual(t.getBlockEntity(a, ProcessBuffer.class).staged(PRODUCT, item), 3, "尚有三粒");
            route(t, a, PRODUCT, Direction.EAST);
        }).thenExecuteAfter(40, () -> {
            var view = (MachinePortsMenu) fitter(t).containerMenu;
            t.assertValueEqual(view.outletWait(PRODUCT), MachinePortsMenu.OutletWait.MISSING, "移到空面");
            t.setBlock(a.east(), Blocks.STONE);
        }).thenExecuteAfter(40, () -> {
            var view = (MachinePortsMenu) fitter(t).containerMenu;
            t.assertValueEqual(view.outletWait(PRODUCT), MachinePortsMenu.OutletWait.INCOMPATIBLE, "石墙不是仓库");
            var store = store(t, a.east());
            for (int i = 0; i < store.getContainerSize(); ++i) store.setItem(i, new ItemStack(Items.STONE, 64));
            store.setItem(0, new ItemStack(item, capacity - 1));
        }).thenExecuteAfter(50, () -> {
            var view = (MachinePortsMenu) fitter(t).containerMenu;
            t.assertValueEqual(view.outletWait(PRODUCT), MachinePortsMenu.OutletWait.FULL, "新仓仅能容纳一粒");
            t.assertValueEqual(view.staged(PRODUCT, 0).getCount(), 2, "另两粒保留在机内");
            t.assertValueEqual(t.getBlockEntity(a.east(), BarrelBlockEntity.class).countItem(item), capacity, "无溢出");
            reopen(t, a);
            t.getBlockEntity(a.east(), BarrelBlockEntity.class).setItem(1, ItemStack.EMPTY);
            stop.clearContent();
        }).thenExecuteAfter(100, () -> {
            var view = (MachinePortsMenu) fitter(t).containerMenu;
            t.assertValueEqual(view.outletWait(PRODUCT), MachinePortsMenu.OutletWait.QUEUED, "结清不再显示满载");
            t.assertTrue(view.staged(PRODUCT, 0).isEmpty(), "机内已清空");
            t.assertValueEqual(stop.countItem(item), 1, "原在途一粒仍归旧仓");
            t.assertValueEqual(t.getBlockEntity(a.east(), BarrelBlockEntity.class).countItem(item) - capacity + 1, 3, "另三粒新仓签收");
            t.assertValueEqual(spent.countItem(MOON_CELL.get()), 1, "未重复结算");
            t.assertItemEntityNotPresent(item);
        }).thenSucceed();
    }

    private static void stockCapacity(GameTestHelper t) {
        workshop(t);
        var c = CELL_POS;
        var raw = store(t, c.south());
        raw.setItem(0, new ItemStack(Items.COPPER_INGOT, 1));
        store(t, c.above()).setItem(0, new ItemStack(Items.AMETHYST_SHARD, 1));
        var receiver = store(t, c.north());
        var residue = store(t, c.east());
        for (int i = 0; i < residue.getContainerSize(); ++i) residue.setItem(i, new ItemStack(Items.STONE, 64));
        charge(t);
        t.startSequence().thenExecuteAfter(100, () -> {
            var view = (MachinePortsMenu) fitter(t).containerMenu;
            t.assertValueEqual(view.outletWait(PRODUCT), MachinePortsMenu.OutletWait.QUEUED, "晶片有仓");
            t.assertValueEqual(view.outletWait(BYPRODUCT), MachinePortsMenu.OutletWait.FULL, "铜粒仓满载");
            t.assertValueEqual(raw.countItem(Items.COPPER_INGOT), 1, "无处存放铜粒时不取铜");
            t.assertValueEqual(stored(t), 0, "副产仓满不点炉");
            t.assertValueEqual(water(t), 1_000, "副产仓满不耗水");
            residue.setItem(0, ItemStack.EMPTY);
        }).thenExecuteAfter(120, () -> {
            t.assertValueEqual(receiver.countItem(ETCHED_CRYSTAL.get()), 1, "腾空后制片");
            t.assertValueEqual(residue.countItem(Items.COPPER_NUGGET), 1, "腾空后交铜粒");
            t.assertValueEqual(stored(t), 28_000, "只计一次用电");
            t.assertValueEqual(water(t), 750, "只扣一次水");
        }).thenSucceed();
    }

    private static void partsFeed(GameTestHelper t) {
        // A batch of conveyor sections needs copper and steel in one
        // auxiliary socket even with every role on a different face.
        workshop(t);
        var c = CELL_POS;
        t.setBlock(c, ARCANE_ASSEMBLER.get().defaultBlockState().setValue(ElectricWorkshopBlock.ASSEMBLY_RECIPE, 8));
        var shafts = store(t, c.south());
        shafts.setItem(0, new ItemStack(SHAFT_ITEM.get(), 6));
        var bins = store(t, c.above(2));
        bins.setItem(0, new ItemStack(Items.COPPER_INGOT, 3));
        bins.setItem(12, new ItemStack(STEEL_PLATE.get(), 3));
        t.setBlock(c.above(), CHUTE.get());
        var goods = store(t, c.north());
        t.startSequence().thenExecuteAfter(370, () -> {
            t.assertValueEqual(goods.countItem(BELT_ITEM.get()), 24, "同一辅料口从两组料中交替取件");
            t.assertTrue(bins.isEmpty() && shafts.isEmpty(), "三副铜钢与六根轴全部投入");
            t.assertTrue(t.getBlockEntity(c.above(), TransportBlockEntity.class).cargo().isEmpty(), "料斗未留货");
            t.assertValueEqual(stored(t), 20_000, "三次装配");
        }).thenSucceed();
    }

    private static void partsSpare(GameTestHelper t) {
        var a = CELL_POS;
        t.setBlock(a, ARCANE_ASSEMBLER.get().defaultBlockState().setValue(ElectricWorkshopBlock.ASSEMBLY_RECIPE, 4));
        var cells = store(t, a.west());
        cells.setItem(0, new ItemStack(CHARGED_MOON_CELL.get(), 2));
        store(t, a.south()).setItem(0, new ItemStack(MOON_STEEL.get(), 8));
        var bins = store(t, a.above(2));
        bins.setItem(0, new ItemStack(MOON_DRIVE.get(), 2));
        bins.setItem(12, new ItemStack(ETCHED_CRYSTAL.get(), 8));
        t.setBlock(a.above(), CHUTE.get());
        var chips = store(t, a.north());
        var spent = store(t, a.east());
        t.startSequence().thenExecuteAfter(380, () -> {
            t.assertValueEqual(chips.countItem(ARCANE_CHIP.get()), 8, "备用驱动器没有卡住两批晶片");
            t.assertValueEqual(spent.countItem(MOON_CELL.get()), 2, "原位退空匣");
            t.assertValueEqual(bins.countItem(MOON_DRIVE.get()), 1, "备用驱动器仍在仓里");
            t.assertValueEqual(t.getBlockEntity(a, ProcessBuffer.class).staged(REAGENT, MOON_DRIVE.get()), 1, "一只继续服役");
            t.assertTrue(t.getBlockEntity(a.above(), TransportBlockEntity.class).cargo().isEmpty(), "没有重复模具等待交付");
        }).thenSucceed();
    }
}
