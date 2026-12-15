package io.github.tki_sor.veilmatics.gametest;

import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.MoonInfuserBlock;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// 在 6×4×6 空结构内验证露天集能与室内灌注。
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class MoonGameTests {
    private static final Identifier TEST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "moon_infusion");
    private static final Identifier CHARGE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "moon_cell_charge");
    private static final Identifier LINE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "moon_cell_line");
    private static final Identifier PORTS = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "moon_cell_ports");
    private static final Identifier TEMPLATE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "press_test");

    private MoonGameTests() {}

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            registry.register(TEST, MoonGameTests::moonInfusion);
            registry.register(CHARGE, MoonGameTests::moonCellCharge);
            registry.register(LINE, MoonGameTests::moonCellLine);
            registry.register(PORTS, MoonGameTests::moonCellPorts);
        });
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var environment = event.registerEnvironment(TEST);
        for (var id : new Identifier[]{TEST, CHARGE, LINE, PORTS}) {
            var data = new TestData<>(environment, Level.OVERWORLD, TEMPLATE, id.equals(LINE) ? 1200 : 600,
                    5, true, Rotation.NONE, false, 1, 1, true, 0);
            event.registerTest(id, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, id), data));
        }
    }

    private static BarrelBlockEntity barrel(GameTestHelper test, BlockPos pos) {
        test.setBlock(pos, Blocks.BARREL);
        return test.getBlockEntity(pos, BarrelBlockEntity.class);
    }

    private static void fill(BarrelBlockEntity barrel) {
        for (int i = 0; i < barrel.getContainerSize(); i++) {
            barrel.setItem(i, new ItemStack(Items.STONE, 64));
        }
    }

    private static void moonInfusion(GameTestHelper test) {
        BlockPos pos = new BlockPos(2, 1, 2);
        test.setBlock(pos.above(), Blocks.STONE);
        var input = barrel(test, pos.south());
        var output = barrel(test, pos.north());
        var plate = ContentRegistry.IRON_PLATE.get();
        var steel = ContentRegistry.MOON_STEEL.get();
        input.setItem(0, new ItemStack(plate, 3));
        fill(output);
        test.setBlock(pos, ContentRegistry.MOON_INFUSER.get().defaultBlockState()
                .setValue(MoonInfuserBlock.CHARGE, 2));
        test.startSequence()
                .thenWaitUntil(() -> test.assertBlockProperty(pos, MoonInfuserBlock.PROGRESS, 4))
                .thenExecuteAfter(25, () -> {
                    test.assertValueEqual(input.countItem(plate), 2, "堵塞不再进料");
                    test.assertBlockProperty(pos, MoonInfuserBlock.CHARGE, 1);
                    test.assertValueEqual(output.countItem(Items.STONE), 64 * output.getContainerSize(), "不能覆盖库存");
                    output.clearContent();
                })
                .thenWaitUntil(() -> test.assertValueEqual(output.countItem(steel), 2, "应连续交付两块魔钢"))
                .thenExecuteAfter(60, () -> {
                    test.assertBlockProperty(pos, MoonInfuserBlock.CHARGE, 0);
                    test.assertBlockProperty(pos, MoonInfuserBlock.PROGRESS, 0);
                    test.assertValueEqual(input.countItem(plate), 1, "缺能不进料");
                    test.assertValueEqual(output.countItem(steel), 2, "不重复交付");
                })
                .thenSucceed();
    }

    private static void moonCellCharge(GameTestHelper test) {
        BlockPos pos = new BlockPos(2, 1, 2);
        var input = barrel(test, pos.south());
        var output = barrel(test, pos.north());
        var cell = ContentRegistry.MOON_CELL.get();
        var charged = ContentRegistry.CHARGED_MOON_CELL.get();
        var plate = ContentRegistry.IRON_PLATE.get();
        input.setItem(0, new ItemStack(cell, 2));
        fill(output);
        test.setBlock(pos, ContentRegistry.MOON_INFUSER.get());
        long saved = test.getLevel().getOverworldClockTime();
        try {
            test.setTime(12999);
            test.tickBlock(pos);
            test.setTime(23000);
            test.tickBlock(pos);
            test.assertBlockProperty(pos, MoonInfuserBlock.CHARGE, 0);
            test.setTime(13000);
            test.setBlock(pos.above(), Blocks.STONE);
            test.tickBlock(pos);
            test.assertBlockProperty(pos, MoonInfuserBlock.CHARGE, 0);
            test.setBlock(pos.above(), Blocks.AIR);
            test.setBlock(pos.above(2), Blocks.STONE);
            test.tickBlock(pos);
            test.assertBlockProperty(pos, MoonInfuserBlock.CHARGE, 0);
            test.setBlock(pos.above(2), Blocks.TINTED_GLASS);
            test.tickBlock(pos);
            test.assertBlockProperty(pos, MoonInfuserBlock.CHARGE, 0);
            test.setBlock(pos.above(2), Blocks.GLASS);
            test.tickBlock(pos);
            test.assertBlockProperty(pos, MoonInfuserBlock.CHARGE, 1);
            test.setBlock(pos.above(2), Blocks.AIR);
            for (int i = 1; i < 7; i++) test.tickBlock(pos);
            test.assertBlockProperty(pos, MoonInfuserBlock.CHARGE, 7);
            test.assertValueEqual(input.countItem(cell), 2, "储能不足时不取空匣");
            test.tickBlock(pos);
            test.tickBlock(pos);
            test.assertBlockProperty(pos, MoonInfuserBlock.CHARGE, 8);
            test.assertValueEqual(input.countItem(cell), 2, "满箱不吞匣");
            test.assertValueEqual(output.countItem(Items.STONE), 64 * output.getContainerSize(), "满箱不覆盖");
            output.clearContent();
            test.setTime(6000);
            test.tickBlock(pos);
            test.assertBlockProperty(pos, MoonInfuserBlock.CHARGE, 0);
            test.assertValueEqual(input.countItem(cell), 1, "一次只充一枚");
            test.assertValueEqual(output.countItem(charged), 1, "白天可封存昨夜储能");
            test.setTime(22999);
            for (int i = 0; i < 7; i++) test.tickBlock(pos);
            input.setItem(1, new ItemStack(plate));
            test.tickBlock(pos);
            test.assertBlockProperty(pos, MoonInfuserBlock.PROGRESS, 1);
            test.assertBlockProperty(pos, MoonInfuserBlock.CHARGE, 7);
            test.assertValueEqual(input.countItem(plate), 0, "后箱铁板优先");
            test.assertValueEqual(input.countItem(cell), 1, "不同时取两种原料");
        } finally {
            test.setTime(saved);
        }
        test.succeed();
    }

    /// 两台朝东，露天机的出料桶就是室内机的左侧供能桶。
    private static void moonCellLine(GameTestHelper test) {
        BlockPos charger = new BlockPos(2, 1, 2);
        BlockPos pos = new BlockPos(3, 1, 3);
        BlockState east = ContentRegistry.MOON_INFUSER.get().defaultBlockState()
                .setValue(MoonInfuserBlock.FACING, Direction.EAST);
        var feed = barrel(test, charger.west());
        var supply = barrel(test, pos.north());
        var input = barrel(test, pos.west());
        var output = barrel(test, pos.east());
        var returns = barrel(test, pos.south());
        var cell = ContentRegistry.MOON_CELL.get();
        var charged = ContentRegistry.CHARGED_MOON_CELL.get();
        var plate = ContentRegistry.IRON_PLATE.get();
        var steel = ContentRegistry.MOON_STEEL.get();
        feed.setItem(0, new ItemStack(cell, 2));
        test.setBlock(charger, east);
        long saved = test.getLevel().getOverworldClockTime();
        try {
            test.setTime(18000);
            for (int i = 0; i < 16; i++) test.tickBlock(charger);
        } finally {
            test.setTime(saved);
        }
        test.assertValueEqual(feed.countItem(cell), 0, "两枚空匣均已充能");
        test.assertValueEqual(supply.countItem(charged), 2, "左侧供能桶收到两枚满匣");
        test.setBlock(pos.above(), Blocks.STONE);
        test.setBlock(pos, east);
        test.startSequence()
                .thenExecuteAfter(25, () -> {
                    test.assertValueEqual(supply.countItem(charged), 2, "缺铁板不放电");
                    fill(returns);
                    input.setItem(0, new ItemStack(plate, 17));
                })
                .thenExecuteAfter(25, () -> {
                    test.assertValueEqual(supply.countItem(charged), 2, "回收箱满不放电");
                    test.assertValueEqual(input.countItem(plate), 17, "回收箱满不取板");
                    test.assertBlockProperty(pos, MoonInfuserBlock.CHARGE, 0);
                    returns.clearContent();
                    fill(output);
                })
                .thenExecuteAfter(25, () -> {
                    test.assertValueEqual(supply.countItem(charged), 2, "成品箱满不拆匣");
                    test.assertValueEqual(returns.countItem(cell), 0, "成品箱满不返空匣");
                    output.clearContent();
                })
                .thenWaitUntil(() -> test.assertBlockProperty(pos, MoonInfuserBlock.PROGRESS, 2))
                .thenExecute(() -> {
                    var tag = NbtUtils.writeBlockState(test.getBlockState(pos));
                    test.setBlock(pos, Blocks.AIR);
                    test.setBlock(pos, NbtUtils.readBlockState(BuiltInRegistries.BLOCK, tag));
                    test.assertBlockProperty(pos, MoonInfuserBlock.FACING, Direction.EAST);
                    test.assertBlockProperty(pos, MoonInfuserBlock.PROGRESS, 2);
                    test.assertBlockProperty(pos, MoonInfuserBlock.CHARGE, 7);
                })
                .thenWaitUntil(() -> test.assertValueEqual(output.countItem(steel), 8, "第一匣交付八块"))
                .thenExecute(() -> {
                    test.assertValueEqual(supply.countItem(charged), 1, "首匣耗尽前不取下一匣");
                    test.assertValueEqual(returns.countItem(cell), 1, "首匣只返一次");
                })
                .thenWaitUntil(() -> test.assertValueEqual(output.countItem(steel), 16, "两匣交付十六块"))
                .thenExecuteAfter(60, () -> {
                    test.assertBlockProperty(pos, MoonInfuserBlock.CHARGE, 0);
                    test.assertBlockProperty(pos, MoonInfuserBlock.PROGRESS, 0);
                    test.assertValueEqual(input.countItem(plate), 1, "第十七块留在后箱");
                    test.assertValueEqual(output.countItem(steel), 16, "无余能不重复出料");
                    test.assertValueEqual(supply.countItem(charged), 0, "两匣均耗尽");
                    test.assertValueEqual(returns.countItem(cell), 2, "两枚空匣全部回收");
                })
                .thenSucceed();
    }

    private static Component idleAutoStatus(String phase, Object... args) {
        String prefix = "status.veilmatics.moon.";
        return Component.translatable(prefix + "status", 0, 0,
                Component.translatable(prefix + "role.auto").append(" · ")
                        .append(Component.translatable(prefix + phase, args)));
    }

    private static void moonCellPorts(GameTestHelper test) {
        BlockPos pos = new BlockPos(2, 1, 2);
        var input = barrel(test, pos.north());
        var supply = barrel(test, pos.east());
        var returns = barrel(test, pos.west());
        var cell = ContentRegistry.MOON_CELL.get();
        var charged = ContentRegistry.CHARGED_MOON_CELL.get();
        var plate = ContentRegistry.IRON_PLATE.get();
        var named = new ItemStack(plate);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("sample"));
        input.setItem(0, new ItemStack(charged));
        input.setItem(1, named);
        supply.setItem(0, new ItemStack(charged, 2));
        returns.setLootTable(BuiltInLootTables.SPAWN_BONUS_CHEST);
        test.setBlock(pos, ContentRegistry.MOON_INFUSER.get().defaultBlockState()
                .setValue(MoonInfuserBlock.FACING, Direction.SOUTH));
        var reader = new Player(test.getLevel(), new GameProfile(UUID.randomUUID(), "CellReader")) {
            Component overlay;
            @Override public GameType gameMode() { return GameType.SURVIVAL; }
            @Override public void sendOverlayMessage(Component message) { overlay = message; }
        };
        long saved = test.getLevel().getOverworldClockTime();
        try {
            test.setTime(6000);
            test.tickBlock(pos);
            test.useBlock(pos, reader);
            test.assertValueEqual(reader.overlay, idleAutoStatus("missing"), "后箱满匣和改名铁板不是原料");
            input.setItem(2, new ItemStack(plate));
            test.tickBlock(pos);
            test.useBlock(pos, reader);
            var east = Component.translatable("hud.veilmatics.east");
            var west = Component.translatable("hud.veilmatics.west");
            test.assertValueEqual(reader.overlay, idleAutoStatus("cell_return", east, west), "朝南机器从东供能、西返空");
            test.assertValueEqual(returns.getLootTable(), BuiltInLootTables.SPAWN_BONUS_CHEST, "预览不展开战利品");
            returns.setLootTable(null);
            test.tickBlock(pos);
            test.useBlock(pos, reader);
            test.assertValueEqual(reader.overlay, idleAutoStatus("outlet"), "缺成品箱暂停放电");
            var output = barrel(test, pos.south());
            reader.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(charged));
            test.useBlock(pos, reader);
            test.assertValueEqual(reader.overlay, idleAutoStatus("cell_power", east, west), "持匣检查接线");
            test.assertValueEqual(reader.getMainHandItem().getCount(), 1, "查看状态不抽取手持匣");
            test.assertValueEqual(supply.countItem(charged), 2, "阻塞和查看不消耗满匣");
            test.assertValueEqual(returns.countItem(cell), 0, "阻塞和查看不产生空匣");
            for (int i = 0; i < 7; i++) test.tickBlock(pos);
            test.assertValueEqual(output.countItem(ContentRegistry.MOON_STEEL.get()), 1, "只处理无附加组件的铁板");
            test.assertValueEqual(input.countItem(charged), 1, "后箱满匣保留");
            test.assertTrue(ItemStack.isSameItemSameComponents(input.getItem(1), named), "改名铁板保留");
            test.assertValueEqual(supply.countItem(charged), 1, "一次仅用一枚");
            test.assertValueEqual(returns.countItem(cell), 1, "一次只返一枚");
            test.assertBlockProperty(pos, MoonInfuserBlock.CHARGE, 7);
            test.assertBlockProperty(pos, MoonInfuserBlock.PROGRESS, 0);
        } finally {
            test.setTime(saved);
        }
        test.succeed();
    }
}
