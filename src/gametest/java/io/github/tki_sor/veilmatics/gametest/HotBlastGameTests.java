package io.github.tki_sor.veilmatics.gametest;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.EnergyBuffer;
import io.github.tki_sor.veilmatics.server.LoomPart;
import io.github.tki_sor.veilmatics.server.Conduits;
import io.github.tki_sor.veilmatics.server.BlastFoundryBlock;
import io.github.tki_sor.veilmatics.server.BlastSectionBlock;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.HotBlast;
import io.github.tki_sor.veilmatics.server.SteamGeneratorBlock;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import java.util.List;
import io.github.tki_sor.veilmatics.server.BlastStoveBlock;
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
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/// Real coal, water and metered electricity. No smelter result is fabricated by the test.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class HotBlastGameTests {
    private static final Identifier STACK = id("blast_charge"), BLOCK = id("blast_interlocks"), BELTS = id("blast_belts");
    private static final Identifier INDUCTION = id("blast_induction");
    private static final BlockPos CELL = new BlockPos(6, 1, 5);
    private static final BlockPos BOILER = CELL.below().west(2);
    private HotBlastGameTests() {}

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, path);
    }

    @SubscribeEvent public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, r -> {
            r.register(STACK, HotBlastGameTests::stack);
            r.register(BELTS, HotBlastGameTests::belts);
            r.register(BLOCK, HotBlastGameTests::pause);
            r.register(INDUCTION, HotBlastGameTests::induction);
        });
    }

    @SubscribeEvent public static void tests(RegisterGameTestsEvent event) {
        var group = event.registerEnvironment(STACK);
        for (var id : List.of(STACK, BLOCK, BELTS, INDUCTION)) {
            var data = new TestData<>(group, id("workshop_test"), 560, 0, true);
            event.registerTest(id, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, id), data));
        }
    }

    private static void set(GameTestHelper t, int courses, int sample, boolean low) {
        t.setBlock(BOILER, STEAM_GENERATOR.get().defaultBlockState()
                .setValue(SteamGeneratorBlock.FACING, Direction.EAST).setValue(SteamGeneratorBlock.CHARGE, 7));
        t.setBlock(BOILER.east(), POWER_CABLE.get());
        t.setBlock(CELL.below(), POWER_CABLE.get());
        t.setBlock(CELL, BLAST_FOUNDRY.get().defaultBlockState()
                .setValue(BlastFoundryBlock.FACING, Direction.NORTH)
                .setValue(BlastFoundryBlock.ORE, sample).setValue(BlastFoundryBlock.GENTLE, low));
        for (int i = 1; i <= courses; ++i) section(t, i);
    }

    private static void section(GameTestHelper t, int height) {
        var state = BLAST_SECTION.get().preview(t.getLevel(), t.absolutePos(CELL.above(height)));
        t.assertTrue(state != null && state.getValue(BlastSectionBlock.COURSE) == height, "连续炉节");
        t.setBlock(CELL.above(height), state);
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

    private static void belt(GameTestHelper t, Direction side, Direction walk) {
        t.setBlock(CELL.relative(side), BELT.get().defaultBlockState().setValue(TransportBlock.FACING, walk));
    }

    private static void paid(GameTestHelper t, int strokes, int water) {
        var level = t.getLevel();
        var bed = t.getBlockEntity(CELL, ProcessBuffer.class);
        int source = EnergyBuffer.storedJ(level, t.absolutePos(BOILER), t.getBlockState(BOILER));
        t.assertValueEqual(source + bed.joules() + strokes * HotBlast.WORK_J, 28_000, "高炉与供电端总能量守恒");
        t.assertValueEqual(bed.waterMb(), water, "每次实际出货扣水");
    }

    private static void stack(GameTestHelper t) {
        set(t, 1, 0, false);
        var cap = store(t, CELL.above(2));
        var bin = store(t, CELL.south());
        var fuel = store(t, CELL.east());
        var out = store(t, CELL.north());
        cap.setItem(0, new ItemStack(Items.RAW_COPPER));
        fuel.setItem(0, new ItemStack(Items.CHARCOAL, 2));
        feed(t, 2500);
        t.startSequence().thenExecuteAfter(54, () -> {
            t.assertTrue(cap.isEmpty() && fuel.countItem(Items.CHARCOAL) == 1, "上炉口重力给料，首次点火");
            t.assertValueEqual(out.countItem(Items.COPPER_INGOT), 1, "第一锭");
            paid(t, 1, 2375);
            var level = t.getLevel();
            var pos = t.absolutePos(CELL);
            var bed = t.getBlockEntity(CELL, ProcessBuffer.class);
            var saved = bed.saveWithFullMetadata(level.registryAccess());
            var restored = BlockEntity.loadStatic(pos, level.getBlockState(pos), saved, level.registryAccess());
            t.assertTrue(restored instanceof ProcessBuffer, "炉身存取");
            level.setBlockEntity(restored);
            t.setBlock(CELL.above(2), Blocks.AIR);
            section(t, 2);
            section(t, 3);
            t.assertTrue(!t.getBlockState(CELL.above()).getValue(BlastSectionBlock.CROWN), "顶环上移");
            t.assertTrue(BLAST_SECTION.get().preview(level, pos.above(4)) == null, "不能加第四段");
            bin.setItem(0, new ItemStack(Items.RAW_IRON, 7));
        }).thenExecuteAfter(88, () -> {
            t.assertValueEqual(out.countItem(Items.IRON_INGOT), 7, "升炉后余火只供七锭");
            t.assertValueEqual(fuel.countItem(Items.CHARCOAL), 1, "不提前点火");
            paid(t, 8, 1500);
            bin.setItem(0, new ItemStack(Items.RAW_IRON, 12));
        }).thenExecuteAfter(132, () -> {
            t.assertTrue(fuel.isEmpty() && bin.isEmpty(), "第二份木炭按三段结算");
            t.assertValueEqual(out.countItem(Items.IRON_INGOT), 19, "七锭加十二锭");
            paid(t, 20, 0);
        }).thenSucceed();
    }

    private static void induction(GameTestHelper t) {
        set(t, 2, 0, false);
        for (var side : List.of(Direction.WEST, Direction.EAST, Direction.NORTH)) {
            var p = CELL.above().relative(side);
            t.setBlock(p, BLAST_STOVE.get().preview(t.getLevel(), t.absolutePos(p), side));
        }
        for (var side : List.of(Direction.WEST, Direction.NORTH)) {
            var p = CELL.above(2).relative(side);
            t.setBlock(p, INDUCTION_COIL.get().preview(t.getLevel(), t.absolutePos(p), side));
        }
        var sideFeed = CELL.above(2).west(2);
        var upperBoiler = sideFeed.west();
        t.setBlock(CELL.below(), Blocks.AIR);
        t.setBlock(upperBoiler, STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING, Direction.EAST)
                .setValue(SteamGeneratorBlock.CHARGE,7));
        var wire = new LoomPart(1,LoomPart.Kind.CABLE,8,8,8,48,0,63,63,true);
        var pipe = new LoomPart(2,LoomPart.Kind.WATER,8,3,3,48,0,63,63,true);
        int controlEnds = LoomPart.bit(Direction.EAST) | LoomPart.bit(Direction.NORTH);
        var control = new LoomPart(3,LoomPart.Kind.SIGNAL,8,13,13,controlEnds,0,controlEnds,controlEnds,true);
        t.assertTrue(Conduits.set(t.getLevel(),t.absolutePos(sideFeed),List.of(wire,pipe,control),false),"炉套接并行水电控制线");
        var inlet = store(t, CELL.south());
        var fire = store(t, CELL.east());
        var output = store(t, CELL.north());
        inlet.setItem(0, new ItemStack(CRUSHED_IRON.get(), 4));
        var tap = t.getLevel().getCapability(Capabilities.Fluid.BLOCK,t.absolutePos(sideFeed),Direction.WEST);
        var jacketPos = CELL.above(2).west();
        var jacket = t.getLevel().getCapability(Capabilities.Fluid.BLOCK,t.absolutePos(jacketPos),Direction.WEST);
        t.assertTrue(tap != null && jacket != null,"同格上层水套实际水口");
        var water = FluidResource.of(Fluids.WATER);
        var f = t.absolutePos(CELL);
        var body = t.getBlockState(CELL);
        var ports = io.github.tki_sor.veilmatics.server.MachinePorts.resolve(t.getLevel(),f,body);
        t.assertTrue(ports.with(WATER,Direction.NORTH).write(t.getLevel(),f,body),"移动炉座冷却口");
        try (var tx = Transaction.openRoot()) {
            t.assertValueEqual(jacket.insert(0,water,125,tx),0,"原方位炉套不能继续进水");
            t.assertValueEqual(tap.insert(0,water,125,tx),0,"同格水管遵循冷却口分配");
            tx.commit();
        }
        t.assertTrue(ports.write(t.getLevel(),f,body),"恢复冷却口");
        try (var tx = Transaction.openRoot()) {
            t.assertValueEqual(tap.insert(0,water,125,tx),125,"同格水路试注");
        }
        t.assertValueEqual(t.getBlockEntity(CELL,ProcessBuffer.class).waterMb(),0,"回滚不存水");
        try (var tx = Transaction.openRoot()) {
            t.assertValueEqual(tap.insert(0,FluidResource.of(Fluids.LAVA),1,tx),0,"冷却水路拒绝熔岩");
            t.assertValueEqual(tap.insert(0,water,750,tx),750,"同格水管经高层炉套填入炉底");
            t.assertValueEqual(jacket.extract(0,water,1,tx),0,"进水套不能反抽");
            tx.commit();
        }
        t.setBlock(sideFeed.north(),Blocks.REDSTONE_BLOCK);
        int[] stored = new int[2];
        t.startSequence().thenExecuteAfter(26, () -> {
            var unit = t.getBlockEntity(CELL,ProcessBuffer.class);
            t.assertValueEqual(unit.mode(),ProcessBuffer.PAUSED,"独立控制线通过炉套暂停炉底");
            t.assertValueEqual(unit.joules(),0,"控制保持不耗电");
            t.assertValueEqual(unit.waterMb(),750,"控制保持不耗冷却液");
            t.assertValueEqual(inlet.countItem(CRUSHED_IRON.get()),4,"控制保持保留原料");
            t.setBlock(sideFeed.north(), Blocks.AIR);
        }).thenWaitUntil(() -> {
            var bodyNow = t.getBlockEntity(CELL,ProcessBuffer.class);
            t.assertTrue(bodyNow.joules() > 0 && bodyNow.joules() < 8_280,"暂停前已有实际预付电");
        }).thenExecute(() -> {
            stored[0] = t.getBlockEntity(CELL,ProcessBuffer.class).joules();
            stored[1] = EnergyBuffer.storedJ(t.getLevel(),t.absolutePos(upperBoiler),t.getBlockState(upperBoiler));
            t.setBlock(sideFeed.north(),Blocks.REDSTONE_BLOCK);
        }).thenExecuteAfter(40,() -> {
            var bodyNow = t.getBlockEntity(CELL,ProcessBuffer.class);
            t.assertValueEqual(bodyNow.mode(),ProcessBuffer.PAUSED,"三线炉套批次中暂停");
            t.assertValueEqual(bodyNow.joules(),stored[0],"已付电未丢失或重复计入");
            t.assertValueEqual(EnergyBuffer.storedJ(t.getLevel(),t.absolutePos(upperBoiler),t.getBlockState(upperBoiler)),stored[1],"停机不向电源继续取电");
            t.assertValueEqual(bodyNow.waterMb(),750,"结算前继续保有冷却水");
            t.assertValueEqual(inlet.countItem(CRUSHED_IRON.get()),4,"批次中断没有吞矿砂");
            t.assertTrue(output.isEmpty(),"停机未提前交付");
            t.assertTrue((bodyNow.recipe() & HotBlast.CRUSHED) != 0,"暂停期间保留实际炉料类型");
            var jacketState=t.getBlockState(jacketPos);
            var reading=((BlastStoveBlock)jacketState.getBlock()).readStatus(t.getLevel(),t.absolutePos(jacketPos),jacketState);
            var expected=net.minecraft.network.chat.Component.translatable(BlastFoundryBlock.KEY + "hold_jacket",2,
                    net.minecraft.network.chat.Component.translatable("machine_ports.veilmatics.world.west"),
                    io.github.tki_sor.veilmatics.simulation.EngineeringUnits.energy(stored[0]));
            t.assertTrue(reading.equals(expected),"真实炉套指出接收停机信号的二层西口和已付热量");
            System.out.println("INDUCTION_MID_PAUSE: paid="+stored[0]+" J, source="+stored[1]+" J unchanged for 40 ticks, ore=4 water=750mB output=0");
            t.setBlock(sideFeed.north(), Blocks.AIR);
        }).thenExecuteAfter(68, () -> {
            var bed = t.getBlockEntity(CELL, ProcessBuffer.class);
            t.assertValueEqual(output.countItem(Items.IRON_INGOT), 5, "感应补热炼四份铁矿砂");
            t.assertTrue(fire.isEmpty() && inlet.isEmpty(), "铁矿不需要燃料");
            t.assertValueEqual(bed.waterMb(), 500, "四份矿砂只需一炉冷却水");
            int supply = EnergyBuffer.storedJ(t.getLevel(), t.absolutePos(BOILER), t.getBlockState(BOILER));
            t.assertValueEqual(supply, 28_000, "底座电源未接通");
            var reading = io.github.tki_sor.veilmatics.server.PowerCableBlock.inspect(t.getLevel(),t.absolutePos(CELL));
            t.assertTrue(reading != null && t.absolutePos(upperBoiler).equals(reading.sourcePos()), "炉座电表追到高层真实电源");
            int upper = EnergyBuffer.storedJ(t.getLevel(),t.absolutePos(upperBoiler),t.getBlockState(upperBoiler));
            t.assertValueEqual(upper + bed.joules(), 28_000 - 8_280, "高层炉套经共格线实际补热");
            inlet.setItem(0, new ItemStack(IRON_PLATE.get(), 4));
        }).thenExecuteAfter(48, () -> {
            t.assertValueEqual(inlet.countItem(IRON_PLATE.get()), 4, "电热不能代替钢中的碳");
            t.assertValueEqual(output.countItem(STEEL_PLATE.get()), 0, "不凭空炼钢");
            fire.setItem(0, new ItemStack(Items.CHARCOAL));
            t.assertTrue(Conduits.set(t.getLevel(),t.absolutePos(sideFeed),List.of(pipe,control),false),"只拔电缆");
        }).thenExecuteAfter(36, () -> {
            t.assertValueEqual(t.getBlockEntity(CELL,ProcessBuffer.class).joules(),0,"拔掉唯一带电炉套后停机");
            t.assertValueEqual(inlet.countItem(IRON_PLATE.get()),4,"断电未扣原料");
            t.assertTrue(Conduits.at(t.getLevel(),t.absolutePos(sideFeed)).equals(List.of(pipe,control)),"同管廊水管和控制线仍在");
            t.setBlock(CELL.below(),POWER_CABLE.get());
        }).thenExecuteAfter(113, () -> {
            t.assertTrue(inlet.isEmpty() && fire.isEmpty(), "铁板和一份木炭完成渗碳");
            t.assertValueEqual(output.countItem(STEEL_PLATE.get()), 4, "输出四块钢板");
            var bed = t.getBlockEntity(CELL, ProcessBuffer.class);
            int supply = EnergyBuffer.storedJ(t.getLevel(), t.absolutePos(BOILER), t.getBlockState(BOILER));
            int upper = EnergyBuffer.storedJ(t.getLevel(),t.absolutePos(upperBoiler),t.getBlockState(upperBoiler));
            t.assertValueEqual(supply + upper + bed.joules(), 56_000 - 8_280 - 7_200, "两个实体端口总能量守恒");
            t.assertValueEqual(bed.waterMb(), 0, "两炉用水守恒");
            t.setBlock(jacketPos,Blocks.AIR);
            try (var tx = Transaction.openRoot()) {
                t.assertValueEqual(jacket.insert(0,water,100,tx),0,"拆除后旧水套句柄不能继续进水");
                t.assertValueEqual(tap.insert(0,water,100,tx),0,"原水管不再向已拆除炉套注水");
                tx.commit();
            }
        }).thenSucceed();
    }

    private static void pause(GameTestHelper t) {
        set(t, 0, 2, true);
        var inlet = store(t, CELL.south());
        var coal = store(t, CELL.east());
        var out = store(t, CELL.north());
        for (int i = 0; i < out.getContainerSize(); ++i) out.setItem(i, new ItemStack(Items.STONE, 64));
        inlet.setItem(0, new ItemStack(Items.RAW_IRON));
        inlet.setItem(1, new ItemStack(Items.RAW_COPPER));
        coal.setItem(0, new ItemStack(Items.COAL));
        feed(t, 124);
        t.startSequence().thenExecuteAfter(23, () -> {
            t.assertValueEqual(t.getBlockEntity(CELL, ProcessBuffer.class).mode(), ProcessBuffer.IDLE, "缺蓄热节");
            section(t, 1);
            section(t, 2);
            section(t, 3);
        }).thenExecuteAfter(20, () -> {
            var bed = t.getBlockEntity(CELL, ProcessBuffer.class);
            t.assertTrue(bed.mode() == ProcessBuffer.DRY && bed.faultPort() == WATER, "少一毫桶不能工作");
            feed(t, 1);
        }).thenExecuteAfter(20, () -> {
            var bed = t.getBlockEntity(CELL, ProcessBuffer.class);
            t.assertTrue(bed.mode() == ProcessBuffer.JAMMED && bed.faultPort() == PRODUCT, "成品口堵塞");
            t.assertTrue(bed.joules() == 0 && !coal.isEmpty(), "未点火也未扣电");
            t.setBlock(CELL.west(), Blocks.REDSTONE_BLOCK);
            out.clearContent();
        }).thenExecuteAfter(20, () -> {
            paid(t, 0, 125);
            t.assertTrue(t.getBlockEntity(CELL, ProcessBuffer.class).mode() == ProcessBuffer.PAUSED, "红石停机");
            t.setBlock(CELL.west(), Blocks.AIR);
        }).thenExecuteAfter(20, () -> {
            var bed = t.getBlockEntity(CELL, ProcessBuffer.class);
            t.assertTrue(bed.joules() > 0 && bed.joules() < HotBlast.WORK_J && out.isEmpty(), "低功率挡逐步蓄电");
            t.assertTrue(!coal.isEmpty(), "电能不足不预扣燃料");
            paid(t, 0, 125);
        }).thenExecuteAfter(46, () -> {
            t.assertTrue(coal.isEmpty() && inlet.countItem(Items.RAW_IRON) == 1, "保留异种矿");
            t.assertValueEqual(out.countItem(Items.COPPER_INGOT), 1, "选矿后自动复工");
            paid(t, 1, 0);
        }).thenSucceed();
    }

    private static void belts(GameTestHelper t) {
        set(t, 2, 1, false);
        var bin = store(t, CELL.south(2));
        var coal = store(t, CELL.east(2));
        var out = store(t, CELL.north(2));
        belt(t, Direction.SOUTH, Direction.NORTH);
        belt(t, Direction.EAST, Direction.WEST);
        belt(t, Direction.NORTH, Direction.NORTH);
        bin.setItem(0, new ItemStack(Items.RAW_IRON, 10));
        coal.setItem(0, new ItemStack(Items.COAL));
        feed(t, 1250);
        t.startSequence().thenExecuteAfter(390, () -> {
            t.assertTrue(coal.isEmpty() && bin.isEmpty(), "独立燃料与进矿带");
            t.assertValueEqual(out.countItem(Items.IRON_INGOT), 10, "二层一煤炼十锭");
            paid(t, 10, 0);
        }).thenSucceed();
    }
}
