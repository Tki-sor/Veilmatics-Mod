package io.github.tki_sor.veilmatics.gametest;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.EnergyBuffer;
import io.github.tki_sor.veilmatics.server.MachinePorts;
import io.github.tki_sor.veilmatics.server.PoweredMineBlock;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.RiffleBlock;
import io.github.tki_sor.veilmatics.server.SteamGeneratorBlock;
import io.github.tki_sor.veilmatics.server.SwageBlock;
import io.github.tki_sor.veilmatics.server.TransportBlock;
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
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/// A stopped outlet may not debit either pocket. A shared nine-piece
/// reservation must be exact through a barrel, conveyor and sluice.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class SwageGameTests {
    private static final Identifier MIXED = id("swage_belt"), BLOCK = id("swage_blocked");
    private static final Identifier FORM = id("swage_optional_dies");
    private static final Identifier CHAIN = id("swage_wash_house");
    private static final BlockPos CELL = new BlockPos(6, 3, 6);
    private static final BlockPos BOILER = CELL.below().west(2);
    private SwageGameTests() {}

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, path);
    }

    @SubscribeEvent public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, r -> {
            r.register(MIXED, SwageGameTests::mixed);
            r.register(BLOCK, SwageGameTests::pause);
            r.register(FORM, SwageGameTests::form);
            r.register(CHAIN, SwageGameTests::chain);
        });
    }

    @SubscribeEvent public static void tests(RegisterGameTestsEvent event) {
        var group = event.registerEnvironment(MIXED);
        for (var id : List.of(MIXED, BLOCK, CHAIN, FORM)) {
            var data = new TestData<>(group, id("workshop_test"), 695, 0, true);
            event.registerTest(id, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, id), data));
        }
    }

    private static void drive(GameTestHelper t, BlockPos mill) {
        t.setBlock(BOILER, STEAM_GENERATOR.get().defaultBlockState()
                .setValue(SteamGeneratorBlock.FACING, Direction.EAST).setValue(SteamGeneratorBlock.CHARGE, 7));
        t.setBlock(BOILER.east(), POWER_CABLE.get());
        t.setBlock(CELL.below(), POWER_CABLE.get());
        t.setBlock(mill, SWAGE_MILL.get().defaultBlockState().setValue(SwageBlock.FACING, Direction.NORTH));
    }

    private static BarrelBlockEntity store(GameTestHelper t, BlockPos p) {
        t.setBlock(p, Blocks.BARREL);
        return t.getBlockEntity(p, BarrelBlockEntity.class);
    }

    private static void feed(GameTestHelper t, int amount) {
        var socket = t.getLevel().getCapability(Capabilities.Fluid.BLOCK, t.absolutePos(CELL), Direction.WEST);
        t.assertTrue(socket != null, "水口真实连接");
        try (var tx = Transaction.openRoot()) {
            t.assertValueEqual(socket.insert(0, FluidResource.of(Fluids.WATER), amount, tx), amount, "水入机内");
            tx.commit();
        }
    }

    private static void debit(GameTestHelper t, BlockPos mill, int count, int ore) {
        int source = EnergyBuffer.storedJ(t.getLevel(), t.absolutePos(BOILER), t.getBlockState(BOILER));
        long held = t.getBlockEntity(mill, ProcessBuffer.class).joules();
        t.assertValueEqual(source + held + count * SwageBlock.WORK_J + ore * RiffleBlock.WORK_J, 28_000L,
                "只对已交付的矿粒与锭计费");
    }

    private static void pause(GameTestHelper t) {
        drive(t, CELL);
        var source = store(t, CELL.south());
        var iron = store(t, CELL.north());
        var copper = store(t, CELL.east());
        for (int i = 0; i < iron.getContainerSize(); i++) iron.setItem(i, new ItemStack(Items.STONE, 64));
        source.setItem(1, new ItemStack(Items.IRON_NUGGET, 5));
        source.setItem(2, new ItemStack(Items.COPPER_NUGGET, 18));
        source.setItem(3, new ItemStack(Items.IRON_NUGGET, 13));
        t.setBlock(CELL.above(), Blocks.REDSTONE_BLOCK);
        t.startSequence().thenExecuteAfter(22, () -> {
            debit(t, CELL, 0, 0);
            t.assertValueEqual(source.countItem(Items.COPPER_NUGGET), 18, "红石不预扣");
            t.setBlock(CELL.above(), Blocks.AIR);
        }).thenExecuteAfter(65, () -> {
            var unit = t.getBlockEntity(CELL, ProcessBuffer.class);
            t.assertTrue(unit.mode() == ProcessBuffer.JAMMED && unit.faultPort() == PRODUCT, "铁口堵塞");
            t.assertValueEqual(copper.countItem(Items.COPPER_INGOT), 2, "铜模独立走完");
            t.assertValueEqual(source.countItem(Items.IRON_NUGGET), 18, "铁盘未误扣");
            debit(t, CELL, 2, 0);
            var pos = t.absolutePos(CELL);
            var state = t.getBlockState(CELL);
            var port = MachinePorts.resolve(t.getLevel(), pos, state).with(PRODUCT, Direction.UP);
            t.assertTrue(port.write(t.getLevel(), pos, state), "改出上方");
            store(t, CELL.above());
        }).thenExecuteAfter(52, () -> {
            t.assertTrue(source.isEmpty(), "跨原料槽凑满两模");
            t.assertValueEqual(iron.countItem(Items.IRON_INGOT), 0, "堵口未投");
            t.assertValueEqual(t.getBlockEntity(CELL.above(), BarrelBlockEntity.class)
                    .countItem(Items.IRON_INGOT), 2, "新口续锭");
            debit(t, CELL, 4, 0);
        }).thenSucceed();
    }

    private static void mixed(GameTestHelper t) {
        drive(t, CELL);
        var source = store(t, CELL.south(2));
        var iron = store(t, CELL.north());
        var copper = store(t, CELL.east());
        t.setBlock(CELL.south(), BELT.get().defaultBlockState().setValue(TransportBlock.FACING, Direction.NORTH));
        source.setItem(0, new ItemStack(Items.IRON_NUGGET, 13));
        source.setItem(1, new ItemStack(Items.COPPER_NUGGET, 11));
        t.startSequence().thenExecuteAfter(550, () -> {
            var mill = t.getBlockEntity(CELL, ProcessBuffer.class);
            t.assertTrue(source.isEmpty(), "同线送完两种料");
            t.assertValueEqual(mill.recipe(), 24, "模内余铁四铜二");
            t.assertValueEqual(iron.countItem(Items.IRON_INGOT), 1, "单线铁锭");
            t.assertValueEqual(copper.countItem(Items.COPPER_INGOT), 1, "单线铜锭");
            debit(t, CELL, 2, 0);
        }).thenSucceed();
    }

    private static void form(GameTestHelper t) {
        var l=t.getLevel();
        var head=CELL.north(2);
        drive(t,head);
        t.setBlock(CELL.below().north(), POWER_CABLE.get()); t.setBlock(head.below(), POWER_CABLE.get());
        t.setBlock(CELL, RIFFLE_TABLE.get().defaultBlockState().setValue(RiffleBlock.FACING,Direction.NORTH)
                .setValue(PoweredMineBlock.SORTING_ROUTE,PoweredMineBlock.SortingRoute.IRON_FRONT));
        var site=t.absolutePos(CELL);var state=t.getBlockState(CELL);
        MachinePorts.resolve(l,site,state).with(BYPRODUCT,Direction.NORTH).write(l,site,state);
        var stock=store(t,CELL.south());var shared=store(t,CELL.north());
        var iron=store(t,head.north(2));var copper=store(t,head.east(3));
        var die=FORMING_DIE.get().defaultBlockState();
        t.setBlock(head.north(),die.setValue(io.github.tki_sor.veilmatics.server.FormingDieBlock.FACING,Direction.SOUTH));
        t.setBlock(head.east(),die.setValue(io.github.tki_sor.veilmatics.server.FormingDieBlock.FACING,Direction.EAST));
        t.setBlock(head.east(2),BELT.get().defaultBlockState().setValue(TransportBlock.FACING,Direction.EAST));
        stock.setItem(0,new ItemStack(Items.RAW_IRON,3));stock.setItem(1,new ItemStack(Items.RAW_COPPER,3));feed(t,1500);
        t.startSequence().thenWaitUntil(()->t.assertValueEqual(iron.countItem(IRON_BLANK.get()),2,"real pressed ore blanks"))
             .thenExecute(()->{
                 t.assertValueEqual(copper.countItem(COPPER_STRIP.get()),0,"unfitted tool did not publish");
                 t.setBlock(head.east(),die.setValue(io.github.tki_sor.veilmatics.server.FormingDieBlock.FACING,Direction.WEST));
             }).thenWaitUntil(()->t.assertValueEqual(copper.countItem(COPPER_STRIP.get()),2,"formed copper ended on a real belt"))
             .thenExecute(()->{
                 t.assertValueEqual(shared.countItem(Items.IRON_NUGGET),6,"unspent iron in input");
                 t.assertValueEqual(shared.countItem(Items.COPPER_NUGGET),6,"unspent copper in input");
                 t.assertValueEqual(EnergyBuffer.storedJ(l,t.absolutePos(BOILER),t.getBlockState(BOILER)),10000,"all six washes and four forms charged");
                 t.assertTrue(stock.isEmpty()&&t.getBlockEntity(CELL,ProcessBuffer.class).waterMb()==0,"six ores and 1500mB");
                 store(t,head.east());shared.setItem(20,new ItemStack(Items.COPPER_NUGGET,3));
             }).thenWaitUntil(()->t.assertValueEqual(t.getBlockEntity(head.east(),BarrelBlockEntity.class).countItem(Items.COPPER_INGOT),1,"restored ingot outlet without touching iron die"))
             .thenExecute(()->{t.assertValueEqual(EnergyBuffer.storedJ(l,t.absolutePos(BOILER),t.getBlockState(BOILER)),9500,"normal outlet charges 500J");
                 System.out.println("FORMING_DIES: 6 real ores/1500mB -> 2 copper strips off the belt and 2 iron blanks; detach copper tool -> 1 ordinary ingot/500J");}).thenSucceed();
    }

    private static void chain(GameTestHelper t) {
        var mill = CELL.north(2);
        drive(t, mill);
        t.setBlock(CELL.below().north(), POWER_CABLE.get());
        t.setBlock(mill.below(), POWER_CABLE.get());
        t.setBlock(CELL, RIFFLE_TABLE.get().defaultBlockState()
                .setValue(RiffleBlock.FACING, Direction.NORTH)
                .setValue(PoweredMineBlock.SORTING_ROUTE, PoweredMineBlock.SortingRoute.IRON_FRONT));
        var origin = store(t, CELL.south());
        var shared = store(t, CELL.north());
        var iron = store(t, mill.north());
        var copper = store(t, mill.east());
        var site = t.absolutePos(CELL);
        var state = t.getBlockState(CELL);
        t.assertTrue(MachinePorts.resolve(t.getLevel(), site, state).with(BYPRODUCT, Direction.NORTH)
                .write(t.getLevel(), site, state), "同一混合仓接两份产物");
        origin.setItem(0, new ItemStack(Items.RAW_COPPER, 3));
        origin.setItem(1, new ItemStack(Items.RAW_IRON, 3));
        feed(t, 1500);
        t.startSequence().thenExecuteAfter(478, () -> {
            t.assertTrue(origin.isEmpty(), "六块原矿已洗");
            t.assertValueEqual(t.getBlockEntity(CELL, ProcessBuffer.class).waterMb(), 0, "六槽洗水");
            t.assertValueEqual(iron.countItem(Items.IRON_INGOT), 2, "两锭铁");
            t.assertValueEqual(copper.countItem(Items.COPPER_INGOT), 2, "两锭铜");
            t.assertValueEqual(shared.countItem(Items.IRON_NUGGET), 6, "六粒铁尾");
            t.assertValueEqual(shared.countItem(Items.COPPER_NUGGET), 6, "六粒铜尾");
            debit(t, mill, 4, 6);
        }).thenSucceed();
    }
}
