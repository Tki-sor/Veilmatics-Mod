package io.github.tki_sor.veilmatics.gametest;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.WorkshopMeter;
import io.github.tki_sor.veilmatics.server.AlloyFurnaceBlock;
import io.github.tki_sor.veilmatics.server.EnergyBuffer;
import io.github.tki_sor.veilmatics.server.PowerCircuit;
import io.github.tki_sor.veilmatics.server.SteamGeneratorBlock;
import io.github.tki_sor.veilmatics.simulation.Electrical;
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
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Real induction load, real feeder and the actual water/fuel transactions.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class InductionGameTest {
    private static final BlockPos UNIT = new BlockPos(5, 2, 5);
    private static final BlockPos SOURCE = UNIT.west(2);
    private static final Identifier LINE = id("induction_line");
    private static final Identifier HOLD = id("induction_breaker");
    private static final Identifier BACKUP = id("induction_backup");

    private InductionGameTest() {}

    private static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, name);
    }

    @SubscribeEvent public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            registry.register(LINE, InductionGameTest::line);
            registry.register(HOLD, InductionGameTest::breaker);
            registry.register(BACKUP, InductionGameTest::backup);
        });
    }

    @SubscribeEvent public static void registerTests(RegisterGameTestsEvent event) {
        var group = event.registerEnvironment(LINE);
        for (var id : List.of(LINE, HOLD, BACKUP)) {
            var data = new TestData<>(group, id("workshop_test"), 320, 0, true);
            event.registerTest(id, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, id), data));
        }
    }

    private record Plant(BarrelBlockEntity inlet, BarrelBlockEntity outlet,
                         BarrelBlockEntity coil, BarrelBlockEntity bath) {}

    private static BarrelBlockEntity box(GameTestHelper t, BlockPos pos) {
        t.setBlock(pos, Blocks.BARREL);
        return t.getBlockEntity(pos, BarrelBlockEntity.class);
    }

    private static Plant build(GameTestHelper t, int plates, boolean backup) {
        var plant = new Plant(box(t, UNIT.south()), box(t, UNIT.north()), box(t, UNIT.above()), box(t, UNIT.below()));
        plant.inlet.setItem(0, new ItemStack(IRON_PLATE.get(), plates));
        plant.coil.setItem(0, new ItemStack(ARCANE_CHIP.get()));
        plant.coil.setItem(1, new ItemStack(Items.COAL));
        plant.bath.setItem(0, new ItemStack(ARCANE_CHIP.get()));
        var state = ALLOY_FURNACE.get().defaultBlockState();
        if (backup) {
            var standby = (BooleanProperty) state.getBlock().getStateDefinition().getProperty("backup_fuel");
            state = state.setValue(standby, true);
        }
        t.setBlock(UNIT, state);
        t.setBlock(SOURCE, STEAM_GENERATOR.get().defaultBlockState()
                .setValue(SteamGeneratorBlock.FACING, Direction.EAST).setValue(SteamGeneratorBlock.CHARGE, 3));
        t.setBlock(UNIT.west(), POWER_CABLE.get());
        return plant;
    }

    private static void ledger(GameTestHelper t, int work, int electricPlates) {
        int stock = EnergyBuffer.storedJ(t.getLevel(), t.absolutePos(UNIT), t.getBlockState(UNIT));
        int source = EnergyBuffer.storedJ(t.getLevel(), t.absolutePos(SOURCE), t.getBlockState(SOURCE));
        t.assertValueEqual(stock, work, "在炉电功");
        t.assertValueEqual(stock + source + electricPlates * Electrical.HEATING_J,
                3 * Electrical.STORAGE_STEP_J, "未消耗余电 + 炉中功 + 成品电耗守恒");
    }

    private static void meter(GameTestHelper test, int watts, int items) {
        var row = WorkshopMeter.read(test.getLevel(), test.absolutePos(UNIT));
        test.assertValueEqual(row.itemId(), Item.getId(STEEL_PLATE.get()), "感应加热的成品");
        test.assertValueEqual(row.watts(), watts, "只读最近一次电路实付，不以炉内余功估算");
        test.assertValueEqual(row.items(), items, "只记完成交付的钢板");
    }

    private static void line(GameTestHelper t) {
        var m = build(t, 2, false);
        t.startSequence().thenExecuteAfter(13, () -> {
            ledger(t, 500, 0);
            meter(t, 1_000, 0);
            t.assertValueEqual(PowerCircuit.actualW(t.getLevel(), t.absolutePos(UNIT)), 1_000, "风冷负荷");
            t.assertValueEqual(m.inlet.countItem(IRON_PLATE.get()), 1, "开工只接收一张铁板");
        }).thenExecuteAfter(60, () -> {
            ledger(t, 3_500, 0);
            t.assertValueEqual(m.outlet.countItem(STEEL_PLATE.get()), 0, "风冷未到四秒");
        }).thenExecuteAfter(10, () -> {
            ledger(t, 0, 1);
            t.assertValueEqual(m.outlet.countItem(STEEL_PLATE.get()), 1, "风冷四秒一张");
            m.bath.setItem(1, new ItemStack(Items.WATER_BUCKET));
        }).thenExecuteAfter(30, () -> {
            ledger(t, 3_000, 1);
            meter(t, 2_000, 1);
            t.assertValueEqual(PowerCircuit.actualW(t.getLevel(), t.absolutePos(UNIT)), 2_000, "浸淬负荷");
            t.assertValueEqual(m.bath.countItem(Items.WATER_BUCKET), 1, "交付前不扣水");
        }).thenExecuteAfter(10, () -> {
            ledger(t, 0, 2);
            meter(t, 2_000, 2);
            t.assertValueEqual(m.outlet.countItem(STEEL_PLATE.get()), 2, "浸淬两秒一张");
            t.assertValueEqual(m.bath.countItem(Items.BUCKET), 1, "退空桶");
            t.assertValueEqual(m.coil.countItem(ARCANE_CHIP.get()), 1, "保留线圈");
            t.assertValueEqual(m.coil.countItem(Items.COAL), 1, "电热不烧煤");
        }).thenSucceed();
    }

    private static void breaker(GameTestHelper t) {
        var m = build(t, 1, false);
        t.startSequence().thenExecuteAfter(33, () -> {
            ledger(t, 1_500, 0);
            t.setBlock(UNIT.west(), Blocks.AIR);
            m.bath.setItem(1, new ItemStack(Items.WATER_BUCKET));
        }).thenExecuteAfter(30, () -> {
            ledger(t, 1_500, 0);
            t.assertBlockProperty(UNIT, AlloyFurnaceBlock.PROGRESS, 3);
            meter(t, 0, 0);
            t.assertValueEqual(m.coil.countItem(Items.COAL), 1, "默认关闭备用");
            t.setBlock(UNIT.west(), POWER_CABLE.get());
            for (int i = 0; i < m.outlet.getContainerSize(); i++) m.outlet.setItem(i, new ItemStack(Items.STONE, 64));
        }).thenExecuteAfter(20, () -> {
            ledger(t, 1_500, 0);
            t.assertValueEqual(m.bath.countItem(Items.WATER_BUCKET), 1, "堵料保留水");
            m.outlet.setItem(0, ItemStack.EMPTY);
        }).thenExecuteAfter(20, () -> {
            ledger(t, 3_500, 0);
            t.assertBlockProperty(UNIT, AlloyFurnaceBlock.PROGRESS, 3);
            t.assertValueEqual(m.outlet.countItem(STEEL_PLATE.get()), 0, "临时补水不抹掉电费");
        }).thenExecuteAfter(10, () -> {
            ledger(t, 0, 1);
            t.assertValueEqual(m.outlet.countItem(STEEL_PLATE.get()), 1, "用电补足后恢复");
            t.assertValueEqual(m.bath.countItem(Items.BUCKET), 1, "只消耗一桶水");
        }).thenSucceed();
    }

    private static void backup(GameTestHelper t) {
        var m = build(t, 1, true);
        t.startSequence().thenExecuteAfter(23, () -> {
            ledger(t, 1_000, 0);
            t.setBlock(UNIT.west(), Blocks.AIR);
        }).thenExecuteAfter(60, () -> {
            ledger(t, 1_000, 0);
            t.assertValueEqual(m.outlet.countItem(STEEL_PLATE.get()), 1, "燃料续接同一张坯料");
            t.assertValueEqual(m.coil.countItem(Items.COAL), 0, "只烧一份煤");
            meter(t, -1, 1);
            t.assertBlockProperty(UNIT, AlloyFurnaceBlock.HEAT, 3);
            t.setBlock(UNIT.west(), POWER_CABLE.get());
        }).thenExecuteAfter(30, () -> {
            ledger(t, 1_000, 0);
            t.assertValueEqual(m.outlet.countItem(STEEL_PLATE.get()), 1, "待料不二次扣费");
        }).thenSucceed();
    }
}
