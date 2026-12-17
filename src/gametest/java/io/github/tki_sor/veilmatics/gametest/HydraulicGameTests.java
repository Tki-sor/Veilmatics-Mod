package io.github.tki_sor.veilmatics.gametest;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.RockCondenserBlock.LAVA_INSIDE;
import static io.github.tki_sor.veilmatics.server.RockCondenserBlock.WATER_INSIDE;
import static io.github.tki_sor.veilmatics.server.RockCondenserBlock.LAVA_READY;
import static io.github.tki_sor.veilmatics.server.RockCondenserBlock.WATER_READY;
import static net.minecraft.core.Direction.*;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.ShuttleValveBlock;
import io.github.tki_sor.veilmatics.server.SaddlePipeBlock;
import io.github.tki_sor.veilmatics.server.PipeStandBlock;
import io.github.tki_sor.veilmatics.server.DoseMeter;
import io.github.tki_sor.veilmatics.server.DoseMeterBlock;
import io.github.tki_sor.veilmatics.server.PortPlan;
import io.github.tki_sor.veilmatics.server.FinBankBlock;
import io.github.tki_sor.veilmatics.server.WetTowerBlock;
import io.github.tki_sor.veilmatics.server.HeatBridgeBlock;
import io.github.tki_sor.veilmatics.server.FloatSwitch;
import io.github.tki_sor.veilmatics.server.FloatSwitchBlock;
import io.github.tki_sor.veilmatics.server.FloatSwitchMenu;
import io.github.tki_sor.veilmatics.simulation.FloatContact;
import io.github.tki_sor.veilmatics.server.FluidPipeBlock;
import io.github.tki_sor.veilmatics.server.GlassPulse;
import io.github.tki_sor.veilmatics.server.IntakeCheck;
import io.github.tki_sor.veilmatics.server.EnergyBuffer;
import io.github.tki_sor.veilmatics.server.HydraulicDrive;
import io.github.tki_sor.veilmatics.server.HydraulicBenchChecks;
import io.github.tki_sor.veilmatics.server.RiverPumpBlock;
import io.github.tki_sor.veilmatics.server.RelayPumpBlock;
import io.github.tki_sor.veilmatics.server.MachinePorts;
import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import com.mojang.authlib.GameProfile;
import java.util.OptionalInt;
import java.util.UUID;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.PowerCableBlock;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import net.minecraft.network.chat.Component;
import io.github.tki_sor.veilmatics.server.SteamGeneratorBlock;
import io.github.tki_sor.veilmatics.server.MoonResonatorBlock;
import io.github.tki_sor.veilmatics.server.SurplusCoilBlock;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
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
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class HydraulicGameTests {
    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, name); }
    private static final Identifier ROLLBACK = id("hydraulic_nested_transfer");
    private static final Identifier FACES = id("hydraulic_measured_split");
    private static final Identifier PRIORITY = id("hydraulic_working_priority");
    private static final Identifier CROSS = id("hydraulic_saddle_cross");
    private static final Identifier LAVA = id("hydraulic_lava_isolation");
    private static final Identifier RESERVE = id("hydraulic_valve_floor");
    private static final Identifier COMMIT = id("hydraulic_direct_steam");
    private static final Identifier TEMPER = id("hydraulic_temper_fallback");
    private static final Identifier HEAD = id("hydraulic_reserve_head");
    private static final Identifier SEAM = id("hydraulic_span_refit");
    private static final Identifier SHUTTLE = id("hydraulic_shuttle");
    private static final Identifier RUNNER = id("hydraulic_head_runner");
    private static final Identifier WEIR = id("hydraulic_spill_weir");
    private static final Identifier HIGH = id("hydraulic_penstock");
    private static final Identifier SURPLUS = id("surplus_charging");
    private static final Identifier BANK = id("surplus_bank");
    private static final Identifier WET = id("hydraulic_wet_tower");
    private static final Identifier FINS = id("hydraulic_exhaust");
    private static final Identifier TOWER = id("hydraulic_header_stack");
    private static final Identifier CAPTURE = id("hydraulic_recuperator");
    private static final Identifier FLOAT = id("hydraulic_float_switch");
    private static final Identifier RELAY = id("hydraulic_relay_metered");
    private static final Identifier MILL = id("hydraulic_pump_rest");
    private static final Identifier METERS = id("hydraulic_boiler_meters");
    private static final Identifier SURVEY = id("hydraulic_locate_break");
    private static final Identifier PANEL = id("hydraulic_live_panel");
    private static final Identifier DRIVE = id("hydraulic_meter_reload");
    private static final Identifier GRID = id("hydraulic_closed_mesh");
    private static final Identifier QUENCH = id("hydraulic_quench_switch");
    private static final Identifier QUENCH_LAMP = id("hydraulic_quench_lamp");
    private static final Identifier VIEW = id("hydraulic_observer_sync");
    private static final Identifier SOCKETS = id("hydraulic_turned_ports");
    private static final BlockPos PIPE = new BlockPos(2, 1, 2);
    private static final BlockPos CELL = PIPE.above();
    private static final BlockPos RESERVOIR = CELL.east();

    @SubscribeEvent public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            registry.register(ROLLBACK, HydraulicGameTests::rollback);
            registry.register(FACES, HydraulicGameTests::faces);
            registry.register(PRIORITY, HydraulicGameTests::priority);
            registry.register(CROSS, HydraulicGameTests::crossing);
            registry.register(LAVA, HydraulicGameTests::lava);
            registry.register(RESERVE, HydraulicGameTests::reserve);
            registry.register(COMMIT, HydraulicGameTests::steam);
            registry.register(TEMPER, HydraulicGameTests::temper);
            registry.register(HEAD, HydraulicGameTests::head);
            registry.register(SEAM, HydraulicGameTests::seam);
            registry.register(MILL, HydraulicGameTests::mill);
            registry.register(SHUTTLE, HydraulicGameTests::shuttle);
            registry.register(RUNNER, HydraulicGameTests::headRunner);
            registry.register(WEIR, HydraulicGameTests::spillWeir);
            registry.register(HIGH, HydraulicGameTests::penstock);
            registry.register(SURPLUS, HydraulicGameTests::surplusCharging);
            registry.register(BANK, HydraulicGameTests::surplusBank);
            registry.register(WET, HydraulicGameTests::wetTower);
            registry.register(FINS, HydraulicGameTests::fins);
            registry.register(TOWER, HydraulicGameTests::tower);
            registry.register(CAPTURE, HydraulicGameTests::recuperate);
            registry.register(FLOAT, HydraulicGameTests::floats);
            registry.register(RELAY, HydraulicGameTests::relay);
            registry.register(METERS, HydraulicGameTests::meters);
            registry.register(SURVEY, HydraulicGameTests::survey);
            registry.register(PANEL, HydraulicGameTests::panel);
            registry.register(SOCKETS, HydraulicGameTests::sockets);
            registry.register(DRIVE, HydraulicGameTests::dial);
            registry.register(GRID, HydraulicBenchChecks::manifold);
            registry.register(VIEW, HydraulicGameTests::observers);
            registry.register(QUENCH, HydraulicGameTests::quench);
            registry.register(QUENCH_LAMP, HydraulicGameTests::quenchLamp);
        });
    }

    @SubscribeEvent public static void registerTests(RegisterGameTestsEvent event) {
        var environment = event.registerEnvironment(ROLLBACK);
        for (var test : List.of(ROLLBACK, FACES, PRIORITY, LAVA, CROSS, RESERVE, COMMIT, TEMPER, HEAD, SEAM, MILL, METERS, SURVEY, PANEL, SOCKETS, DRIVE, GRID, VIEW, QUENCH, QUENCH_LAMP, RELAY, FLOAT, SHUTTLE, RUNNER, WEIR, HIGH, WET, FINS, CAPTURE, TOWER, SURPLUS, BANK)) {
            var data = new TestData<>(environment, id("press_test"), test.equals(CAPTURE) || test.equals(QUENCH_LAMP) ? 560 : test.equals(QUENCH) ? 400 : 200, 0, true);
            event.registerTest(test, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, test), data));
        }
    }

    private static ResourceHandler<FluidResource> tap(GameTestHelper t, BlockPos where, Direction side) {
        var handler = t.getLevel().getCapability(Capabilities.Fluid.BLOCK, t.absolutePos(where), side);
        t.assertTrue(handler != null, "接口应该存在 " + where + " / " + side);
        return handler;
    }
    private static int stored(GameTestHelper t, BlockPos pos) {
        return ProcessBuffer.water(t.getLevel(), t.absolutePos(pos));
    }
    private static FluidResource water() { return FluidResource.of(Fluids.WATER); }
    private static void insert(GameTestHelper t, ResourceHandler<FluidResource> port, FluidResource medium,
                               int offer, int accepted) {
        try (var tx = Transaction.openRoot()) {
            t.assertValueEqual(port.insert(0, medium, offer, tx), accepted, "实际送达量");
            tx.commit();
        }
    }
    private static void setup(GameTestHelper t) {
        t.setBlock(PIPE, FLUID_PIPE.get());
        t.setBlock(CELL, ELECTROLYSIS_CELL.get());
        t.setBlock(PIPE.east(), FLUID_PIPE.get());
        t.setBlock(RESERVOIR, SURGE_TANK.get());
    }
    /// Keep the very same capability open through a live water / heat change,
    /// a blocked throw, a reverse stroke and an edit race. The tee stores nothing.
    private static void shuttle(GameTestHelper t) {
        var level = t.getLevel();
        var here = t.absolutePos(PIPE);
        var jack = PIPE.east();
        var core = PIPE.west();
        var molten = FluidResource.of(Fluids.LAVA);
        t.setBlock(core, ROCK_CONDENSER.get());
        t.setBlock(CELL, ELECTROLYSIS_CELL.get());
        t.setBlock(PIPE, SHUTTLE_VALVE.get().defaultBlockState().setValue(ShuttleValveBlock.COMMON, EAST)
                .setValue(ShuttleValveBlock.REST, UP).setValue(ShuttleValveBlock.SHIFT, WEST));
        t.setBlock(jack, FLUID_PIPE.get());
        t.setBlock(PIPE.south(), DOSE_METER.get().defaultBlockState().setValue(DoseMeterBlock.FACING, NORTH));
        t.setBlock(PIPE.below(), PIPE_STAND.get());
        var meter = t.getBlockEntity(PIPE.south(), DoseMeter.class);
        var port = tap(t, jack, EAST);
        var tech = operator(t, here);
        var second = operator(t, here);
        t.assertTrue(MachinePortsMenu.open(tech, here) && MachinePortsMenu.open(second, here), "换向阀开面板");
        var menu = (MachinePortsMenu) tech.containerMenu;
        var other = (MachinePortsMenu) second.containerMenu;
        var drawing = menu.ports();
        t.assertTrue(drawing != null && drawing.side(MachinePorts.Role.WATER) == EAST, "共口不受默认朝向影响");
        var inverted = PortPlan.of(ShuttleValveBlock.reverse(drawing));
        int stale = other.request(inverted);
        insert(t, port, molten, 1000, 0);
        insert(t, port, water(), 250, 250);
        t.assertValueEqual(meter.total(false), 250L, "阀口只计一次");
        t.setBlock(PIPE.north(), Blocks.REDSTONE_BLOCK);
        t.startSequence().thenExecuteAfter(3, () -> {
            menu.broadcastChanges();
            t.assertValueEqual(menu.programCode(), 1, "红石换位");
            t.assertValueEqual(level.getBlockState(t.absolutePos(PIPE.below())).getValue(PipeStandBlock.SEAT),
                    PipeStandBlock.Seat.VALVE, "支架压在阀盖");
            t.assertValueEqual(level.getBlockState(t.absolutePos(PIPE.south())).getValue(DoseMeterBlock.SEAT),
                    PipeStandBlock.Seat.VALVE, "定量表贴阀盖");
            insert(t, port, water(), 1000, 0);
            try (var tx = Transaction.openRoot()) {
                t.assertValueEqual(port.insert(0, molten, 1000, tx), 1000, "整桶热芯预演成功");
            }
            t.assertValueEqual(meter.total(true), 0L, "回滚不经过计量");
            insert(t, port, molten, 813, 813);
            t.assertValueEqual(ProcessBuffer.lava(level, t.absolutePos(core)), 813, "换向后只装内热");
            t.assertValueEqual(stored(t, CELL), 250, "冷支路隔离");
            t.assertValueEqual(meter.total(true), 813L, "热量程独立");
            t.setBlock(PIPE.north(), Blocks.AIR);
        }).thenExecuteAfter(3, () -> {
            menu.broadcastChanges();
            t.assertValueEqual(menu.programCode(), 0, "失电回常位");
            var dead = drawing.with(MachinePorts.Role.PRODUCT, EAST);
            t.assertTrue(menu.clickMenuButton(tech,menu.request(PortPlan.of(dead))),"A 口落在共口，常位关断");
            t.assertFalse(other.clickMenuButton(second, stale), "旧图不得覆盖");
            insert(t,port,water(),1,0);
            insert(t,port,molten,1,0);
            t.assertTrue(menu.clickMenuButton(tech, menu.request(inverted)), "交换两支路");
            insert(t,port,molten,1000,187);
            t.assertValueEqual(meter.total(true), 1000L, "不超过热芯上限");
            t.setBlock(CELL, SURGE_TANK.get());
            insert(t, tap(t,CELL,DOWN), water(), 1000, 1000);
            t.assertTrue(menu.clickMenuButton(tech,menu.request(PortPlan.of(drawing))), "复原水路");
            try (var tx = Transaction.openRoot()) {
                t.assertValueEqual(port.extract(0, water(), 337, tx), 337, "反向抽水");
                tx.commit();
            }
            t.assertValueEqual(stored(t,CELL), 663, "无隐性管存");
            t.assertValueEqual(meter.total(false), 587L, "同口正反都按实收");
            var shared = drawing.with(MachinePorts.Role.BYPRODUCT, UP);
            t.assertTrue(menu.clickMenuButton(tech,menu.request(PortPlan.of(shared))), "A 和 B 共用出口");
            insert(t,port,water(),37,37);
            t.setBlock(PIPE.north(), Blocks.REDSTONE_BLOCK);
        }).thenExecuteAfter(3, () -> {
            t.assertTrue(level.getBlockState(here).getValue(ShuttleValveBlock.POWERED), "共用出口时也响应换向");
            insert(t, port, water(), 300, 300);
            t.assertValueEqual(stored(t,CELL),1000,"共用出口不重算");
            t.assertValueEqual(meter.total(false),924L,"计量连续");
            t.assertValueEqual(ProcessBuffer.lava(level,t.absolutePos(core)),1000,"原支路悬空后热芯不流失");
        }).thenSucceed();
    }

    private static void rollback(GameTestHelper t) {
        setup(t);
        var port = tap(t, PIPE, SOUTH);
        try (var parent = Transaction.openRoot()) {
            t.assertValueEqual(port.insert(0, water(), 3800, parent), 3800, "第一笔");
            try (var child = Transaction.open(parent)) {
                t.assertValueEqual(port.insert(0, water(), 700, child), 700, "第二笔跨箱");
                t.assertValueEqual(stored(t, RESERVOIR), 500, "只向备用罐放余量");
            }
            t.assertValueEqual(stored(t, RESERVOIR), 0, "回滚第二笔");
            t.assertValueEqual(stored(t, CELL), 3800, "保留父事务");
        }
        t.assertValueEqual(stored(t, CELL), 0, "根回滚还原工作液");
        t.assertValueEqual(stored(t, RESERVOIR), 0, "根回滚还原备用罐");
        t.succeed();
    }

    private static void faces(GameTestHelper t) {
        setup(t);
        t.setBlock(PIPE.west(), FLUID_PIPE.get());
        t.setBlock(CELL.west(), ELECTROLYSIS_CELL.get());
        var root = t.absolutePos(PIPE);
        var port = tap(t, PIPE, SOUTH);
        insert(t, tap(t, CELL, DOWN), water(), 3_900, 3_900);
        record Reading(BlockPos pipe, Direction face, boolean out, int mb, boolean lava) {}
        var events = new java.util.ArrayList<Reading>();
        try (var meter = GlassPulse.watch(t.getLevel(), (pipe, face, out, mb, lava) ->
                events.add(new Reading(pipe, face, out, mb, lava)))) {
            try (var trial = Transaction.openRoot()) {
                t.assertValueEqual(port.insert(0, water(), 700, trial), 700, "可试送");
                t.assertTrue(events.isEmpty(), "试送不能改变流量表");
            }
            t.assertTrue(events.isEmpty(), "回滚不能留下水纹");
            insert(t, port, water(), 700, 700);
            t.assertValueEqual(events.size(), 4, "只记录实际通过的面");
            t.assertTrue(events.containsAll(List.of(
                    new Reading(root, UP, true, 100, false), new Reading(root, WEST, true, 600, false),
                    new Reading(root.west(), EAST, false, 600, false), new Reading(root.west(), UP, true, 600, false))),
                    "三通分支用各自的 100、600 mB，而不是按总量、均值或档位计量");
            insert(t, port, water(), 4_000, 4_000);
            t.assertValueEqual(stored(t, RESERVOIR), 600, "余量入调蓄");
            events.clear();
            try (var draw = Transaction.openRoot()) {
                t.assertValueEqual(port.extract(0, water(), 300, draw), 300, "反抽");
                draw.commit();
            }
            t.assertValueEqual(events.size(), 3, "反向只经过调蓄支路");
            t.assertTrue(events.containsAll(List.of(
                    new Reading(root.east(), UP, false, 300, false), new Reading(root.east(), WEST, true, 300, false),
                    new Reading(root, EAST, false, 300, false))), "抽取时反向，不把两个工作仓算在内");
        }
        events.clear();
        insert(t, port, water(), 1, 1);
        t.assertTrue(events.isEmpty(), "关闭探针即停");
        t.succeed();
    }

    private static void priority(GameTestHelper t) {
        setup(t);
        t.setBlock(PIPE.west(), FLUID_PIPE.get());
        t.setBlock(CELL.west(), ELECTROLYSIS_CELL.get());
        var port = tap(t, PIPE, SOUTH);
        insert(t, port, water(), 1000, 1000);
        t.assertValueEqual(stored(t, CELL), 500, "等压分流");
        t.assertValueEqual(stored(t, CELL.west()), 500, "远端不挨饿");
        t.assertValueEqual(stored(t, RESERVOIR), 0, "工艺优先");
        insert(t, port, water(), 8_000, 8_000);
        t.assertValueEqual(stored(t, CELL), ProcessWater.CAPACITY_MB, "工艺箱满");
        t.assertValueEqual(stored(t, RESERVOIR), 1000, "余水入罐");
        insert(t, port, water(), 99_000, 15_000);
        t.assertValueEqual(stored(t, RESERVOIR), ProcessWater.RESERVE_MB, "不超量");
        t.succeed();
    }

    /// A single coordinate has two distinct cross-sections. The condenser's
    /// dry water mouth points away from the hot rail. No special test port is used.
    private static void crossing(GameTestHelper t) {
        var world = t.getLevel();
        var p = t.absolutePos(PIPE);
        var cell = PIPE.south().above();
        var core = t.absolutePos(PIPE.west());
        var hot = FluidResource.of(Fluids.LAVA);
        t.setBlock(PIPE, SADDLE_PIPE.get());
        t.setBlock(PIPE.south(), FLUID_PIPE.get());
        t.setBlock(PIPE.north(), FLUID_PIPE.get());
        t.setBlock(PIPE.west(), ROCK_CONDENSER.get());
        t.setBlock(PIPE.east(), FLUID_PIPE.get());
        t.setBlock(PIPE.below(), PIPE_STAND.get());
        t.setBlock(cell, ELECTROLYSIS_CELL.get());
        t.setBlock(CELL, ELECTROLYSIS_CELL.get()); // A vertical neighbour must never see either rail.
        var east = tap(t, PIPE.east(), EAST);
        var north = tap(t, PIPE.north(), NORTH);
        int[] seen = new int[12];
        t.startSequence().thenExecuteAfter(3, () -> {
            t.assertTrue(world.getBlockEntity(p) == null, "拱管不额外储液");
            t.assertValueEqual(SaddlePipeBlock.sockets(world.getBlockState(p)), 60, "只开水平四口");
            t.assertValueEqual(world.getBlockState(p.below()).getValue(PipeStandBlock.SEAT),
                    PipeStandBlock.Seat.SPAN, "承架只托住底轨");
            try (var trace = GlassPulse.watch(world, (pos, face, outbound, mb, lava) -> {
                if (pos.equals(p)) seen[face.ordinal() + (lava ? 6 : 0)] += outbound ? mb : -mb;
            })) {
                insert(t, east, water(), 1000, 0);
                insert(t, north, hot, 1000, 0);
                try (var tx = Transaction.openRoot()) {
                    t.assertValueEqual(east.insert(0, hot, 600, tx), 600, "热段预演");
                    t.assertValueEqual(north.insert(0, water(), 450, tx), 450, "冷段预演");
                }
                t.assertTrue(java.util.Arrays.equals(seen, new int[12]), "联合撤回不留流量");
                try (var tx = Transaction.openRoot()) {
                    t.assertValueEqual(east.insert(0, hot, 689, tx), 689, "东西走热");
                    t.assertValueEqual(north.insert(0, water(), 254, tx), 254, "南北走冷");
                    tx.commit();
                }
                world.setBlockAndUpdate(p, world.getBlockState(p).cycle(SaddlePipeBlock.OVER));
                insert(t, north, water(), 250, 250);
                insert(t, east, hot, 499, 311);
                t.assertValueEqual(ProcessBuffer.lava(world, core), 1000, "热口满仓，没有混入水");
                t.setBlock(PIPE.west(), Blocks.AIR);
                insert(t, east, water(), 1000, 0);
                insert(t, north, water(), 125, 125);
                int[] expected = new int[12];
                expected[EAST.ordinal()+6] = -1000;
                expected[WEST.ordinal()+6] = 1000;
                expected[NORTH.ordinal()] = -629;
                expected[SOUTH.ordinal()] = 629;
                t.assertTrue(java.util.Arrays.equals(seen, expected), "同刻各面、冷热和拆接计量分开");
                t.assertValueEqual(stored(t, cell), 629, "冷支路不受热端拆除影响");
                t.assertValueEqual(stored(t, CELL), 0, "顶面没有误收");
                t.assertTrue(world.getBlockState(core).isAir(), "拆热口保留冷口");
            }
        }).thenSucceed();
    }

    private static void lava(GameTestHelper t) {
        t.setBlock(PIPE.west(), ROCK_CONDENSER.get());
        t.setBlock(PIPE, FLUID_PIPE.get());
        var port = tap(t, PIPE, SOUTH);
        var lava = FluidResource.of(Fluids.LAVA);
        insert(t, port, water(), 1000, 0);
        t.setBlock(CELL, ELECTROLYSIS_CELL.get());
        insert(t, port, lava, 1000, 0);
        insert(t, port, water(), 1000, 1000);
        t.assertValueEqual(stored(t, CELL), 1000, "混接时仍可供水");
        t.setBlock(PIPE, FLUID_PIPE.get().defaultBlockState().setValue(FluidPipeBlock.JOINT, FluidPipeBlock.Joint.SKIP_UP));
        insert(t, port, lava, 1000, 1000);
        t.assertValueEqual(ProcessBuffer.lava(t.getLevel(), t.absolutePos(PIPE.west())), 1000, "热芯独立注满");
        insert(t, port, water(), 1000, 0);
        t.assertValueEqual(stored(t, CELL), 1000, "封口后缓存能力不能绕行");
        t.succeed();
    }

    private static void survey(GameTestHelper t) {
        var level = t.getLevel();
        for (var face : List.of(NORTH, EAST, SOUTH, WEST)) {
            var start = (face == NORTH || face == SOUTH ? new BlockPos(2, 1, 2) : new BlockPos(2, 1, 3))
                    .relative(face.getOpposite(), 2);
            var cell = t.absolutePos(start.above());
            t.setBlock(start.above(), ELECTROLYSIS_CELL.get());
            for (int i = 0; i < 5; ++i) {
                var part = start.relative(face, i);
                t.setBlock(part, FluidPipeBlock.connections(level, t.absolutePos(part),
                        FLUID_PIPE.get().defaultBlockState(), java.util.Set.of()));
            }
            t.assertTrue(IntakeCheck.inspect(level, cell) == null, "开口末端不是破损");
            var missing = start.relative(face, 2);
            t.setBlock(missing, Blocks.AIR);
            var gap = IntakeCheck.inspect(level, cell);
            t.assertTrue(gap != null && !gap.capped() && gap.at().equals(t.absolutePos(missing))
                    && gap.toward() == face, "从弯头检查一格空缺 " + face);
            var tee = start.relative(face.getClockWise());
            t.setBlock(tee, FLUID_PIPE.get());
            t.assertTrue(IntakeCheck.inspect(level, cell) == null, "三通后不猜方向");
            t.setBlock(tee, Blocks.AIR);
            t.setBlock(missing, FLUID_PIPE.get().defaultBlockState()
                    .setValue(FluidPipeBlock.JOINT, FluidPipeBlock.Joint.SEALED));
            var cap = IntakeCheck.inspect(level, cell);
            t.assertTrue(cap != null && cap.capped() && cap.at().equals(t.absolutePos(missing)), "识别关闭的接头");
            t.setBlock(missing, FluidPipeBlock.connections(level, t.absolutePos(missing),
                    FLUID_PIPE.get().defaultBlockState(), java.util.Set.of()));
            t.assertTrue(IntakeCheck.inspect(level, cell) == null, "重新连接后清除提示");
            t.setBlock(start.above(), Blocks.AIR);
            for (int i = 0; i < 5; ++i) t.setBlock(start.relative(face, i), Blocks.AIR);
        }
        t.succeed();
    }

    private static FakePlayer operator(GameTestHelper t, BlockPos location) {
        var player = new FakePlayer(t.getLevel(), new GameProfile(UUID.randomUUID(), "hydraulics")) {
            @Override public OptionalInt openMenu(MenuProvider provider) {
                var menu = provider.createMenu(7, getInventory(), this);
                if (menu == null) return OptionalInt.empty();
                containerMenu = menu;
                return OptionalInt.of(menu.containerId);
            }
        };
        player.setPos(Vec3.atBottomCenterOf(location.south(2)));
        return player;
    }

    /// A switch is not a valve. It controls only the five dry sides, does not
    /// lock its neighbour, and never trips from a simulated high-water mark.
    private static void floats(GameTestHelper t) {
        var level = t.getLevel();
        var at = CELL.south();
        var abs = t.absolutePos(at);
        var reservoir = t.absolutePos(CELL);
        t.setBlock(CELL, SURGE_TANK.get());
        var block = FLOAT_SWITCH.get().defaultBlockState().setValue(FloatSwitchBlock.FACING,NORTH);
        t.setBlock(at, block);
        var end = tap(t, CELL, DOWN);
        var dial = t.getBlockEntity(at, FloatSwitch.class);
        var first = operator(t, abs);
        var other = operator(t, abs);
        var hit = new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(abs), SOUTH, abs, false);
        for (var operator : List.of(first,other)) {
            block.useWithoutItem(level,operator,hit);
            t.assertTrue(operator.containerMenu instanceof FloatSwitchMenu, "空手打开液位开关");
        }
        var a = (FloatSwitchMenu)first.containerMenu;
        var b = (FloatSwitchMenu)other.containerMenu;
        var mark = new FloatContact(1, 3, false, false);
        int stale = b.request(mark.reverse());
        t.assertTrue(a.clickMenuButton(first, a.request(mark)), "刻度改为 1 B 至 3 B");
        t.assertFalse(b.clickMenuButton(other, stale), "多人错位操作不覆盖");
        t.assertFalse(a.clickMenuButton(first, a.request(mark.swap())), "调蓄罐没有熔岩仓");
        t.assertFalse(a.clickMenuButton(first, a.request(mark) | 15), "两环不可交错");
        insert(t,end,water(),2999,2999);
        try (var tx = Transaction.openRoot()) {
            t.assertValueEqual(end.insert(0,water(),1,tx),1,"预览到高位");
        }
        t.startSequence().thenExecuteAfter(4, () -> {
            t.assertValueEqual(dial.amount(),2999,"预览回滚不写指针");
            t.assertFalse(t.getBlockState(at).getValue(FloatSwitchBlock.POWERED),"差 1 mB");
            insert(t,end,water(),1,1);
        }).thenExecuteAfter(3, () -> {
            a.broadcastChanges();
            t.assertTrue(a.powered(),"实过高位接通");
            t.assertValueEqual(a.amount(),3000,"菜单显示真实高位");
            t.assertTrue(level.hasNeighborSignal(abs.south()),"向后驱动机械");
            t.assertFalse(level.hasNeighborSignal(reservoir),"不能自锁储罐");
            try (var tx = Transaction.openRoot()) {
                t.assertValueEqual(end.extract(0,water(),1999,tx),1999,"报警不禁止取水");
                tx.commit();
            }
        }).thenExecuteAfter(3, () -> {
            t.assertTrue(t.getBlockState(at).getValue(FloatSwitchBlock.POWERED),"下降到 1001 mB 仍保持接通");
            try (var tx = Transaction.openRoot()) {
                t.assertValueEqual(end.extract(0,water(),1,tx),1,"最后一毫桶");
                tx.commit();
            }
        }).thenExecuteAfter(3, () -> {
            a.broadcastChanges();
            t.assertFalse(a.powered(),"实到 1 B 解除");
            t.assertTrue(a.clickMenuButton(first,a.request(mark.reverse())) && a.powered(),"低位报警反向接通");
            t.setBlock(CELL, Blocks.AIR);
        }).thenExecuteAfter(3, () -> {
            t.assertFalse(t.getBlockState(at).getValue(FloatSwitchBlock.POWERED),"断开时不能假报低位");
            t.assertValueEqual(dial.capacity(),0,"失去测点");
            t.setBlock(CELL, ROCK_CONDENSER.get());
            insert(t,tap(t,CELL,WEST),water(),3500,3500);
            insert(t,tap(t,CELL,EAST),FluidResource.of(Fluids.LAVA),812,812);
        }).thenExecuteAfter(3, () -> {
            a.broadcastChanges();
            t.assertTrue(a.twin() && a.amount() == 3500 && a.capacity() == 4000,"换为凝岩器，水套实量");
            var hot = new FloatContact(4,13,true,false);
            t.assertTrue(a.clickMenuButton(first,a.request(hot)),"转到热芯");
            t.assertTrue(a.amount() == 812 && a.capacity() == 1000 && !a.powered(),"812.5 mB 一档向上取整");
            insert(t,tap(t,CELL,EAST),FluidResource.of(Fluids.LAVA),1,1);
        }).thenExecuteAfter(3, () -> {
            t.assertTrue(t.getBlockState(at).getValue(FloatSwitchBlock.POWERED),"813 mB 热芯触发");
            t.assertValueEqual(stored(t,CELL),3500,"开关不动槽液");
            t.setBlock(at, Blocks.AIR);
            t.setBlock(at, block);
            t.assertFalse(a.stillValid(first),"换新开关后旧菜单失效");
        }).thenSucceed();
    }

    /// One boiler powers two isolated glass lines through a reversible river-pump
    /// retrofit. Charge a one-millibucket tail exactly; lock, short, then reopen.
    private static void relay(GameTestHelper t) {
        var level = t.getLevel();
        var pos = t.absolutePos(CELL);
        var source = CELL.west(2);
        var target = CELL.east(2);
        var steam = CELL.south(2);
        t.setBlock(steam.above(), Blocks.BARREL);
        t.setBlock(steam, STEAM_GENERATOR.get());
        t.getBlockEntity(steam.above(), BarrelBlockEntity.class).setItem(0, new ItemStack(Items.COAL));
        insert(t,tap(t,steam,SOUTH),water(),1000,1000);
        t.setBlock(CELL.south(), POWER_CABLE.get());
        t.setBlock(CELL, RELAY_PUMP.get().defaultBlockState().setValue(RelayPumpBlock.FACING, EAST));
        t.setBlock(CELL.west(), FLUID_PIPE.get());
        t.setBlock(CELL.east(), FLUID_PIPE.get());
        for (var end : List.of(source,target)) {
            t.setBlock(end,SURGE_TANK.get());
            var p = t.absolutePos(end);
            var state = level.getBlockState(p);
            t.assertTrue(MachinePorts.resolve(level,p,state).with(MachinePorts.Role.WATER,end == source ? EAST : WEST)
                    .write(level,p,state),"两只调蓄罐从相对侧连接");
        }
        insert(t,tap(t,source,EAST),water(),1756,1756);
        insert(t,tap(t,target,WEST),water(),15249,15249);
        t.assertTrue(ProcessBuffer.adjustValve(level,t.absolutePos(source),1),"留足一桶");
        var first = operator(t, pos);
        var second = operator(t, pos);
        t.assertTrue(MachinePortsMenu.open(first, pos) && MachinePortsMenu.open(second, pos),"两人同时调速");
        var a = (MachinePortsMenu) first.containerMenu;
        var b = (MachinePortsMenu) second.containerMenu;
        int stale = b.requestGear(2);
        t.assertTrue(a.clickMenuButton(first,a.requestGear(0)),"切慢档");
        t.assertFalse(b.clickMenuButton(second,stale),"旧档位操作拒绝");
        t.assertValueEqual(b.relayGear(),0,"冲突刷新");
        t.assertValueEqual(a.requestGear(3),-1,"拒绝越档");
        t.assertValueEqual(a.requestFloor(0),-1,"不能改罐阀");
        t.startSequence().thenExecuteAfter(13, () -> {
            a.broadcastChanges();
            t.assertValueEqual(stored(t,target),15374,"半秒 125 mB");
            t.assertValueEqual(a.drawBudgetMb(),631,"余可抽量");
            t.assertValueEqual(a.receivingSpaceMb(),626,"余可装量");
            t.assertTrue(a.clickMenuButton(first,a.requestGear(2)),"切快档");
        }).thenExecuteAfter(10, () -> {
            t.assertValueEqual(stored(t,target),15874,"半秒 500 mB");
            t.assertTrue(a.clickMenuButton(first,a.requestGear(0)),"切回慢档");
        }).thenExecuteAfter(20, () -> {
            a.broadcastChanges();
            t.assertValueEqual(stored(t,target),16000,"末次只收 1 mB");
            t.assertValueEqual(stored(t,source),1005,"上游扣水不多不少");
            t.assertValueEqual(a.deliveryMb(),751,"四秒窗真实交付");
            t.assertValueEqual(EnergyBuffer.storedJ(level,t.absolutePos(steam),t.getBlockState(steam)),
                    32000-1502,"每毫桶 2 J，不虚扣整档");
        }).thenExecuteAfter(10, () -> {
            a.broadcastChanges();
            t.assertValueEqual(a.recipe(),RelayPumpBlock.Phase.FULL.ordinal(),"满水停泵");
            t.setBlock(CELL.above(),Blocks.REDSTONE_BLOCK);
            var end = tap(t,target,WEST);
            try (var tx = Transaction.openRoot()) {
                t.assertValueEqual(end.extract(0,water(),500,tx),500,"下游开阀");
                tx.commit();
            }
        }).thenExecuteAfter(20, () -> {
            t.assertValueEqual(stored(t,target),15500,"红石制动不耗水");
            t.setBlock(CELL.above(),Blocks.AIR);
        }).thenExecuteAfter(20, () -> {
            t.assertValueEqual(stored(t,target),15505,"仅余 5 mB");
            t.assertValueEqual(stored(t,source),1000,"保留线不动");
        }).thenExecuteAfter(13, () -> {
            a.broadcastChanges();
            t.assertValueEqual(a.recipe(),RelayPumpBlock.Phase.RESERVE.ordinal(),"保留线停泵");
            for (int i=-1;i<=1;i++) t.setBlock(CELL.north().east(i),FLUID_PIPE.get());
            t.assertTrue(ProcessBuffer.adjustValve(level,t.absolutePos(source),0),"解除保护");
        }).thenExecuteAfter(22, () -> {
            a.broadcastChanges();
            t.assertValueEqual(a.recipe(),RelayPumpBlock.Phase.RETURN.ordinal(),"环网不空转");
            t.assertValueEqual(EnergyBuffer.storedJ(level,t.absolutePos(steam),t.getBlockState(steam)),30488,"锁水和空转不耗电");
            t.assertValueEqual(stored(t,source),1000,"环网不转移水量");
            t.setBlock(CELL.north(),Blocks.AIR);
        }).thenExecuteAfter(21, () -> {
            t.assertValueEqual(stored(t,source),875,"分网后恢复");
            t.assertValueEqual(stored(t,target),15630,"两侧恢复同账");
        }).thenSucceed();
    }

    private static void dial(GameTestHelper t) {
        t.startSequence().thenExecute(() -> {
            t.setBlock(CELL, RIVER_PUMP.get().defaultBlockState().setValue(RiverPumpBlock.FACING, EAST));
            var at = t.absolutePos(CELL);
            var viewer = operator(t, at);
            t.assertTrue(MachinePortsMenu.open(viewer, at), "打开水泵仪表");
            HydraulicBenchChecks.pump(t, at, (MachinePortsMenu) viewer.containerMenu);
        }).thenSucceed();
    }

    private static void panel(GameTestHelper t) {
        t.startSequence().thenExecute(() -> {
            var pos = t.absolutePos(RESERVOIR);
            t.setBlock(RESERVOIR, SURGE_TANK.get());
            var first = operator(t, pos);
            var second = operator(t, pos);
            t.assertTrue(MachinePortsMenu.open(first, pos) && MachinePortsMenu.open(second, pos), "同时打开同一只水罐");
            var a = (MachinePortsMenu) first.containerMenu;
            var b = (MachinePortsMenu) second.containerMenu;
            int prepared = a.requestFloor(4);
            int behind = b.requestFloor(2);
            insert(t, tap(t, RESERVOIR, DOWN), water(), 5500, 5500);
            a.broadcastChanges();
            t.assertValueEqual(a.waterMb(), 5500, "开窗后外部供水");
            t.assertTrue(a.clickMenuButton(first, prepared), "装入水量不作废操作");
            t.assertValueEqual(a.floorBuckets(), 4, "服务端返显水位线");
            t.assertFalse(b.clickMenuButton(second, behind), "另一玩家的旧请求不覆盖新值");
            t.assertValueEqual(b.floorBuckets(), 4, "失败后重新读取水位线");
            t.assertFalse(a.clickMenuButton(first, a.requestFloor(16) + 1), "拒绝越过容量上限");
            t.assertTrue(b.clickMenuButton(second, b.requestFloor(1)), "使用最新状态再次调整");
            t.assertValueEqual(ProcessBuffer.valve(t.getLevel(), pos).available(stored(t, RESERVOIR)), 4500, "保护一桶");
            HydraulicBenchChecks.storage(t, pos);
            second.setPos(Vec3.atCenterOf(pos.above(18)));
            t.assertFalse(b.clickMenuButton(second, b.requestFloor(0)), "离开后不能清空保护");
            t.setBlock(RESERVOIR, ELECTROLYSIS_CELL.get());
            t.assertFalse(a.stillValid(first), "替换设备关闭旧表");
            t.assertTrue(MachinePortsMenu.open(first, pos), "读取电解槽工作状态");
            var cell = (MachinePortsMenu) first.containerMenu;
            ProcessBuffer.signal(t.getLevel(), pos, ProcessBuffer.DRY, 2, true);
            cell.broadcastChanges();
            t.assertValueEqual(cell.recipe(), 2, "缺水时保留真实配方");
            t.assertValueEqual(cell.mode(), ProcessBuffer.DRY, "缺水不是缺电");
            t.assertTrue(cell.accelerated(), "提速模块单独读取");
            t.assertValueEqual(cell.requestFloor(1), -1, "机器不接收保留水位请求");
        }).thenSucceed();
    }

    /// One live condenser, one steam charge and four successive paid deliveries.
    /// Move the sources without opening a second menu or rewriting the block entity.
    private static void quench(GameTestHelper t) {
        var steam = CELL.south(2);
        var stream = CELL.west();
        var core = CELL.east();
        t.setBlock(steam.above(), Blocks.BARREL);
        t.setBlock(steam, STEAM_GENERATOR.get());
        t.getBlockEntity(steam.above(), BarrelBlockEntity.class).setItem(0, new ItemStack(Items.COAL));
        insert(t, tap(t, steam, SOUTH), water(), 1000, 1000);
        t.setBlock(CELL.north(), Blocks.BARREL);
        t.setBlock(CELL.south(), POWER_CABLE.get());
        t.setBlock(CELL, ROCK_CONDENSER.get());

        var pos = t.absolutePos(CELL);
        var viewer = operator(t, pos);
        t.assertTrue(MachinePortsMenu.open(viewer, pos), "open condenser");
        var gauge = (MachinePortsMenu) viewer.containerMenu;
        var inlet = tap(t, CELL, WEST);
        var hot = tap(t, CELL, EAST);
        var lava = FluidResource.of(Fluids.LAVA);
        int inside = WATER_INSIDE | LAVA_INSIDE, ready = WATER_READY | LAVA_READY;
        gauge(t, gauge, inside, 0, 0, 0);
        insert(t, inlet, water(), 249, 249);
        insert(t, hot, lava, 999, 999);
        t.setBlock(stream, Blocks.WATER);
        gauge(t, gauge, inside, 249, 999, 0);
        t.setBlock(stream, Blocks.AIR);
        insert(t, hot, lava, 1, 1);
        gauge(t, gauge, inside | LAVA_READY, 249, 1000, 0);
        insert(t, inlet, water(), 251, 251);
        gauge(t, gauge, inside | ready, 500, 1000, 0);
        t.startSequence().thenExecuteAfter(45, () -> {
            gauge(t, gauge, inside | ready, 500, 1000, 0);
            t.assertTrue(EnergyBuffer.storedJ(t.getLevel(), pos, t.getBlockState(CELL)) > 0, "work begun");
        }).thenExecuteAfter(40, () -> {
            gauge(t, gauge, inside | ready, 250, 1000, 4);
            t.setBlock(core, Blocks.LAVA_CAULDRON);
            gauge(t, gauge, WATER_INSIDE | ready, 250, 1000, 4);
        }).thenExecuteAfter(80, () -> {
            gauge(t, gauge, WATER_INSIDE | LAVA_READY, 0, 1000, 8);
            // Feed falling water from a boxed source. The outlet and copper cable remain dry.
            t.setBlock(stream.below(), Blocks.STONE);
            for (var side : List.of(WEST, NORTH, SOUTH)) {
                t.setBlock(stream.relative(side), Blocks.STONE);
                t.setBlock(stream.above().relative(side), Blocks.STONE);
            }
            t.setBlock(CELL.above(), Blocks.STONE);
            t.setBlock(stream.above(), Blocks.WATER);
            t.setBlock(stream, Blocks.WATER.defaultBlockState().setValue(
                    net.minecraft.world.level.block.state.properties.BlockStateProperties.LEVEL, 8));
            gauge(t, gauge, ready, 0, 1000, 8);
        }).thenExecuteAfter(80, () -> {
            gauge(t, gauge, ready, 0, 1000, 12);
            t.setBlock(core, Blocks.AIR);
            insert(t, inlet, water(), 250, 250);
            gauge(t, gauge, LAVA_INSIDE | ready, 250, 1000, 12);
        }).thenExecuteAfter(80, () -> {
            gauge(t, gauge, LAVA_INSIDE | ready, 250, 1000, 16);
            t.setBlock(stream.above(), Blocks.AIR);
            t.setBlock(stream, Blocks.AIR);
            gauge(t, gauge, inside | ready, 250, 1000, 16);
        }).thenSucceed();
    }

    /// Walk one unmodified production schedule from dry to a real delivery.
    /// Identical failed retries must not keep broadcasting the same fault.
    private static void quenchLamp(GameTestHelper t) {
        t.setBlock(CELL.north(), Blocks.BARREL);
        t.setBlock(CELL, ROCK_CONDENSER.get());
        var unit = t.getBlockEntity(CELL, ProcessBuffer.class);
        var bin = t.getBlockEntity(CELL.north(), BarrelBlockEntity.class);
        var steam = CELL.south(2);
        long[] last = new long[1];
        t.startSequence().thenExecuteAfter(15, () -> {
            t.assertTrue(unit.mode() == ProcessBuffer.DRY && unit.faultPort() == MachinePorts.Role.WATER, "needs water");
            insert(t, tap(t, CELL, WEST), water(), 500, 500);
        }).thenExecuteAfter(80, () -> {
            t.assertTrue(unit.mode() == ProcessBuffer.NO_STOCK && unit.faultPort() == MachinePorts.Role.MEDIUM, "needs lava");
            insert(t, tap(t, CELL, EAST), FluidResource.of(Fluids.LAVA), 1000, 1000);
        }).thenExecuteAfter(80, () -> {
            t.assertTrue(unit.mode() == ProcessBuffer.UNPOWERED && unit.faultPort() == MachinePorts.Role.POWER, "no cable");
            t.setBlock(CELL.south(), POWER_CABLE.get());
            for (int i = 0; i < bin.getContainerSize(); i++) bin.setItem(i, new ItemStack(Items.STONE, 64));
        }).thenExecuteAfter(80, () -> {
            t.assertTrue(unit.mode() == ProcessBuffer.JAMMED && unit.faultPort() == MachinePorts.Role.PRODUCT, "blocked output");
            bin.clearContent();
        }).thenExecuteAfter(80, () -> {
            t.assertTrue(unit.mode() == ProcessBuffer.UNPOWERED && unit.faultPort() == MachinePorts.Role.POWER, "open circuit");
            last[0] = unit.sampleTick();
        }).thenExecuteAfter(20, () -> {
            t.assertTrue(unit.sampleTick() == last[0], "stable lamp should be quiet");
            t.assertValueEqual(unit.waterMb(), 500, "no leaks on a failed retry");
            t.setBlock(steam.above(), Blocks.BARREL);
            t.setBlock(steam, STEAM_GENERATOR.get());
            t.getBlockEntity(steam.above(), BarrelBlockEntity.class).setItem(0, new ItemStack(Items.COAL));
            insert(t, tap(t, steam, SOUTH), water(), 1000, 1000);
        }).thenExecuteAfter(20, () -> {
            t.assertTrue(unit.faultPort() == null && unit.mode() == ProcessBuffer.IDLE, "charge without a false delivery");
        }).thenExecuteAfter(60, () -> {
            t.assertTrue(unit.mode() == ProcessBuffer.RUNNING && unit.faultPort() == null, "first stroke");
            t.assertValueEqual(bin.countItem(Items.COBBLESTONE), 4, "one batch");
            t.assertValueEqual(unit.waterMb(), 250, "one debit");
            t.assertValueEqual(unit.lavaMb(), 1000, "retained heat core");
        }).thenSucceed();
    }

    private static void gauge(GameTestHelper t, MachinePortsMenu menu, int program,
                              int water, int lava, int stones) {
        menu.broadcastChanges();
        t.assertValueEqual(menu.programCode(), program, "actual sources");
        t.assertValueEqual(menu.waterMb(), water, "process water");
        t.assertValueEqual(menu.lavaMb(), lava, "retained heat");
        var bin = t.getBlockEntity(CELL.north(), BarrelBlockEntity.class);
        t.assertValueEqual(bin.countItem(Items.COBBLESTONE), stones, "four stones per delivery");
    }

    /// Existing neighbours retain the same bottom port. The capacity and rate
    /// change with actual connected wet cells, not with the number ever built.
    private static void tower(GameTestHelper t) {
        setup(t);
        var tank = RESERVOIR;
        var level = t.getLevel();
        var root = t.absolutePos(tank);
        var port = tap(t, tank, DOWN);
        var medium = water();
        t.assertValueEqual(port.getCapacityAsLong(0, medium), 16000L, "单罐");
        for (int i = 1; i <= 4; ++i) {
            t.setBlock(tank.above(i), RISER_GLASS.get());
            t.assertValueEqual(port.getCapacityAsLong(0, medium), 16000L + 8000L * i, "旧接口动态加仓");
            for (var face : Direction.values())
                t.assertTrue(level.getCapability(Capabilities.Fluid.BLOCK, root.above(i), face) == null,
                        "各层密封，不能从侧面绕过底部闸口");
        }
        try (var tx = Transaction.openRoot()) {
            t.assertValueEqual(port.insert(0, medium, 50000, tx), 48000, "模拟灌满");
            t.assertValueEqual(port.extract(0, medium, 8166, tx), 8166, "模拟取回一节多");
        }
        for (int i = 0; i <= 4; ++i) t.assertValueEqual(stored(t, tank.above(i)), 0, "五仓一起回滚");
        t.assertTrue(ProcessBuffer.adjustValve(level, root, 16), "保留底仓");
        insert(t, port, medium, 50000, 48000);
        t.assertValueEqual(port.getAmountAsLong(0), 48000L, "达到全塔容量");
        t.assertValueEqual(stored(t, tank), 16000, "冷端只读实际底罐");
        for (int i = 1; i <= 4; i++) t.assertValueEqual(stored(t, tank.above(i)), 8000, "节仓灌满");
        t.startSequence().thenExecuteAfter(13, () -> {
            t.assertValueEqual(stored(t, CELL), 1000, "四个湿仓半秒内释放一桶");
            t.assertValueEqual(stored(t, tank.above(4)), 7000, "先抽最顶层");
            t.assertValueEqual(port.getAmountAsLong(0), 47000L, "入槽前后守恒");
            t.setBlock(tank.east(), Blocks.REDSTONE_BLOCK);
            try (var tx = Transaction.openRoot()) {
                t.assertValueEqual(port.extract(0, medium, 50000, tx), 0, "封底全塔锁水");
            }
            t.setBlock(tank.east(), Blocks.AIR);
            t.setBlock(tank.above(2), Blocks.AIR);
            t.assertValueEqual(port.getAmountAsLong(0), 24000L, "拆第二节，底部只能用一节");
            t.assertValueEqual(stored(t, tank.above(3)), 8000, "脱离的第三节没有凭空消失");
            t.assertValueEqual(stored(t, tank.above(4)), 7000, "脱离的顶层保持原值");
            try (var tx = Transaction.openRoot()) {
                t.assertValueEqual(port.extract(0, medium, 50000, tx), 8000, "底部仍保留十六桶");
                tx.commit();
            }
            t.setBlock(tank.above(2), RISER_GLASS.get());
        }).thenExecuteAfter(4, () -> {
            t.assertValueEqual(port.getAmountAsLong(0), 31000L, "移除仓的八桶未重复，原顶层回流");
            t.assertValueEqual(stored(t, tank.above(1)), 8000, "第一节重新灌满");
            t.assertValueEqual(stored(t, tank.above(2)), 7000, "第二节接回余量");
            t.assertValueEqual(stored(t, tank.above(3)) + stored(t, tank.above(4)), 0, "上方水已下落");
            var line = tap(t, PIPE, SOUTH);
            try (var tx = Transaction.openRoot()) {
                t.assertValueEqual(line.extract(0, medium, 35000, tx), 15000, "管网接受实际塔余量");
            }
            t.assertValueEqual(port.getAmountAsLong(0), 31000L, "撤回管网抽水");
        }).thenSucceed();
    }

    /// Five genuine burns. The first four fill the cells; the fifth remains
    /// in a sealed one-bucket tank until a real, fuel-less furnace needs heat.
    private static void recuperate(GameTestHelper t) {
        var tank = PIPE.west();
        var boiler = tank.above();
        var furnace = PIPE.east();
        var latch = PIPE.south();
        t.setBlock(tank, SURGE_TANK.get());
        for (var side : List.of(NORTH, SOUTH, WEST, DOWN)) t.setBlock(tank.relative(side), Blocks.STONE);
        t.setBlock(boiler, STEAM_GENERATOR.get());
        t.setBlock(boiler.above(), Blocks.BARREL);
        t.setBlock(PIPE, RECUPERATOR.get().defaultBlockState().setValue(HeatBridgeBlock.FACING, EAST));
        t.setBlock(furnace, ALLOY_FURNACE.get());
        t.setBlock(furnace.south(), Blocks.BARREL);
        t.setBlock(furnace.north(), Blocks.BARREL);
        var fuel = t.getBlockEntity(boiler.above(), BarrelBlockEntity.class);
        var inlet = t.getBlockEntity(furnace.south(), BarrelBlockEntity.class);
        var out = t.getBlockEntity(furnace.north(), BarrelBlockEntity.class);
        fuel.setItem(0, new ItemStack(Items.COAL, 6));
        fuel.setItem(1, new ItemStack(ETCHED_CRYSTAL.get()));
        insert(t, tap(t, tank, DOWN), water(), 1000, 1000);
        insert(t, tap(t, boiler, SOUTH), water(), 1000, 1000);
        var level = t.getLevel();
        var origin = t.absolutePos(tank);
        var lens = operator(t, origin);
        t.assertTrue(MachinePortsMenu.open(lens, origin), "tank instruments");
        var view = (MachinePortsMenu) lens.containerMenu;
        final class Bill {
            int deliveries;
            void pulse() {
                var machine = origin.above();
                int burns = deliveries == 0 ? 0 : Math.ceilDiv(deliveries, SteamGeneratorBlock.PULSES_PER_BATCH);
                t.assertTrue(SteamGeneratorBlock.canDraw(level, machine, NORTH), "ready at " + deliveries);
                view.broadcastChanges();
                t.assertValueEqual(view.hotPlates(), Math.min(4, burns), "reading cannot add heat");
                t.assertTrue(SteamGeneratorBlock.draw(level, machine, NORTH), "pulse " + deliveries);
                deliveries++;
                int actual = Math.ceilDiv(deliveries, SteamGeneratorBlock.PULSES_PER_BATCH);
                view.broadcastChanges();
                t.assertValueEqual(fuel.countItem(Items.COAL), 6 - actual, "fuel");
                t.assertValueEqual(view.regenerators(), 1, "one real sink");
                t.assertValueEqual(view.hotPlates(), Math.min(4, actual), "capture once per burn");
                t.assertValueEqual(view.freePlates(), Math.max(0, 4 - actual), "remaining cells");
                t.assertValueEqual(view.jacketHeatJ() + view.hotPlates() * 16_000, actual * 16_000, "no duplicate heat");
                t.assertValueEqual(view.waterMb(), 1000, "retained coolant");
                t.assertValueEqual(stored(t, boiler), 1000, "retained prime");
            }
        }
        var bill = new Bill();
        var sequence = t.startSequence();
        for (int i = 0; i < 4 * SteamGeneratorBlock.PULSES_PER_BATCH + 1; ++i)
            sequence.thenExecuteAfter(SteamGeneratorBlock.INTERVAL + 1, bill::pulse);
        sequence.thenExecute(() -> {
            t.setBlock(latch, Blocks.REDSTONE_BLOCK);
            inlet.setItem(0, new ItemStack(IRON_PLATE.get(), 2));
        }).thenExecuteAfter(18, () -> {
            view.broadcastChanges();
            t.assertValueEqual(view.hotPlates(), 4, "locked cells remain charged");
            t.assertValueEqual(inlet.countItem(IRON_PLATE.get()), 2, "receiver blocked");
            t.assertValueEqual(view.jacketHeatJ(), 16_000, "full jacket");
            t.setBlock(latch, Blocks.AIR);
        }).thenExecuteAfter(28, () -> {
            view.broadcastChanges();
            t.assertValueEqual(view.hotPlates(), 1, "one fifth charge reclaimed after the furnace opens");
            t.assertValueEqual(view.jacketHeatJ(), 0, "not stored twice");
            t.assertValueEqual(inlet.countItem(IRON_PLATE.get()), 1, "preheated one plate");
        }).thenExecuteAfter(96, () -> {
            t.assertValueEqual(out.countItem(STEEL_PLATE.get()), 1, "one net steel plate with no extra fuel");
            t.assertValueEqual(fuel.countItem(Items.COAL), 1, "boiler spent only its five coal");
            t.assertValueEqual(fuel.countItem(ETCHED_CRYSTAL.get()), 1, "condensing module was not fuel");
        }).thenSucceed();
    }

    /// The last mB into a nearly full bath, a stopped branch, and a
    /// forbidden tank-to-tank loop all share the same real outlet.
    private static void penstock(GameTestHelper t) {
        var level=t.getLevel();
        var turbine=PIPE;
        var upper=PIPE.above(2);
        var split=upper.west();
        var header=PIPE.above(5);
        var lower=turbine.east();
        var blue=split.north();
        var amber=split.south();
        t.setBlock(turbine,HEAD_RUNNER.get());
        t.setBlock(header,SURGE_TANK.get());
        for(int i=1;i<=4;i++) t.setBlock(turbine.above(i),PENSTOCK.get());
        t.setBlock(split,SPILL_WEIR.get());
        var fork=t.getBlockState(split);
        var forkAt=t.absolutePos(split);
        t.assertTrue(MachinePorts.resolve(level,forkAt,fork).with(MachinePorts.Role.WATER,EAST)
                .with(MachinePorts.Role.PRODUCT,NORTH).with(MachinePorts.Role.BYPRODUCT,SOUTH)
                .write(level,forkAt,fork),"side inlet and two open flumes");
        for(var end:List.of(lower,blue,amber)){
            t.setBlock(end,ELECTROLYSIS_CELL.get());
            var cell=t.getBlockState(end);
            var at=t.absolutePos(end);
            var face=end.equals(lower)?WEST:end.equals(blue)?SOUTH:NORTH;
            t.assertTrue(MachinePorts.resolve(level,at,cell).with(MachinePorts.Role.MEDIUM,face)
                    .write(level,at,cell),"wet receiver " + face);
        }
        insert(t,tap(t,header,DOWN),water(),16000,16000);
        insert(t,tap(t,blue,SOUTH),water(),875,875);
        var root=t.absolutePos(turbine);
        var state=t.getBlockState(turbine);
        t.startSequence().thenExecuteAfter(13,()->{
            t.assertValueEqual(stored(t,header),15000,"one real 16 B source");
            t.assertValueEqual(stored(t,lower),500,"bottom stroke");
            t.assertValueEqual(stored(t,blue),1000,"raised branch working level");
            t.assertValueEqual(stored(t,amber),375,"raised branch overflow");
            t.assertValueEqual(EnergyBuffer.storedJ(level,root,state),500,"four sections give capped head");
            t.assertTrue(t.getBlockState(upper).getValue(net.minecraft.world.level.block.PipeBlock.WEST),"wet seat");
            t.assertTrue(level.getBlockEntity(t.absolutePos(upper))==null,"no entity in the shaft");
            t.setBlock(turbine.above(),Blocks.AIR);
        }).thenExecuteAfter(10,()->{
            t.assertValueEqual(stored(t,header),14500,"top draw undisturbed");
            t.assertValueEqual(stored(t,lower),500,"no jump across a gap");
            t.assertValueEqual(stored(t,amber),875,"upper tap still open");
            t.setBlock(turbine.above(),PENSTOCK.get());
        }).thenExecuteAfter(21,()->{
            t.assertTrue(stored(t,lower)>500,"reconnected bottom tap");
            t.setBlock(turbine.above().south(),Blocks.REDSTONE_BLOCK);
        }).thenExecuteAfter(12,()->{
            t.assertTrue(t.getBlockState(turbine.above()).getValue(
                    io.github.tki_sor.veilmatics.server.PenstockBlock.POWERED),"red pilot closes bottom only");
            t.assertValueEqual(stored(t,lower),1000,"lower wheel held closed");
            t.assertValueEqual(stored(t,amber),2375,"upper keeps drawing");
            t.setBlock(turbine.above(),t.getBlockState(turbine.above()).setValue(
                    io.github.tki_sor.veilmatics.server.PenstockBlock.SHUT,true));
            t.setBlock(turbine.above().south(),Blocks.AIR);
        }).thenExecuteAfter(20,()->{
            t.assertTrue(!t.getBlockState(turbine.above()).getValue(
                    io.github.tki_sor.veilmatics.server.PenstockBlock.POWERED),"red pilot released");
            t.assertValueEqual(stored(t,lower),1000,"local latch survives signal release");
            t.setBlock(turbine.above(),t.getBlockState(turbine.above()).setValue(
                    io.github.tki_sor.veilmatics.server.PenstockBlock.SHUT,false));
        }).thenExecuteAfter(22,()->{
            t.assertTrue(stored(t,lower)>1000,"unlock both keys");
            var site=t.absolutePos(header);
            var tank=t.getBlockState(header);
            t.assertTrue(MachinePorts.resolve(level,site,tank).with(MachinePorts.Role.WATER,EAST)
                    .write(level,site,tank),"rotate source away");
        }).thenExecuteAfter(12,()->{
            t.assertTrue(!t.getBlockState(header.below()).getValue(net.minecraft.world.level.block.PipeBlock.UP),"blanked feed");
            t.assertValueEqual(stored(t,header)+stored(t,blue)+stored(t,lower)+stored(t,amber),16875,"no ghost water");
            int stock=stored(t,header);
            t.runAfterDelay(16,()->{
                t.assertValueEqual(stored(t,header),stock,"turning the tank shuts the whole column");
                t.succeed();
            });
        });
    }

    private static void spillWeir(GameTestHelper t) {
        var level = t.getLevel();
        var inlet = PIPE.above();
        var primary = PIPE.east(2);
        var overflow = PIPE.west(2);
        var block = SPILL_WEIR.get();
        var at = t.absolutePos(PIPE);
        t.setBlock(PIPE,block);
        t.setBlock(inlet,SURGE_TANK.get());
        t.setBlock(primary,ELECTROLYSIS_CELL.get());
        t.setBlock(overflow,ELECTROLYSIS_CELL.get());
        for (var to : List.of(EAST,WEST)) {
            var end = PIPE.relative(to,2);
            var site = t.absolutePos(end);
            var cell = t.getBlockState(end);
            t.assertTrue(MachinePorts.resolve(level,site,cell).with(MachinePorts.Role.MEDIUM,to.getOpposite())
                    .write(level,site,cell), "lateral inlet " + to);
            t.setBlock(PIPE.relative(to),FLUID_PIPE.get());
        }
        insert(t,tap(t,inlet,DOWN),water(),16_000,16_000);
        insert(t,tap(t,primary,WEST),water(),875,875);
        t.startSequence().thenExecuteAfter(13, () -> {
            t.assertValueEqual(stored(t,primary),1000,"125 mB to reach working mark");
            t.assertValueEqual(stored(t,overflow),375,"375 mB left for second branch");
            t.assertValueEqual(stored(t,inlet),15_500,"one withdrawal for both");
            var weir = (io.github.tki_sor.veilmatics.server.WeirBlock.Flume) level.getBlockEntity(at);
            t.assertValueEqual(weir.main(level.getGameTime()),125,"main gallery");
            t.assertValueEqual(weir.spill(level.getGameTime()),375,"overflow gallery");
        }).thenExecuteAfter(10, () -> {
            t.assertValueEqual(stored(t,primary),1000,"priority line primed");
            t.assertValueEqual(stored(t,overflow),875,"open overflow");
            t.setBlock(PIPE.south(),Blocks.REDSTONE_BLOCK);
        }).thenExecuteAfter(12, () -> {
            t.assertValueEqual(stored(t,inlet),15_000,"gate stop");
            t.setBlock(PIPE.south(),Blocks.AIR);
            insert(t,tap(t,overflow,EAST),water(),3125,3125);
        }).thenExecuteAfter(18, () -> {
            t.assertValueEqual(stored(t,primary),1500,"spare full, return to main");
            t.assertValueEqual(stored(t,overflow),4000,"no overfill");
            t.assertValueEqual(stored(t,inlet),14_500,"balance after stop and restart");
            var state=t.getBlockState(PIPE);
            t.assertTrue(MachinePorts.resolve(level,at,state).with(MachinePorts.Role.BYPRODUCT,EAST)
                    .write(level,at,state),"user may assign both to one face");
        }).thenExecuteAfter(12, () -> {
            t.assertValueEqual(stored(t,inlet),14_500,"colocated outlets fail closed");
            t.assertValueEqual(stored(t,primary),1500,"same line never drawn twice");
        }).thenSucceed();
    }

    /// Real water alone contributes 4 kJ. Two half-second industrial bids
    /// consume 1 kJ first. The nearby boiler has coal but no right to charge.
    private static void surplusCharging(GameTestHelper t) {
        var level = t.getLevel();
        var host = PIPE.east().south();
        var line = host.south();
        var runner = line.south();
        var turbine = t.absolutePos(runner);
        var crest = runner.above(5);
        var bath = runner.east();
        var source = host.north();
        var cell = t.absolutePos(host);
        t.setBlock(runner, HEAD_RUNNER.get());
        t.setBlock(crest, SURGE_TANK.get());
        for (int i = 1; i <= 4; i++) t.setBlock(runner.above(i), PENSTOCK.get());
        t.setBlock(bath, ELECTROLYSIS_CELL.get());
        var wet = t.getBlockState(bath);
        var inlet = t.absolutePos(bath);
        t.assertTrue(MachinePorts.resolve(level, inlet, wet).with(MachinePorts.Role.MEDIUM, WEST)
                .write(level, inlet, wet), "feed the bath from the runner");
        insert(t, tap(t, crest, DOWN), water(), 16_000, 16_000);
        t.setBlock(line, POWER_CABLE.get());
        t.setBlock(line.west(), ELECTROLYSIS_CELL.get());
        t.setBlock(host, MOON_RESONATOR.get().defaultBlockState().setValue(MoonResonatorBlock.FACING, EAST));
        for (var bin : List.of(host.west(), host.east(), source.north(), source.above())) t.setBlock(bin, Blocks.BARREL);
        var fuel = t.getBlockEntity(source.above(), BarrelBlockEntity.class);
        fuel.setItem(0, new ItemStack(Items.COAL));
        t.getBlockEntity(source.north(), BarrelBlockEntity.class).setItem(0, new ItemStack(Items.WATER_BUCKET));
        t.setBlock(source, STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING, SOUTH));
        t.setBlock(host.above(), SURPLUS_COIL.get());
        var work = t.absolutePos(line.west());
        var station = t.getBlockState(line.west());
        t.assertTrue(MachinePorts.resolve(level, work, station).with(MachinePorts.Role.POWER, EAST)
                .write(level, work, station), "use the cable at the east side of the industrial load");
        Runnable take = () -> t.assertValueEqual(PowerCableBlock.transfer(level, work, null, 500, 500, true),
                500, "industrial load takes a full window");
        t.startSequence().thenExecuteAfter(13, () -> {
            t.assertValueEqual(EnergyBuffer.storedJ(level, turbine, t.getBlockState(runner)), 500, "no empty charging");
            t.getBlockEntity(host.west(), BarrelBlockEntity.class).setItem(0, new ItemStack(MOON_CELL.get()));
            take.run();
        }).thenExecuteAfter(10, take).thenExecuteAfter(10, () -> {
            t.assertValueEqual(EnergyBuffer.storedJ(level, cell, t.getBlockState(host)), 0, "let production go first");
            t.assertBlockProperty(host.above(), SurplusCoilBlock.LIT, false);
        }).thenExecuteAfter(20, () -> {
            t.assertBlockProperty(host.above(), SurplusCoilBlock.LIT, true);
        }).thenExecuteAfter(60, () -> {
            t.assertValueEqual(stored(t, bath), 4_000, "four real buckets");
            t.assertValueEqual(EnergyBuffer.storedJ(level, cell, t.getBlockState(host)), 3_000, "bank only the excess");
            t.assertBlockProperty(host.above(), SurplusCoilBlock.LIT, false);
            t.assertBlockProperty(host, MoonResonatorBlock.PROGRESS, 0);
            t.assertValueEqual(fuel.countItem(Items.COAL), 1, "the coil cannot light the boiler");
            t.setBlock(host.above(), Blocks.BARREL);
            t.getBlockEntity(host.above(), BarrelBlockEntity.class).setItem(0, new ItemStack(ETCHED_CRYSTAL.get()));
        }).thenExecuteAfter(24, () -> {
            t.assertTrue(t.getBlockState(host).getValue(MoonResonatorBlock.PROGRESS) > 0,
                    "removing the coil restores normal electric tuning");
            t.assertValueEqual(fuel.countItem(Items.COAL), 0, "normal tuning may spend fuel");
        }).thenSucceed();
    }

    /// A mixed bus may include a boiler that is ready to fire. Neither an empty
    /// bank nor a downstream discharge is permission to light it in surplus mode.
    private static void surplusBank(GameTestHelper t) {
        var level = t.getLevel();
        var host = PIPE.east().south();
        var line = host.south();
        var runner = line.south();
        var crest = runner.above(5);
        var bath = runner.east();
        var source = line.east();
        var storage = t.absolutePos(host);
        var output = t.absolutePos(host.north());
        t.setBlock(runner, HEAD_RUNNER.get());
        t.setBlock(crest, SURGE_TANK.get());
        for (int i = 1; i <= 4; i++) t.setBlock(runner.above(i), PENSTOCK.get());
        t.setBlock(bath, ELECTROLYSIS_CELL.get());
        var wet = t.getBlockState(bath);
        var inlet = t.absolutePos(bath);
        t.assertTrue(MachinePorts.resolve(level, inlet, wet).with(MachinePorts.Role.MEDIUM, WEST)
                .write(level, inlet, wet), "feed the bath below the upper reservoir");
        insert(t, tap(t, crest, DOWN), water(), 16_000, 16_000);
        t.setBlock(line, POWER_CABLE.get());
        t.setBlock(host, POWER_ACCUMULATOR.get());
        t.setBlock(host.west(), CAPACITOR_BANK.get());
        t.setBlock(host.above(), SURPLUS_COIL.get());
        t.setBlock(host.north(), ELECTROLYSIS_CELL.get());
        var load = t.getBlockState(host.north());
        t.assertTrue(MachinePorts.resolve(level, output, load).with(MachinePorts.Role.POWER, SOUTH)
                .write(level, output, load), "downstream load on storage output");
        t.setBlock(source.east(), Blocks.BARREL);
        t.setBlock(source.above(), Blocks.BARREL);
        var fuel = t.getBlockEntity(source.above(), BarrelBlockEntity.class);
        fuel.setItem(0, new ItemStack(Items.COAL));
        t.getBlockEntity(source.east(), BarrelBlockEntity.class).setItem(0, new ItemStack(Items.WATER_BUCKET));
        t.setBlock(source, STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING, WEST));
        t.startSequence().thenExecuteAfter(125, () -> {
            t.assertValueEqual(stored(t, bath), 4_000, "four physical buckets delivered");
            t.assertValueEqual(EnergyBuffer.storedJ(level, storage, t.getBlockState(host)), 4_000,
                    "the head fills from the water turbine, not the boiler");
            t.assertValueEqual(fuel.countItem(Items.COAL), 1, "no thermal charging");
            t.assertBlockProperty(host.above(), SurplusCoilBlock.LIT, false);
            t.assertValueEqual(PowerCableBlock.transfer(level, output, null, 500, 500, true),
                    500, "a surplus bank still supplies a normal load");
        }).thenExecuteAfter(4, () -> {
            t.assertBlockProperty(host.above(), SurplusCoilBlock.LIT, false);
            t.assertValueEqual(EnergyBuffer.storedJ(level, storage, t.getBlockState(host)), 3_500,
                    "do not confuse outgoing power with charging");
            t.setBlock(host.above(), Blocks.AIR);
        }).thenExecuteAfter(35, () -> {
            t.assertValueEqual(fuel.countItem(Items.COAL), 0, "removing the coil restores steam charging");
            t.assertTrue(EnergyBuffer.storedJ(level, storage, t.getBlockState(host)) > 3_500, "steam actually arrives");
        }).thenSucceed();
    }

    private static void headRunner(GameTestHelper t) {
        var runner = PIPE;
        var seat = runner.above();
        var end = runner.east(2);
        var level = t.getLevel();
        var shaft = t.absolutePos(runner);
        var turbine = HEAD_RUNNER.get();
        var state = turbine.defaultBlockState();
        t.setBlock(runner, state);
        t.setBlock(seat, SURGE_TANK.get());
        for (int i = 1; i <= 4; i++) t.setBlock(seat.above(i), RISER_GLASS.get());
        t.setBlock(end, ELECTROLYSIS_CELL.get());
        var site = t.absolutePos(end);
        var recipient = t.getBlockState(end);
        t.assertTrue(MachinePorts.resolve(level, site, recipient).with(MachinePorts.Role.MEDIUM, WEST)
                .write(level, site, recipient), "lateral feed");
        t.setBlock(runner.east(), FLUID_PIPE.get());
        insert(t, tap(t,seat,DOWN), water(), 48_000, 48_000);
        insert(t, tap(t,end,WEST), water(), 3_499, 3_499);
        t.startSequence().thenExecuteAfter(13, () -> {
            t.assertValueEqual(stored(t,end), 3999, "only half a bucket");
            t.assertValueEqual(stored(t,seat.above(4)), 7500, "source top drained");
            t.assertValueEqual(EnergyBuffer.storedJ(level,shaft,state), 500, "one joule per mB capped");
            t.assertValueEqual(turbine.serve(level,shaft,state,NORTH,501,true,false), 0, "no overdraw");
            t.assertValueEqual(turbine.serve(level,shaft,state,EAST,500,true,false), 0, "not a wire tap");
            t.assertValueEqual(turbine.serve(level,shaft,state,NORTH,500,true,false), 500, "power preview");
            t.assertValueEqual(turbine.serve(level,shaft,state,NORTH,500,true,true), 500, "metered output");
            t.assertValueEqual(EnergyBuffer.storedJ(level,shaft,state), 0, "a single withdrawal");
        }).thenExecuteAfter(10, () -> {
            t.assertValueEqual(stored(t,end), 4000, "closed at capacity");
            t.assertValueEqual(stored(t,seat.above(4)), 7499, "exact final millibucket");
            t.assertValueEqual(EnergyBuffer.storedJ(level,shaft,state), 1, "only one joule");
            // Clear the destination but connect an extra, empty reserve.
            t.setBlock(end, Blocks.AIR);
            t.setBlock(end, ELECTROLYSIS_CELL.get());
            var cell = t.getBlockState(end);
            t.assertTrue(MachinePorts.resolve(level,site,cell).with(MachinePorts.Role.MEDIUM,WEST)
                    .write(level, site, cell), "new recipient");
            t.setBlock(runner.east().above(), SURGE_TANK.get());
        }).thenExecuteAfter(12, () -> {
            t.assertValueEqual(stored(t, end), 0, "no store-to-store power loop");
            t.assertValueEqual(stored(t, seat.above(4)), 7499, "no source debit");
            t.setBlock(runner.east().above(), Blocks.AIR);
            t.setBlock(runner.south(), Blocks.REDSTONE_BLOCK);
        }).thenExecuteAfter(20, () -> {
            t.assertValueEqual(stored(t, end), 0, "manual brake");
            t.assertValueEqual(turbine.serve(level,shaft,state,NORTH,1,true,true), 0, "brake also isolates output");
            t.setBlock(runner.south(), Blocks.AIR);
            t.assertTrue(EnergyBuffer.storeJ(level,shaft,state,4000), "wind the spring");
        }).thenExecuteAfter(20, () -> {
            t.assertValueEqual(stored(t,end), 500, "water bypasses a full spring");
            t.assertValueEqual(stored(t,seat.above(4)), 6999, "bypass also consumes water");
            t.assertValueEqual(EnergyBuffer.storedJ(level,shaft,state), 4000, "no overcharge");
            // Idle re-seats must reach already watching clients as well as new ones.
            var spindle = level.getBlockEntity(shaft);
            var base = MachinePorts.resolve(level,shaft,state);
            for (var feed : Direction.values()) {
                var spout = feed.getOpposite();
                var tap = feed.getAxis().isVertical() ? WEST : UP;
                var set = base.with(MachinePorts.Role.WATER, feed)
                        .with(MachinePorts.Role.PRODUCT, spout).with(MachinePorts.Role.POWER_OUT,tap);
                t.assertTrue(set.write(level,shaft,state), "route " + feed);
                int pins = feed.get3DDataValue() | spout.get3DDataValue()<<3 | tap.get3DDataValue()<<6;
                var tag = spindle.getUpdateTag(level.registryAccess());
                t.assertValueEqual(tag.getIntOr("runner_pins", -1),pins,"live couplers " + feed);
                t.assertValueEqual(tag.getIntOr("joules",-1),4000,"re-seating cannot spend work");
            }
            t.assertTrue(base.write(level,shaft,state), "restore default runner");
            t.assertValueEqual(stored(t,seat.above(4)),6999,"re-seating cannot spend water");
        }).thenSucceed();
    }

    /// One airtight 16 kJ charge needs four spray pulses. A second tank has
    /// 30 mB above its raised reserve: the single short pulse must use that
    /// top chamber, not steal from the jacket beneath it.
    private static void wetTower(GameTestHelper t) {
        var level = t.getLevel();
        var tank = CELL.west();
        var upper = CELL.east();
        var spray = tank.west();
        var bank = WET_TOWER.get().defaultBlockState();
        for (var cell : List.of(tank, upper)) {
            t.setBlock(cell, SURGE_TANK.get());
            for (var side : Direction.values()) t.setBlock(cell.relative(side), Blocks.STONE);
        }
        t.setBlock(spray, bank.setValue(WetTowerBlock.FACING, EAST));
        t.setBlock(upper.east(), bank.setValue(WetTowerBlock.FACING, WEST));
        t.setBlock(upper.above(), RISER_GLASS.get());
        insert(t, tap(t, tank, DOWN), water(), 2200, 2200);
        insert(t, tap(t, upper, DOWN), water(), 16030, 16030);
        var site = t.absolutePos(tank);
        var top = t.absolutePos(upper);
        t.assertTrue(ProcessBuffer.adjustValve(level, site, 2), "two-bucket floor");
        t.assertTrue(ProcessBuffer.adjustValve(level, top, 16), "keep full base");
        HydraulicBenchChecks.charge(t, site);
        HydraulicBenchChecks.charge(t, top);
        var tech = operator(t, site);
        t.assertTrue(MachinePortsMenu.open(tech, site), "wet jacket menu opened");
        var menu = (MachinePortsMenu) tech.containerMenu;
        t.startSequence().thenExecuteAfter(5, () -> {
            HydraulicBenchChecks.heat(t, site, 12000);
            t.assertTrue(t.getBlockState(spray).getValue(WetTowerBlock.WET), "active curtain");
            t.assertValueEqual(stored(t, tank), 2150, "one metered discharge");
            t.assertValueEqual(stored(t, upper), 16000, "top-first draw kept the reserve");
            t.assertValueEqual(stored(t, upper.above()), 0, "last 30 mB delivered");
            HydraulicBenchChecks.heat(t, top, 13600);
        }).thenExecuteAfter(20, () -> {
            HydraulicBenchChecks.heat(t, site, 8000);
            t.assertValueEqual(stored(t, tank), 2100, "limited to 50 mB per second");
            var live = WetTowerBlock.meter(level, site.west(), t.getBlockState(spray));
            t.assertValueEqual(live.waterMb(), 100, "paid water on the correct face");
            t.assertValueEqual(live.heatJ(), 8000, "two strokes on the correct face");
            t.assertFalse(live.fullWindow(), "first four seconds not yet sampled");
            menu.broadcastChanges();
            t.assertValueEqual(menu.jacketMistMask(), 1 << WEST.ordinal(), "west seat only");
            t.assertValueEqual(menu.jacketSprayMask(), 1 << WEST.ordinal(), "west seat is spraying");
            t.assertValueEqual(menu.jacketWaterUsed(), 100, "real consumption on open instrument");
            t.assertValueEqual(menu.jacketReleasedJ(), 8000, "real heat on open instrument");
            t.assertFalse(menu.jacketMeasured(), "no rate extrapolation");
            var dry = WetTowerBlock.meter(level, top.east(), t.getBlockState(upper.east()));
            t.assertValueEqual(dry.heatJ(), 2400, "actual heat, not rated power");
            t.assertValueEqual(dry.waterMb(), 30, "partial shot");
            t.assertValueEqual(dry.status().name(), "DRY", "floor reached");
        }).thenExecuteAfter(61, () -> {
            HydraulicBenchChecks.heat(t, site, 0);
            t.assertValueEqual(stored(t, tank), 2000, "200 mB for a sealed charge");
            var live = WetTowerBlock.meter(level, site.west(), t.getBlockState(spray));
            t.assertTrue(live.fullWindow(), "continuous four-second window");
            t.assertValueEqual(live.waterMb(), 150, "first shot has aged out");
            menu.broadcastChanges();
            t.assertTrue(menu.jacketMeasured(), "steady instrument window");
            t.assertValueEqual(menu.jacketWaterUsed(), live.waterMb(), "rolling total at the menu");
            t.assertValueEqual(menu.jacketReleasedJ(), live.heatJ(), "rolling load at the menu");
            t.assertFalse(t.getBlockState(spray).getValue(WetTowerBlock.WET), "dry after final shot");
            HydraulicBenchChecks.charge(t, site);
        }).thenExecuteAfter(21, () -> {
            HydraulicBenchChecks.heat(t, site, 16000);
            t.setBlock(spray.north(), Blocks.REDSTONE_BLOCK);
            t.assertTrue(ProcessBuffer.adjustValve(level, site, 0), "release floor");
        }).thenExecuteAfter(22, () -> {
            HydraulicBenchChecks.heat(t, site, 16000);
            menu.broadcastChanges();
            t.assertValueEqual(menu.jacketClosedMask(), 1 << WEST.ordinal(), "redstone cutoff at the correct outlet");
            t.setBlock(spray.above(), Blocks.GLASS);
            t.setBlock(spray.north(), Blocks.AIR);
        }).thenExecuteAfter(22, () -> {
            HydraulicBenchChecks.heat(t, site, 16000);
            t.assertValueEqual(stored(t, tank), 2000, "cut-off, blocked and reserved all conserve water");
            menu.broadcastChanges();
            t.assertValueEqual(menu.jacketClosedMask(), 1 << WEST.ordinal(), "roof over fan");
            t.setBlock(spray.above(), Blocks.AIR);
        }).thenExecuteAfter(26, () -> {
            int used = 2000 - stored(t, tank);
            t.assertTrue(used == 50 || used == 100, "air restored, hot jacket rearmed");
            HydraulicBenchChecks.heat(t, site, 16000 - used * 80);
            menu.broadcastChanges();
            t.assertValueEqual(menu.jacketClosedMask(), 0, "free exhaust");
            t.assertValueEqual(menu.jacketWaterUsed(), used, "older cycle not double-billed");
            HydraulicBenchChecks.heat(t, top, 13600);
        }).thenSucceed();
    }

    /// The east fin bank is the only heat path. Alter its *third* segment
    /// between gauge reads to prove that remote obstructions settle their own interval.
    private static void fins(GameTestHelper t) {
        var origin = CELL.west();
        var world = t.getLevel();
        var site = t.absolutePos(origin);
        var bank = FIN_BANK.get().defaultBlockState().setValue(FinBankBlock.FACING, WEST);
        t.setBlock(origin, SURGE_TANK.get());
        insert(t, tap(t, origin, DOWN), water(), 1000, 1000);
        for (var face : Direction.values()) if (face != EAST) t.setBlock(origin.relative(face), Blocks.STONE);
        for (int i = 1; i <= 4; ++i) t.setBlock(origin.east(i), bank);
        var tech = operator(t, site);
        t.assertTrue(MachinePortsMenu.open(tech, site), "reservoir panel");
        var menu = (MachinePortsMenu) tech.containerMenu;
        var wall = origin.east(3).above();
        var gap = origin.east(2);
        var end = site.east(4);
        final class ThermalBill {
            long tick = world.getGameTime();
            int left = 16_000;
            void read(int oldWatts, int ducts) {
                long now = world.getGameTime();
                left = (int)Math.max(0, left - (now - tick) * oldWatts / 20);
                tick = now;
                menu.broadcastChanges();
                t.assertValueEqual(menu.jacketHeatJ(), left, "settle the old rate up to the change");
                t.assertValueEqual(menu.waterMb(), 1000, "sealed circuit loses no water");
                t.assertValueEqual(menu.jacketDucts(), ducts, "through-vents");
                t.assertValueEqual(menu.jacketVentMask(), 0, "no air against the tank");
                t.assertValueEqual(menu.jacketFinMask(), 1 << EAST.ordinal(), "root socket");
            }
        }
        var bill = new ThermalBill();
        HydraulicBenchChecks.boil(t, site);
        bill.read(0, 8);
        t.startSequence().thenExecuteAfter(20, () -> {
            t.assertValueEqual(world.getBlockState(end).getValue(FinBankBlock.DRAFT), 2, "two lit ribs");
            t.setBlock(wall, Blocks.STONE);
            bill.read(4000, 7);
        }).thenExecuteAfter(20, () -> {
            t.assertValueEqual(world.getBlockState(end.west()).getValue(FinBankBlock.DRAFT), 1, "one lit rib");
            t.setBlock(gap, Blocks.AIR);
            bill.read(3500, 2);
        }).thenExecuteAfter(20, () -> {
            t.assertValueEqual(world.getBlockState(end).getValue(FinBankBlock.DRAFT), 0, "orphan dark");
            t.setBlock(gap, bank.setValue(FinBankBlock.FACING, EAST));
            bill.read(1000, 2);
            t.setBlock(gap, bank);
            t.setBlock(wall, Blocks.AIR);
            bill.read(0, 8);
        }).thenExecuteAfter(44, () -> {
            bill.read(4000, 8);
            t.assertValueEqual(menu.jacketHeatJ(), 0, "standby");
        }).thenExecuteAfter(3, () -> {
            t.assertValueEqual(world.getBlockState(end).getValue(FinBankBlock.DRAFT), 0, "cold end");
            HydraulicBenchChecks.boil(t, site);
        }).thenSucceed();
    }

    private static void observers(GameTestHelper t) {
        t.startSequence().thenExecute(() -> {
            t.setBlock(CELL, SURGE_TANK.get());
            var world = t.getLevel();
            var site = t.absolutePos(CELL);
            var tank = t.getBlockEntity(CELL, ProcessBuffer.class);
            var first = operator(t, site);
            t.assertTrue(MachinePortsMenu.open(first, site), "first gauge");
            var gauge = (MachinePortsMenu) first.containerMenu;
            insert(t, tap(t, CELL, DOWN), water(), 8000, 8000);
            t.assertTrue(gauge.clickMenuButton(first, gauge.requestFloor(8)), "hold 8 B");
            HydraulicWatchCheck.sweep(t);
            HydraulicWatchCheck.same(t, tank, 8000, 8, -1);

            // The second observer arrives after the original valve edit.
            var late = operator(t, site);
            t.assertTrue(MachinePortsMenu.open(late, site), "late gauge");
            var second = (MachinePortsMenu) late.containerMenu;
            var state = world.getBlockState(site);
            var ports = MachinePorts.resolve(world, site, state);
            t.assertTrue(ports.with(MachinePorts.Role.WATER, EAST).write(world, site, state), "rotate in place");
            insert(t, tap(t, CELL, EAST), water(), 1, 1);
            HydraulicWatchCheck.same(t, tank, 8001, 8, EAST.ordinal());
            t.setBlock(CELL.west(), Blocks.REDSTONE_BLOCK);
            HydraulicWatchCheck.same(t, tank, 8001, 8, -1);
            for (var menu : List.of(gauge,second)) {
                menu.broadcastChanges();
                t.assertTrue(menu.paused(), "both see the closed outlet");
                t.assertValueEqual(menu.floorBuckets(), 8, "both see the holdback");
                t.assertValueEqual(menu.waterMb(), 8001, "both see the 1 mB change");
                t.assertValueEqual(menu.ports().side(MachinePorts.Role.WATER), EAST, "both see the new outlet");
            }
            t.setBlock(CELL.west(), Blocks.AIR);
            HydraulicWatchCheck.same(t, tank, 8001, 8, EAST.ordinal());
            t.assertTrue(second.clickMenuButton(late, second.requestFloor(9)), "late edit");
            gauge.broadcastChanges();
            t.assertValueEqual(gauge.floorBuckets(), 9, "original gauge follows late edit");
            HydraulicWatchCheck.same(t, tank, 8001, 9, -1);
        }).thenSucceed();
    }

    private static void reserve(GameTestHelper t) {
        setup(t);
        t.assertTrue(ProcessBuffer.adjustValve(t.getLevel(), t.absolutePos(RESERVOIR), 2), "保留两桶");
        insert(t, tap(t, RESERVOIR, DOWN), water(), 3500, 3500);
        t.startSequence().thenExecuteAfter(24, () -> {
            t.assertValueEqual(stored(t, CELL), 1000, "只补第一桶");
            t.assertValueEqual(stored(t, RESERVOIR), 2500, "扣实际补量");
            var port = tap(t, PIPE, SOUTH);
            try (var tx = Transaction.openRoot()) {
                t.assertValueEqual(port.extract(0, water(), 1000, tx), 500, "不动罐底留水");
                tx.commit();
            }
            t.assertValueEqual(stored(t, RESERVOIR), 2000, "两桶保留");
            ProcessBuffer.adjustValve(t.getLevel(), t.absolutePos(RESERVOIR), 0);
            t.setBlock(RESERVOIR.east(), Blocks.REDSTONE_BLOCK);
            try (var tx = Transaction.openRoot()) {
                t.assertValueEqual(port.extract(0, water(), 1000, tx), 0, "红石封出口");
            }
        }).thenSucceed();
    }

    private static void steam(GameTestHelper t) {
        t.setBlock(PIPE, STEAM_GENERATOR.get());
        t.setBlock(CELL, Blocks.BARREL);
        var box = t.getBlockEntity(CELL, BarrelBlockEntity.class);
        box.setItem(0, new ItemStack(Items.COAL, 2));
        var inlet = tap(t, PIPE, SOUTH);
        insert(t, inlet, water(), 999, 999);
        var level = t.getLevel();
        var pos = t.absolutePos(PIPE);
        t.assertTrue(!SteamGeneratorBlock.draw(level, pos, NORTH), "差一毫桶也不扣煤");
        t.assertValueEqual(box.countItem(Items.COAL), 2, "燃料未扣");
        insert(t, inlet, water(), 1, 1);
        var viewer = operator(t, pos);
        t.assertTrue(MachinePortsMenu.open(viewer, pos), "打开蒸汽仪表");
        var meter = (MachinePortsMenu) viewer.containerMenu;
        t.assertTrue(SteamGeneratorBlock.canDraw(level, pos, NORTH), "预览可开炉");
        meter.broadcastChanges();
        t.assertValueEqual(meter.programCode(), 0, "预览不产生流动");
        t.assertValueEqual(stored(t, PIPE), 1000, "预览不耗水");
        t.assertTrue(SteamGeneratorBlock.draw(level, pos, NORTH), "供电后取水");
        t.assertValueEqual(stored(t, PIPE), 0, "只扣整桶");
        t.assertValueEqual(box.countItem(Items.COAL), 1, "只扣一次煤");
        meter.broadcastChanges();
        t.assertTrue(meter.programCode() > 0 && meter.waterMb() == 0, "最后一桶实际进水可见");
        t.startSequence().thenExecuteAfter(11, () -> {
            meter.broadcastChanges();
            t.assertValueEqual(meter.programCode(), 0, "炉内余电不会持续吸水");
        }).thenSucceed();
    }

    private static void meters(GameTestHelper t) {
        t.setBlock(PIPE, STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING, EAST));
        t.setBlock(CELL, Blocks.BARREL);
        var fuel = t.getBlockEntity(CELL, BarrelBlockEntity.class);
        fuel.setItem(0, new ItemStack(Items.COAL, 2));
        t.setBlock(PIPE.east(), ELECTROLYSIS_CELL.get());
        insert(t, tap(t, PIPE, WEST), water(), 2250, 2250);
        var level = t.getLevel();
        var pos = t.absolutePos(PIPE);
        int delivered = PowerCableBlock.transfer(level, pos.east(), WEST, 1000, 1000, true);
        t.assertValueEqual(delivered, 1000, "只取 1 kJ，不能把 4 kJ 误算为已用");
        var prefix = "status.veilmatics.steam_generator.";
        var live = STEAM_GENERATOR.get().readStatus(level, pos, level.getBlockState(pos));
        t.assertValueEqual(live, Component.translatable(prefix + "live",
                EngineeringUnits.power(2000), EngineeringUnits.energy(31000), EngineeringUnits.volume(1250)),
                "真实电功率、余电和液量");
        t.startSequence().thenExecuteAfter(14, () -> {
            var cold = STEAM_GENERATOR.get().readStatus(level, pos, level.getBlockState(pos));
            t.assertValueEqual(cold, Component.translatable(prefix + "summary",
                    Component.translatable(prefix + "stored"), EngineeringUnits.energy(31000),
                    Items.COAL.getDefaultInstance().getHoverName()), "停机后仍保留 3 kJ 的分段余电");
            t.assertValueEqual(stored(t, PIPE), 1250, "查看不点火、不取水");
            t.assertValueEqual(fuel.countItem(Items.COAL), 1, "查看不取燃料");
        }).thenSucceed();
    }

    private static void temper(GameTestHelper t) {
        t.setBlock(CELL, ALLOY_FURNACE.get());
        for (var face : List.of(NORTH, SOUTH, UP, DOWN)) t.setBlock(CELL.relative(face), Blocks.BARREL);
        var input = t.getBlockEntity(CELL.south(), BarrelBlockEntity.class);
        var output = t.getBlockEntity(CELL.north(), BarrelBlockEntity.class);
        var hearth = t.getBlockEntity(CELL.above(), BarrelBlockEntity.class);
        var cold = t.getBlockEntity(CELL.below(), BarrelBlockEntity.class);
        input.setItem(0, new ItemStack(IRON_PLATE.get(), 2));
        hearth.setItem(0, new ItemStack(Items.COAL));
        cold.setItem(0, new ItemStack(ARCANE_CHIP.get()));
        cold.setItem(1, new ItemStack(Items.WATER_BUCKET));
        insert(t, tap(t, CELL, EAST), water(), 1250, 1250);
        t.startSequence().thenExecuteAfter(34, () -> {
            t.assertValueEqual(stored(t, CELL), 1250, "未到浸淬工步先不扣水");
            for (int i=0;i<output.getContainerSize();i++) output.setItem(i, new ItemStack(Items.STONE, 64));
        }).thenExecuteAfter(18, () -> {
            t.assertValueEqual(stored(t, CELL), 1250, "出料被堵时不浪费水");
            output.setItem(0, ItemStack.EMPTY);
        }).thenExecuteAfter(14, () -> {
            t.assertValueEqual(output.countItem(STEEL_PLATE.get()), 1, "疏通后交第一片");
            t.assertValueEqual(stored(t, CELL), 250, "只取一桶，保留零头");
            t.assertValueEqual(cold.countItem(Items.WATER_BUCKET), 1, "管路优先于桶");
        }).thenExecuteAfter(40, () -> {
            t.assertValueEqual(output.countItem(STEEL_PLATE.get()), 2, "缺水时旧厂桶路仍可工作");
            t.assertValueEqual(stored(t, CELL), 250, "桶路不吞管内零头");
            t.assertValueEqual(cold.countItem(Items.BUCKET), 1, "旧桶退回");
            t.assertValueEqual(cold.countItem(ARCANE_CHIP.get()), 1, "保留淬火模块");
        }).thenSucceed();
    }

    private static int headPort(GameTestHelper t) {
        var vessel = t.getBlockEntity(CELL, ProcessBuffer.class);
        return vessel.getUpdateTag(t.getLevel().registryAccess()).getIntOr("wet_face", -1);
    }

    private static void head(GameTestHelper t) {
        t.setBlock(CELL, SURGE_TANK.get());
        var world = t.getLevel();
        var cell = t.absolutePos(CELL);
        t.assertValueEqual(headPort(t), -1, "空罐无水柱");
        insert(t, tap(t, CELL, DOWN), water(), 1000, 1000);
        t.assertValueEqual(headPort(t), DOWN.ordinal(), "连通阀压头");
        ProcessBuffer.adjustValve(world, cell, 1);
        t.assertValueEqual(headPort(t), -1, "保留水位以下不抬高液面");
        insert(t, tap(t, CELL, DOWN), water(), 1, 1);
        t.assertValueEqual(headPort(t), DOWN.ordinal(), "跨过保留线一毫桶也要同步");
        var state = world.getBlockState(cell);
        var ports = MachinePorts.resolve(world, cell, state);
        t.assertTrue(ports.with(MachinePorts.Role.WATER, SOUTH).write(world, cell, state), "侧面出水");
        t.assertValueEqual(headPort(t), SOUTH.ordinal(), "改变接口后不能照旧底部出水");
        t.setBlock(CELL.east(), Blocks.REDSTONE_BLOCK);
        t.assertValueEqual(headPort(t), -1, "关阀即失去静压");
        t.setBlock(CELL.east(), Blocks.AIR);
        t.assertValueEqual(headPort(t), SOUTH.ordinal(), "解锁后静压恢复");
        t.assertValueEqual(stored(t, CELL), 1001, "静止水柱不虚构容量也不耗水");
        t.succeed();
    }

    private static void seam(GameTestHelper t) {
        t.setBlock(PIPE, FLUID_PIPE.get());
        t.setBlock(PIPE.east(), FLUID_PIPE.get());
        t.setBlock(PIPE.west(), FLUID_PIPE.get());
        t.assertBlockProperty(PIPE, FluidPipeBlock.SPAN, true);
        t.setBlock(PIPE.north(), FLUID_PIPE.get());
        t.assertBlockProperty(PIPE, FluidPipeBlock.SPAN, false);
        t.setBlock(PIPE.north(), Blocks.AIR);
        t.assertBlockProperty(PIPE, FluidPipeBlock.SPAN, true);
        t.setBlock(PIPE.east(), ROCK_CONDENSER.get());
        t.assertBlockProperty(PIPE, FluidPipeBlock.SPAN, false);
        t.setBlock(PIPE.east(), Blocks.AIR);
        t.setBlock(PIPE.west(), Blocks.AIR);
        t.setBlock(PIPE.above(), FLUID_PIPE.get());
        t.setBlock(PIPE.below(), FLUID_PIPE.get());
        t.assertBlockProperty(PIPE, FluidPipeBlock.SPAN, true);
        t.setBlock(PIPE.below(), Blocks.AIR);
        t.assertBlockProperty(PIPE, FluidPipeBlock.SPAN, false);
        t.succeed();
    }

    private static void mill(GameTestHelper t) {
        t.setBlock(CELL, RIVER_PUMP.get().defaultBlockState().setValue(RiverPumpBlock.FACING, EAST));
        t.setBlock(CELL.above(), Blocks.REDSTONE_BLOCK);
        t.setBlock(CELL.west(), WATER_WHEEL.get());
        t.setBlock(CELL.east(), SURGE_TANK.get());
        var level = t.getLevel();
        var pump = t.getBlockEntity(CELL, HydraulicDrive.class);
        var wheel = t.getBlockEntity(CELL.west(), HydraulicDrive.class);
        var source = t.absolutePos(CELL);
        t.assertTrue(EnergyBuffer.storeJ(level, source, pump.getBlockState(), 500), "保留已付八分之一冲程");
        t.startSequence().thenExecuteAfter(14, () -> {
            t.assertValueEqual(pump.mode(), ProcessBuffer.PAUSED, "停泵时不继续抽水");
            t.assertValueEqual(pump.joules(), 500, "暂停不丢冲程");
            t.assertTrue(wheel.getUpdateTag(level.registryAccess()).isEmpty(), "水车不定期下发运转包");
            t.setBlock(CELL.above(), Blocks.AIR);
        }).thenExecuteAfter(22, () -> {
            t.assertValueEqual(pump.mode(), ProcessBuffer.DRY, "失去有效水源时停止");
            var tag = pump.getUpdateTag(level.registryAccess());
            t.assertValueEqual(tag.getIntOr("lamp", -1), ProcessBuffer.DRY, "新观察者看见缺水");
            t.assertValueEqual(tag.getIntOr("joules", -1), 500, "新观察者保留冲程");
            t.assertTrue(!tag.contains("step") && !tag.contains("out"), "止动后无虚假运动");
            t.assertValueEqual(stored(t, CELL.east()), 0, "不向缺水的管路凭空送水");
        }).thenSucceed();
    }

    private static void sockets(GameTestHelper t) {
        setup(t);
        var level = t.getLevel();
        var pos = t.absolutePos(CELL);
        var old = tap(t, CELL, DOWN);
        var state = level.getBlockState(pos);
        var changed = MachinePorts.resolve(level, pos, state).with(MachinePorts.Role.MEDIUM, EAST);
        t.assertTrue(changed.write(level, pos, state), "把入水口拨向东面");
        insert(t, old, water(), 500, 0);
        insert(t, tap(t, CELL, EAST), water(), 500, 500);
        t.assertValueEqual(stored(t, CELL), 500, "旧的流体能力不得绕过新面向");
        t.succeed();
    }
}
