package io.github.tki_sor.veilmatics.gametest;

import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.TransportBlockEntity;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class SplitterGameTests {
    private static final Identifier SLUICE = id("splitter_sluice");
    private static final Identifier BLOCKED = id("splitter_blocked");
    private static final Identifier INDEX = id("splitter_indexed");
    private static final Identifier LOAD = id("splitter_load");
    private static final BlockPos POS = new BlockPos(6, 0, 5);

    private SplitterGameTests() {}

    private static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, name);
    }

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            registry.register(SLUICE, SplitterGameTests::sluice);
            registry.register(BLOCKED, SplitterGameTests::blocked);
            registry.register(LOAD, SplitterGameTests::load);
            registry.register(INDEX, SplitterGameTests::indexed);
        });
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var environment = event.registerEnvironment(SLUICE);
        for (Identifier id : List.of(SLUICE, BLOCKED, LOAD, INDEX)) {
            var data = new TestData<>(environment, id("workshop_test"), id.equals(SLUICE) ? 3500 : 400, 0, true);
            event.registerTest(id, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, id), data));
        }
    }

    private record Line(BarrelBlockEntity input, BarrelBlockEntity front, BarrelBlockEntity left, BarrelBlockEntity right) {}

    private static BarrelBlockEntity barrel(GameTestHelper test, BlockPos pos) {
        test.setBlock(pos, Blocks.BARREL);
        return test.getBlockEntity(pos, BarrelBlockEntity.class);
    }

    private static Line line(GameTestHelper test) {
        test.setBlock(POS, ContentRegistry.SPLITTER.get().defaultBlockState().setValue(TransportBlock.FACING, Direction.EAST));
        return new Line(barrel(test, POS.west()), barrel(test, POS.east()), barrel(test, POS.north()), barrel(test, POS.south()));
    }

    private static Component use(GameTestHelper test, boolean crouch, ItemStack sample) {
        var player = new FakePlayer(test.getLevel(), new GameProfile(UUID.randomUUID(), "splitter-test")) {
            Component message;
            @Override public void sendOverlayMessage(Component message) { this.message = message; }
        };
        var pos = test.absolutePos(POS);
        player.setPos(Vec3.atBottomCenterOf(pos.south(2)));
        player.setShiftKeyDown(crouch);
        player.setItemInHand(InteractionHand.OFF_HAND, sample.copy());
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        var result = player.gameMode.useItemOn(player, test.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        test.assertTrue(result.consumesAction(), "空主手可与分流器交互");
        test.assertTrue(ItemStack.matches(player.getOffhandItem(), sample), "副手样品不消耗、不改名");
        return player.message;
    }

    private static CompoundTag save(GameTestHelper test) {
        return test.getBlockEntity(POS, TransportBlockEntity.class).saveWithFullMetadata(test.getLevel().registryAccess());
    }

    private static void restore(GameTestHelper test, CompoundTag tag) {
        var node = BlockEntity.loadStatic(test.absolutePos(POS), test.getBlockState(POS), tag, test.getLevel().registryAccess());
        test.getLevel().setBlockEntity(node);
    }

    private static void sluice(GameTestHelper test) {
        var line = line(test);
        use(test, true, new ItemStack(Items.COPPER_NUGGET));
        var sluice = POS.west().above();
        test.setBlock(sluice, ContentRegistry.SLUICE.get());
        test.setBlock(sluice.north(3), Blocks.STONE);
        for (int i = 1; i <= 2; i++) {
            var channel = sluice.north(i);
            test.setBlock(channel.below(), Blocks.STONE);
            test.setBlock(channel.east(), Blocks.STONE);
            test.setBlock(channel.west(), Blocks.STONE);
        }
        test.setBlock(sluice.north(2), Blocks.WATER);
        test.startSequence()
                .thenWaitUntil(() -> test.assertValueEqual(line.front.countItem(Items.COPPER_NUGGET), 2, "两轮铜粒直行"))
                .thenExecute(() -> {
                    test.assertValueEqual(line.front.countItem(Items.IRON_NUGGET), 0, "铁粒不混入铜线");
                    for (var side : List.of(line.left, line.right)) {
                        test.assertValueEqual(side.countItem(Items.IRON_NUGGET), 3, "两侧均分铁粒");
                        test.assertValueEqual(side.countItem(Items.COPPER_NUGGET), 0, "铜粒不走侧线");
                    }
                })
                .thenSucceed();
    }

    private static void fill(BarrelBlockEntity box) {
        for (int i = 0; i < box.getContainerSize(); i++) box.setItem(i, new ItemStack(Items.STONE, 64));
    }

    private static void blocked(GameTestHelper test) {
        var line = line(test);
        var sample = new ItemStack(Items.COPPER_NUGGET, 3);
        sample.set(DataComponents.CUSTOM_NAME, Component.literal("样品"));
        use(test, true, sample);
        use(test, false, new ItemStack(Items.IRON_NUGGET));
        test.assertValueEqual(save(test).getStringOr("filter", ""), "minecraft:copper_nugget", "查看不改样品，只存物品 ID");
        var cargo = new ItemStack(Items.COPPER_NUGGET);
        cargo.set(DataComponents.CUSTOM_NAME, Component.literal("批次甲"));
        for (int i = 0; i < 6; i++) line.input.setItem(i, new ItemStack(i % 2 == 0 ? Items.COPPER_NUGGET : Items.IRON_NUGGET));
        line.input.setItem(0, cargo.copy());
        fill(line.front);
        var name = Items.COPPER_NUGGET.getDefaultInstance().getHoverName();
        var rule = Component.translatable("status.veilmatics.splitter.filtered", name);
        test.startSequence()
                .thenWaitUntil(() -> test.assertBlockProperty(POS, TransportBlock.OCCUPIED, true))
                .thenExecute(() -> test.assertValueEqual(use(test, false, ItemStack.EMPTY), rule, "运送中只显示筛选条件"))
                .thenExecuteAfter(24, () -> {
                    test.assertTrue(line.left.isEmpty() && line.right.isEmpty(), "正面堵塞不绕行");
                    test.assertValueEqual(test.getBlockEntity(POS, TransportBlockEntity.class).splitGuide(),
                            TransportBlockEntity.SplitGuide.FRONT, "正面挡爪对应筛中货物");
                    test.assertTrue(ItemStack.matches(test.getBlockEntity(POS, TransportBlockEntity.class).cargo(), cargo), "保留原货");
                    test.assertValueEqual(use(test, false, ItemStack.EMPTY),
                            Component.translatable("status.veilmatics.splitter.wait_front", name), "铜粒等正面出口");
                    test.assertValueEqual(use(test, true, sample), rule, "设置时仍确认规则");
                    restore(test, save(test));
                    line.front.clearContent();
                    fill(line.left);
                    fill(line.right);
                })
                .thenExecuteAfter(48, () -> {
                    test.assertTrue(ItemStack.matches(line.front.getItem(0), cargo), "按类型筛选但保留货物名称");
                    test.assertValueEqual(line.front.countItem(Items.IRON_NUGGET), 0, "侧面堵塞不直行");
                    test.assertValueEqual(test.getBlockEntity(POS, TransportBlockEntity.class).splitGuide(),
                            TransportBlockEntity.SplitGuide.SIDES, "侧面挡爪不误报正面");
                    test.assertBlockProperty(POS, TransportBlock.OCCUPIED, true);
                    test.assertValueEqual(use(test, false, ItemStack.EMPTY),
                            Component.translatable("status.veilmatics.splitter.wait_side", name), "铁粒等侧面，仍显示铜粒筛样");
                    line.left.clearContent();
                    line.right.clearContent();
                })
                .thenWaitUntil(() -> test.assertTrue(line.input.isEmpty() && !test.getBlockState(POS).getValue(TransportBlock.OCCUPIED), "整线排空"))
                .thenExecute(() -> {
                    test.assertValueEqual(line.front.countItem(Items.COPPER_NUGGET), 3, "三批铜粒");
                    test.assertValueEqual(line.left.countItem(Items.IRON_NUGGET), 2, "直行不重置侧线轮次");
                    test.assertValueEqual(line.right.countItem(Items.IRON_NUGGET), 1, "右线有货");
                })
                .thenSucceed();
    }

    private static void notch(GameTestHelper test) {
        var player = new FakePlayer(test.getLevel(), new GameProfile(UUID.randomUUID(), "split-index"));
        var pos = test.absolutePos(POS);
        player.setPos(Vec3.atBottomCenterOf(pos.south(2)));
        var bearing = ContentRegistry.PRECISION_BEARING.get().getDefaultInstance();
        player.setItemInHand(InteractionHand.MAIN_HAND, bearing);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        var result = player.gameMode.useItemOn(player, test.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        test.assertTrue(result.consumesAction(), "用精密轴承选择出口");
        test.assertTrue(player.getMainHandItem().is(ContentRegistry.PRECISION_BEARING.get()), "设定出口不消耗轴承");
    }

    private static void indexed(GameTestHelper test) {
        var line = line(test);
        notch(test);
        test.assertValueEqual(save(test).getIntOr("indexed_exits", 0), 5, "第一次对准前方与右侧");
        fill(line.right);
        line.input.setItem(0, new ItemStack(Items.SAND, 8));
        test.startSequence()
                .thenExecuteAfter(56, () -> {
                    test.assertValueEqual(line.front.countItem(Items.SAND), 1, "右侧已满，不能跳过这一份");
                    test.assertValueEqual(line.left.countItem(Items.SAND), 0, "不会借用预留的第三个出口");
                    var node = test.getBlockEntity(POS, TransportBlockEntity.class);
                    test.assertValueEqual(node.splitGuide(), TransportBlockEntity.SplitGuide.RIGHT, "预告唯一待交接的方向");
                    restore(test, save(test));
                    test.setBlock(POS.above(), Blocks.REDSTONE_BLOCK);
                })
                .thenExecuteAfter(24, () -> {
                    test.assertValueEqual(line.front.countItem(Items.SAND), 1, "重载或红石信号均不得破坏等分");
                    line.right.clearContent();
                    test.setBlock(POS.above(), Blocks.AIR);
                })
                .thenExecuteAfter(154, () -> {
                    test.assertValueEqual(line.front.countItem(Items.SAND), 4, "前方四份");
                    test.assertValueEqual(line.right.countItem(Items.SAND), 4, "右侧四份");
                    test.assertValueEqual(line.left.countItem(Items.SAND), 0, "空侧不占配额");
                    notch(test);
                    notch(test);
                    notch(test);
                    test.assertValueEqual(save(test).getIntOr("indexed_exits", 0), 7, "三路各一份");
                    line.input.setItem(0, new ItemStack(Items.CALCITE, 6));
                })
                .thenExecuteAfter(135, () -> {
                    for (var box : List.of(line.front, line.left, line.right))
                        test.assertValueEqual(box.countItem(Items.CALCITE), 2, "三路均分");
                    use(test, true, ItemStack.EMPTY);
                    test.assertTrue(!save(test).contains("indexed_exits"), "空手清除等分");
                })
                .thenSucceed();
    }

    private static void load(GameTestHelper test) {
        var line = line(test);
        var legacy = save(test);
        test.assertTrue(!legacy.contains("filter"), "旧档无筛选字段");
        var unknown = legacy.copy();
        unknown.putString("filter", "missing:removed_item");
        restore(test, unknown);
        line.input.setItem(0, new ItemStack(Items.IRON_NUGGET, 3));
        test.startSequence()
                .thenExecuteAfter(32, () -> {
                    test.assertValueEqual(line.input.countItem(Items.IRON_NUGGET), 3, "物品已移除时暂停取货");
                    unknown.putString("filter", "not an id");
                    restore(test, unknown);
                })
                .thenExecuteAfter(32, () -> {
                    test.assertValueEqual(line.input.countItem(Items.IRON_NUGGET), 3, "无效样品不能误投");
                    test.assertValueEqual(use(test, false, ItemStack.EMPTY),
                            Component.translatable("status.veilmatics.splitter.invalid"), "先提示失效样品");
                    test.assertValueEqual(use(test, true, ItemStack.EMPTY),
                            Component.translatable("status.veilmatics.splitter.round_robin"), "双手空恢复轮转提示");
                    test.assertTrue(!save(test).contains("filter"), "双手空清除筛选");
                    restore(test, legacy);
                })
                .thenExecuteAfter(64, () -> {
                    for (var box : List.of(line.front, line.left, line.right)) {
                        test.assertValueEqual(box.countItem(Items.IRON_NUGGET), 1, "旧档三路轮转");
                    }
                })
                .thenSucceed();
    }
}
