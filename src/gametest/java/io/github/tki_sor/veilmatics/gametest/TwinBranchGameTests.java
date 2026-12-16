package io.github.tki_sor.veilmatics.gametest;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static io.github.tki_sor.veilmatics.simulation.Electrical.ELECTROLYSIS_J;
import static io.github.tki_sor.veilmatics.simulation.Electrical.STEAM_BATCH_J;
import static io.github.tki_sor.veilmatics.simulation.ProcessWater.ELECTROLYSIS_MB;
import static io.github.tki_sor.veilmatics.simulation.ProcessWater.EMERGENCY_MB;
import static io.github.tki_sor.veilmatics.simulation.ProcessWater.RESERVE_MB;
import static net.minecraft.core.Direction.*;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.EnergyBuffer;
import io.github.tki_sor.veilmatics.server.MachinePorts;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.SteamGeneratorBlock;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.TransportBlockEntity;
import io.github.tki_sor.veilmatics.server.WorkshopMeter;
import java.util.List;
import net.minecraft.core.BlockPos;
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

/// One relief tank, a rising main, a tee and two independently loaded cells.
/// Only the boiler has its own water supply. No creative power, forced ticks
/// or pre-filled machine buffers: the taps must explain every delivered mB.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class TwinBranchGameTests {
    private static final Identifier STOP = id("split_demand_and_drain");
    private static final Identifier JAM = id("split_residue_and_resume");
    private static final Identifier MIXED = id("casing_twin_line");
    private static final BlockPos TANK = new BlockPos(0, 1, 5);
    private static final BlockPos TEE = new BlockPos(7, 3, 5);
    private static final BlockPos BOILER = new BlockPos(6, 1, 5);
    private static final int ORDER = 20;
    private static final int COAL = ORDER * 2 * ELECTROLYSIS_J / STEAM_BATCH_J;

    private TwinBranchGameTests() {}

    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, name); }

    @SubscribeEvent public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            registry.register(STOP, t -> new Line(t, false, false).start());
            registry.register(JAM, t -> new Line(t, true, false).start());
            registry.register(MIXED, t -> new Line(t, true, true).start());
        });
    }

    @SubscribeEvent public static void registerTests(RegisterGameTestsEvent event) {
        var environment = event.registerEnvironment(STOP);
        for (var id : List.of(STOP, JAM, MIXED)) {
            var data = new TestData<>(environment, id("workshop_test"), 1_450, 0, true);
            event.registerTest(id, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, id), data));
        }
    }

    private static BarrelBlockEntity barrel(GameTestHelper t, BlockPos pos, boolean fitted) {
        t.setBlock(pos, fitted ? WORKS_CRATE.get() : Blocks.BARREL);
        return t.getBlockEntity(pos, BarrelBlockEntity.class);
    }

    private record Bench(ProcessBuffer cell, BarrelBlockEntity feed, BarrelBlockEntity product,
                         TransportBlockEntity belt, BarrelBlockEntity residue, WorkshopLedger ledger) {
        static Bench build(GameTestHelper t, BlockPos pos, boolean fitted) {
            var supply = barrel(t, pos.south(), fitted);
            supply.setItem(0, new ItemStack(Items.COPPER_INGOT, ORDER));
            supply.setItem(1, new ItemStack(Items.AMETHYST_SHARD, ORDER));
            var crystals = barrel(t, pos.east(), fitted);
            var waste = barrel(t, pos.north(2), fitted);
            t.setBlock(pos.north(), BELT.get().defaultBlockState().setValue(TransportBlock.FACING, NORTH));
            t.setBlock(pos, ELECTROLYSIS_CELL.get());
            var level = t.getLevel();
            var site = t.absolutePos(pos);
            var state = t.getBlockState(pos);
            var ports = MachinePorts.resolve(level, site, state)
                    .with(FEED, SOUTH).with(REAGENT, SOUTH).with(MEDIUM, WEST)
                    .with(POWER, DOWN).with(PRODUCT, EAST).with(BYPRODUCT, NORTH);
            t.assertTrue(ports.write(level, site, state), "六口按机位接入");
            return new Bench(t.getBlockEntity(pos, ProcessBuffer.class), supply, crystals,
                    t.getBlockEntity(pos.north(), TransportBlockEntity.class), waste,
                    new WorkshopLedger(ETCHED_CRYSTAL.get(), 1, ELECTROLYSIS_J));
        }

        int shipped() { return product.countItem(ETCHED_CRYSTAL.get()); }

        int audit(GameTestHelper t, int delivered) {
            int done = shipped();
            t.assertValueEqual(delivered, cell.waterMb() + done * ELECTROLYSIS_MB, "分支实送 = 机内存水 + 已加工用水");
            t.assertValueEqual(done + feed.countItem(Items.COPPER_INGOT), ORDER, "铜锭逐件核销");
            t.assertValueEqual(done + feed.countItem(Items.AMETHYST_SHARD), ORDER, "紫晶逐件核销");
            var held = belt.cargo();
            t.assertTrue(held.isEmpty() || held.is(Items.COPPER_NUGGET), "副产线只接铜粒");
            t.assertValueEqual(residue.countItem(Items.COPPER_NUGGET) + held.getCount()
                    + cell.staged(BYPRODUCT, Items.COPPER_NUGGET), done, "副产含出料盘与在途，逐批配对");
            return ledger.audit(t, cell, done);
        }
    }

    private static final class Line {
        private final GameTestHelper t;
        private final boolean jam;
        private final Bench a;
        private final Bench b;
        private final ProcessBuffer tank;
        private final BarrelBlockEntity coal;
        private final BarrelBlockEntity water;
        private final TwinSupply line;
        private int north;
        private int south;
        private int stock;
        private int aStop;
        private int bStop;

        Line(GameTestHelper t, boolean jam, boolean mixed) {
            this.t = t;
            this.jam = jam;
            t.setBlock(TANK, SURGE_TANK.get());
            var world = t.getLevel();
            var site = t.absolutePos(TANK);
            var state = t.getBlockState(TANK);
            t.assertTrue(MachinePorts.resolve(world, site, state).with(WATER, EAST).write(world, site, state), "储罐东出");
            tank = t.getBlockEntity(TANK, ProcessBuffer.class);
            for (int x = 1; x <= 3; x++) t.setBlock(TANK.east(x), FLUID_PIPE.get());
            for (int y = 1; y <= 2; y++) t.setBlock(TANK.east(3).above(y), FLUID_PIPE.get());
            for (int x = 1; x <= 3; x++) t.setBlock(TEE.west(x), FLUID_PIPE.get());
            for (int z = -3; z <= 3; z++) {
                t.setBlock(TEE.south(z), FLUID_PIPE.get());
                t.setBlock(TEE.east(2).below().south(z), POWER_CABLE.get());
            }
            for (int z : new int[]{-3, 3}) t.setBlock(TEE.south(z).east(), FLUID_PIPE.get());
            water = barrel(t, BOILER.west(), mixed);
            coal = barrel(t, BOILER.above(), mixed);
            for (int i = 0; i < COAL; i++) water.setItem(i, new ItemStack(Items.WATER_BUCKET));
            coal.setItem(0, new ItemStack(Items.COAL, COAL));
            t.setBlock(BOILER, STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING, EAST));
            for (int x = 1; x <= 3; x++) t.setBlock(BOILER.east(x), POWER_CABLE.get());
            a = Bench.build(t, TEE.east(2).north(3), false);
            b = Bench.build(t, TEE.east(2).south(3), mixed);
            if (jam) {
                for (int i = 0; i < b.residue.getContainerSize(); i++) b.residue.setItem(i, new ItemStack(Items.STONE, 64));
            }
            var inlet = world.getCapability(Capabilities.Fluid.BLOCK, site, EAST);
            t.assertTrue(inlet != null, "储罐进水");
            try (var tx = Transaction.openRoot()) {
                t.assertValueEqual(inlet.insert(0, FluidResource.of(Fluids.WATER), RESERVE_MB, tx), RESERVE_MB, "只在开机前注满储罐");
                tx.commit();
            }
            line = TwinSupply.track(world, t.absolutePos(TEE));
        }

        void start() {
            t.onEachTick(() -> {
                try {
                    audit();
                    if (jam) jammed(); else halted();
                    if (t.getTick() == 1_380) finish();
                } catch (RuntimeException | Error e) {
                    line.close();
                    throw e;
                }
            });
        }

        private void audit() {
            t.assertValueEqual(line.unexpected(), 0, "无逆向、混液或空转事件");
            t.assertValueEqual(line.totalMb(), line.northMb() + line.southMb(), "三通两个出口之和等于入口");
            t.assertValueEqual(line.totalMb() + tank.waterMb(), RESERVE_MB, "干线实送与储罐守恒");
            int loadW = a.audit(t, line.northMb()) + b.audit(t, line.southMb());
            t.assertValueEqual(WorkshopMeter.read(t.getLevel(), t.absolutePos(BOILER)).watts(), loadW,
                    "同一半秒内锅炉实发与两台电解槽合计实耗逐刻相符");
            int fired = COAL - coal.countItem(Items.COAL);
            int bank = EnergyBuffer.storedJ(t.getLevel(), t.absolutePos(BOILER), t.getBlockState(BOILER));
            t.assertValueEqual(bank + a.cell.joules() + b.cell.joules() + (a.shipped() + b.shipped()) * ELECTROLYSIS_J,
                    fired * STEAM_BATCH_J, "发电 = 炉余量 + 两台在制 + 已交付");
            t.assertValueEqual(water.countItem(Items.BUCKET), fired, "锅炉独立取水，与工艺管路分账");
        }

        private void freeze() {
            north = line.northMb();
            south = line.southMb();
            aStop = a.shipped();
            bStop = b.shipped();
        }

        private void split() {
            t.assertValueEqual(b.cell.waterMb(), EMERGENCY_MB, "静止支线只补至安全水位");
            t.assertValueEqual(line.southMb(), south, "南路停止补给");
            t.assertValueEqual(b.shipped(), bStop, "南路停产");
            t.assertTrue(a.shipped() >= aStop + 3 && line.northMb() >= north + 3 * ELECTROLYSIS_MB, "北路照常补给并生产");
        }

        private void halted() {
            switch ((int)t.getTick()) {
                case 210 -> {
                    t.assertTrue(a.shipped() >= 4 && b.shipped() >= 4, "两台均已投产");
                    t.assertTrue(line.stopSouth(t.getLevel(), true), "通过进料仓上拉杆停下南机");
                }
                case 250 -> {
                    t.assertValueEqual(b.cell.mode(), ProcessBuffer.PAUSED, "停机信号已到");
                    freeze();
                }
                case 410 -> {
                    split();
                    t.assertTrue(line.stopSouth(t.getLevel(), false), "南机重新开机");
                }
                case 530 -> {
                    t.assertTrue(b.shipped() > bStop && line.southMb() > south, "南路恢复供水与产出");
                    t.setBlock(TANK.above(), Blocks.REDSTONE_BLOCK);
                    stock = tank.waterMb();
                    freeze();
                }
                case 780, 840 -> {
                    t.assertValueEqual(tank.waterMb(), stock, "断供期储罐静止");
                    t.assertValueEqual(line.northMb(), north, "北路不再进水");
                    t.assertValueEqual(line.southMb(), south, "南路不再进水");
                    t.assertValueEqual(a.shipped(), north / ELECTROLYSIS_MB, "北机消耗完已送达的缓存");
                    t.assertValueEqual(b.shipped(), south / ELECTROLYSIS_MB, "南机消耗完已送达的缓存");
                    t.assertTrue(a.shipped() > aStop && b.shipped() > bStop, "两机断供后均靠余水继续加工");
                    t.assertValueEqual(a.cell.mode(), ProcessBuffer.DRY, "北机缺水");
                    t.assertValueEqual(b.cell.mode(), ProcessBuffer.DRY, "南机缺水");
                    if (t.getTick() == 840) t.setBlock(TANK.above(), Blocks.AIR);
                }
                case 1_000 -> {
                    t.assertTrue(line.northMb() > north && line.southMb() > south, "两支路同时恢复");
                    t.assertTrue(a.shipped() > north / ELECTROLYSIS_MB && b.shipped() > south / ELECTROLYSIS_MB, "两机继续投产");
                }
            }
        }

        private void jammed() {
            switch ((int)t.getTick()) {
                case 190 -> {
                    t.assertValueEqual(b.shipped(), 1, "满仓前仅上一件");
                    t.assertValueEqual(b.cell.mode(), ProcessBuffer.JAMMED, "南机报告出口积压");
                    t.assertValueEqual(b.cell.faultPort(), BYPRODUCT, "精确到副产口");
                    freeze();
                }
                case 350 -> {
                    split();
                    t.assertValueEqual(b.cell.joules(), 0, "积压时不虚扣下一批电量");
                    t.assertValueEqual(b.belt.cargo().getCount(), 1, "唯一一粒停在皮带上");
                    b.residue.clearContent();
                }
                case 490 -> {
                    t.assertTrue(b.shipped() > bStop && line.southMb() > south, "放行后南机供水与生产自行恢复");
                    t.assertTrue(b.residue.countItem(Items.COPPER_NUGGET) >= 3, "积压件与后续批次都入库");
                }
            }
        }

        private void finish() {
            line.close();
            for (var bench : List.of(a, b)) {
                t.assertValueEqual(bench.shipped(), ORDER, "每台足额完成");
                t.assertValueEqual(bench.residue.countItem(Items.COPPER_NUGGET), ORDER, "无遗留副产物");
                t.assertValueEqual(bench.cell.waterMb(), EMERGENCY_MB, "停产后仅保留安全水位");
            }
            t.assertValueEqual(coal.countItem(Items.COAL), 0, "没有多备一块煤");
            t.assertValueEqual(water.countItem(Items.WATER_BUCKET), 0, "独立锅炉水耗尽");
            t.succeed();
        }
    }
}
