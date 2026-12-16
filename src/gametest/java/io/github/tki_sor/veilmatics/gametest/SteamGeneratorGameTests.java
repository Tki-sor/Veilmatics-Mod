package io.github.tki_sor.veilmatics.gametest;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.ETCHED_CRYSTAL;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.POWER_CABLE;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.STEAM_GENERATOR;
import static io.github.tki_sor.veilmatics.server.SteamGeneratorBlock.CHARGE;
import static io.github.tki_sor.veilmatics.server.SteamGeneratorBlock.FACING;

import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.PowerCableBlock;
import io.github.tki_sor.veilmatics.server.SteamGeneratorBlock;
import java.util.List;
import java.util.UUID;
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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ComparatorBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class SteamGeneratorGameTests {
    private static final Identifier BATCH = id("steam_generator_batch");
    private static final Identifier INPUTS = id("steam_generator_inputs");
    private static final Identifier SHARED = id("steam_generator_shared");
    private static final Identifier RECYCLE = id("steam_generator_recycling");
    private static final Identifier RESTORE = id("steam_generator_restore");
    private static final BlockPos POS = new BlockPos(2, 1, 3);
    private static final BlockPos COOLED = POS.above();

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, path);
    }

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            registry.register(BATCH, SteamGeneratorGameTests::batch);
            registry.register(INPUTS, SteamGeneratorGameTests::inputs);
            registry.register(SHARED, SteamGeneratorGameTests::shared);
            registry.register(RECYCLE, SteamGeneratorGameTests::recycling);
            registry.register(RESTORE, SteamGeneratorGameTests::restore);
        });
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var environment = event.registerEnvironment(BATCH);
        for (var id : List.of(BATCH, INPUTS, SHARED, RECYCLE, RESTORE)) {
            var data = new TestData<>(environment, id("press_test"), 180, 0, true);
            event.registerTest(id, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, id), data));
        }
    }

    private static BarrelBlockEntity barrel(GameTestHelper test, BlockPos pos) {
        test.setBlock(pos, Blocks.BARREL);
        return test.getBlockEntity(pos, BarrelBlockEntity.class);
    }

    private static void expect(GameTestHelper test, BlockPos pos, Direction face, boolean supplied, String reason) {
        var level = test.getLevel();
        var at = test.absolutePos(pos);
        test.assertValueEqual(SteamGeneratorBlock.canDraw(level, at, face), supplied, "预览：" + reason);
        test.assertValueEqual(SteamGeneratorBlock.draw(level, at, face), supplied, reason);
    }

    private static void batch(GameTestHelper test) {
        var water = barrel(test, POS.west());
        var fuel = barrel(test, POS.above());
        for (int i = 0; i < water.getContainerSize(); i++) water.setItem(i, new ItemStack(Items.STONE, 64));
        water.setItem(26, new ItemStack(Items.WATER_BUCKET));
        fuel.setItem(0, new ItemStack(Items.CHARCOAL));
        fuel.setItem(1, new ItemStack(Items.COAL));
        test.setBlock(POS, STEAM_GENERATOR.get().defaultBlockState().setValue(FACING, Direction.EAST));

        var sequence = test.startSequence().thenExecuteAfter(25, () -> {
            for (Direction side : Direction.values()) {
                if (side != Direction.EAST) expect(test, POS, side, false, "只有正面供电");
            }
            test.assertValueEqual(water.countItem(Items.WATER_BUCKET), 1, "空载不耗水");
            test.assertValueEqual(fuel.countItem(Items.COAL), 1, "空载不耗煤");
            expect(test, POS, Direction.EAST, true, "点火时交付第一份电");
            test.assertTrue(water.getItem(26).is(Items.BUCKET), "满箱也能在原槽收回空桶");
            test.assertValueEqual(fuel.countItem(Items.COAL), 0, "每批扣一份煤");
            test.assertValueEqual(fuel.countItem(Items.CHARCOAL), 1, "木炭留待下一批");
            test.assertBlockProperty(POS, CHARGE, 7);
            expect(test, POS, Direction.EAST, false, "同刻第二个负载不能再次取电");
        });
        for (int pulse = 2; pulse <= 8; pulse++) {
            int left = 8 - pulse;
            sequence.thenExecuteAfter(9, () -> expect(test, POS, Direction.EAST, false, "第九刻仍限流"))
                    .thenExecuteAfter(1, () -> {
                        expect(test, POS, Direction.EAST, true, "第十刻恢复供电");
                        test.assertBlockProperty(POS, CHARGE, left);
                    });
        }
        sequence.thenExecuteAfter(10, () -> {
            expect(test, POS, Direction.EAST, false, "一桶水不能供应第九份电");
            test.assertValueEqual(fuel.countItem(Items.CHARCOAL), 1, "缺水不预扣木炭");
            water.setItem(26, new ItemStack(Items.WATER_BUCKET));
            expect(test, POS, Direction.EAST, true, "补水后木炭点火");
            test.assertContainerEmpty(POS.above());
            test.assertBlockProperty(POS, CHARGE, 7);
        }).thenSucceed();
    }

    private static void inputs(GameTestHelper test) {
        var water = barrel(test, POS.south());
        var fuel = barrel(test, POS.above());
        test.setBlock(POS, STEAM_GENERATOR.get());
        expect(test, POS.south(), Direction.NORTH, false, "储物桶不是发电机");
        var sample = new ItemStack(Items.WATER_BUCKET);
        sample.set(DataComponents.CUSTOM_NAME, Component.literal("样品"));
        water.setItem(0, sample);
        fuel.setItem(0, new ItemStack(Items.COAL));
        expect(test, POS, Direction.NORTH, false, "改名水桶不能发电");
        water.setItem(1, new ItemStack(Items.WATER_BUCKET));
        fuel.setLootTable(BuiltInLootTables.SPAWN_BONUS_CHEST);
        expect(test, POS, Direction.NORTH, false, "不读取未开封的燃料桶");
        test.assertValueEqual(fuel.getLootTable(), BuiltInLootTables.SPAWN_BONUS_CHEST, "战利品仍封存");
        fuel.setLootTable(null);
        var namedCoal = new ItemStack(Items.COAL);
        namedCoal.set(DataComponents.CUSTOM_NAME, Component.literal("样煤"));
        fuel.setItem(0, namedCoal);
        var namedChip = new ItemStack(ETCHED_CRYSTAL.get());
        namedChip.set(DataComponents.CUSTOM_NAME, Component.literal("样片"));
        fuel.setItem(2, namedChip);
        expect(test, POS, Direction.NORTH, false, "改名煤不是燃料");
        fuel.setItem(1, new ItemStack(Items.COAL));
        var at = test.absolutePos(POS);
        test.assertTrue(SteamGeneratorBlock.canDraw(test.getLevel(), at, Direction.NORTH), "可供电");
        fuel.removeItem(1, 1);
        test.assertFalse(SteamGeneratorBlock.draw(test.getLevel(), at, Direction.NORTH), "预览后撤料必须重新检查");
        test.assertValueEqual(water.countItem(Items.WATER_BUCKET), 2, "预览和失败取电均不耗水");
        fuel.setItem(1, new ItemStack(Items.COAL));
        test.setBlock(POS.west(), Blocks.REDSTONE_BLOCK);
        expect(test, POS, Direction.NORTH, false, "红石暂停时不起炉");
        test.assertValueEqual(fuel.countItem(Items.COAL), 2, "暂停不耗煤");
        test.setBlock(POS.west(), Blocks.AIR);
        expect(test, POS, Direction.NORTH, true, "解除暂停后恢复供电");
        test.assertTrue(ItemStack.isSameItemSameComponents(water.getItem(0), sample), "改名水桶保留");
        test.assertTrue(ItemStack.isSameItemSameComponents(fuel.getItem(0), namedCoal), "样煤保留");
        test.assertTrue(ItemStack.isSameItemSameComponents(fuel.getItem(2), namedChip), "样片不启用回水");
        test.assertTrue(water.getItem(1).is(Items.BUCKET), "普通水桶返空");
        test.succeed();
    }

    private static void shared(GameTestHelper test) {
        var rear = POS.south();
        var chest = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
        test.setBlock(rear, chest.setValue(ChestBlock.TYPE, ChestType.LEFT));
        test.setBlock(rear.east(), chest.setValue(ChestBlock.TYPE, ChestType.RIGHT));
        var water = test.getBlockEntity(rear.east(), ChestBlockEntity.class);
        water.setItem(26, new ItemStack(Items.WATER_BUCKET));
        for (var pos : List.of(POS, POS.east())) {
            barrel(test, pos.above()).setItem(0, new ItemStack(Items.COAL));
            test.setBlock(pos, STEAM_GENERATOR.get());
        }
        test.setBlock(POS.west().below(), Blocks.STONE);
        test.setBlock(POS.west(), Blocks.COMPARATOR, Direction.EAST);
        var meter = test.getBlockEntity(POS.west(), ComparatorBlockEntity.class);
        expect(test, POS, Direction.NORTH, true, "左机可从双箱远端取水");
        expect(test, POS.east(), Direction.NORTH, false, "共享一桶水只够一台机点火");
        test.assertContainerContainsSingle(POS.east().above(), Items.COAL);
        test.assertValueEqual(water.countItem(Items.BUCKET), 1, "只返一个空桶");
        test.setBlock(POS.below(), Blocks.REDSTONE_BLOCK);

        test.startSequence().thenExecuteAfter(15, () -> {
            test.assertValueEqual(meter.getOutputSignal(), 7, "比较器读出剩余电量");
            expect(test, POS, Direction.NORTH, false, "红石也会暂停余电输出");
            var saved = NbtUtils.writeBlockState(test.getBlockState(POS));
            test.getLevel().destroyBlock(test.absolutePos(POS), true);
            var restored = NbtUtils.readBlockState(BuiltInRegistries.BLOCK, saved);
            var moved = POS.north(2);
            test.setBlock(moved, restored.rotate(test.getLevel(), test.absolutePos(moved), Rotation.CLOCKWISE_90)
                    .mirror(Mirror.FRONT_BACK));
            test.assertBlockProperty(moved, FACING, Direction.WEST);
            expect(test, moved, Direction.WEST, true, "存档恢复后无须重新点火");
            test.assertBlockProperty(moved, CHARGE, 6);
        }).thenExecuteAfter(5, () -> {
            test.assertValueEqual(meter.getOutputSignal(), 0, "拆除后清除比较器读数");
            test.assertItemEntityNotPresent(Items.COAL);
            test.assertItemEntityNotPresent(Items.WATER_BUCKET);
            test.assertItemEntityNotPresent(Items.BUCKET);
        }).thenSucceed();
    }

    private static void status(GameTestHelper test, String phase, int charge) {
        status(test, phase, phase, charge);
    }

    private static void status(GameTestHelper test, String phase, String action, int charge) {
        var reader = new Player(test.getLevel(), new GameProfile(UUID.randomUUID(), "SteamReader")) {
            Component overlay;
            @Override public GameType gameMode() { return GameType.SURVIVAL; }
            @Override public void sendOverlayMessage(Component message) { overlay = message; }
        };
        test.useBlock(COOLED, reader);
        String prefix = "status.veilmatics.steam_generator.";
        test.assertValueEqual(reader.overlay, Component.translatable(prefix + action),
                "空手右击只显示当前发电事项：" + action);
        var readout = STEAM_GENERATOR.get().readStatus(test.getLevel(), test.absolutePos(COOLED),
                test.getBlockState(COOLED));
        test.assertValueEqual(readout, Component.translatable(prefix + "summary",
                Component.translatable(prefix + phase), EngineeringUnits.energy(charge * Electrical.STORAGE_STEP_J),
                Items.COAL.getDefaultInstance().getHoverName()),
                "测电笔本机读数保留发电状态、余电与默认用煤：" + phase);
    }

    private static void pool(GameTestHelper test) {
        test.setBlock(POS.below(), Blocks.STONE);
        for (Direction side : Direction.Plane.HORIZONTAL) test.setBlock(POS.relative(side), Blocks.STONE);
    }

    private static void recycling(GameTestHelper test) {
        pool(test);
        test.setBlock(POS, Blocks.WATER);
        var water = barrel(test, COOLED.west());
        var fuel = barrel(test, COOLED.above());
        fuel.setItem(0, new ItemStack(Items.CHARCOAL));
        fuel.setItem(1, new ItemStack(Items.COAL));
        fuel.setItem(26, new ItemStack(ETCHED_CRYSTAL.get()));
        test.setBlock(COOLED, STEAM_GENERATOR.get().defaultBlockState().setValue(FACING, Direction.EAST));
        status(test, "no_water", 0);
        expect(test, COOLED, Direction.EAST, false, "机底水不能替代启动水桶");
        water.setItem(26, new ItemStack(Items.WATER_BUCKET));
        status(test, "recycling", "action_recycling", 0);
        expect(test, COOLED, Direction.NORTH, false, "回水不改变正面输出");
        test.assertValueEqual(fuel.countItem(Items.COAL), 1, "预览和侧面均不点火");

        var line = test.startSequence();
        for (int i = 0; i < 16; i++) {
            int pulse = i;
            line.thenExecuteAfter(10, () -> {
                expect(test, COOLED, Direction.EAST, true, "两炉连续供电");
                test.assertBlockProperty(COOLED, CHARGE, 7 - pulse % 8);
                test.assertValueEqual(fuel.countItem(Items.COAL), 0, "首炉耗煤");
                test.assertValueEqual(fuel.countItem(Items.CHARCOAL), pulse < 8 ? 1 : 0, "第二炉才耗木炭");
                test.assertTrue(water.getItem(26).is(Items.WATER_BUCKET), "水桶留在原槽");
            });
        }
        line.thenExecuteAfter(10, () -> {
            status(test, "no_fuel", 0);
            expect(test, COOLED, Direction.EAST, false, "回水不能代替燃料");
            test.assertContainerContainsSingle(COOLED.west(), Items.WATER_BUCKET);
            test.assertContainerContainsSingle(COOLED.above(), ETCHED_CRYSTAL.get());
            test.assertValueEqual(water.countItem(Items.BUCKET) + fuel.countItem(Items.BUCKET), 0, "回水不额外返空桶");
            test.assertBlockPresent(Blocks.WATER, POS);
            test.assertItemEntityNotPresent(Items.BUCKET);
        }).thenSucceed();
    }

    private static void restore(GameTestHelper test) {
        pool(test);
        var water = barrel(test, COOLED.south());
        var fuel = barrel(test, COOLED.above());
        var shelf = barrel(test, COOLED.south(2));
        water.setItem(0, new ItemStack(Items.WATER_BUCKET));
        fuel.setItem(0, new ItemStack(Items.COAL, 2));
        fuel.setItem(1, new ItemStack(ETCHED_CRYSTAL.get()));
        test.setBlock(COOLED, STEAM_GENERATOR.get());
        test.setBlock(COOLED.east(), Blocks.COMPARATOR, Direction.WEST);
        var meter = test.getBlockEntity(COOLED.east(), ComparatorBlockEntity.class);
        test.setBlock(COOLED.north(), POWER_CABLE.get());
        var load = test.absolutePos(COOLED.north(2));
        var level = test.getLevel();
        for (var side : List.of(Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.WEST))
            test.setBlock(POS.west().relative(side), Blocks.STONE);
        test.setBlock(POS.west(), Blocks.WATER);
        status(test, "no_cooling", 0);
        expect(test, COOLED, Direction.NORTH, false, "侧水不算冷却，不能暗中改用耗水模式");
        var line = test.startSequence().thenExecuteAfter(12, () -> {
            var fluid = level.getFluidState(test.absolutePos(POS));
            test.assertTrue(fluid.getType() == Fluids.WATER && !fluid.isSource(), "水槽自然流到机底");
            test.assertTrue(PowerCableBlock.draw(level, load), "流水回水后首批供电");
            test.setBlock(POS, Blocks.STONE);
        }).thenExecuteAfter(12, () -> {
            status(test, "no_cooling", 7);
            test.assertValueEqual(meter.getOutputSignal(), 7, "断水时比较器仍显示保留量");
            expect(test, COOLED, Direction.NORTH, false, "断冷却保留余电");
            test.setBlock(POS, Blocks.AIR);
        }).thenExecuteAfter(12, () -> {
            test.assertTrue(PowerCableBlock.canDraw(level, load), "恢复流水后能预览余电");
            shelf.setItem(0, water.removeItem(0, 1));
            status(test, "no_water", 7);
            test.assertFalse(PowerCableBlock.draw(level, load), "预览后取走循环水时保留余电");
            water.setItem(0, shelf.removeItem(0, 1));
            status(test, "recycling", "action_recycling", 7);
            test.setBlock(COOLED.north(), Blocks.AIR);
            test.assertFalse(PowerCableBlock.draw(level, load), "断缆不扣电");
            test.setBlock(COOLED.north(), POWER_CABLE.get());
            test.assertTrue(PowerCableBlock.draw(level, load), "重接后取用余电");
            test.assertBlockProperty(COOLED, CHARGE, 6);
            test.assertValueEqual(fuel.countItem(Items.COAL), 1, "恢复不扣第二份煤");
            shelf.setItem(0, water.removeItem(0, 1));
            shelf.setItem(1, fuel.removeItem(1, 1));
            test.setBlock(COOLED.south(), Blocks.AIR);
            test.setBlock(POS, Blocks.STONE);
        });
        for (int n = 0; n < 6; n++)
            line.thenExecuteAfter(10, () -> expect(test, COOLED, Direction.NORTH, true, "拆晶片后无水也能用完余电"));
        line.thenExecuteAfter(10, () -> {
            status(test, "no_water", 0);
            barrel(test, COOLED.south()).setItem(0, shelf.removeItem(0, 1));
            status(test, "ready", "action_ready", 0);
            expect(test, COOLED, Direction.NORTH, true, "普通模式下一炉恢复耗水");
            test.assertContainerContainsSingle(COOLED.south(), Items.BUCKET);
            test.assertContainerContainsSingle(COOLED.south(2), ETCHED_CRYSTAL.get());
            test.assertContainerEmpty(COOLED.above());
        }).thenSucceed();
    }
}
