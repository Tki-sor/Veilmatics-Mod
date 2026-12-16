package io.github.tki_sor.veilmatics.gametest;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.EnergyBuffer;
import io.github.tki_sor.veilmatics.server.MoonInfuserBlock;
import io.github.tki_sor.veilmatics.server.MoonResonatorBlock;
import io.github.tki_sor.veilmatics.server.ResonatorSlide;
import io.github.tki_sor.veilmatics.server.SteamGeneratorBlock;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.MoonCycle;
import java.util.List;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ComparatorBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class ResonatorGameTests {
    private static final Identifier CONTROLS = id("resonator_controls");
    private static final Identifier RANGE = id("resonator_shaft_range");
    private static final Identifier SINGLE = id("resonator_single_supply");
    private static final Identifier PAIR = id("resonator_paired_supply");

    private static final Identifier ELECTRIC = id("resonator_electric_controls");
    private static final Identifier BACKUP = id("resonator_water_backup");
    private static final Identifier SHARED = id("resonator_shared_power");
    private static final Identifier OVERLOAD = id("resonator_power_rotation");

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, path);
    }

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            registry.register(CONTROLS, ResonatorGameTests::controls);
            registry.register(RANGE, ResonatorGameTests::shaftRange);
            registry.register(SINGLE, test -> supply(test, 1));
            registry.register(PAIR, test -> supply(test, 2));
            registry.register(ELECTRIC, ResonatorGameTests::electricControls);
            registry.register(BACKUP, ResonatorGameTests::waterBackup);
            registry.register(SHARED, ResonatorGameTests::sharedPower);
            registry.register(OVERLOAD, ResonatorGameTests::powerRotation);
        });
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var environment = event.registerEnvironment(CONTROLS);
        for (var id : List.of(CONTROLS, RANGE, SINGLE, PAIR, ELECTRIC, BACKUP, SHARED, OVERLOAD)) {
            var data = new TestData<>(environment, id("workshop_test"), 4000, 0, true);
            event.registerTest(id, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, id), data));
        }
    }

    private static BarrelBlockEntity barrel(GameTestHelper test, BlockPos pos) {
        test.setBlock(pos, Blocks.BARREL);
        return test.getBlockEntity(pos, BarrelBlockEntity.class);
    }

    private static BlockState shaft() {
        return SHAFT.get().defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
    }

    private static void wheel(GameTestHelper test, BlockPos wheel, Direction upstream) {
        test.setBlock(wheel, WATER_WHEEL.get().defaultBlockState()
                .setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
        test.setBlock(wheel.relative(upstream, 3), Blocks.STONE);
        for (int d = 1; d <= 2; d++) {
            var channel = wheel.relative(upstream, d);
            test.setBlock(channel.below(), Blocks.STONE);
            test.setBlock(channel.east(), Blocks.STONE);
            test.setBlock(channel.west(), Blocks.STONE);
        }
        test.setBlock(wheel.relative(upstream, 2), Blocks.WATER);
    }

    private static void controls(GameTestHelper test) {
        var pos = new BlockPos(3, 1, 4);
        var input = barrel(test, pos.south());
        var output = barrel(test, pos.north());
        var cell = MOON_CELL.get();
        var full = CHARGED_MOON_CELL.get();
        var stock = new ItemStack(cell, 2);
        input.setItem(0, stock);
        test.setBlock(pos, MOON_RESONATOR.get());
        test.setBlock(pos.west().below(), Blocks.STONE);
        test.setBlock(pos.west(), Blocks.COMPARATOR.defaultBlockState().setValue(ComparatorBlock.FACING, Direction.EAST));
        var meter = test.getBlockEntity(pos.west(), ComparatorBlockEntity.class);
        var wheel = pos.east(2);
        wheel(test, wheel, Direction.NORTH);
        test.setBlock(wheel.north(2), Blocks.STONE);
        test.setBlock(wheel.north(), Blocks.WATER);
        test.setBlock(pos.east(), shaft());
        long[] firstReceipt = new long[1];

        test.startSequence()
                .thenExecuteAfter(45, () -> {
                    test.assertBlockProperty(pos, MoonResonatorBlock.PROGRESS, 0);
                    test.setBlock(pos.east(), shaft().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z));
                    test.setBlock(wheel.north(), Blocks.AIR);
                    test.setBlock(wheel.north(2), Blocks.WATER);
                })
                .thenExecuteAfter(45, () -> {
                    test.assertBlockProperty(pos, MoonResonatorBlock.PROGRESS, 0);
                    test.setBlock(pos.east(), shaft());
                })
                .thenWaitUntil(() -> test.assertBlockProperty(pos, MoonResonatorBlock.PROGRESS, 5))
                .thenExecuteAfter(4, () -> {
                    test.assertValueEqual(meter.getOutputSignal(), 2, "比较器读取蓄振进度");
                    test.setBlock(pos.above(), Blocks.REDSTONE_BLOCK);
                })
                .thenExecuteAfter(45, () -> {
                    test.assertBlockProperty(pos, MoonResonatorBlock.PROGRESS, 5);
                    test.setBlock(pos.above(), Blocks.AIR);
                    test.setBlock(pos.east(), Blocks.AIR);
                })
                .thenExecuteAfter(45, () -> {
                    test.assertBlockProperty(pos, MoonResonatorBlock.PROGRESS, 5);
                    test.setBlock(pos.east(), shaft());
                    test.assertValueEqual(input.removeItemNoUpdate(0).getCount(), 2, "加工中可取走空匣");
                })
                .thenExecuteAfter(45, () -> {
                    test.assertBlockProperty(pos, MoonResonatorBlock.PROGRESS, 5);
                    test.assertValueEqual(meter.getOutputSignal(), 2, "暂停不清空进度读数");
                    input.setItem(0, stock);
                })
                .thenWaitUntil(() -> test.assertBlockProperty(pos, MoonResonatorBlock.PROGRESS, 39))
                .thenExecute(() -> {
                    var tag = NbtUtils.writeBlockState(test.getBlockState(pos));
                    test.setBlock(pos, Blocks.AIR);
                    test.setBlock(pos, NbtUtils.readBlockState(BuiltInRegistries.BLOCK, tag));
                    for (int i = 0; i < output.getContainerSize(); i++) output.setItem(i, new ItemStack(Items.STONE, 64));
                })
                .thenExecuteAfter(45, () -> {
                    test.assertValueEqual(meter.getOutputSignal(), 15, "临界步保持读数");
                    test.assertBlockProperty(pos, MoonResonatorBlock.PROGRESS, 39);
                    test.assertValueEqual(input.countItem(cell), 2, "末步堵塞不吞匣");
                    var slide = test.getBlockEntity(pos, ResonatorSlide.class);
                    test.assertValueEqual(slide.brake(), ResonatorSlide.Brake.FRONT, "前箱拒收只点亮前端");
                    test.assertFalse(slide.live(test.getLevel().getGameTime()), "读档和满箱不能播放蓄振");
                    test.assertValueEqual(output.countItem(Items.STONE), 64 * output.getContainerSize(), "不覆盖库存");
                    output.clearContent();
                })
                .thenWaitUntil(() -> test.assertValueEqual(output.countItem(full), 1, "恢复后交付一匣"))
                .thenExecute(() -> firstReceipt[0] = test.getTick())
                .thenExecuteAfter(5, () -> {
                    test.assertValueEqual(input.countItem(cell), 1, "交付才扣空匣");
                    test.assertValueEqual(meter.getOutputSignal(), 0, "交付后读数归零");
                    var slide = test.getBlockEntity(pos, ResonatorSlide.class);
                    test.assertValueEqual(slide.brake(), ResonatorSlide.Brake.FREE, "更换电池后退挡");
                    test.assertTrue(slide.live(test.getLevel().getGameTime()) && slide.steps() == 1,
                            "水力 39→0 是真实的最后一步");
                    test.assertTrue(slide.getUpdatePacket() == null, "正常生产不另发滑轨动画");
                })
                .thenWaitUntil(() -> test.assertValueEqual(output.countItem(full), 2, "连续交付"))
                .thenExecute(() -> test.assertValueEqual(test.getTick() - firstReceipt[0], 800L, "满匣交付间隔"))
                .thenExecuteAfter(45, () -> {
                    test.assertContainerEmpty(pos.south());
                    test.assertBlockProperty(pos, MoonResonatorBlock.PROGRESS, 0);
                    test.assertValueEqual(output.countItem(full), 2, "空转不增产");
                })
                .thenSucceed();
    }

    private static void shaftRange(GameTestHelper test) {
        BlockPos pos = new BlockPos(1, 1, 4);
        barrel(test, pos.north());
        barrel(test, pos.south()).setItem(0, new ItemStack(MOON_CELL.get()));
        test.setBlock(pos, MOON_RESONATOR.get());
        for (int i = 1; i <= 9; i++) test.setBlock(pos.east(i), shaft());
        wheel(test, pos.east(10), Direction.NORTH);
        test.startSequence()
                .thenExecuteAfter(60, () -> {
                    test.assertBlockProperty(pos, MoonResonatorBlock.PROGRESS, 0);
                    test.setBlock(pos, Blocks.AIR);
                    barrel(test, pos.east().north());
                    barrel(test, pos.east().south()).setItem(0, new ItemStack(MOON_CELL.get()));
                    test.setBlock(pos.east(), MOON_RESONATOR.get());
                })
                .thenWaitUntil(() -> test.assertBlockProperty(pos.east(), MoonResonatorBlock.PROGRESS, 1))
                .thenSucceed();
    }

    /// 两台相向谐振器共用灌注机的左桶。记录返空匣的实际刻差，不直接推进机器。
    private static void supply(GameTestHelper test, int machines) {
        var infuser = new BlockPos(8, 1, 5);
        var shared = infuser.west();
        var input = barrel(test, infuser.south());
        var output = barrel(test, infuser.north());
        var returns = barrel(test, infuser.east());
        barrel(test, shared);
        test.setBlock(infuser.above(), Blocks.STONE);
        test.setBlock(infuser, MOON_INFUSER.get());
        int cells = 3 * machines;
        input.setItem(0, new ItemStack(IRON_PLATE.get(), cells * 8 + 1));
        for (int i = 0; i < machines; i++) {
            Direction side = i == 0 ? Direction.NORTH : Direction.SOUTH;
            var pos = shared.relative(side);
            barrel(test, pos.relative(side)).setItem(0, new ItemStack(MOON_CELL.get(), 3));
            test.setBlock(pos.above(), Blocks.STONE);
            test.setBlock(pos, MOON_RESONATOR.get().defaultBlockState()
                    .setValue(MoonResonatorBlock.FACING, side.getOpposite()));
            test.setBlock(pos.west(), shaft());
            wheel(test, pos.west(2), side);
        }
        long[] first = new long[1];
        var sequence = test.startSequence()
                .thenWaitUntil(() -> test.assertValueEqual(returns.countItem(MOON_CELL.get()), 1, "收到首匣"))
                .thenExecute(() -> first[0] = test.getTick());
        for (int i = 1; i < cells; i++) {
            int delivered = i + 1;
            long elapsed = i * (machines == 1 ? 800L : 410L);
            sequence.thenWaitUntil(() -> test.assertValueEqual(returns.countItem(MOON_CELL.get()), delivered, "返空匣数"))
                    .thenExecute(() -> test.assertValueEqual(test.getTick() - first[0], elapsed, "供匣间隔"));
        }
        sequence.thenWaitUntil(() -> test.assertValueEqual(output.countItem(MOON_STEEL.get()), cells * 8, "持续灌注"))
                .thenExecuteAfter(60, () -> {
                    test.assertValueEqual(input.countItem(IRON_PLATE.get()), 1, "耗尽后余板");
                    test.assertValueEqual(returns.countItem(MOON_CELL.get()), cells, "周转匣守恒");
                    test.assertBlockProperty(infuser, MoonInfuserBlock.CHARGE, 0);
                    test.assertContainerEmpty(shared);
                })
                .thenSucceed();
    }

    private static final BlockPos TUNED = new BlockPos(5, 1, 5);
    private static final BlockPos SOURCE = TUNED.west(3);

    private static void generator(GameTestHelper test) {
        var water = barrel(test, SOURCE.west());
        for (int i = 0; i < 2; i++) water.setItem(i, new ItemStack(Items.WATER_BUCKET));
        barrel(test, SOURCE.above()).setItem(0, new ItemStack(Items.COAL, 2));
        test.setBlock(SOURCE, STEAM_GENERATOR.get().defaultBlockState()
                .setValue(SteamGeneratorBlock.FACING, Direction.EAST));
        test.setBlock(SOURCE.east(), POWER_CABLE.get());
        test.setBlock(TUNED.west(), POWER_CABLE.get());
    }

    private static void electricControls(GameTestHelper test) {
        generator(test);
        var input = barrel(test, TUNED.south());
        var output = barrel(test, TUNED.north());
        var board = barrel(test, TUNED.above());
        var marked = new ItemStack(ETCHED_CRYSTAL.get());
        marked.set(DataComponents.CUSTOM_NAME, Component.literal("留样"));
        board.setItem(0, marked);
        input.setItem(0, new ItemStack(MOON_CELL.get()));
        test.setBlock(TUNED, MOON_RESONATOR.get());
        test.startSequence()
                .thenExecuteAfter(25, () -> {
                    test.assertBlockProperty(TUNED, MoonResonatorBlock.PROGRESS, 0);
                    board.setItem(1, new ItemStack(ETCHED_CRYSTAL.get()));
                    input.clearContent();
                })
                .thenExecuteAfter(25, () -> {
                    input.setItem(0, new ItemStack(MOON_CELL.get()));
                    test.setBlock(TUNED.below(), Blocks.REDSTONE_BLOCK);
                })
                .thenExecuteAfter(25, () -> {
                    test.setBlock(TUNED.below(), Blocks.AIR);
                    test.useBlock(TUNED);
                    test.useBlock(TUNED);
                    test.assertBlockProperty(TUNED, MoonResonatorBlock.PROGRESS, 0);
                    test.assertBlockProperty(SOURCE, SteamGeneratorBlock.CHARGE, 0);
                    test.assertValueEqual(test.getBlockEntity(SOURCE.above(), BarrelBlockEntity.class)
                            .countItem(Items.COAL), 2, "留样、缺匣、暂停和预览均不点火");
                })
                .thenWaitUntil(() -> test.assertBlockProperty(TUNED, MoonResonatorBlock.PROGRESS, 35))
                .thenExecute(() -> {
                    test.setBlock(TUNED.west(), Blocks.AIR);
                    var tag = NbtUtils.writeBlockState(test.getBlockState(TUNED));
                    test.setBlock(TUNED, Blocks.AIR);
                    test.setBlock(TUNED, NbtUtils.readBlockState(BuiltInRegistries.BLOCK, tag));
                })
                .thenExecuteAfter(55, () -> {
                    test.assertBlockProperty(TUNED, MoonResonatorBlock.PROGRESS, 35);
                    test.assertBlockProperty(SOURCE, SteamGeneratorBlock.CHARGE, 1);
                    for (int i = 0; i < output.getContainerSize(); i++)
                        output.setItem(i, new ItemStack(Items.STONE, 64));
                    test.setBlock(TUNED.west(), POWER_CABLE.get());
                })
                .thenExecuteAfter(55, () -> {
                    test.assertBlockProperty(TUNED, MoonResonatorBlock.PROGRESS, 35);
                    test.assertBlockProperty(SOURCE, SteamGeneratorBlock.CHARGE, 1);
                    test.assertContainerContainsSingle(TUNED.south(), MOON_CELL.get());
                    output.clearContent();
                })
                .thenWaitUntil(() -> test.assertContainerContainsSingle(TUNED.north(), CHARGED_MOON_CELL.get()))
                .thenExecuteAfter(45, () -> {
                    test.assertContainerEmpty(TUNED.south());
                    test.assertBlockProperty(SOURCE, SteamGeneratorBlock.CHARGE, 0);
                    test.assertBlockProperty(TUNED, MoonResonatorBlock.PROGRESS, 0);
                    test.assertContainerContainsSingle(SOURCE.above(), Items.COAL);
                    test.assertValueEqual(board.countItem(ETCHED_CRYSTAL.get()), 2, "不消耗晶片");
                })
                .thenSucceed();
    }

    private static void waterBackup(GameTestHelper test) {
        generator(test);
        var board = barrel(test, TUNED.above());
        barrel(test, TUNED.south()).setItem(0, new ItemStack(MOON_CELL.get()));
        barrel(test, TUNED.north());
        wheel(test, TUNED.east(2), Direction.NORTH);
        test.setBlock(TUNED.east(), shaft());
        test.setBlock(TUNED, MOON_RESONATOR.get());
        test.startSequence()
                .thenWaitUntil(() -> test.assertBlockProperty(TUNED, MoonResonatorBlock.PROGRESS, 1))
                .thenExecute(() -> board.setItem(0, new ItemStack(ETCHED_CRYSTAL.get())))
                .thenExecuteAfter(20, () -> {
                    test.assertBlockProperty(TUNED, MoonResonatorBlock.PROGRESS, 6);
                    test.assertBlockProperty(SOURCE, SteamGeneratorBlock.CHARGE, 7);
                    test.setBlock(TUNED.west(), Blocks.AIR);
                })
                .thenExecuteAfter(40, () -> {
                    test.assertBlockProperty(TUNED, MoonResonatorBlock.PROGRESS, 8);
                    board.clearContent();
                    test.setBlock(TUNED.west(), POWER_CABLE.get());
                })
                .thenExecuteAfter(20, () -> {
                    test.assertBlockProperty(TUNED, MoonResonatorBlock.PROGRESS, 9);
                    test.assertBlockProperty(SOURCE, SteamGeneratorBlock.CHARGE, 7);
                    board.setItem(0, new ItemStack(ETCHED_CRYSTAL.get()));
                })
                .thenWaitUntil(() -> test.assertBlockProperty(TUNED, MoonResonatorBlock.PROGRESS, 39))
                .thenExecute(() -> {
                    test.assertBlockProperty(SOURCE, SteamGeneratorBlock.CHARGE, 1);
                    test.assertContainerContainsSingle(TUNED.south(), MOON_CELL.get());
                    test.assertContainerEmpty(TUNED.north());
                })
                .thenExecuteAfter(20, () -> {
                    /// 39 + 5 步完成一匣，已支付的 4 步留给下一匣。
                    test.assertBlockProperty(TUNED, MoonResonatorBlock.PROGRESS, 4);
                    test.assertContainerEmpty(TUNED.south());
                    test.assertBlockProperty(SOURCE, SteamGeneratorBlock.CHARGE, 0);
                    test.assertContainerContainsSingle(TUNED.north(), CHARGED_MOON_CELL.get());
                    test.assertContainerContainsSingle(TUNED.above(), ETCHED_CRYSTAL.get());
                })
                .thenSucceed();
    }

    private static void sharedPower(GameTestHelper test) {
        generator(test);
        var second = TUNED.east(3);
        for (var pos : List.of(TUNED.west().north(), TUNED.west().north(2), TUNED.north(2),
                TUNED.east().north(2), second.west().north(2), second.west().north(), second.west())) {
            test.setBlock(pos, POWER_CABLE.get());
        }
        for (var pos : List.of(TUNED, second)) {
            barrel(test, pos.south()).setItem(0, new ItemStack(MOON_CELL.get()));
            barrel(test, pos.above()).setItem(0, new ItemStack(ETCHED_CRYSTAL.get()));
            barrel(test, pos.north());
            test.setBlock(pos, MOON_RESONATOR.get());
        }
        test.startSequence()
                .thenExecuteAfter(45, () -> {
                    for (var pos : List.of(TUNED, second)) {
                        test.assertTrue(test.getBlockState(pos).getValue(MoonResonatorBlock.PROGRESS) > 0,
                                "两台同刻启动的谐振器都能取电");
                    }
                })
                .thenWaitUntil(() -> test.assertContainerContainsSingle(TUNED.north(), CHARGED_MOON_CELL.get()))
                .thenWaitUntil(() -> test.assertContainerContainsSingle(second.north(), CHARGED_MOON_CELL.get()))
                .thenExecute(() -> {
                    test.assertContainerEmpty(SOURCE.above());
                    test.assertBlockProperty(SOURCE, SteamGeneratorBlock.CHARGE, 0);
                    test.assertValueEqual(test.getBlockEntity(SOURCE.west(), BarrelBlockEntity.class)
                            .countItem(Items.BUCKET), 2, "两匣消耗两份水煤");
                })
                .thenSucceed();
    }

    /// 两台恰好占满发电机的出力，第三台也应能在同刻等待时分到电。
    private static void powerRotation(GameTestHelper test) {
        var source = new BlockPos(2, 1, 3);
        var water = barrel(test, source.west());
        for (int i = 0; i < 8; i++) water.setItem(i, new ItemStack(Items.WATER_BUCKET));
        barrel(test, source.above()).setItem(0, new ItemStack(Items.COAL, 8));
        test.setBlock(source, STEAM_GENERATOR.get().defaultBlockState()
                .setValue(SteamGeneratorBlock.FACING, Direction.EAST));
        for (int i = 1; i <= 7; i++) test.setBlock(source.east(i), POWER_CABLE.get());
        var first = source.east(2).south(2);
        var machines = List.of(first, first.east(3), first.east(6));
        for (var pos : machines) {
            test.setBlock(pos.west().north(), POWER_CABLE.get());
            test.setBlock(pos.west(), POWER_CABLE.get());
            barrel(test, pos.south()).setItem(0, new ItemStack(MOON_CELL.get(), 8));
            barrel(test, pos.above()).setItem(0, new ItemStack(ETCHED_CRYSTAL.get()));
            barrel(test, pos.north());
        }
        test.startSequence()
                .thenExecuteAfter(5, () -> test.setBlock(first, MOON_RESONATOR.get()))
                .thenExecuteAfter(1, () -> test.setBlock(machines.get(2), MOON_RESONATOR.get()))
                .thenExecuteAfter(9, () -> test.setBlock(machines.get(1), MOON_RESONATOR.get()))
                .thenWaitUntil(() -> {
                    test.assertValueEqual(water.countItem(Items.BUCKET), 8, "八桶水均已投入");
                    test.assertBlockProperty(source, SteamGeneratorBlock.CHARGE, 0);
                })
                .thenExecuteAfter(20, () -> {
                    int joules = 0;
                    test.assertValueEqual(EnergyBuffer.storedJ(test.getLevel(), test.absolutePos(source),
                            test.getBlockState(source)), 0, "发电机放完最后半拍");
                    for (var pos : machines) {
                        int full = test.getBlockEntity(pos.north(), BarrelBlockEntity.class)
                                .countItem(CHARGED_MOON_CELL.get());
                        int empty = test.getBlockEntity(pos.south(), BarrelBlockEntity.class)
                                .countItem(MOON_CELL.get());
                        test.assertTrue(full > 0, "过载时每台都应交付满匣：" + pos);
                        test.assertValueEqual(full + empty, 8, "每台的匣子总数不变");
                        int progress = test.getBlockState(pos).getValue(MoonResonatorBlock.PROGRESS);
                        joules += full * MoonCycle.resonanceJ()
                                + progress * MoonCycle.PULSE_J / MoonCycle.STEPS_PER_PULSE
                                + EnergyBuffer.storedJ(test.getLevel(), test.absolutePos(pos), test.getBlockState(pos));
                    }
                    test.assertValueEqual(joules, 8 * Electrical.STEAM_BATCH_J, "电量守恒：满匣、已蓄振幅与在途做功");
                    test.assertContainerEmpty(source.above());
                }).thenSucceed();
    }
}
