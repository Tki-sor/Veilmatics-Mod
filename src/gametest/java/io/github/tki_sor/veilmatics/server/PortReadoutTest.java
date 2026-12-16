package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.MEDIUM;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.POWER;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.PRODUCT;
import static io.github.tki_sor.veilmatics.server.PortStencil.ELECTROLYSIS;

import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.PortReadout.Probe;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// The HUD and the machine menu have to see the same non-default wiring. The
/// client cannot ask about invisible sites, or supply edits via its choice of row.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class PortReadoutTest {
    private static final Identifier INFUSER = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "live_port_infuser");
    private static final Identifier TEST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "live_port_readout");
    private static final Identifier CHARGE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "live_port_cell_inlet");
    private static final Identifier JACKET = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "live_port_jacket");
    private static final Identifier FAULT = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "live_port_faults");
    private static final Identifier TEMPLATE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");
    private static final BlockPos SITE = new BlockPos(7, 3, 6);
    private PortReadoutTest() {}

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            registry.register(INFUSER, PortReadoutTest::infuser);
            registry.register(TEST, PortReadoutTest::check);
            registry.register(CHARGE, PortReadoutTest::charge);
            registry.register(JACKET, PortReadoutTest::jacket);
            registry.register(FAULT, PortReadoutTest::faults);
        });
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var environment = event.registerEnvironment(TEST);
        var data = new TestData<>(environment, TEMPLATE, 200, 0, true);
        var sky = new TestData<>(environment, Level.OVERWORLD, TEMPLATE, 200,
                5, true, Rotation.NONE, false, 1, 1, true, 0);
        event.registerTest(INFUSER, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, INFUSER), sky));
        event.registerTest(TEST, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, TEST), data));
        event.registerTest(JACKET, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, JACKET), data));
        event.registerTest(FAULT, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, FAULT), data));
        event.registerTest(CHARGE, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, CHARGE), data));
    }

    /// A charging barrel exchanges a cell at FEED, a foundry exchanges one
    /// at CELL. The same failure must light opposite ports after a remap.
    private static void infuser(GameTestHelper test) {
        var block = MOON_INFUSER.get();
        var role = block.getStateDefinition().getProperty("role");
        var steel = block.defaultBlockState().cycle(role);
        var charger = steel.cycle(role).setValue(MoonInfuserBlock.CHARGE, MoonInfuserBlock.moonChargeCapacity());
        var pos = test.absolutePos(SITE);
        var level = test.getLevel();
        var empty = MOON_CELL.get();
        var full = CHARGED_MOON_CELL.get();
        var feed = MachinePorts.Role.FEED;
        var cell = MachinePorts.Role.CELL;
        test.setBlock(SITE, charger);
        test.assertTrue(MachinePorts.resolve(level, pos, charger).with(feed, Direction.WEST).with(cell, Direction.EAST)
                .write(level, pos, charger), "把共桶充匣口改到西面");
        var supply = box(test, SITE.west());
        test.setBlock(SITE.west().below(), CHUTE.get());
        test.getBlockEntity(SITE.west().below(), TransportBlockEntity.class).setFilter(full.getDefaultInstance());
        test.assertTrue(MoonCellBarrel.chargingPort(level, pos.west(), pos.north()), "满匣筛样与独立进料口");
        test.assertTrue(SkyExposure.above(level, pos), "露天充匣");
        for (var first : new ItemStack[]{ItemStack.EMPTY, Items.COBBLESTONE.getDefaultInstance()}) {
            supply.setItem(0, first);
            test.tickBlock(SITE);
            assertPort(test, test.getBlockEntity(SITE, ProcessBuffer.class), ProcessBuffer.NO_STOCK, feed,
                    PortStencil.INFUSER, MoonInfuserBlock.FILL_CELL);
        }
        for (int i = 0; i < supply.getContainerSize(); i++) supply.setItem(i, new ItemStack(empty, 2));
        test.tickBlock(SITE);
        var buffer = test.getBlockEntity(SITE, ProcessBuffer.class);
        assertPort(test, buffer, ProcessBuffer.JAMMED, feed, PortStencil.INFUSER, MoonInfuserBlock.FILL_CELL);
        test.assertValueEqual(Port.blocked(buffer.getUpdateTag(level.registryAccess())
                .getByteOr("outlets", (byte) Port.DEFAULT)), Port.LEFT, "充匣堵塞应显示在西侧共桶");
        test.assertValueEqual(block.readStatus(level, pos, level.getBlockState(pos)),
                Component.translatable("status.veilmatics.moon.status", MoonInfuserBlock.moonChargeCapacity(), 0,
                        Component.translatable("status.veilmatics.moon.role.charge").append(" · ")
                                .append(Component.translatable("status.veilmatics.moon.fill_cell_barrel_full",
                                        Component.translatable("hud.veilmatics.west")))),
                "充匣同桶提示必须指进料口");
        test.assertBlockProperty(SITE, MoonInfuserBlock.CHARGE, MoonInfuserBlock.moonChargeCapacity());
        test.assertValueEqual(supply.countItem(empty), 54, "无空位不得扣匣");
        supply.setItem(0, ItemStack.EMPTY);
        test.tickBlock(SITE);
        test.assertTrue(buffer.mode() == ProcessBuffer.RUNNING && buffer.faultPort() == null, "充匣恢复后熄灭警告");
        test.assertValueEqual(supply.countItem(empty), 51, "同桶只取一空匣");
        test.assertValueEqual(supply.countItem(full), 1, "同桶交付一满匣");
        test.assertBlockProperty(SITE, MoonInfuserBlock.CHARGE, 0);

        supply.clearContent();
        test.setBlock(SITE, Blocks.AIR);
        test.setBlock(SITE, steel);
        test.setBlock(SITE.above(), Blocks.STONE);
        test.assertTrue(MachinePorts.resolve(level, pos, steel).with(cell, Direction.EAST)
                .with(MachinePorts.Role.BYPRODUCT, Direction.WEST).write(level, pos, steel), "改为东侧同桶换匣");
        test.setBlock(SITE.west(), Blocks.AIR);
        box(test, SITE.south()).setItem(0, IRON_PLATE.get().getDefaultInstance());
        box(test, SITE.north());
        var swap = box(test, SITE.east());
        test.tickBlock(SITE);
        buffer = test.getBlockEntity(SITE, ProcessBuffer.class);
        assertPort(test, buffer, ProcessBuffer.NO_STOCK, cell, PortStencil.INFUSER, MoonInfuserBlock.DRAW_CELL);
        for (int i = 0; i < swap.getContainerSize(); i++) swap.setItem(i, new ItemStack(full, 2));
        test.tickBlock(SITE);
        assertPort(test, buffer, ProcessBuffer.JAMMED, cell, PortStencil.INFUSER, MoonInfuserBlock.DRAW_CELL);
        test.assertValueEqual(Port.blocked(buffer.getUpdateTag(level.registryAccess())
                .getByteOr("outlets", (byte) Port.DEFAULT)), Port.RIGHT, "退匣堵塞应显示在东侧共桶");
        test.assertValueEqual(block.readStatus(level, pos, level.getBlockState(pos)),
                Component.translatable("status.veilmatics.moon.status", 0, 0,
                        Component.translatable("status.veilmatics.moon.role.steel").append(" · ")
                                .append(Component.translatable("status.veilmatics.moon.cell_barrel_full",
                                        Component.translatable("hud.veilmatics.east")))),
                "灌钢同桶提示必须指满匣口");
        test.assertValueEqual(swap.countItem(full), 54, "无退匣空位不取满匣");
        swap.setItem(0, ItemStack.EMPTY);
        test.tickBlock(SITE);
        test.assertTrue(buffer.mode() == ProcessBuffer.RUNNING && buffer.faultPort() == null, "灌钢换匣后熄灭警告");
        test.assertValueEqual(swap.countItem(full), 51, "同桶只取一满匣");
        test.assertValueEqual(swap.countItem(empty), 1, "同桶退一空匣");
        test.assertBlockProperty(SITE, MoonInfuserBlock.CHARGE, MoonInfuserBlock.moonChargeCapacity());
        test.succeed();
    }

    private static void jacket(GameTestHelper test) {
        var level = test.getLevel();
        var tank = test.absolutePos(SITE);
        test.setBlock(SITE, SURGE_TANK.get());
        for (var face : Direction.values()) test.setBlock(SITE.relative(face), Blocks.AIR);
        int free = MachinePortsMenu.readJacket(level, tank);
        test.assertTrue(free == 63 && JacketFaces.diagram(free) == -1, "独立罐没接锅炉，保留六面通风");
        var contact = MachinePorts.Role.COOLING;
        for (var face : Direction.values()) {
            var source = tank.relative(face);
            test.setBlock(SITE.relative(face), STEAM_GENERATOR.get());
            var state = level.getBlockState(source);
            var ports = MachinePorts.resolve(level, source, state);
            test.assertTrue(ports.with(contact, face).write(level, source, state), "改向背离储罐");
            int wrong = MachinePortsMenu.readJacket(level, tank);
            test.assertTrue(Integer.bitCount(wrong & 63) == 5 && JacketFaces.diagram(wrong) == -1,
                    "侧面相邻不能冒充冷端连接");
            test.assertTrue(ports.with(contact, face.getOpposite()).write(level, source, state), "改向对准储罐");
            test.assertValueEqual(JacketFaces.diagram(MachinePortsMenu.readJacket(level, tank)), 31, "五面均通风");
            test.setBlock(SITE.relative(face.getOpposite()), Blocks.STONE);
            test.assertValueEqual(JacketFaces.diagram(MachinePortsMenu.readJacket(level, tank)), 27,
                    "锅炉正对的远端挡住，其他四面通风");
            test.setBlock(SITE.relative(face), Blocks.AIR);
            test.setBlock(SITE.relative(face.getOpposite()), Blocks.AIR);
        }
        test.succeed();
    }

    private static BarrelBlockEntity box(GameTestHelper test, BlockPos relative) {
        test.setBlock(relative, Blocks.BARREL);
        return test.getBlockEntity(relative, BarrelBlockEntity.class);
    }

    /// Change the blocking socket twice without changing either the recipe
    /// or lamp. A cached machine-wide "waiting" signal would miss both changes.
    private static void faults(GameTestHelper test) {
        var supply = box(test, SITE.west());
        var stock = box(test, SITE.south());
        var die = box(test, SITE.above());
        stock.setItem(0, new ItemStack(MOON_STEEL.get(), 4));
        die.setItem(0, MOON_DRIVE.get().getDefaultInstance());
        test.setBlock(SITE, ARCANE_ASSEMBLER.get().defaultBlockState()
                .setValue(ElectricWorkshopBlock.FACING, Direction.NORTH)
                .setValue(ElectricWorkshopBlock.ASSEMBLY_RECIPE, 4));
        var machine = test.getBlockEntity(SITE, ProcessBuffer.class);
        test.startSequence()
                .thenExecuteAfter(15, () -> {
                    assertPort(test, machine, ProcessBuffer.NO_STOCK, MachinePorts.Role.REAGENT);
                    die.setItem(1, new ItemStack(ETCHED_CRYSTAL.get(), 4));
                })
                .thenExecuteAfter(15, () -> {
                    assertPort(test, machine, ProcessBuffer.NO_STOCK, MEDIUM);
                    supply.setItem(0, CHARGED_MOON_CELL.get().getDefaultInstance());
                })
                .thenExecuteAfter(15, () -> {
                    assertPort(test, machine, ProcessBuffer.JAMMED, PRODUCT);
                    box(test, SITE.north());
                })
                .thenExecuteAfter(15, () -> {
                    assertPort(test, machine, ProcessBuffer.JAMMED, MachinePorts.Role.BYPRODUCT);
                    test.assertValueEqual(stock.countItem(MOON_STEEL.get()), 4, "堵料时不能提前扣料");
                    box(test, SITE.east());
                })
                .thenExecuteAfter(15, () -> {
                    test.assertTrue(machine.mode() == ProcessBuffer.RUNNING && machine.faultPort() == null,
                            "恢复运行时抹除上一故障");
                    test.assertFalse(machine.getUpdateTag(test.getLevel().registryAccess()).contains("fault_port"),
                            "工作中不发旧告警");
                })
                .thenSucceed();
    }

    private static void assertPort(GameTestHelper test, ProcessBuffer machine, int mode, MachinePorts.Role role) {
        assertPort(test, machine, mode, role, PortStencil.ASSEMBLER, 4);
    }

    private static void assertPort(GameTestHelper test, ProcessBuffer machine, int mode, MachinePorts.Role role,
                                   PortStencil type, int recipe) {
        test.assertTrue(machine.mode() == mode && machine.faultPort() == role,
                "预期 " + mode + "/" + role + "，实际 " + machine.mode() + "/" + machine.faultPort());
        int word = (short) MachinePortsMenu.processWord(type, machine);
        test.assertTrue(MachinePortsMenu.faultPort(type, word) == role
                && (word & 7) == mode && (word >>> 4 & 255) == recipe, "面板与现场同一故障口、同一工艺");
        var tag = machine.getUpdateTag(test.getLevel().registryAccess());
        test.assertTrue(tag.getByteOr("fault_port", (byte)-1) == role.ordinal(), "只传故障口编号");
    }

    private static void charge(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(SITE);
        var supply = box(test, SITE.below());
        var legacy = box(test, SITE.west());
        var stock = box(test, SITE.south());
        var die = box(test, SITE.above());
        var product = box(test, SITE.north());
        var returns = box(test, SITE.east());
        var charged = CHARGED_MOON_CELL.get().getDefaultInstance();
        legacy.setItem(0, charged.copy());
        supply.setItem(0, charged.copy());
        stock.setItem(0, new ItemStack(MOON_STEEL.get(), 8));
        die.setItem(0, MOON_DRIVE.get().getDefaultInstance());
        die.setItem(1, new ItemStack(ETCHED_CRYSTAL.get(), 8));
        test.setBlock(SITE, ARCANE_ASSEMBLER.get().defaultBlockState()
                .setValue(ElectricWorkshopBlock.FACING, Direction.NORTH)
                .setValue(ElectricWorkshopBlock.ASSEMBLY_RECIPE, 4));
        var state = level.getBlockState(pos);
        var buffer = test.getBlockEntity(SITE, ProcessBuffer.class);
        var plain = MachinePorts.resolve(level, pos, state);
        test.assertTrue(plain.side(MEDIUM) == Direction.WEST && plain.side(POWER) == Direction.WEST, "原厂同侧");
        for (var side : Direction.values()) {
            var old = plain.with(POWER, side).with(MEDIUM, side.getOpposite()).with(PRODUCT, Direction.UP);
            var restored = new MachinePorts(plain.type(), plain.front(), MachinePorts.legacyAssemblerSides(old.overrides()));
            test.assertTrue(restored.side(MEDIUM) == side && restored.side(POWER) == side
                    && restored.side(PRODUCT) == Direction.UP, "老厂按旧供能口承接供匣方向");
        }
        var split = plain.with(MEDIUM, Direction.DOWN);
        test.assertTrue(split.write(level, pos, state) && split.holds(level, pos, state), "改满匣口不动电路");
        test.assertTrue(PortPlan.of(split).facing(Direction.NORTH).equals(split), "装配图分别保留充匣口和电力口");
        test.assertTrue(WorkshopHatch.admission(level, buffer, Direction.WEST, charged, false)
                == WorkshopHatch.Admission.WRONG_FACE, "电缆面不再收满匣");
        test.assertTrue(WorkshopHatch.accepts(level, buffer, Direction.DOWN, charged, false), "新口可接送料");
        test.startSequence()
                .thenExecuteAfter(60, () -> {
                    test.assertTrue(supply.isEmpty() && legacy.countItem(charged.getItem()) == 1, "仅从重设的仓储面取匣");
                    test.assertValueEqual(product.countItem(ARCANE_CHIP.get()), 4, "首批四联完工");
                    var glance = WorkshopMeter.read(level, pos, false);
                    var actual = WorkshopMeter.read(level, pos);
                    test.assertTrue(glance.itemId() == net.minecraft.world.item.Item.getId(ARCANE_CHIP.get())
                            && glance.watts() == -1 && glance.items() == 0 && glance.sampleTicks() == 0,
                            "悬停只回报正在制作的芯片");
                    test.assertTrue(actual.itemId() == glance.itemId() && actual.items() == 4
                            && actual.batches() == 1 && actual.watts() == -1,
                            "四联交付一批四件，不虚报电网输入");
                    test.assertValueEqual(returns.countItem(MOON_CELL.get()), 1, "首批退空匣");
                    test.setBlock(SITE.below(), Blocks.AIR);
                    test.assertTrue(WorkshopHatch.accepts(level, buffer, Direction.DOWN, charged, true), "带送一匣");
                    test.assertFalse(WorkshopHatch.accepts(level, buffer, Direction.DOWN, charged, true), "暂存满拒收");
                    test.assertTrue(split.with(POWER, Direction.SOUTH).write(level, pos, state), "收货后独立改电路");
                    test.assertTrue(MachinePorts.resolve(level, pos, state).side(MEDIUM) == Direction.DOWN, "满匣口保持朝下");
                })
                .thenExecuteAfter(60, () -> {
                    test.assertValueEqual(product.countItem(ARCANE_CHIP.get()), 8, "带送再装四件");
                    test.assertValueEqual(returns.countItem(MOON_CELL.get()), 2, "两批各退一匣");
                    test.assertTrue(stock.isEmpty() && die.countItem(ETCHED_CRYSTAL.get()) == 0, "投入八组材料");
                    test.assertValueEqual(die.countItem(MOON_DRIVE.get()), 1, "模具保留");
                    test.assertValueEqual(legacy.countItem(charged.getItem()), 1, "旧供能面不取匣");
                    test.assertValueEqual(buffer.staged(MachinePorts.Role.CELL, charged.getItem()), 0, "满匣已实际消耗");
                })
                .thenSucceed();
    }

    private static void check(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(SITE);
        test.setBlock(SITE, ELECTROLYSIS_CELL.get());
        var state = level.getBlockState(pos);
        var cell = ELECTROLYSIS_CELL.get();
        var feed = MachinePorts.Role.FEED;
        var reagent = MachinePorts.Role.REAGENT;
        test.assertTrue(cell.requiredMaterial(0, feed) == null, "自动待料不能先猜铜锭");
        test.assertTrue(cell.requiredMaterial(1, feed) == Items.COPPER_INGOT, "蚀刻进料");
        test.assertTrue(cell.requiredMaterial(1, reagent) == Items.AMETHYST_SHARD, "蚀刻副料");
        test.assertTrue(cell.requiredMaterial(2, feed) == Items.RAW_IRON, "铁精炼不是铜料");
        test.assertTrue(cell.requiredMaterial(3, feed) == Items.RAW_COPPER, "铜精炼使用粗铜");
        test.assertTrue(cell.requiredMaterial(4, feed) == null, "回收允许两类原料");
        test.assertTrue(cell.requiredMaterial(99, feed) == null, "未知工艺不显示假材料");
        var assembler = ARCANE_ASSEMBLER.get();
        test.assertTrue(assembler.requiredMaterial(5, feed) == null && assembler.requiredMaterial(5, reagent) == null,
                "复用制轴线时不猜制缆口原料");
        var actual = MachinePorts.resolve(level, pos, state).with(POWER, Direction.DOWN).with(PRODUCT, Direction.DOWN);
        test.assertTrue(actual.write(level, pos, state), "两种用途能共用下方出口");
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "port-probe"));
        var near = Vec3.atBottomCenterOf(pos.south(2));
        player.setPos(near);
        var read = new Probe(pos, 8, ELECTROLYSIS.ordinal(), 0);
        test.assertFalse(PortReadout.allowed(player, read), "未进入工厂视角");
        WorkshopReach.update(player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE), true);
        test.assertTrue(PortReadout.allowed(player, read), "近处可读朝向");
        var inspect = new Probe(pos, 9, ELECTROLYSIS.ordinal(), 0, true);
        test.assertTrue(PortReadout.allowed(player, inspect), "选中同一设备可计量");
        test.assertFalse(PortReadout.allowed(player, new Probe(pos, 9, ELECTROLYSIS.ordinal(), 1, true)),
                "读数请求不得同时打开面板");
        var atRest = WorkshopMeter.read(level, pos, false);
        test.assertTrue(atRest.equals(WorkshopMeter.Reading.NONE), "空机悬停不猜产物或负荷");
        var wire = io.netty.buffer.Unpooled.buffer();
        try {
            for (var entry : new WorkshopMeter.Reading[]{atRest, new WorkshopMeter.Reading(7,0,80,0,0),
                    new WorkshopMeter.Reading(8,2000,80,2,2), new WorkshopMeter.Reading(1000,-1,53,4,1),
                    new WorkshopMeter.Reading(1000,-1,80,1,1,20_000),
                    new WorkshopMeter.Reading(1000,2000,80,2,2,30_000),
                    new WorkshopMeter.Reading(1000,8000,80,8,8,120_000)}) {
                wire.clear();
                PortReadout.READING.encode(wire, entry);
                test.assertTrue(wire.readableBytes() <= (entry.milliItemsPerMinute() == 0 ? 7 : 9),
                        "悬停与初次产出不加字节；有连续节拍的实测样本只增加两个字节");
                test.assertTrue(PortReadout.READING.decode(wire).equals(entry) && !wire.isReadable(),
                        "额定不适用、实测零、连产、满匣和出货间隔各自保真");
            }
        } finally {
            wire.release();
        }
        int count = ELECTROLYSIS.roles().size();
        for (int row = 1; row <= count; row++) {
            test.assertTrue(PortReadout.allowed(player, new Probe(pos, 9, ELECTROLYSIS.ordinal(), row)), "可查看第 " + row + " 行");
        }
        for (int row : new int[]{-1, count + 1, 256, Integer.MAX_VALUE}) {
            test.assertFalse(PortReadout.allowed(player, new Probe(pos, 9, ELECTROLYSIS.ordinal(), row)), "拒绝机器不存在的行");
        }
        var wrong = new Probe(pos, 9, PortStencil.PUMP.ordinal(), 1);
        test.assertFalse(PortReadout.allowed(player, wrong), "不能把电解槽当成水泵");
        test.setBlock(SITE.south(), Blocks.STONE);
        test.setBlock(SITE.south().above(), Blocks.STONE);
        test.assertFalse(PortReadout.allowed(player, read), "不可隔墙读取");
        test.assertFalse(PortReadout.allowed(player, inspect), "不可隔墙读功率与产出");
        test.setBlock(SITE.south(), Blocks.AIR);
        test.setBlock(SITE.south().above(), Blocks.AIR);
        player.setPos(near.add(12, 0, 0));
        test.assertFalse(PortReadout.allowed(player, read), "不得远程开机");
        player.setPos(near);
        test.assertTrue(PortReadout.allowed(player, read), "恢复通路后可再次读取");
        test.assertTrue(actual.holds(level, pos, state), "查询不得改口位");
        test.setBlock(SITE, Blocks.AIR);
        test.assertFalse(PortReadout.allowed(player, read), "设备拆除，旧请求失效");
        test.succeed();
    }
}
