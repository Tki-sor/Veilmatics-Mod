package io.github.tki_sor.veilmatics.gametest;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.WorkshopMeter;
import io.github.tki_sor.veilmatics.server.AlloyFurnaceBlock;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ComparatorBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class AlloyFurnaceGameTests {
    private static final Identifier BATCH = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "alloy_furnace_batch");
    private static final Identifier HOLD = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "alloy_furnace_hold");
    private static final Identifier BREAK = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "alloy_furnace_break");
    private static final Identifier RESTORE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "alloy_furnace_restore");
    private static final Identifier TANDEM = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "alloy_furnace_tandem");
    private static final Identifier SIGNAL = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "alloy_furnace_signal");
    private static final Identifier TEMPLATE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "press_test");
    private static final BlockPos POS = new BlockPos(2, 1, 3);

    private AlloyFurnaceGameTests() {}

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            registry.register(BATCH, AlloyFurnaceGameTests::batch);
            registry.register(HOLD, AlloyFurnaceGameTests::hold);
            registry.register(BREAK, AlloyFurnaceGameTests::breakFurnace);
            registry.register(RESTORE, AlloyFurnaceGameTests::restore);
            registry.register(TANDEM, AlloyFurnaceGameTests::tandem);
            registry.register(SIGNAL, AlloyFurnaceGameTests::signal);
        });
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var environment = event.registerEnvironment(BATCH);
        for (Identifier id : new Identifier[]{BATCH, HOLD, BREAK, RESTORE, TANDEM, SIGNAL}) {
            var data = new TestData<>(environment, TEMPLATE, 600, 0, true);
            event.registerTest(id, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, id), data));
        }
    }

    private static BarrelBlockEntity barrel(GameTestHelper test, BlockPos pos) {
        test.setBlock(pos, Blocks.BARREL);
        return test.getBlockEntity(pos, BarrelBlockEntity.class);
    }

    private static void batch(GameTestHelper test) {
        var input = barrel(test, POS.west());
        var output = barrel(test, POS.east());
        test.setBlock(POS.above(), Blocks.CHEST);
        var fuel = test.getBlockEntity(POS.above(), ChestBlockEntity.class);
        var iron = ContentRegistry.IRON_PLATE.get();
        var steel = ContentRegistry.STEEL_PLATE.get();
        input.setItem(3, new ItemStack(iron, 5));
        fuel.setItem(2, new ItemStack(Items.COAL));
        test.setBlock(POS, ContentRegistry.ALLOY_FURNACE.get().defaultBlockState()
                .setValue(AlloyFurnaceBlock.FACING, Direction.EAST));

        test.startSequence()
                .thenWaitUntil(() -> test.assertValueEqual(output.countItem(steel), 1, "首张钢板没有到达东侧出口"))
                .thenWaitUntil(80, () -> test.assertValueEqual(output.countItem(steel), 2, "连续交付的间隔应为 80 刻"))
                .thenExecute(() -> {
                    var row = WorkshopMeter.read(test.getLevel(), test.absolutePos(POS));
                    test.assertValueEqual(row.itemId(), Item.getId(steel), "输出钢板，不是进料铁板");
                    test.assertValueEqual(row.watts(), -1, "燃料冶炼无电表");
                    test.assertValueEqual(row.items(), 1, "正好四秒前的上一张板已移出窗口");
                    test.assertValueEqual(row.sampleTicks(), 80, "连续两炉样本已满");
                    test.assertValueEqual(row.milliItemsPerMinute(), 15_000, "连续 80 刻一炉，恰好 15 张每分");
                })
                .thenWaitUntil(() -> test.assertValueEqual(output.countItem(steel), 4, "一份煤应产四张钢板"))
                .thenExecuteAfter(30, () -> {
                    test.assertContainerEmpty(POS.above());
                    test.assertBlockProperty(POS, AlloyFurnaceBlock.HEAT, 0);
                    test.assertBlockProperty(POS, AlloyFurnaceBlock.PROGRESS, 0);
                    test.assertValueEqual(input.countItem(iron), 1, "断燃料时不取第五张板");
                    test.assertValueEqual(WorkshopMeter.read(test.getLevel(), test.absolutePos(POS)).milliItemsPerMinute(),
                            0, "断燃料时撤下节拍");
                    fuel.setItem(0, new ItemStack(Items.CHARCOAL, 2));
                })
                .thenWaitUntil(() -> test.assertValueEqual(output.countItem(steel), 5, "木炭应接替煤继续生产"))
                .thenExecuteAfter(30, () -> {
                    test.assertContainerEmpty(POS.west());
                    test.assertValueEqual(fuel.countItem(Items.CHARCOAL), 1, "无料时不消耗备用燃料");
                    test.assertBlockProperty(POS, AlloyFurnaceBlock.HEAT, 3);
                    test.assertValueEqual(output.countItem(steel), 5, "停机后不重复交付");
                    test.assertItemEntityNotPresent(steel);
                })
                .thenSucceed();
    }

    private static void hold(GameTestHelper test) {
        var input = barrel(test, POS.south());
        var fuel = barrel(test, POS.above());
        var output = barrel(test, POS.north());
        var iron = ContentRegistry.IRON_PLATE.get();
        var steel = ContentRegistry.STEEL_PLATE.get();
        input.setItem(0, new ItemStack(iron, 2));
        fuel.setItem(0, new ItemStack(Items.COAL, 2));
        for (int slot = 1; slot < output.getContainerSize(); slot++) {
            output.setItem(slot, new ItemStack(Items.STONE, 64));
        }
        var named = new ItemStack(steel);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("纪念钢板"));
        output.setItem(0, named);
        test.setBlock(POS, ContentRegistry.ALLOY_FURNACE.get());

        test.startSequence()
                .thenExecuteAfter(25, () -> {
                    test.assertBlockProperty(POS, AlloyFurnaceBlock.HEAT, 0);
                    test.assertValueEqual(fuel.countItem(Items.COAL), 2, "出口不兼容时不能点火");
                    test.assertValueEqual(input.countItem(iron), 2, "堵塞时不预扣铁板");
                    test.assertValueEqual(output.countItem(steel), 1, "不得堆叠到改名钢板上");
                    output.setItem(0, new ItemStack(steel, 63));
                    test.setBlock(POS.west(), Blocks.REDSTONE_BLOCK);
                })
                .thenExecuteAfter(25, () -> {
                    test.assertValueEqual(fuel.countItem(Items.COAL), 2, "红石暂停时不点火");
                    test.assertValueEqual(input.countItem(iron), 2, "红石暂停时不进料");
                    test.setBlock(POS.west(), Blocks.AIR);
                })
                .thenWaitUntil(() -> test.assertBlockProperty(POS, AlloyFurnaceBlock.PROGRESS, 3))
                .thenExecute(() -> output.setItem(0, new ItemStack(steel, 64)))
                .thenExecuteAfter(25, () -> {
                    test.assertBlockProperty(POS, AlloyFurnaceBlock.PROGRESS, 3);
                    test.assertBlockProperty(POS, AlloyFurnaceBlock.HEAT, 4);
                    test.assertValueEqual(fuel.countItem(Items.COAL), 1, "处理中堵塞不能多扣燃料");
                    output.setItem(0, new ItemStack(steel, 63));
                    test.setBlock(POS.west(), Blocks.REDSTONE_BLOCK);
                })
                .thenExecuteAfter(25, () -> {
                    test.assertBlockProperty(POS, AlloyFurnaceBlock.PROGRESS, 3);
                    test.setBlock(POS.west(), Blocks.AIR);
                })
                .thenWaitUntil(() -> test.assertValueEqual(output.countItem(steel), 64, "恢复后应补满原堆"))
                .thenExecuteAfter(25, () -> {
                    test.assertValueEqual(input.countItem(iron), 1, "补满后不能再进料");
                    test.assertBlockProperty(POS, AlloyFurnaceBlock.HEAT, 3);
                    test.assertBlockProperty(POS, AlloyFurnaceBlock.PROGRESS, 0);
                    test.assertItemEntityNotPresent(steel);
                })
                .thenSucceed();
    }

    private static void breakFurnace(GameTestHelper test) {
        var input = barrel(test, POS.south());
        var fuel = barrel(test, POS.above());
        barrel(test, POS.north());
        test.setBlock(POS.below(), Blocks.STONE);
        var iron = ContentRegistry.IRON_PLATE.get();
        var namedIron = new ItemStack(iron);
        namedIron.set(DataComponents.CUSTOM_NAME, Component.literal("样板"));
        var namedCoal = new ItemStack(Items.COAL);
        namedCoal.set(DataComponents.CUSTOM_NAME, Component.literal("样煤"));
        input.setItem(0, namedIron);
        fuel.setItem(0, namedCoal);
        test.setBlock(POS, ContentRegistry.ALLOY_FURNACE.get());
        test.startSequence()
                .thenExecuteAfter(20, () -> {
                    test.assertBlockProperty(POS, AlloyFurnaceBlock.PROGRESS, 0);
                    input.setItem(1, new ItemStack(iron));
                })
                .thenExecuteAfter(20, () -> {
                    test.assertValueEqual(input.countItem(iron), 2, "改名煤不能作燃料");
                    fuel.setItem(1, new ItemStack(Items.COAL));
                })
                .thenWaitUntil(() -> test.assertBlockProperty(POS, AlloyFurnaceBlock.PROGRESS, 7))
                .thenExecute(() -> test.getLevel().destroyBlock(test.absolutePos(POS), true))
                .thenExecuteAfter(2, () -> {
                    test.assertValueEqual(input.getItem(0).getCount(), 1, "改名铁板应保留");
                    test.assertValueEqual(fuel.getItem(0).getCount(), 1, "改名煤应保留");
                    test.assertItemEntityCountIs(iron, POS, 2, 1);
                    test.assertItemEntityCountIs(ContentRegistry.ALLOY_FURNACE_ITEM.get(), POS, 2, 1);
                    test.assertItemEntityNotPresent(ContentRegistry.STEEL_PLATE.get());
                    test.assertItemEntityNotPresent(Items.COAL);
                    test.assertContainerEmpty(POS.north());
                })
                .thenSucceed();
    }

    private static void restore(GameTestHelper test) {
        var iron = ContentRegistry.IRON_PLATE.get();
        var steel = ContentRegistry.STEEL_PLATE.get();
        var moved = new BlockPos(3, 1, 1);
        barrel(test, POS.south()).setItem(0, new ItemStack(iron));
        barrel(test, POS.above()).setItem(0, new ItemStack(Items.CHARCOAL));
        barrel(test, POS.north());
        test.setBlock(POS, ContentRegistry.ALLOY_FURNACE.get());

        test.startSequence()
                .thenWaitUntil(() -> test.assertBlockProperty(POS, AlloyFurnaceBlock.PROGRESS, 3))
                .thenExecute(() -> {
                    var running = test.getBlockState(POS);
                    var saved = NbtUtils.writeBlockState(running);
                    test.setBlock(POS, Blocks.AIR);
                    var restored = NbtUtils.readBlockState(BuiltInRegistries.BLOCK, saved);
                    test.assertValueEqual(restored, running, "方块状态回读应保留在制品和炉热");
                    var rotated = restored.rotate(test.getLevel(), test.absolutePos(moved), Rotation.CLOCKWISE_90);
                    test.setBlock(moved, rotated.mirror(Mirror.FRONT_BACK));
                    test.assertBlockProperty(moved, AlloyFurnaceBlock.FACING, Direction.WEST);
                })
                .thenExecuteAfter(25, () -> {
                    test.assertContainerEmpty(POS.south());
                    test.assertContainerEmpty(POS.above());
                    test.assertContainerEmpty(POS.north());
                    test.assertBlockProperty(moved, AlloyFurnaceBlock.PROGRESS, 3);
                    test.assertBlockProperty(moved, AlloyFurnaceBlock.HEAT, 4);
                    barrel(test, moved.west());
                })
                .thenWaitUntil(() -> test.assertContainerContainsSingle(moved.west(), steel))
                .thenExecute(() -> {
                    test.assertBlockProperty(moved, AlloyFurnaceBlock.HEAT, 3);
                    barrel(test, moved.east()).setItem(0, new ItemStack(iron));
                })
                .thenWaitUntil(80, () -> {
                    var output = test.getBlockEntity(moved.west(), BarrelBlockEntity.class);
                    test.assertValueEqual(output.countItem(steel), 2, "更换输入箱后应能使用余热继续加工");
                })
                .thenExecuteAfter(20, () -> {
                    test.assertBlockProperty(moved, AlloyFurnaceBlock.HEAT, 2);
                    test.assertBlockProperty(moved, AlloyFurnaceBlock.PROGRESS, 0);
                    test.assertContainerEmpty(moved.east());
                    test.assertItemEntityNotPresent(iron);
                    test.assertItemEntityNotPresent(steel);
                })
                .thenSucceed();
    }

    private static void tandem(GameTestHelper test) {
        var steel = ContentRegistry.STEEL_PLATE.get();
        var left = POS.north();
        var right = left.east();
        for (var pos : new BlockPos[]{POS, POS.east()}) {
            barrel(test, pos.south()).setItem(0, new ItemStack(ContentRegistry.IRON_PLATE.get()));
            barrel(test, pos.above());
            test.setBlock(pos.above(2), Blocks.HOPPER);
            test.getBlockEntity(pos.above(2), HopperBlockEntity.class).setItem(0, new ItemStack(Items.COAL));
            test.setBlock(pos, ContentRegistry.ALLOY_FURNACE.get());
        }
        var chest = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
        test.setBlock(left, chest.setValue(ChestBlock.TYPE, ChestType.LEFT));
        test.setBlock(right, chest.setValue(ChestBlock.TYPE, ChestType.RIGHT));
        var a = test.getBlockEntity(left, ChestBlockEntity.class);
        var b = test.getBlockEntity(right, ChestBlockEntity.class);
        for (var half : new ChestBlockEntity[]{a, b}) {
            for (int i = 0; i < half.getContainerSize(); i++) half.setItem(i, new ItemStack(Items.STONE, 64));
        }
        b.setItem(26, new ItemStack(steel, 63));
        var end = barrel(test, left.north(2));
        test.startSequence()
                .thenWaitUntil(() -> test.assertValueEqual(b.countItem(steel), 64, "双炉争一个空位只能交付一次"))
                .thenExecuteAfter(30, () -> {
                    test.assertValueEqual(a.countItem(steel) + b.countItem(steel), 64, "双箱不可超收");
                    boolean leftDone = test.getBlockState(POS).getValue(AlloyFurnaceBlock.PROGRESS) == 0;
                    var done = leftDone ? POS : POS.east();
                    var waiting = leftDone ? POS.east() : POS;
                    test.assertBlockProperty(done, AlloyFurnaceBlock.PROGRESS, 0);
                    test.assertBlockProperty(done, AlloyFurnaceBlock.HEAT, 3);
                    test.assertBlockProperty(waiting, AlloyFurnaceBlock.PROGRESS, 7);
                    test.assertBlockProperty(waiting, AlloyFurnaceBlock.HEAT, 4);
                    a.clearContent();
                    b.clearContent();
                    test.setBlock(left.north(), ContentRegistry.BELT.get().defaultBlockState()
                            .setValue(TransportBlock.FACING, Direction.NORTH));
                })
                .thenWaitUntil(() -> test.assertValueEqual(end.countItem(steel), 1, "传送带从双箱接走第二张钢板"))
                .thenExecuteAfter(40, () -> {
                    for (var pos : new BlockPos[]{POS, POS.east()}) {
                        test.assertBlockProperty(pos, AlloyFurnaceBlock.PROGRESS, 0);
                        test.assertBlockProperty(pos, AlloyFurnaceBlock.HEAT, 3);
                        test.assertContainerEmpty(pos.south());
                        test.assertContainerEmpty(pos.above());
                        test.assertContainerEmpty(pos.above(2));
                    }
                    test.assertTrue(a.isEmpty() && b.isEmpty(), "双箱已出清");
                    test.assertValueEqual(end.countItem(steel), 1, "不重复入库");
                    test.assertItemEntityNotPresent(steel);
                }).thenSucceed();
    }

    private static void signal(GameTestHelper test) {
        var iron = ContentRegistry.IRON_PLATE.get();
        var steel = ContentRegistry.STEEL_PLATE.get();
        var input = barrel(test, POS.south());
        var fuel = barrel(test, POS.above());
        var output = barrel(test, POS.north());
        for (int slot = 1; slot < output.getContainerSize(); slot++) {
            output.setItem(slot, new ItemStack(Items.STONE, 64));
        }
        output.setItem(0, new ItemStack(steel, 63));
        test.setBlock(POS, ContentRegistry.ALLOY_FURNACE.get());
        test.setBlock(POS.west().below(), Blocks.STONE);
        test.setBlock(POS.west(), Blocks.COMPARATOR, Direction.EAST);
        test.setBlock(POS.east(), Blocks.STONE);
        test.setBlock(POS.east(2).below(), Blocks.STONE);
        test.setBlock(POS.east(2), Blocks.COMPARATOR, Direction.WEST);
        test.startSequence()
                .thenExecuteAfter(5, () -> {
                    assertSignal(test, 0);
                    input.setItem(0, new ItemStack(iron, 4));
                    fuel.setItem(0, new ItemStack(Items.COAL));
                })
                .thenWaitUntil(() -> assertSignal(test, 4))
                .thenExecute(() -> test.setBlock(POS.below(), Blocks.REDSTONE_BLOCK))
                .thenExecuteAfter(25, () -> {
                    assertSignal(test, 4);
                    test.assertBlockProperty(POS, AlloyFurnaceBlock.PROGRESS, 1);
                    test.setBlock(POS.below(), Blocks.AIR);
                })
                .thenWaitUntil(() -> assertSignal(test, 3))
                .thenExecuteAfter(25, () -> {
                    assertSignal(test, 3);
                    test.assertValueEqual(output.countItem(steel), 64, "出口满时仍应读出三份余热");
                    output.removeItem(0, 63);
                })
                .thenWaitUntil(() -> assertSignal(test, 2))
                .thenWaitUntil(() -> assertSignal(test, 1))
                .thenWaitUntil(() -> assertSignal(test, 0))
                .thenExecute(() -> {
                    test.assertValueEqual(output.countItem(steel), 4, "比较器不能给合金炉反向供电");
                    input.setItem(0, new ItemStack(iron));
                    fuel.setItem(0, new ItemStack(Items.CHARCOAL));
                })
                .thenWaitUntil(() -> assertSignal(test, 4))
                .thenExecute(() -> test.getLevel().destroyBlock(test.absolutePos(POS), true))
                .thenExecuteAfter(5, () -> assertSignal(test, 0))
                .thenSucceed();
    }

    private static void assertSignal(GameTestHelper test, int expected) {
        for (BlockPos sensor : new BlockPos[]{POS.west(), POS.east(2)}) {
            var comparator = test.getBlockEntity(sensor, ComparatorBlockEntity.class);
            test.assertValueEqual(comparator.getOutputSignal(), expected, "比较器余热信号 " + sensor);
        }
    }
}
