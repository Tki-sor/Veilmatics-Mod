package io.github.tki_sor.veilmatics.gametest;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.WorkshopMeter;
import io.github.tki_sor.veilmatics.server.AlloyFurnaceBlock;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.MachinePorts;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.TransportBlockEntity;
import io.github.tki_sor.veilmatics.simulation.press.PressRule;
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
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/** 在独立的 6×4×6 空结构中验证真实水流、方块计划刻和木桶交接。 */
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class PressGameTests {
    private static final Identifier TEST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "water_driven_press");
    private static final Identifier BELTS = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "water_driven_press_belts");
    private static final Identifier THROUGH = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "water_driven_press_through");
    private static final Identifier PORTS = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "water_driven_press_ports");
    private static final Identifier BRIDGE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "water_driven_press_bridge");
    private static final Identifier TEMPLATE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "press_test");

    private PressGameTests() {}

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            registry.register(TEST, PressGameTests::waterDrivenPress);
            registry.register(BELTS, PressGameTests::sheetLine);
            registry.register(THROUGH, PressGameTests::throughLine);
            registry.register(PORTS, PressGameTests::redirect);
            registry.register(BRIDGE, PressGameTests::bridge);
        });
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var environment = event.registerEnvironment(TEST);
        var data = new TestData<>(environment, TEMPLATE, 600, 0, true);
        event.registerTest(TEST, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, TEST), data));
        event.registerTest(BELTS, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, BELTS), data));
        event.registerTest(THROUGH, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, THROUGH), data));
        event.registerTest(BRIDGE, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, BRIDGE), data));
        event.registerTest(PORTS, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, PORTS), data));
    }

    private static void waterDrivenPress(GameTestHelper test) {
        BlockPos press = new BlockPos(1, 1, 3);
        BlockPos axle = press.east();
        BlockState shaft = ContentRegistry.SHAFT.get().defaultBlockState()
                .setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
        test.setBlock(press.south(), Blocks.BARREL);
        test.setBlock(press.north(), Blocks.BARREL);
        var input = test.getBlockEntity(press.south(), BarrelBlockEntity.class);
        var output = test.getBlockEntity(press.north(), BarrelBlockEntity.class);
        input.setItem(0, new ItemStack(Items.IRON_INGOT, 8));
        for (int i = 0; i < output.getContainerSize(); i++) {
            output.setItem(i, new ItemStack(Items.STONE, 64));
        }

        test.setBlock(press, ContentRegistry.MECHANICAL_PRESS.get().defaultBlockState()
                .setValue(MechanicalPressBlock.FACING, Direction.NORTH));
        power(test, press);

        test.startSequence()
                .thenWaitUntil(() -> test.assertBlockProperty(press, MechanicalPressBlock.PROGRESS, 2))
                .thenExecute(() -> test.setBlock(axle, Blocks.AIR))
                .thenExecuteAfter(20, () -> {
                    test.assertBlockProperty(press, MechanicalPressBlock.PROGRESS, 2);
                    test.assertValueEqual(input.countItem(Items.IRON_INGOT), 7, "断轴时不能继续扣料");
                    test.setBlock(axle, shaft);
                })
                .thenWaitUntil(() -> test.assertBlockProperty(press, MechanicalPressBlock.PROGRESS, PressRule.READY))
                .thenExecuteAfter(20, () -> {
                    test.assertBlockProperty(press, MechanicalPressBlock.PROGRESS, PressRule.READY);
                    test.assertValueEqual(input.countItem(Items.IRON_INGOT), 7, "堵塞时不能继续扣料");
                    test.assertValueEqual(output.countItem(Items.STONE), 64 * output.getContainerSize(), "堵塞时不得覆盖物品");
                    var meter = WorkshopMeter.read(test.getLevel(), test.absolutePos(press));
                    test.assertValueEqual(meter.itemId(), Item.getId(ContentRegistry.IRON_PLATE.get()), "压床识别铁板");
                    test.assertValueEqual(meter.watts(), -1, "不为轴驱压床捏造电表");
                    test.assertValueEqual(meter.items(), 0, "完成待交不计产出");
                    test.assertValueEqual(meter.milliItemsPerMinute(), 0, "堵料不捏造正常节拍");
                    output.clearContent();
                })
                .thenWaitUntil(() -> test.assertValueEqual(output.countItem(ContentRegistry.IRON_PLATE.get()), 8, "应产出八张铁板"))
                .thenExecute(() -> test.assertValueEqual(
                        WorkshopMeter.read(test.getLevel(), test.absolutePos(press)).milliItemsPerMinute(), 24_000,
                        "稳定水轮每 50 刻交一板，不让四秒边界把 24/min 变成 15 或 30/min"))
                .thenExecuteAfter(20, () -> {
                    test.assertContainerEmpty(press.south());
                    test.assertBlockProperty(press, MechanicalPressBlock.PROGRESS, PressRule.EMPTY);
                    test.assertValueEqual(output.countItem(ContentRegistry.IRON_PLATE.get()), 8, "停机后不得重复交付");
                    var meter = WorkshopMeter.read(test.getLevel(), test.absolutePos(press));
                    test.assertValueEqual(meter.sampleTicks(), 80, "连续压床覆盖四秒");
                    test.assertValueEqual(meter.items(), 2, "四秒仅包含近两件，不把总库存当产量");
                    test.assertValueEqual(meter.batches(), 2, "一批一张，不把冲次算作件数");
                    test.assertValueEqual(meter.milliItemsPerMinute(), 0, "空床两次复查后仍保留件数，撤下节拍");
                    test.setBlock(press, Blocks.AIR);
                    test.setBlock(press, ContentRegistry.MECHANICAL_PRESS.get());
                    var replaced = WorkshopMeter.read(test.getLevel(), test.absolutePos(press));
                    test.assertValueEqual(replaced.items(), 0, "原位换机不继承旧产量");
                    test.assertValueEqual(replaced.sampleTicks(), 0, "换机后重新计时");
                })
                .thenSucceed();
    }

    private static void power(GameTestHelper test, BlockPos press) {
        BlockPos axle = press.east();
        BlockPos wheel = axle.east();
        BlockState shaft = ContentRegistry.SHAFT.get().defaultBlockState()
                .setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
        test.setBlock(axle, shaft);
        test.setBlock(wheel, ContentRegistry.WATER_WHEEL.get().defaultBlockState()
                .setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));

        // 两格封闭水槽。水源距水车两格，只有自然流出的非源水能带动水车。
        test.setBlock(wheel.north(3), Blocks.STONE);
        for (int distance = 1; distance <= 2; distance++) {
            BlockPos channel = wheel.north(distance);
            test.setBlock(channel.below(), Blocks.STONE);
            test.setBlock(channel.east(), Blocks.STONE);
            test.setBlock(channel.west(), Blocks.STONE);
        }
        test.setBlock(wheel.north(2), Blocks.WATER);
    }

    private static BarrelBlockEntity barrel(GameTestHelper test, BlockPos pos) {
        test.setBlock(pos, Blocks.BARREL);
        return test.getBlockEntity(pos, BarrelBlockEntity.class);
    }

    private static BlockState belt(Direction facing) {
        return ContentRegistry.BELT.get().defaultBlockState().setValue(TransportBlock.FACING, facing);
    }

    /// 同一台压机不停服改带。反向不能接货，第一格满时不可再投料；转角与两种坡均能直接出板。
    private static void sheetLine(GameTestHelper test) {
        var press = new BlockPos(2, 2, 3);
        var landing = press.north();
        var input = barrel(test, press.south());
        var output = barrel(test, landing.north());
        var turn = barrel(test, landing.west());
        var down = barrel(test, landing.north().below());
        var up = barrel(test, landing.north().above());
        var plate = ContentRegistry.IRON_PLATE.get();
        test.setBlock(landing, belt(Direction.SOUTH));
        test.setBlock(press, ContentRegistry.MECHANICAL_PRESS.get().defaultBlockState()
                .setValue(MechanicalPressBlock.FACING, Direction.NORTH));
        power(test, press);
        input.setItem(0, new ItemStack(Items.IRON_INGOT, 2));
        for (int i = 0; i < output.getContainerSize(); i++) output.setItem(i, new ItemStack(Items.STONE, 64));

        test.startSequence()
                .thenExecuteAfter(40, () -> {
                    test.assertValueEqual(input.countItem(Items.IRON_INGOT), 2, "反向带不得开机");
                    test.setBlock(landing, belt(Direction.NORTH));
                })
                .thenWaitUntil(() -> test.assertTrue(test.getBlockEntity(landing, TransportBlockEntity.class)
                        .cargo().is(plate), "第一张板未上带"))
                .thenExecuteAfter(30, () -> {
                    test.assertBlockProperty(press, MechanicalPressBlock.PROGRESS, PressRule.EMPTY);
                    test.assertValueEqual(input.countItem(Items.IRON_INGOT), 1, "首格堵塞不得再扣料");
                    test.assertValueEqual(output.countItem(Items.STONE), 64 * output.getContainerSize(), "不覆盖库存");
                    output.clearContent();
                })
                .thenWaitUntil(() -> test.assertValueEqual(output.countItem(plate), 2, "逐件复工"))
                .thenExecute(() -> {
                    test.setBlock(landing, belt(Direction.WEST));
                    input.setItem(0, new ItemStack(Items.IRON_INGOT, 1));
                })
                .thenWaitUntil(() -> test.assertValueEqual(turn.countItem(plate), 1, "侧向转弯接板"))
                .thenExecute(() -> {
                    test.setBlock(landing, Blocks.AIR);
                    test.setBlock(landing.below(), belt(Direction.NORTH).setValue(TransportBlock.SLOPE, TransportBlock.Slope.DOWN));
                    input.setItem(0, new ItemStack(Items.IRON_INGOT, 1));
                })
                .thenWaitUntil(() -> test.assertValueEqual(down.countItem(plate), 1, "下行接板"))
                .thenExecute(() -> {
                    test.setBlock(landing.below(), Blocks.AIR);
                    test.setBlock(landing, belt(Direction.NORTH).setValue(TransportBlock.SLOPE, TransportBlock.Slope.UP));
                    input.setItem(0, new ItemStack(Items.IRON_INGOT, 1));
                })
                .thenWaitUntil(() -> test.assertValueEqual(up.countItem(plate), 1, "上行接板"))
                .thenExecuteAfter(20, () -> {
                    test.assertContainerEmpty(press.south());
                    test.assertBlockProperty(press, MechanicalPressBlock.PROGRESS, PressRule.EMPTY);
                    test.assertValueEqual(output.countItem(plate) + turn.countItem(plate) + down.countItem(plate)
                            + up.countItem(plate), 5, "五锭只能交付五张");
                }).thenSucceed();
    }

    private static ItemStack riding(GameTestHelper test, BlockPos pos) {
        return test.getBlockEntity(pos, TransportBlockEntity.class).cargo();
    }

    /// 断轴、满仓、拆换带都发生在这一批上。压床本身不藏输入库存或额外输出格。
    private static void throughLine(GameTestHelper test) {
        var press = new BlockPos(2, 2, 3);
        var landing = press.north();
        var intake = press.south();
        var axle = press.east();
        var input = barrel(test, intake.south());
        var output = barrel(test, landing.north());
        var plate = ContentRegistry.IRON_PLATE.get();
        input.setItem(0, new ItemStack(Items.IRON_INGOT, 4));
        for (int i = 0; i < output.getContainerSize(); i++) output.setItem(i, new ItemStack(Items.STONE, 64));
        test.setBlock(intake, belt(Direction.NORTH));
        test.setBlock(landing, belt(Direction.NORTH));
        test.setBlock(press, ContentRegistry.MECHANICAL_PRESS.get().defaultBlockState()
                .setValue(MechanicalPressBlock.FACING, Direction.NORTH));
        power(test, press);
        test.setBlock(axle, Blocks.AIR);
        test.startSequence()
                .thenExecuteAfter(32, () -> {
                    test.assertBlockProperty(press, MechanicalPressBlock.PROGRESS, PressRule.EMPTY);
                    test.assertTrue(riding(test, intake).is(Items.IRON_INGOT), "断轴等料");
                    test.assertValueEqual(input.countItem(Items.IRON_INGOT), 3, "不越过带端");
                    test.setBlock(axle, ContentRegistry.SHAFT.get().defaultBlockState()
                            .setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
                })
                .thenWaitUntil(() -> test.assertTrue(riding(test, landing).is(plate), "首板离机"))
                .thenExecuteAfter(35, () -> {
                    test.assertBlockProperty(press, MechanicalPressBlock.PROGRESS, PressRule.EMPTY);
                    test.assertValueEqual(riding(test, landing).getCount(), 1, "堵板未重复");
                    var meter = WorkshopMeter.read(test.getLevel(), test.absolutePos(press));
                    test.assertValueEqual(meter.items(), 1, "交到带上即完成，不等入仓");
                    test.assertValueEqual(WorkshopMeter.read(test.getLevel(), test.absolutePos(press)), meter,
                            "重复选中不产生重复交付");
                    test.assertTrue(riding(test, intake).is(Items.IRON_INGOT), "入口留锭");
                    test.assertValueEqual(input.countItem(Items.IRON_INGOT), 2, "未额外扣锭");
                    output.clearContent();
                })
                .thenWaitUntil(() -> test.assertValueEqual(output.countItem(plate), 4, "四锭复工"))
                .thenExecute(() -> {
                    test.assertTrue(riding(test, intake).isEmpty(), "旧带无残料");
                    test.setBlock(intake, Blocks.AIR);
                    test.setBlock(intake.below(), belt(Direction.NORTH).setValue(TransportBlock.SLOPE, TransportBlock.Slope.UP));
                    var foot = barrel(test, intake.south().below());
                    foot.setItem(0, new ItemStack(Items.IRON_INGOT, 1));
                    var sample = new ItemStack(Items.IRON_INGOT, 1);
                    sample.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                            net.minecraft.network.chat.Component.literal("铭牌"));
                    foot.setItem(1, sample);
                })
                .thenWaitUntil(() -> test.assertValueEqual(output.countItem(plate), 5, "上坡接料"))
                .thenExecuteAfter(60, () -> {
                    test.assertContainerEmpty(intake.south().below());
                    test.assertTrue(riding(test, intake.below()).has(net.minecraft.core.component.DataComponents.CUSTOM_NAME),
                            "命名铁锭应留在带端");
                    test.assertBlockProperty(press, MechanicalPressBlock.PROGRESS, PressRule.EMPTY);
                    test.assertValueEqual(output.countItem(plate), 5, "不得吞掉命名件");
                }).thenSucceed();
    }

    private static void direct(GameTestHelper test, BlockPos pos, MachinePorts.Role role, Direction face) {
        var level = test.getLevel();
        var site = test.absolutePos(pos);
        var state = level.getBlockState(site);
        var ports = MachinePorts.resolve(level, site, state).with(role, face);
        test.assertTrue(ports.write(level, site, state), "设置压床接口 " + role + " → " + face);
    }

    /// 改接时不搬库存。在制品交给新出口，旧带上的锭只有恢复原入口时才会取走。
    private static void redirect(GameTestHelper test) {
        var press = new BlockPos(2, 2, 3);
        var old = barrel(test, press.south(2));
        var input = barrel(test, press.west(2));
        var top = barrel(test, press.above());
        var product = barrel(test, press.north(2));
        var plate = ContentRegistry.IRON_PLATE.get();
        old.setItem(0, new ItemStack(Items.IRON_INGOT, 1));
        input.setItem(0, new ItemStack(Items.IRON_INGOT, 1));
        test.setBlock(press.south(), belt(Direction.NORTH));
        test.setBlock(press.west(), belt(Direction.EAST));
        test.setBlock(press.north(), belt(Direction.NORTH));
        var standard = ContentRegistry.MECHANICAL_PRESS.get().defaultBlockState()
                .setValue(MechanicalPressBlock.FACING, Direction.NORTH);
        test.setBlock(press, standard);
        direct(test, press, MachinePorts.Role.FEED, Direction.WEST);
        power(test, press);

        test.startSequence()
                .thenWaitUntil(() -> test.assertBlockProperty(press, MechanicalPressBlock.PROGRESS, 3))
                .thenExecute(() -> {
                    test.assertTrue(riding(test, press.south()).is(Items.IRON_INGOT), "另一条带子保留原料");
                    test.assertTrue(riding(test, press.west()).isEmpty(), "西口投料");
                    direct(test, press, MachinePorts.Role.PRODUCT, Direction.UP);
                })
                .thenWaitUntil(() -> test.assertValueEqual(top.countItem(plate), 1, "在制品改向顶部"))
                .thenExecuteAfter(30, () -> {
                    test.assertValueEqual(product.countItem(plate), 0, "旧出料口无副本");
                    test.assertTrue(riding(test, press.south()).is(Items.IRON_INGOT), "仍未恢复旧入口");
                    direct(test, press, MachinePorts.Role.FEED, Direction.SOUTH);
                    direct(test, press, MachinePorts.Role.PRODUCT, Direction.NORTH);
                })
                .thenWaitUntil(() -> test.assertValueEqual(product.countItem(plate), 1, "重新接上进料和出料"))
                .thenExecute(() -> {
                    direct(test, press, MachinePorts.Role.FEED, Direction.DOWN);
                    test.setBlock(press, Blocks.AIR);
                    test.setBlock(press, standard);
                    var ports = MachinePorts.resolve(test.getLevel(), test.absolutePos(press), standard);
                    test.assertTrue(ports.overrides() == 0, "新机不得继承前一台接头");
                    test.assertValueEqual(product.countItem(plate) + top.countItem(plate), 2, "两带进两件、两口出两板");
                }).thenSucceed();
    }

    /// 两机之间没有箱桶。先反接，再制造接头换向、缺煤和红石背压；料型与在制品始终只有一份。
    private static void bridge(GameTestHelper test) {
        var press = new BlockPos(2, 2, 3);
        var forge = press.north();
        var input = barrel(test, press.south());
        var fuel = barrel(test, forge.above());
        var output = barrel(test, forge.north());
        var plate = ContentRegistry.IRON_PLATE.get();
        var steel = ContentRegistry.STEEL_PLATE.get();
        input.setItem(0, new ItemStack(Items.IRON_INGOT, 4));
        test.setBlock(forge, ContentRegistry.ALLOY_FURNACE.get().defaultBlockState()
                .setValue(AlloyFurnaceBlock.FACING, Direction.NORTH));
        var receiver = test.getBlockEntity(forge, ProcessBuffer.class);
        test.setBlock(press, ContentRegistry.MECHANICAL_PRESS.get().defaultBlockState()
                .setValue(MechanicalPressBlock.FACING, Direction.NORTH));
        direct(test, forge, MachinePorts.Role.FEED, Direction.WEST);
        power(test, press);
        test.startSequence()
                .thenExecuteAfter(42, () -> {
                    test.assertValueEqual(input.countItem(Items.IRON_INGOT), 4, "错面不可投料");
                    direct(test, forge, MachinePorts.Role.FEED, Direction.SOUTH);
                })
                .thenWaitUntil(() -> test.assertBlockProperty(press, MechanicalPressBlock.PROGRESS, 3))
                .thenExecute(() -> direct(test, forge, MachinePorts.Role.FEED, Direction.WEST))
                .thenWaitUntil(() -> test.assertBlockProperty(press, MechanicalPressBlock.PROGRESS, PressRule.READY))
                .thenExecuteAfter(20, () -> {
                    test.assertValueEqual(receiver.staged(MachinePorts.Role.FEED, plate), 0, "换向不窃取成板");
                    direct(test, forge, MachinePorts.Role.FEED, Direction.SOUTH);
                })
                .thenWaitUntil(() -> test.assertValueEqual(receiver.staged(MachinePorts.Role.FEED, plate), 1, "首板入炉"))
                .thenExecuteAfter(42, () -> {
                    test.assertValueEqual(input.countItem(Items.IRON_INGOT), 3, "炉口只收一件，满时不可加压");
                    test.assertBlockProperty(press, MechanicalPressBlock.PROGRESS, PressRule.EMPTY);
                    test.setBlock(forge.west(), Blocks.REDSTONE_BLOCK);
                    fuel.setItem(0, new ItemStack(Items.COAL));
                })
                .thenExecuteAfter(30, () -> {
                    test.assertValueEqual(input.countItem(Items.IRON_INGOT), 3, "停炉时压床不再取料");
                    test.assertValueEqual(fuel.countItem(Items.COAL), 1, "停炉不耗煤");
                    test.setBlock(forge.west(), Blocks.AIR);
                })
                .thenWaitUntil(() -> test.assertValueEqual(output.countItem(steel), 4, "4 锭直压，4 板炼钢"))
                .thenExecuteAfter(25, () -> {
                    test.assertValueEqual(receiver.staged(MachinePorts.Role.FEED, plate), 0, "入口没有余板");
                    test.assertContainerEmpty(press.south());
                    test.assertContainerEmpty(forge.above());
                    test.assertBlockProperty(forge, AlloyFurnaceBlock.HEAT, 0);
                    test.assertBlockProperty(press, MechanicalPressBlock.PROGRESS, PressRule.EMPTY);
                    test.assertItemEntityNotPresent(plate);
                    test.assertItemEntityNotPresent(steel);
                }).thenSucceed();
    }
}
