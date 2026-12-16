package io.github.tki_sor.veilmatics.gametest;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock;
import io.github.tki_sor.veilmatics.server.EnergyBuffer;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.server.SteamGeneratorBlock;
import io.github.tki_sor.veilmatics.server.WorkshopMeter;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class ElectricWorkshopGameTests {
    private static final Identifier ETCH = id("electrolysis_outputs");
    private static final Identifier SALVAGE = id("electrolysis_salvage");
    private static final Identifier ASSEMBLE = id("assembly_batch");
    private static final Identifier CHAIN = id("electric_workshop_chain");
    private static final Identifier SHARING = id("saturated_workshop_line");
    private static final Identifier CHIP_CELL_BATCH = id("charged_cell_chip_batch");
    private static final Identifier FLUX_IRON = id("locked_flux_iron");
    private static final Identifier FLUX_COPPER = id("locked_flux_copper");
    private static final BlockPos MACHINE = new BlockPos(6, 2, 6);
    private static final BlockPos GENERATOR = MACHINE.west(3);

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, path);
    }

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            registry.register(ETCH, ElectricWorkshopGameTests::electrolysis);
            registry.register(SALVAGE, ElectricWorkshopGameTests::salvage);
            registry.register(ASSEMBLE, ElectricWorkshopGameTests::assembly);
            registry.register(CHAIN, ElectricWorkshopGameTests::chain);
            registry.register(SHARING, ElectricWorkshopGameTests::sharing);
            registry.register(CHIP_CELL_BATCH, ElectricWorkshopGameTests::chargedChipBatch);
            registry.register(FLUX_IRON, test -> lockedFlux(test, true));
            registry.register(FLUX_COPPER, test -> lockedFlux(test, false));
        });
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var env = event.registerEnvironment(ETCH);
        for (var id : List.of(ETCH, SALVAGE, ASSEMBLE, CHAIN, SHARING, CHIP_CELL_BATCH, FLUX_IRON, FLUX_COPPER)) {
            var data = new TestData<>(env, id("workshop_test"), 500, 0, true);
            event.registerTest(id, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, id), data));
        }
    }

    private static BarrelBlockEntity barrel(GameTestHelper test, BlockPos pos) {
        test.setBlock(pos, Blocks.BARREL);
        return test.getBlockEntity(pos, BarrelBlockEntity.class);
    }

    private static void supply(GameTestHelper test) {
        barrel(test, GENERATOR.west()).setItem(0, new ItemStack(Items.WATER_BUCKET));
        barrel(test, GENERATOR.above()).setItem(0, new ItemStack(Items.COAL));
        test.setBlock(GENERATOR, STEAM_GENERATOR.get().defaultBlockState()
                .setValue(SteamGeneratorBlock.FACING, Direction.EAST));
        test.setBlock(GENERATOR.east(), POWER_CABLE.get());
        test.setBlock(MACHINE.west(), POWER_CABLE.get());
    }

    private static void bath(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(MACHINE);
        var input = level.getCapability(Capabilities.Fluid.BLOCK, pos, Direction.DOWN);
        test.assertTrue(input != null, "机槽进水接头");
        try (var tx = Transaction.openRoot()) {
            test.assertValueEqual(input.insert(0, FluidResource.of(Fluids.WATER), 1000, tx), 1000, "灌入一桶水");
            tx.commit();
        }
        assertTank(test, 1_000);
    }

    private static void assertTank(GameTestHelper test, int expected) {
        test.assertValueEqual(ProcessBuffer.water(test.getLevel(), test.absolutePos(MACHINE)), expected, "机槽水量");
    }

    private static int joules(GameTestHelper test, BlockPos pos) {
        return EnergyBuffer.storedJ(test.getLevel(), test.absolutePos(pos), test.getBlockState(pos));
    }

    private static void fill(BarrelBlockEntity box) {
        for (int i = 0; i < box.getContainerSize(); i++) box.setItem(i, new ItemStack(Items.STONE, 64));
    }

    private static void assertMeter(GameTestHelper test, Item item, int count, int batches, int watts) {
        var reading = WorkshopMeter.read(test.getLevel(), test.absolutePos(MACHINE));
        test.assertValueEqual(reading.itemId(), Item.getId(item), "实测工艺产品");
        test.assertValueEqual(reading.items(), count, "按实际主产物计件");
        test.assertValueEqual(reading.batches(), batches, "仅计全部交割的批次");
        test.assertValueEqual(reading.watts(), watts, "本机实际电网交换功率");
        test.assertTrue(reading.sampleTicks() > 0 && reading.sampleTicks() <= 80, "观察窗至多四秒");
        test.assertValueEqual(WorkshopMeter.read(test.getLevel(), test.absolutePos(MACHINE)), reading, "重复读取不复记");
    }

    private static void electrolysis(GameTestHelper test) {
        supply(test);
        var copper = barrel(test, MACHINE.south());
        var shards = barrel(test, MACHINE.above());
        var chips = barrel(test, MACHINE.north());
        var residue = barrel(test, MACHINE.east());
        copper.setItem(0, new ItemStack(Items.COPPER_INGOT, 2));
        shards.setItem(0, new ItemStack(Items.AMETHYST_SHARD, 2));
        test.setBlock(MACHINE.below(), Blocks.STONE);
        test.setBlock(MACHINE, ELECTROLYSIS_CELL.get());
        test.startSequence()
                .thenExecuteAfter(45, () -> {
                    test.assertContainerContainsSingle(GENERATOR.above(), Items.COAL);
                    test.assertContainerEmpty(MACHINE.north());
                    bath(test);
                    fill(residue);
                })
                .thenExecuteAfter(45, () -> {
                    test.assertContainerContainsSingle(GENERATOR.west(), Items.WATER_BUCKET);
                    test.assertContainerEmpty(MACHINE.north());
                    test.assertValueEqual(copper.countItem(Items.COPPER_INGOT), 2, "副产口堵塞不能扣铜");
                    assertMeter(test, ETCHED_CRYSTAL.get(), 0, 0, 0);
                    residue.clearContent();
                    fill(chips);
                })
                .thenExecuteAfter(45, () -> {
                    test.assertContainerContainsSingle(GENERATOR.above(), Items.COAL);
                    test.assertContainerEmpty(MACHINE.east());
                    test.assertValueEqual(shards.countItem(Items.AMETHYST_SHARD), 2, "主出口堵塞不能扣晶体");
                    chips.clearContent();
                    test.useBlock(MACHINE);
                    test.useBlock(MACHINE);
                    test.assertContainerContainsSingle(GENERATOR.west(), Items.WATER_BUCKET);
                    test.assertContainerEmpty(MACHINE.north());
                })
                .thenWaitUntil(() -> test.assertValueEqual(chips.countItem(ETCHED_CRYSTAL.get()), 1, "交付第一片"))
                .thenExecute(() -> {
                    test.assertBlockProperty(GENERATOR, SteamGeneratorBlock.CHARGE, 7);
                    test.assertContainerContainsSingle(MACHINE.east(), Items.COPPER_NUGGET);
                    assertMeter(test, ETCHED_CRYSTAL.get(), 1, 1, 2_000);
                    var generator = WorkshopMeter.read(test.getLevel(), test.absolutePos(GENERATOR));
                    test.assertValueEqual(generator.watts(), 2_000, "单槽下锅炉实际输出，不报额定功率");
                })
                .thenWaitUntil(40, () -> test.assertValueEqual(chips.countItem(ETCHED_CRYSTAL.get()), 2, "连续交付间隔"))
                .thenExecuteAfter(45, () -> {
                    test.assertContainerEmpty(MACHINE.south());
                    test.assertContainerEmpty(MACHINE.above());
                    test.assertContainerContainsSingle(GENERATOR.west(), Items.BUCKET);
                    test.assertBlockProperty(GENERATOR, SteamGeneratorBlock.CHARGE, 6);
                    test.assertValueEqual(residue.countItem(Items.COPPER_NUGGET), 2, "每批一个铜粒");
                    assertMeter(test, ETCHED_CRYSTAL.get(), 1, 1, 0);
                    assertTank(test, 500);
                    test.assertBlockPresent(Blocks.STONE, MACHINE.below());
                    test.assertItemEntityNotPresent(Items.COPPER_NUGGET);
                })
                .thenSucceed();
    }


    private static void salvage(GameTestHelper test) {
        var cable = POWER_CABLE_ITEM.get();
        var shaft = SHAFT_ITEM.get();
        var crystal = ETCHED_CRYSTAL.get();
        var plate = IRON_PLATE.get();
        supply(test);
        var parts = barrel(test, MACHINE.south());
        var tool = barrel(test, MACHINE.above());
        var copper = barrel(test, MACHINE.north());
        var residue = barrel(test, MACHINE.east());
        parts.setItem(0, new ItemStack(cable, 4));
        parts.setItem(1, new ItemStack(shaft, 4));
        tool.setItem(0, new ItemStack(crystal));
        test.setBlock(MACHINE, ELECTROLYSIS_CELL.get());

        bath(test);
        var sample = new ItemStack(crystal);
        var position = test.absolutePos(MACHINE);
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(position.getX() + .5, position.getY(), position.getZ() - 1.5);
        player.setShiftKeyDown(true);
        player.setItemInHand(InteractionHand.MAIN_HAND, sample);
        var clicked = new BlockHitResult(Vec3.atCenterOf(position), Direction.NORTH, position, false);
        var result = test.getBlockState(MACHINE).useItemOn(
                sample, test.getLevel(), player, InteractionHand.MAIN_HAND, clicked);
        test.assertTrue(result.consumesAction(), "蚀刻晶片锁定拆件");
        test.assertValueEqual(sample.getCount(), 1, "锁定不扣样品");

        test.startSequence()
                .thenExecuteAfter(45, () -> {
                    test.assertValueEqual(parts.countItem(cable), 4, "四条铜缆与四根轴不能拼成一批");
                    test.assertValueEqual(parts.countItem(shaft), 4, "混料不足不扣传动轴");
                    test.assertContainerEmpty(MACHINE.north());
                    test.assertContainerEmpty(MACHINE.east());
                    test.assertContainerContainsSingle(GENERATOR.above(), Items.COAL);

                    parts.setItem(4, new ItemStack(cable, 4));
                    fill(residue);
                })
                .thenExecuteAfter(45, () -> {
                    test.assertValueEqual(parts.countItem(cable), 8, "铁板出口满时保留整批铜缆");
                    test.assertValueEqual(parts.countItem(shaft), 4, "铁板出口满时不动另一种料");
                    test.assertContainerEmpty(MACHINE.north());
                    test.assertContainerContainsSingle(GENERATOR.above(), Items.COAL);
                    test.assertContainerContainsSingle(GENERATOR.west(), Items.WATER_BUCKET);
                    test.assertContainerContainsSingle(MACHINE.above(), crystal);
                    residue.setItem(0, ItemStack.EMPTY);
                })
                .thenWaitUntil(() -> test.assertValueEqual(copper.countItem(Items.COPPER_INGOT), 1, "拆铜缆前出一锭"))
                .thenExecute(() -> {
                    test.assertValueEqual(residue.countItem(plate), 1, "拆铜缆右出一片铁板");
                    test.assertValueEqual(residue.countItem(Items.STONE), 26 * 64, "铁板不覆盖旁箱原料");
                    test.assertValueEqual(parts.countItem(cable), 0, "跨槽扣八条铜缆");
                    test.assertValueEqual(parts.countItem(shaft), 4, "铜缆配方不用传动轴");
                    test.assertBlockProperty(GENERATOR, SteamGeneratorBlock.CHARGE, 7);
                    parts.setItem(5, new ItemStack(shaft, 4));
                })
                .thenWaitUntil(() -> test.assertValueEqual(copper.countItem(Items.COPPER_INGOT), 2, "拆传动轴前出一锭"))
                .thenExecuteAfter(45, () -> {
                    test.assertContainerEmpty(MACHINE.south());
                    test.assertValueEqual(residue.countItem(plate), 2, "两批各出一片铁板");
                    test.assertContainerContainsSingle(MACHINE.above(), crystal);
                    test.assertBlockProperty(GENERATOR, SteamGeneratorBlock.CHARGE, 6);
                    test.assertContainerContainsSingle(GENERATOR.west(), Items.BUCKET);
                    assertTank(test, 500);
                    test.assertItemEntityNotPresent(plate);
                })
                .thenSucceed();
    }

    private static void assembly(GameTestHelper test) {
        supply(test);
        var steel = barrel(test, MACHINE.north());
        var chips = barrel(test, MACHINE.above());
        var cells = barrel(test, MACHINE.south());
        var plate = STEEL_PLATE.get();
        var chip = ETCHED_CRYSTAL.get();
        var cell = MOON_CELL.get();
        steel.setItem(1, new ItemStack(plate));
        steel.setItem(24, new ItemStack(plate));
        var named = new ItemStack(chip);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("留样"));
        chips.setItem(0, named);
        chips.setItem(1, new ItemStack(chip));
        fill(cells);
        cells.setItem(1, new ItemStack(cell, 63));
        test.setBlock(MACHINE, ARCANE_ASSEMBLER.get().defaultBlockState()
                .setValue(ElectricWorkshopBlock.FACING, Direction.SOUTH));
        test.startSequence()
                .thenExecuteAfter(45, () -> {
                    test.assertValueEqual(cells.countItem(cell), 63, "只剩一格容量时整批等待");
                    test.assertValueEqual(steel.countItem(plate), 2, "等待时不扣板");
                    cells.setItem(25, new ItemStack(cell, 63));
                    test.setBlock(MACHINE.below(), Blocks.REDSTONE_BLOCK);
                })
                .thenExecuteAfter(45, () -> {
                    test.assertContainerContainsSingle(GENERATOR.above(), Items.COAL);
                    test.assertValueEqual(chips.countItem(chip), 2, "红石暂停不取料");
                    test.setBlock(MACHINE.west(), Blocks.AIR);
                    test.setBlock(MACHINE.below(), Blocks.AIR);
                })
                .thenExecuteAfter(45, () -> {
                    test.assertValueEqual(cells.countItem(cell), 126, "断电不能出货");
                    test.assertValueEqual(steel.countItem(plate), 2, "断电时不扣板");
                    test.setBlock(MACHINE.west(), POWER_CABLE.get());
                })
                .thenWaitUntil(() -> test.assertValueEqual(cells.countItem(cell), 128, "两槽分别补齐"))
                .thenExecute(() -> {
                    test.assertContainerEmpty(MACHINE.north());
                    test.assertValueEqual(chips.getItem(0).getCount(), 1, "不消耗改名晶片");
                    test.assertValueEqual(chips.getItem(1).isEmpty(), true, "消耗未改名晶片");
                    cells.clearContent();
                    steel.setItem(0, new ItemStack(plate, 2));
                })
                .thenExecuteAfter(45, () -> {
                    test.assertContainerEmpty(MACHINE.south());
                    test.assertBlockProperty(GENERATOR, SteamGeneratorBlock.CHARGE, 7);
                    test.assertValueEqual(steel.countItem(plate), 2, "只有改名晶片时保留钢板");
                    steel.setItem(0, new ItemStack(plate));
                    chips.setItem(1, new ItemStack(chip));
                })
                .thenExecuteAfter(45, () -> {
                    test.assertContainerContainsSingle(MACHINE.north(), plate);
                    test.assertValueEqual(chips.countItem(chip), 2, "半批钢板不扣晶片");
                    test.assertBlockProperty(GENERATOR, SteamGeneratorBlock.CHARGE, 7);
                    test.assertItemEntityNotPresent(cell);
                })
                .thenSucceed();
    }

    /// 四台装配机错开十刻，正好占满干线。第五台等待供电时不能一直排在它们后面。
    private static void sharing(GameTestHelper test) {
        var source = new BlockPos(2, 2, 5);
        var water = barrel(test, source.west());
        for (int i = 0; i < 5; i++) water.setItem(i, new ItemStack(Items.WATER_BUCKET));
        barrel(test, source.above()).setItem(0, new ItemStack(Items.COAL, 5));
        test.setBlock(source, STEAM_GENERATOR.get().defaultBlockState()
                .setValue(SteamGeneratorBlock.FACING, Direction.EAST));
        for (int i = 1; i <= 8; i++) test.setBlock(source.east(i), POWER_CABLE.get());

        var loads = List.of(source.east(2).north(), source.east(5).north(), source.east(8).north(),
                source.east(2).south(), source.east(5).south());
        int[] phases = {0, 10, 20, 30, 1};
        for (int i = 0; i < loads.size(); i++) {
            var pos = loads.get(i);
            barrel(test, pos.west()).setItem(0, new ItemStack(STEEL_PLATE.get(), 14));
            barrel(test, pos.above()).setItem(0, new ItemStack(ETCHED_CRYSTAL.get(), 7));
            barrel(test, pos.east());
            test.runAtTickTime(2 + phases[i], () -> test.setBlock(pos, ARCANE_ASSEMBLER.get().defaultBlockState()
                    .setValue(ElectricWorkshopBlock.FACING, Direction.EAST)));
        }
        test.runAtTickTime(357, () -> {
            var counts = loads.stream().map(pos -> test.getBlockEntity(pos.east(), BarrelBlockEntity.class)
                    .countItem(MOON_CELL.get())).toList();
            test.assertTrue(counts.stream().allMatch(n -> n >= 12), "过载时每台仍完成至少六批：" + counts);
            var produced = counts.stream().mapToInt(Integer::intValue).sum() / 2;
            int stored = loads.stream().mapToInt(pos -> joules(test, pos)).sum() + joules(test, source);
            int burned = water.countItem(Items.BUCKET);
            test.assertValueEqual(produced * Electrical.ASSEMBLY_J + stored, burned * Electrical.STEAM_BATCH_J,
                    "满载时产物、机内进度和锅炉余能守恒");
        });
        test.runAtTickTime(395, () -> {
            for (var load : loads) {
                var output = test.getBlockEntity(load.east(), BarrelBlockEntity.class);
                test.assertValueEqual(output.countItem(MOON_CELL.get()), 14, "每台交付七批，不因排队次序饥饿");
                test.assertValueEqual(joules(test, load), 0, "装配结束无悬账");
            }
            test.assertValueEqual(water.countItem(Items.BUCKET), 5, "退回五个空桶");
            test.assertContainerEmpty(source.above());
            test.assertValueEqual(joules(test, source), 20_000, "五份煤做三十五批后剩 20 kJ");
            test.succeed();
        });
    }

    /// 电解槽前桶就是下层装配机顶桶。两台机器同刻启动，锅炉和电解各灌一桶水。
    private static void chain(GameTestHelper test) {
        supply(test);
        var assembler = MACHINE.north().below();
        var product = barrel(test, assembler.east());
        var byproduct = barrel(test, MACHINE.east());
        var intermediate = barrel(test, MACHINE.north());
        barrel(test, MACHINE.south()).setItem(0, new ItemStack(Items.COPPER_INGOT, 4));
        barrel(test, MACHINE.above()).setItem(0, new ItemStack(Items.AMETHYST_SHARD, 4));
        barrel(test, assembler.west()).setItem(0, new ItemStack(STEEL_PLATE.get(), 8));
        for (var pos : List.of(MACHINE.west().north(), MACHINE.west().north(2),
                assembler.west().north(), assembler.north())) test.setBlock(pos, POWER_CABLE.get());
        test.setBlock(MACHINE, ELECTROLYSIS_CELL.get());
        bath(test);
        test.setBlock(assembler, ARCANE_ASSEMBLER.get().defaultBlockState()
                .setValue(ElectricWorkshopBlock.FACING, Direction.EAST));
        test.startSequence()
                .thenExecuteAfter(115, () -> {
                    test.assertValueEqual(byproduct.countItem(Items.COPPER_NUGGET), 2, "同源供电时电解槽不停线");
                    int cells = product.countItem(MOON_CELL.get());
                    test.assertTrue(cells == 2 || cells == 4, "两机错开取电，整批交付");
                    test.assertValueEqual(intermediate.countItem(ETCHED_CRYSTAL.get()), 2 - cells / 2,
                            "两片晶片分在中间桶或已装配");
                    int stored = joules(test, GENERATOR) + joules(test, MACHINE) + joules(test, assembler);
                    int spent = Electrical.ELECTROLYSIS_J * 2 + Electrical.ASSEMBLY_J * (cells / 2);
                    test.assertValueEqual(stored + spent, Electrical.STEAM_BATCH_J, "共用锅炉，两台加工到一半的功也要计入");
                    assertTank(test, 500);
                })
                .thenWaitUntil(() -> test.assertValueEqual(product.countItem(MOON_CELL.get()), 8, "四批共八匣"))
                .thenExecuteAfter(55, () -> {
                    test.assertBlockProperty(GENERATOR, SteamGeneratorBlock.CHARGE, 0);
                    test.assertContainerEmpty(GENERATOR.above());
                    test.assertContainerContainsSingle(GENERATOR.west(), Items.BUCKET);
                    test.assertContainerEmpty(MACHINE.north());
                    test.assertContainerEmpty(MACHINE.south());
                    test.assertContainerEmpty(MACHINE.above());
                    test.assertContainerEmpty(assembler.west());
                    test.assertValueEqual(byproduct.countItem(Items.COPPER_NUGGET), 4, "四份副产物");
                    assertTank(test, 0);
                    test.assertItemEntityNotPresent(ETCHED_CRYSTAL.get());
                    test.assertItemEntityNotPresent(MOON_CELL.get());
                })
                .thenSucceed();
    }

    private static void chargedChipBatch(GameTestHelper test) {
        var steel = barrel(test, MACHINE.south());
        var crystal = barrel(test, MACHINE.above());
        var supply = barrel(test, MACHINE.west());
        var returns = barrel(test, MACHINE.east());
        var output = barrel(test, MACHINE.north());
        var moonSteel = MOON_STEEL.get();
        var etched = ETCHED_CRYSTAL.get();
        var die = MOON_DRIVE.get();
        var charged = CHARGED_MOON_CELL.get();
        var spent = MOON_CELL.get();
        var chip = ARCANE_CHIP.get();
        steel.setItem(0, new ItemStack(moonSteel));
        steel.setItem(4, new ItemStack(moonSteel, 3));
        crystal.setItem(0, new ItemStack(die));
        crystal.setItem(1, new ItemStack(etched, 2));
        crystal.setItem(4, new ItemStack(etched, 2));
        supply.setItem(0, new ItemStack(charged, 2));
        fill(returns);
        test.setBlock(MACHINE, ARCANE_ASSEMBLER.get().defaultBlockState()
                .setValue(ElectricWorkshopBlock.FACING, Direction.NORTH)
                .setValue(ElectricWorkshopBlock.ASSEMBLY_RECIPE, 4));
        Runnable assertInputsUntouched = () -> {
            test.assertValueEqual(steel.countItem(moonSteel), 4, "堵口不扣月钢");
            test.assertValueEqual(crystal.countItem(etched), 4, "堵口不扣蚀刻晶片");
            test.assertValueEqual(supply.countItem(charged), 2, "堵口不耗满匣");
            test.assertValueEqual(returns.countItem(spent), 0, "堵口也不返空匣");
        };
        test.startSequence()
                .thenExecuteAfter(60, () -> {
                    assertInputsUntouched.run();
                    test.assertContainerEmpty(MACHINE.north());
                    test.assertValueEqual(returns.countItem(Items.STONE), 27 * 64, "返匣口不覆盖无关库存");
                    returns.clearContent();
                    fill(output);
                    output.setItem(0, new ItemStack(chip, 61));
                })
                .thenExecuteAfter(60, () -> {
                    assertInputsUntouched.run();
                    test.assertValueEqual(output.countItem(chip), 61, "三件空间不能交割四件");
                    assertMeter(test, chip, 0, 0, -1);
                    output.setItem(0, new ItemStack(chip, 60));
                })
                .thenExecuteAfter(60, () -> {
                    test.assertContainerEmpty(MACHINE.south());
                    test.assertContainerContainsSingle(MACHINE.above(), die);
                    test.assertValueEqual(crystal.countItem(etched), 0, "四片蚀刻晶片均随整批扣除");
                    test.assertContainerContainsSingle(MACHINE.west(), charged);
                    test.assertContainerContainsSingle(MACHINE.east(), spent);
                    test.assertValueEqual(output.countItem(chip), 64, "整批实交四芯片且保留模具");
                    assertMeter(test, chip, 4, 1, -1);
                    test.assertValueEqual(output.countItem(Items.STONE), 26 * 64, "成品口不覆盖无关库存");
                })
                .thenSucceed();
    }

    private static void lockedFlux(GameTestHelper test, boolean iron) {
        Item raw = iron ? Items.RAW_IRON : Items.RAW_COPPER;
        Item ingot = iron ? Items.IRON_INGOT : Items.COPPER_INGOT;
        Item nugget = iron ? Items.IRON_NUGGET : Items.COPPER_NUGGET;
        var mold = ETCHED_CRYSTAL.get();
        var flux = RESONANT_FLUX.get();
        supply(test);
        var input = barrel(test, MACHINE.south());
        var top = barrel(test, MACHINE.above());
        var output = barrel(test, MACHINE.north());
        var residue = barrel(test, MACHINE.east());
        input.setItem(0, new ItemStack(raw));
        top.setItem(0, new ItemStack(mold));
        top.setItem(2, new ItemStack(flux));
        fill(residue);
        residue.setItem(0, new ItemStack(nugget, 62));
        test.setBlock(MACHINE, ELECTROLYSIS_CELL.get().defaultBlockState()
                .setValue(ElectricWorkshopBlock.FACING, Direction.NORTH)
                .setValue(ElectricWorkshopBlock.RECIPE, iron ? 2 : 3));
        bath(test);
        test.startSequence()
                .thenExecuteAfter(60, () -> {
                    test.assertContainerContainsSingle(MACHINE.south(), raw);
                    test.assertValueEqual(top.countItem(flux), 1, "副产空间只够两粒时不扣助剂");
                    test.assertValueEqual(residue.countItem(nugget), 62, "不交割部分副产");
                    test.assertContainerEmpty(MACHINE.north());
                    test.assertContainerContainsSingle(GENERATOR.above(), Items.COAL);
                    test.assertContainerContainsSingle(GENERATOR.west(), Items.WATER_BUCKET);
                    test.assertBlockProperty(GENERATOR, SteamGeneratorBlock.CHARGE, 0);
                    residue.setItem(0, new ItemStack(nugget, 61));
                })
                .thenExecuteAfter(60, () -> {
                    test.assertContainerEmpty(MACHINE.south());
                    test.assertContainerContainsSingle(MACHINE.above(), mold);
                    test.assertContainerContainsSingle(MACHINE.north(), ingot);
                    test.assertValueEqual(top.countItem(flux), 0, "实交时确实扣一份助剂");
                    test.assertValueEqual(residue.countItem(nugget), 64, "一剂增加产量至三粒");
                    test.assertValueEqual(residue.countItem(Items.STONE), 26 * 64, "副产口不覆盖无关库存");
                    test.assertContainerEmpty(GENERATOR.above());
                    test.assertContainerContainsSingle(GENERATOR.west(), Items.BUCKET);
                    test.assertBlockProperty(GENERATOR, SteamGeneratorBlock.CHARGE, 7);
                    input.setItem(0, new ItemStack(raw));
                    residue.clearContent();
                })
                .thenExecuteAfter(60, () -> {
                    test.assertContainerEmpty(MACHINE.south());
                    test.assertContainerContainsSingle(MACHINE.above(), mold);
                    test.assertContainerContainsSingle(MACHINE.east(), nugget);
                    test.assertValueEqual(output.countItem(ingot), 2, "助剂用尽时下一批仍出一锭");
                    test.assertBlockProperty(GENERATOR, SteamGeneratorBlock.CHARGE, 6);
                })
                .thenSucceed();
    }
}
