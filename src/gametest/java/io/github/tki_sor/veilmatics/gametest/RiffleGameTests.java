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
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/// Every sample is real ore in a container. A paid tray reload must not
/// re-reserve either a nugget or a drop of the previous stroke.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class RiffleGameTests {
    private static final Identifier MIXED = id("riffle_mixed_belts"), BLOCK = id("riffle_stalled_water");
    private static final BlockPos CELL = new BlockPos(6, 3, 6);
    private static final BlockPos BOILER = CELL.below().west(2);
    private RiffleGameTests() {}

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, path);
    }

    @SubscribeEvent public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, r -> {
            r.register(MIXED, RiffleGameTests::mixed);
            r.register(BLOCK, RiffleGameTests::pause);
        });
    }

    @SubscribeEvent public static void tests(RegisterGameTestsEvent event) {
        var group = event.registerEnvironment(MIXED);
        for (var id : List.of(MIXED, BLOCK)) {
            var data = new TestData<>(group, id("workshop_test"), 560, 0, true);
            event.registerTest(id, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, id), data));
        }
    }

    private static void set(GameTestHelper t, PoweredMineBlock.SortingRoute route) {
        t.setBlock(BOILER, STEAM_GENERATOR.get().defaultBlockState()
                .setValue(SteamGeneratorBlock.FACING, Direction.EAST).setValue(SteamGeneratorBlock.CHARGE, 7));
        t.setBlock(BOILER.east(), POWER_CABLE.get());
        t.setBlock(CELL.below(), POWER_CABLE.get());
        t.setBlock(CELL, RIFFLE_TABLE.get().defaultBlockState()
                .setValue(RiffleBlock.FACING, Direction.NORTH).setValue(PoweredMineBlock.SORTING_ROUTE, route));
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
        t.assertValueEqual(source + bed.joules() + strokes * RiffleBlock.WORK_J, 28_000, "机网水轮分账");
        t.assertValueEqual(bed.waterMb(), water, "每次实际出货扣水");
    }

    private static void mixed(GameTestHelper t) {
        set(t, PoweredMineBlock.SortingRoute.IRON_FRONT);
        var origin = store(t, CELL.south(2));
        var iron = store(t, CELL.north(2));
        var copper = store(t, CELL.east(2));
        belt(t, Direction.SOUTH, Direction.NORTH);
        belt(t, Direction.NORTH, Direction.NORTH);
        belt(t, Direction.EAST, Direction.EAST);
        origin.setItem(0, new ItemStack(Items.RAW_COPPER));
        origin.setItem(1, new ItemStack(Items.RAW_IRON));
        origin.setItem(2, new ItemStack(Items.RAW_COPPER));
        feed(t, 1000);
        t.startSequence().thenExecuteAfter(500, () -> {
            t.assertTrue(origin.isEmpty(), "混合原矿全部送入");
            t.assertValueEqual(iron.countItem(Items.IRON_NUGGET), 10, "两份伴生铁一份主铁");
            t.assertValueEqual(copper.countItem(Items.COPPER_NUGGET), 14, "一份伴生铜两份主铜");
            t.assertValueEqual(iron.countItem(Items.COPPER_NUGGET) + copper.countItem(Items.IRON_NUGGET), 0,
                    "换矿不串线");
            paid(t, 3, 250);
        }).thenSucceed();
    }

    private static void pause(GameTestHelper t) {
        set(t, PoweredMineBlock.SortingRoute.DEFAULT);
        var origin = store(t, CELL.south());
        var main = store(t, CELL.north());
        var old = store(t, CELL.east());
        for (int i = 0; i < old.getContainerSize(); i++) old.setItem(i, new ItemStack(Items.STONE, 64));
        origin.setItem(0, new ItemStack(Items.RAW_COPPER));
        feed(t, RiffleBlock.WASH_MB - 1);
        t.startSequence().thenExecuteAfter(43, () -> {
            var bed = t.getBlockEntity(CELL, ProcessBuffer.class);
            t.assertValueEqual(bed.mode(), ProcessBuffer.DRY, "欠一毫桶也不能启动");
            paid(t, 0, 249);
            feed(t, 1);
        }).thenExecuteAfter(40, () -> {
            var bed = t.getBlockEntity(CELL, ProcessBuffer.class);
            t.assertTrue(bed.mode() == ProcessBuffer.JAMMED && bed.faultPort() == BYPRODUCT, "副产堵仓");
            t.assertTrue(bed.joules() == 0 && main.isEmpty(), "堵仓不预扣");
            t.setBlock(CELL.above(), Blocks.REDSTONE_BLOCK);
            old.clearContent();
        }).thenExecuteAfter(22, () -> {
            paid(t, 0, 250);
            t.assertValueEqual(origin.countItem(Items.RAW_COPPER), 1, "停机不领矿");
            t.setBlock(CELL.above(), Blocks.AIR);
        }).thenExecuteAfter(20, () -> {
            var level = t.getLevel();
            var pos = t.absolutePos(CELL);
            var bed = t.getBlockEntity(CELL, ProcessBuffer.class);
            t.assertTrue(bed.joules() > 0 && bed.joules() < RiffleBlock.WORK_J, "中途断点");
            var saved = bed.saveWithFullMetadata(level.registryAccess());
            var state = level.getBlockState(pos);
            var restored = BlockEntity.loadStatic(pos, state, saved, level.registryAccess());
            t.assertTrue(restored instanceof ProcessBuffer, "保留摇床数据");
            level.setBlockEntity(restored);
            var port = MachinePorts.resolve(level, pos, state).with(BYPRODUCT, Direction.UP);
            t.assertTrue(port.write(level, pos, state), "副产改出顶仓");
            store(t, CELL.above());
        }).thenExecuteAfter(94, () -> {
            t.assertTrue(origin.isEmpty() && old.isEmpty(), "旧口无误投");
            t.assertValueEqual(main.countItem(Items.COPPER_NUGGET), 6, "主铜六粒");
            t.assertValueEqual(t.getBlockEntity(CELL.above(), BarrelBlockEntity.class).countItem(Items.IRON_NUGGET),
                    2, "副铁两粒");
            paid(t, 1, 0);
        }).thenSucceed();
    }
}
