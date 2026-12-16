package io.github.tki_sor.veilmatics.gametest;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.CaseRollerEntity;
import io.github.tki_sor.veilmatics.server.CellEnvelope;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock;
import io.github.tki_sor.veilmatics.server.FluidPipeBlock;
import io.github.tki_sor.veilmatics.server.EnergyBuffer;
import io.github.tki_sor.veilmatics.server.GlassPulse;
import io.github.tki_sor.veilmatics.server.KitDocketItem;
import io.github.tki_sor.veilmatics.server.KitOrder;
import io.github.tki_sor.veilmatics.server.MachinePorts;
import io.github.tki_sor.veilmatics.server.MoonInfuserBlock;
import io.github.tki_sor.veilmatics.server.PowerAccumulatorBlock;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.SiteCaseItem;
import io.github.tki_sor.veilmatics.server.SteamGeneratorBlock;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.MoonCycle;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import java.util.List;
import java.util.Set;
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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/// The signal that drives the world model must describe real work. These are
/// server-side tests of the initial chunk tag, not a substitute for a second client.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class WorkshopMotionGameTests {
    private static final BlockPos SITE = new BlockPos(6, 2, 6);
    private static final Identifier QUAD = id("motion_assembly");
    private static final Identifier ETCH = id("motion_outlet");
    private static final Identifier SHAPES = id("motion_footprints");
    private static final Identifier INLET = id("motion_inlet");
    private static final Identifier RESERVE = id("motion_reserve");
    private static final Identifier CASE = id("motion_case");
    private static final Set<String> PUBLIC = Set.of("process_water", "wet_face", "joules", "lamp",
            "program", "outlets", "boost", "sample_tick", "assembly_t", "fault_port");

    private WorkshopMotionGameTests() {}

    private static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, name);
    }

    @SubscribeEvent public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            registry.register(QUAD, WorkshopMotionGameTests::quad);
            registry.register(ETCH, WorkshopMotionGameTests::etch);
            registry.register(SHAPES, WorkshopMotionGameTests::shapes);
            registry.register(INLET, WorkshopMotionGameTests::inlet);
            registry.register(RESERVE, WorkshopMotionGameTests::reserve);
            registry.register(CASE, WorkshopMotionGameTests::cases);
        });
    }

    @SubscribeEvent public static void registerTests(RegisterGameTestsEvent event) {
        var group = event.registerEnvironment(QUAD);
        for (var id : List.of(QUAD, ETCH, SHAPES, INLET, RESERVE, CASE)) {
            var data = new TestData<>(group, id("workshop_test"), 320, 0, true);
            event.registerTest(id, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, id), data));
        }
    }

    private static ProcessBuffer unit(GameTestHelper t) {
        return t.getBlockEntity(SITE, ProcessBuffer.class);
    }

    private static BarrelBlockEntity store(GameTestHelper t, Direction side, ItemStack... goods) {
        var pos = SITE.relative(side);
        t.setBlock(pos, Blocks.BARREL);
        var box = t.getBlockEntity(pos, BarrelBlockEntity.class);
        for (int i = 0; i < goods.length; i++) box.setItem(i, goods[i]);
        return box;
    }

    private static BarrelBlockEntity full(GameTestHelper t, Direction side) {
        var box = store(t, side);
        for (int i = 0; i < box.getContainerSize(); i++) box.setItem(i, new ItemStack(Items.STONE, 64));
        return box;
    }

    private static void route(GameTestHelper t, MachinePorts.Role role, Direction side) {
        var state = t.getBlockState(SITE);
        var site = t.absolutePos(SITE);
        var ports = MachinePorts.resolve(t.getLevel(), site, state).with(role, side);
        t.assertTrue(ports.write(t.getLevel(), site, state), "改接 " + role + " → " + side);
    }

    private static void readBack(GameTestHelper t) {
        var original = unit(t);
        var registry = t.getLevel().registryAccess();
        var tag = original.getUpdateTag(registry);
        t.assertTrue(PUBLIC.containsAll(tag.keySet()), "显示报文不能包含库存或过滤条件");
        tag.putString("id", original.saveWithFullMetadata(registry).getStringOr("id", ""));
        var observer = (ProcessBuffer) BlockEntity.loadStatic(t.absolutePos(SITE), t.getBlockState(SITE), tag, registry);
        t.assertTrue(observer != null && observer != original, "独立读取初始显示报文");
        t.assertValueEqual(observer.mode(), original.mode(), "工作模式");
        t.assertValueEqual(observer.recipe(), original.recipe(), "工位配方");
        t.assertValueEqual(observer.accelerated(), original.accelerated(), "加速档");
        t.assertValueEqual(observer.waterMb(), original.waterMb(), "储水");
        t.assertValueEqual(observer.joules(), original.joules(), "已支付电能");
        t.assertValueEqual(observer.outlets(), original.outlets(), "出料方向");
        t.assertValueEqual(observer.assemblyTicks(), original.assemblyTicks(), "机械节拍");
        if (original.mode() == ProcessBuffer.RUNNING)
            t.assertValueEqual(observer.sampleTick(), original.sampleTick(), "起始游戏刻");
    }

    private static void reload(GameTestHelper t) {
        var level = t.getLevel();
        var registry = level.registryAccess();
        var at = t.absolutePos(SITE);
        var tag = unit(t).saveWithFullMetadata(registry);
        t.assertTrue(!tag.contains("assembly_t") && !tag.contains("sample_tick"), "存档不应保存临时动效");
        var restored = BlockEntity.loadStatic(at, t.getBlockState(SITE), tag, registry);
        t.assertTrue(restored != null, "读取工位存档");
        level.setBlockEntity(restored);
        t.assertTrue(unit(t) == restored, "由新实体继续工作");
        t.assertValueEqual(unit(t).mode(), ProcessBuffer.IDLE, "新载入时不重播旧出料");
    }

    private static void quad(GameTestHelper t) {
        t.setBlock(SITE, ARCANE_ASSEMBLER.get().defaultBlockState().setValue(ElectricWorkshopBlock.ASSEMBLY_RECIPE, 4));
        route(t, MEDIUM, Direction.EAST);
        route(t, BYPRODUCT, Direction.WEST);
        var stock = store(t, Direction.SOUTH, new ItemStack(MOON_STEEL.get(), 8));
        var die = store(t, Direction.UP, new ItemStack(MOON_DRIVE.get()), new ItemStack(ETCHED_CRYSTAL.get(), 8));
        var cells = store(t, Direction.EAST, new ItemStack(CHARGED_MOON_CELL.get(), 2));
        var chips = store(t, Direction.NORTH);
        var returns = full(t, Direction.WEST);
        t.startSequence().thenWaitUntil(() -> t.assertValueEqual(unit(t).mode(), ProcessBuffer.JAMMED, "退匣堵住"))
                .thenExecute(() -> {
                    t.assertValueEqual(Port.blocked(unit(t).outlets()), Port.LEFT, "退匣口朝左");
                    t.assertValueEqual(unit(t).faultPort(), BYPRODUCT, "只标出退匣口");
                    t.assertValueEqual(unit(t).assemblyTicks(), 0, "未进料不夹取");
                    t.assertValueEqual(cells.countItem(CHARGED_MOON_CELL.get()), 2, "未扣匣");
                    route(t, BYPRODUCT, Direction.DOWN);
                    var view = unit(t).getUpdateTag(t.getLevel().registryAccess());
                    t.assertTrue(!view.contains("lamp") && !view.contains("fault_port"), "改接后旧灯熄灭，新口未试送不亮");
                    t.assertValueEqual(unit(t).mode(), ProcessBuffer.JAMMED, "改接不触发试生产");
                    route(t, BYPRODUCT, Direction.WEST);
                    readBack(t);
                    returns.clearContent();
                })
                .thenWaitUntil(() -> t.assertValueEqual(unit(t).assemblyTicks(), PowerWindow.TICKS, "夹具合拢"))
                .thenExecute(() -> {
                    readBack(t);
                    reload(t);
                })
                .thenWaitUntil(() -> t.assertValueEqual(unit(t).assemblyTicks(), PowerWindow.TICKS * 2, "恢复第二步"))
                .thenExecute(() -> {
                    readBack(t);
                    t.assertTrue(chips.isEmpty() && returns.isEmpty(), "中途不能交付");
                    for (int slot = 0; slot < returns.getContainerSize(); slot++)
                        returns.setItem(slot, new ItemStack(Items.STONE, 64));
                })
                .thenWaitUntil(() -> t.assertValueEqual(unit(t).mode(), ProcessBuffer.JAMMED, "半程退匣口受阻"))
                .thenExecuteAfter(PowerWindow.TICKS, () -> {
                    readBack(t);
                    t.assertValueEqual(unit(t).assemblyTicks(), PowerWindow.TICKS * 2, "夹具停在半程");
                    t.assertTrue(chips.isEmpty() && cells.countItem(CHARGED_MOON_CELL.get()) == 2, "卡住不交付");
                    returns.clearContent();
                })
                .thenWaitUntil(() -> t.assertValueEqual(unit(t).assemblyTicks(), Electrical.WORKSHOP_TICKS, "退匣工步"))
                .thenExecute(() -> {
                    readBack(t);
                    t.assertValueEqual(chips.countItem(ARCANE_CHIP.get()), 4, "交付一批");
                    t.assertValueEqual(returns.countItem(MOON_CELL.get()), 1, "退第一匣");
                    t.assertValueEqual(Port.residue(unit(t).outlets()), Port.LEFT, "沿同一孔退匣");
                })
                .thenExecuteAfter(80, () -> {
                    t.assertTrue(stock.isEmpty() && cells.isEmpty(), "原料已用完");
                    t.assertValueEqual(die.countItem(ETCHED_CRYSTAL.get()), 0, "晶片足额消费");
                    t.assertValueEqual(die.countItem(MOON_DRIVE.get()), 1, "保留工装");
                    t.assertValueEqual(chips.countItem(ARCANE_CHIP.get()), 8, "总产量");
                    t.assertValueEqual(returns.countItem(MOON_CELL.get()), 2, "两匣退完");
                    t.assertValueEqual(unit(t).mode(), ProcessBuffer.NO_STOCK, "空机停臂");
                    t.assertValueEqual(unit(t).assemblyTicks(), 0, "停止后清除动效");
                    readBack(t);
                }).thenSucceed();
    }

    private static void etch(GameTestHelper t) {
        t.setBlock(SITE, ELECTROLYSIS_CELL.get());
        route(t, REAGENT, Direction.EAST);
        route(t, BYPRODUCT, Direction.UP);
        var copper = store(t, Direction.SOUTH, new ItemStack(Items.COPPER_INGOT));
        var quartz = store(t, Direction.EAST, new ItemStack(Items.AMETHYST_SHARD));
        var chips = store(t, Direction.NORTH);
        var waste = full(t, Direction.UP);
        t.startSequence().thenWaitUntil(() -> t.assertValueEqual(unit(t).mode(), ProcessBuffer.DRY, "槽空"))
                .thenExecute(() -> {
                    readBack(t);
                    var socket = t.getLevel().getCapability(Capabilities.Fluid.BLOCK, t.absolutePos(SITE), Direction.DOWN);
                    t.assertTrue(socket != null, "下方为供水面");
                    try (var tx = Transaction.openRoot()) {
                        t.assertValueEqual(socket.insert(0, FluidResource.of(Fluids.WATER), 1_000, tx), 1_000, "一桶水");
                        tx.commit();
                    }
                })
                .thenWaitUntil(() -> t.assertValueEqual(unit(t).mode(), ProcessBuffer.JAMMED, "副产堵塞"))
                .thenExecute(() -> {
                    readBack(t);
                    t.assertValueEqual(Port.blocked(unit(t).outlets()), Port.UP, "堵塞旗指向上方");
                    t.assertValueEqual(unit(t).faultPort(), BYPRODUCT, "只标出副产口");
                    t.assertValueEqual(unit(t).waterMb(), 1_000, "堵塞不耗水");
                    t.assertTrue(!copper.isEmpty() && !quartz.isEmpty(), "堵塞不耗料");
                    waste.clearContent();
                })
                .thenWaitUntil(() -> t.assertValueEqual(unit(t).mode(), ProcessBuffer.UNPOWERED, "供电不足"))
                .thenExecute(() -> {
                    readBack(t);
                    t.assertValueEqual(unit(t).waterMb(), 1_000, "断电不耗水");
                    t.assertTrue(EnergyBuffer.storeJ(t.getLevel(), t.absolutePos(SITE), t.getBlockState(SITE),
                            Electrical.ELECTROLYSIS_J), "为单次交付预付电量");
                })
                .thenWaitUntil(() -> t.assertValueEqual(unit(t).mode(), ProcessBuffer.RUNNING, "一次交付"))
                .thenExecute(() -> {
                    readBack(t);
                    route(t, BYPRODUCT, Direction.WEST);
                    t.assertValueEqual(Port.residue(unit(t).outlets()), Port.UP, "改接不能改变已交付的副产方向");
                    readBack(t);
                    t.assertValueEqual(unit(t).waterMb(), 750, "交付才扣工艺水");
                    t.assertValueEqual(unit(t).joules(), 0, "扣除一次电量");
                    t.assertValueEqual(chips.countItem(ETCHED_CRYSTAL.get()), 1, "晶片进北桶");
                    t.assertValueEqual(waste.countItem(Items.COPPER_NUGGET), 1, "铜粒进上桶");
                    reload(t);
                })
                .thenExecuteAfter(40, () -> {
                    t.assertValueEqual(unit(t).mode(), ProcessBuffer.NO_STOCK, "交付后恢复待料");
                    t.assertValueEqual(unit(t).waterMb(), 750, "读盘后不重扣水");
                    t.assertValueEqual(chips.countItem(ETCHED_CRYSTAL.get()), 1, "不重复交付");
                    t.assertValueEqual(waste.countItem(Items.COPPER_NUGGET), 1, "不重复交付副产");
                }).thenSucceed();
    }

    /// Several pipes may pass one machine, but only the real mated connection is a
    /// delivery. Check the same state bits the client receives, including a sealed joint.
    private static void inlet(GameTestHelper t) {
        var cell = t.absolutePos(SITE);
        var level = t.getLevel();
        var pipe = FLUID_PIPE.get().defaultBlockState();
        var closed = pipe.setValue(FluidPipeBlock.JOINT, FluidPipeBlock.Joint.SEALED);
        for (Direction front : Direction.Plane.HORIZONTAL) {
            t.setBlock(SITE, Blocks.AIR);
            t.setBlock(SITE, ELECTROLYSIS_CELL.get().defaultBlockState().setValue(ElectricWorkshopBlock.FACING, front));
            for (Direction side : Direction.values()) {
                t.setBlock(SITE.relative(side), FluidPipeBlock.connections(level, cell.relative(side), pipe, Set.of()));
            }
            for (Direction side : Direction.values()) {
                route(t, MEDIUM, side);
                String view = front + " / " + side;
                t.assertTrue(CellEnvelope.connectedPipe(level, cell, cell.getY() + 1) == side, "接口只认当前供水面 " + view);
                Port relative = CellEnvelope.port(front, side);
                int dx = relative.x * front.getClockWise().getStepX() - relative.z * front.getStepX();
                int dz = relative.x * front.getClockWise().getStepZ() - relative.z * front.getStepZ();
                t.assertTrue(dx == side.getStepX() && dz == side.getStepZ() && relative.y == side.getStepY(),
                        "套管与供水面同向 " + view);
                t.assertTrue(CellEnvelope.connectedPipe(level, cell, cell.getY()) == (side == Direction.UP ? null : side),
                        "上方剖切时不显示隐藏的接头 " + view);
                var at = SITE.relative(side);
                t.setBlock(at, FluidPipeBlock.connections(level, cell.relative(side), closed, Set.of()));
                t.assertTrue(CellEnvelope.connectedPipe(level, cell, cell.getY() + 1) == null, "封口不挂假接头 " + view);
                t.setBlock(at, Blocks.AIR);
                t.assertTrue(CellEnvelope.connectedPipe(level, cell, cell.getY() + 1) == null, "拆管后无残留 " + view);
                t.setBlock(at, FluidPipeBlock.connections(level, cell.relative(side), pipe, Set.of()));
                t.assertTrue(CellEnvelope.connectedPipe(level, cell, cell.getY() + 1) == side, "按原配置重新接通 " + view);
            }
        }
        t.succeed();
    }

    /// Count at the last pipe face only. Polling capacity and rolled-back transfers
    /// must not trigger a splash; an actual insertion must be visible exactly once.
    private static void pour(GameTestHelper t, int amount) {
        var level = t.getLevel();
        var site = t.absolutePos(SITE);
        var pipe = site.below();
        var tap = level.getCapability(Capabilities.Fluid.BLOCK, pipe, Direction.SOUTH);
        t.assertTrue(tap != null, "下接管须可注水");
        int before = unit(t).waterMb();
        int[] metered = {0};
        try (var ignored = GlassPulse.watch(level, (p, face, out, mb, hot) -> {
            if (p.equals(pipe) && face == Direction.UP && out && !hot) metered[0] += mb;
        })) {
            for (boolean commit : new boolean[]{false, true}) {
                try (var tx = Transaction.openRoot()) {
                    int accepted = tap.insert(0, FluidResource.of(Fluids.WATER), amount, tx);
                    t.assertValueEqual(accepted, amount, "水口接收量");
                    t.assertValueEqual(metered[0], 0, "提交前不显示注水");
                    if (commit) tx.commit();
                }
                t.assertValueEqual(metered[0], commit ? amount : 0, "仅成功的本支路水量可见");
                t.assertValueEqual(unit(t).waterMb(), before + metered[0], "过表水量均已入槽");
            }
        }
    }

    /// An isolated cell has three charges of water. It must run through those
    /// charges, wait on a partial fourth, wait on its residue outlet, then recover.
    private static void reserve(GameTestHelper t) {
        var level = t.getLevel();
        var cell = t.absolutePos(SITE);
        t.setBlock(SITE, ELECTROLYSIS_CELL.get());
        var copper = store(t, Direction.SOUTH, new ItemStack(Items.COPPER_INGOT, 5));
        var quartz = store(t, Direction.UP, new ItemStack(Items.AMETHYST_SHARD, 5));
        var product = store(t, Direction.NORTH);
        var residue = store(t, Direction.EAST);
        var supply = SITE.west(3);
        t.setBlock(supply.west(), Blocks.BARREL);
        t.setBlock(supply.above(), Blocks.BARREL);
        t.getBlockEntity(supply.west(), BarrelBlockEntity.class).setItem(0, new ItemStack(Items.WATER_BUCKET));
        t.getBlockEntity(supply.above(), BarrelBlockEntity.class).setItem(0, new ItemStack(Items.COAL));
        t.setBlock(supply, STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING, Direction.EAST));
        t.setBlock(supply.east(), POWER_CABLE.get());
        t.setBlock(SITE.west(), POWER_CABLE.get());
        int batch = ProcessWater.ELECTROLYSIS_MB;
        var pipe = FluidPipeBlock.connections(level, cell.below(), FLUID_PIPE.get().defaultBlockState(), Set.of());
        t.setBlock(SITE.below(), pipe);
        pour(t, 3 * batch);
        t.setBlock(SITE.below(), Blocks.AIR);
        t.assertTrue(CellEnvelope.connectedPipe(level, cell, cell.getY()) == null, "拆管不显示入流");
        var source = t.absolutePos(supply);
        t.startSequence()
                .thenWaitUntil(() -> t.assertValueEqual(unit(t).mode(), ProcessBuffer.RUNNING, "断水后用存量"))
                .thenWaitUntil(() -> t.assertValueEqual(unit(t).mode(), ProcessBuffer.DRY, "三批后槽空"))
                .thenExecute(() -> {
                    t.assertValueEqual(product.countItem(ETCHED_CRYSTAL.get()), 3, "存水产片数");
                    t.assertValueEqual(residue.countItem(Items.COPPER_NUGGET), 3, "存水副产数");
                    t.assertValueEqual(unit(t).waterMb(), 0, "三份水量恰好耗尽");
                    readBack(t);
                    t.setBlock(SITE.below(), pipe);
                    pour(t, batch - 1);
                })
                .thenExecuteAfter(20, () -> {
                    t.assertValueEqual(unit(t).mode(), ProcessBuffer.DRY, "差 1 mB 不应开工");
                    for (int i = 0; i < residue.getContainerSize(); i++) residue.setItem(i, new ItemStack(Items.STONE, 64));
                    pour(t, 1);
                })
                .thenWaitUntil(() -> t.assertValueEqual(unit(t).mode(), ProcessBuffer.JAMMED, "补水后发现堵料"))
                .thenExecuteAfter(20, () -> {
                    readBack(t);
                    t.assertValueEqual(unit(t).faultPort(), BYPRODUCT, "不误报主出口");
                    t.assertValueEqual(unit(t).waterMb(), batch, "堵料保水");
                    t.assertValueEqual(copper.countItem(Items.COPPER_INGOT), 2, "缺水堵料不扣铜");
                    t.assertValueEqual(quartz.countItem(Items.AMETHYST_SHARD), 2, "缺水堵料不扣晶");
                    t.assertValueEqual(EnergyBuffer.storedJ(level, source, t.getBlockState(supply)),
                            Electrical.STEAM_BATCH_J - 3 * Electrical.ELECTROLYSIS_J, "等待不拉电");
                    residue.clearContent();
                })
                .thenWaitUntil(() -> t.assertValueEqual(product.countItem(ETCHED_CRYSTAL.get()), 4, "恢复交付"))
                .thenExecuteAfter(20, () -> {
                    t.assertValueEqual(residue.countItem(Items.COPPER_NUGGET), 1, "第四批副产不重发");
                    t.assertValueEqual(unit(t).mode(), ProcessBuffer.DRY, "第四批后复位");
                    t.assertValueEqual(unit(t).waterMb(), 0, "余水只够一批");
                    t.assertValueEqual(EnergyBuffer.storedJ(level, source, t.getBlockState(supply)),
                            Electrical.STEAM_BATCH_J - 4 * Electrical.ELECTROLYSIS_J, "账面四次耗电");
                }).thenSucceed();
    }

    private static void cases(GameTestHelper t) {
        t.setBlock(SITE, CASE_ROLLER.get());
        var roller = t.getBlockEntity(SITE, CaseRollerEntity.class);
        var ship = new ItemStack(SITE_CASE.get());
        var order = new KitOrder(POWER_CABLE_ITEM.get(), 8);
        ship.set(CASE_PARTS.get(), new SiteCaseItem.Contents(new KitDocketItem.Bill(List.of(order))));
        var source = store(t, Direction.SOUTH, ship);
        full(t, Direction.WEST);
        full(t, Direction.NORTH);
        var loose = store(t, Direction.UP);
        var empty = store(t, Direction.DOWN);
        t.setBlock(SITE.east(2), POWER_ACCUMULATOR.get().defaultBlockState()
                .setValue(PowerAccumulatorBlock.FACING, Direction.WEST).setValue(PowerAccumulatorBlock.CHARGE, 8));
        t.setBlock(SITE.east(), POWER_CABLE.get());
        t.startSequence()
                .thenWaitUntil(() -> t.assertValueEqual(roller.phase(), CaseRollerEntity.Phase.JAM, "零件仓满"))
                .thenExecute(() -> {
                    t.assertValueEqual(roller.stoppedAt(), Direction.WEST, "只标出卸货口");
                    route(t, REAGENT, Direction.UP);
                    t.assertTrue(roller.stoppedAt() == null && roller.output() == 0, "改接不能亮旧灯或假装交付");
                    t.assertValueEqual(SiteCaseItem.filled(source.getItem(0)), 8, "箱内零件未提前移动");
                })
                .thenWaitUntil(() -> t.assertValueEqual(loose.countItem(POWER_CABLE_ITEM.get()), 8, "向上卸完零件"))
                .thenExecute(() -> {
                    route(t, REAGENT, Direction.WEST);
                    var dial = roller.getUpdateTag(t.getLevel().registryAccess());
                    t.assertValueEqual(dial.getIntOr("phase", -1), CaseRollerEntity.Phase.SENT.ordinal(), "交付不被改接打断");
                    t.assertValueEqual(dial.getIntOr("sides", 0) >> 6 & 7, Direction.UP.ordinal(), "沿付费时的方向呈现");
                })
                .thenWaitUntil(() -> t.assertValueEqual(roller.phase(), CaseRollerEntity.Phase.RETURN, "退箱仓满"))
                .thenExecute(() -> {
                    t.assertValueEqual(roller.stoppedAt(), Direction.NORTH, "退箱不能误报零件仓");
                    route(t, PRODUCT, Direction.DOWN);
                    t.assertTrue(roller.stoppedAt() == null && roller.output() == 0, "退箱口断开后撤回止挡");
                })
                .thenWaitUntil(() -> t.assertValueEqual(empty.countItem(SITE_CASE.get()), 1, "空箱向下回收"))
                .thenExecute(() -> t.assertTrue(source.isEmpty() && SiteCaseItem.filled(empty.getItem(0)) == 0,
                        "不复制箱或箱内零件"))
                .thenSucceed();
    }

    private static void shapes(GameTestHelper t) {
        var level = t.getLevel();
        var at = t.absolutePos(SITE);
        for (var block : List.of(ELECTROLYSIS_CELL.get(), ARCANE_ASSEMBLER.get())) {
            for (var front : Direction.Plane.HORIZONTAL) {
                t.setBlock(SITE, block.defaultBlockState().setValue(ElectricWorkshopBlock.FACING, front));
                var state = t.getBlockState(SITE);
                var outline = state.getShape(level, at);
                t.assertTrue(!Shapes.joinIsNotEmpty(outline, Shapes.block(), BooleanOp.ONLY_FIRST), "不占用相邻格");
                t.assertTrue(!Shapes.joinIsNotEmpty(outline, state.getCollisionShape(level, at), BooleanOp.NOT_SAME),
                        "选中与碰撞同形");
                var left = front.getCounterClockWise();
                float x = 7.5f + 5.5f * left.getStepX();
                float z = 7.5f + 5.5f * left.getStepZ();
                int dx = 5 * front.getStepX(), dz = 5 * front.getStepZ();
                // Test just above the liquid and die, either side of the front/rear axis.
                var apron = Block.box(x + dx, 11, z + dz, x + dx + 1, 12, z + dz + 1);
                var pivot = Block.box(x - dx, 11, z - dz, x - dx + 1, 12, z - dz + 1);
                t.assertTrue(!Shapes.joinIsNotEmpty(outline, apron, BooleanOp.AND), "工作面上方留空 " + front);
                t.assertTrue(Shapes.joinIsNotEmpty(outline, pivot, BooleanOp.AND), "背面轴座可点选 " + front);
                if (block == ELECTROLYSIS_CELL.get()) {
                    for (int pole : new int[]{-4, 4}) {
                        float px = 7.5f + pole * left.getStepX() + 2 * front.getStepX();
                        float pz = 7.5f + pole * left.getStepZ() + 2 * front.getStepZ();
                        var terminal = Block.box(px, 15, pz, px + 1, 16, pz + 1);
                        t.assertTrue(Shapes.joinIsNotEmpty(outline, terminal, BooleanOp.AND),
                                "瓷座的两个接线柱都可选中 " + front + " / " + pole);
                    }
                    var notch = Block.box(7, 15, 7, 9, 16, 9);
                    int backX = 3 * front.getStepX(), backZ = 3 * front.getStepZ();
                    var bridge = Block.box(7 - backX, 15, 7 - backZ, 9 - backX, 16, 9 - backZ);
                    t.assertTrue(!Shapes.joinIsNotEmpty(outline, Shapes.or(notch, bridge), BooleanOp.AND),
                            "接头间和降低后的整流桥上方不截获光标 " + front);
                }
            }
        }
        // One fixed hit target while an entire moon cell passes through the dial.
        for (var front : Direction.Plane.HORIZONTAL) {
            var empty = MOON_INFUSER.get().defaultBlockState().setValue(MoonInfuserBlock.FACING, front);
            t.setBlock(SITE, empty);
            var outline = empty.getShape(level, at);
            int dx = 2 * front.getStepX(), dz = 2 * front.getStepZ();
            var crown = Block.box(7 - dx, 15, 7 - dz, 9 - dx, 16, 9 - dz);
            var open = Block.box(7 + dx, 15, 7 + dz, 9 + dx, 16, 9 + dz);
            t.assertTrue(Shapes.joinIsNotEmpty(outline, crown, BooleanOp.AND), "月仪上缘可选 " + front);
            t.assertTrue(!Shapes.joinIsNotEmpty(outline, open, BooleanOp.AND), "前方滚轮上方留空 " + front);
            for (int charge = 0; charge <= MoonCycle.CAPACITY; charge++) {
                for (int step = 0; step <= MoonCycle.READY; step++) {
                    var state = empty.setValue(MoonInfuserBlock.CHARGE, charge).setValue(MoonInfuserBlock.PROGRESS, step);
                    t.assertTrue(!Shapes.joinIsNotEmpty(outline, state.getCollisionShape(level, at), BooleanOp.NOT_SAME),
                            "集能与出料不改变碰撞");
                }
            }
        }
        t.succeed();
    }
}
