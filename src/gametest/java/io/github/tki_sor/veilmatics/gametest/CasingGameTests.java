package io.github.tki_sor.veilmatics.gametest;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.PowerProbeItem;
import io.github.tki_sor.veilmatics.server.StockSensorBlock;
import io.github.tki_sor.veilmatics.server.WorkLampBlock;
import io.github.tki_sor.veilmatics.server.WorksCrateBlock;
import java.util.List;
import java.util.OptionalInt;
import java.util.UUID;
import net.minecraft.advancements.predicates.ItemPredicate;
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
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.LockCode;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Round-trip the actual inventory action and open the vanilla container on
/// the test server. A visually similar storage block is not a compatibility test.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class CasingGameTests {
    private static final Identifier SWITCH = id("casing_switch");
    private static final Identifier CRATE = id("casing_crate");
    private static final Identifier REFIT = id("casing_refit");
    private static final Identifier LABEL = id("casing_lock_and_label");
    private static final Identifier LIGHT = id("casing_light");
    private static final Identifier SHORTAGE = id("casing_shortage_beacon");
    private static final BlockPos SITE = new BlockPos(4, 2, 4);

    private CasingGameTests() {}

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, path);
    }

    @SubscribeEvent public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            registry.register(SWITCH, CasingGameTests::switchStack);
            registry.register(CRATE, CasingGameTests::crate);
            registry.register(REFIT, CasingGameTests::refit);
            registry.register(LABEL, CasingGameTests::lockAndLabel);
            registry.register(LIGHT, CasingGameTests::light);
            registry.register(SHORTAGE, CasingGameTests::shortageBeacon);
        });
    }

    @SubscribeEvent public static void registerTests(RegisterGameTestsEvent event) {
        var environment = event.registerEnvironment(SWITCH);
        var data = new TestData<>(environment, id("workshop_test"), 120, 0, true);
        for (var test : List.of(SWITCH, CRATE, REFIT, LABEL, LIGHT, SHORTAGE)) {
            event.registerTest(test, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, test), data));
        }
    }

    private record Pair(Item plain, Item fitted) {}

    private static void switchStack(GameTestHelper t) {
        var player = new FakePlayer(t.getLevel(), new GameProfile(UUID.randomUUID(), "case-fit"));
        var inventory = player.getInventory();
        var menu = player.inventoryMenu;
        var tool = new ItemStack(POWER_PROBE.get());
        menu.setCarried(tool);
        for (var pair : List.of(new Pair(Items.BARREL, WORKS_CRATE_ITEM.get()),
                                new Pair(WORK_LAMP_ITEM.get(), INSET_LAMP_ITEM.get()),
                                new Pair(GUARD_RAIL_ITEM.get(), PIPE_STAND_ITEM.get()))) {
            for (int index : new int[]{0, 8, 9, 35}) {
                int slot = menu.findSlot(inventory, index).orElseThrow();
                for (int count : new int[]{1, 31, 64}) {
                    var original = new ItemStack(pair.plain, count);
                    inventory.setItem(index, original.copy());
                    // This is the container protocol's secondary pickup (1),
                    // independent of the platform's raw mouse button codes.
                    menu.clicked(slot, 1, ContainerInput.PICKUP, player);
                    t.assertTrue(ItemStack.matches(new ItemStack(pair.fitted, count), inventory.getItem(index)),
                            "整叠换壳，不拆份、不赠料");
                    menu.clicked(slot, 1, ContainerInput.PICKUP, player);
                    t.assertTrue(ItemStack.matches(original, inventory.getItem(index)), "原位一比一还原");
                    t.assertTrue(ItemStack.matches(menu.getCarried(), tool), "测电笔留在光标");
                }
            }
            var special = new ItemStack(pair.fitted);
            special.set(DataComponents.CUSTOM_NAME, Component.literal("单独保管"));
            t.assertTrue(PowerProbeItem.alternateCasing(special) == null, "带数据的物品不得重建成空壳");
        }
        var sample = new ItemStack(Items.BARREL, 4);
        var input = menu.getSlot(InventoryMenu.CRAFT_SLOT_START);
        input.set(sample.copy());
        t.assertFalse(POWER_PROBE.get().overrideStackedOnOther(tool, input, ClickAction.SECONDARY, player), "不改工作格");
        t.assertTrue(ItemStack.matches(input.getItem(), sample), "不挪走配方原料");
        t.assertTrue(PowerProbeItem.alternateCasing(new ItemStack(Items.CHEST)) == null, "不能把木箱当作木桶");
        t.succeed();
    }

    private static final class Operator extends FakePlayer {
        private Component title;

        Operator(ServerLevel level) {
            super(level, new GameProfile(UUID.randomUUID(), "case-fit"));
        }

        @Override public OptionalInt openMenu(MenuProvider provider) {
            title = provider.getDisplayName();
            var menu = provider.createMenu(7, getInventory(), this);
            if (menu == null) return OptionalInt.empty();
            containerMenu = menu;
            return OptionalInt.of(menu.containerId);
        }
    }


    /// Exercise the actual secondary hand action, not just an NBT copy.
    private static void refit(GameTestHelper t) {
        var level = t.getLevel();
        var pos = t.absolutePos(SITE);
        var worker = new Operator(level);
        worker.setPos(Vec3.atBottomCenterOf(pos.south(2)));
        worker.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        worker.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(POWER_PROBE.get()));
        worker.setShiftKeyDown(true);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.SOUTH, pos, false);
        t.setBlock(SITE, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.WEST));
        var box = t.getBlockEntity(SITE, BarrelBlockEntity.class);
        var label = new ItemStack(Items.BARREL);
        label.set(DataComponents.CUSTOM_NAME, Component.literal("东站回流"));
        box.applyComponentsFromItemStack(label);
        box.setItem(0, new ItemStack(Items.IRON_INGOT, 61));
        box.setItem(26, label.copy());
        var original = box.saveWithFullMetadata(level.registryAccess());
        for (var sample : List.of(WORKS_CRATE_ITEM.get(), Items.BARREL)) {
            worker.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(sample));
            var use = worker.gameMode.useItemOn(worker, level, worker.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
            t.assertTrue(use.consumesAction() && t.getBlockState(SITE).getBlock().asItem() == sample, "箱体应套上副手样壳");
            t.assertTrue(box == level.getBlockEntity(pos) && !box.isRemoved()
                    && box.getBlockState() == level.getBlockState(pos), "原箱留在原位");
            t.assertBlockProperty(SITE, BarrelBlock.FACING, Direction.WEST);
            t.assertValueEqual(box.saveWithFullMetadata(level.registryAccess()), original, "原名、物品与槽位逐项不动");
            t.assertTrue(worker.getOffhandItem().getCount() == 1 && worker.getOffhandItem().is(sample), "样壳不扣除");
            t.assertTrue(level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(1)).isEmpty(), "不得弹出复制品");
        }
        worker.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(WORKS_CRATE_ITEM.get()));
        var filter = ItemPredicate.Builder.item().of(level.registryAccess().lookupOrThrow(Registries.ITEM), Items.TRIPWIRE_HOOK).build();
        label.set(DataComponents.LOCK, new LockCode(filter));
        box.applyComponentsFromItemStack(label);
        worker.gameMode.useItemOn(worker, level, worker.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        t.assertTrue(t.getBlockState(SITE).is(Blocks.BARREL) && box.isLocked(), "上锁时不得改装");
        t.succeed();
    }

    private static void crate(GameTestHelper t) {
        var level = t.getLevel();
        var pos = t.absolutePos(SITE);
        t.setBlock(SITE, WORKS_CRATE.get().defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP));
        var box = t.getBlockEntity(SITE, BarrelBlockEntity.class);
        t.assertTrue(box.getType() == BlockEntityTypes.BARREL && box.getContainerSize() == 27, "沿用原生 27 格木桶");
        t.assertTrue(WorksCrateBlock.accepts(t.getBlockState(SITE)), "识别工业储箱");
        t.assertTrue(WorksCrateBlock.accepts(Blocks.BARREL.defaultBlockState()), "旧木桶仍能接线");
        t.assertFalse(WorksCrateBlock.accepts(Blocks.CHEST.defaultBlockState()), "不冒认其他仓储");
        var sample = new ItemStack(Items.AMETHYST_SHARD, 7);
        sample.set(DataComponents.CUSTOM_NAME, Component.literal("甲线留样"));
        box.setItem(26, sample.copy());
        var tag = box.saveWithFullMetadata(level.registryAccess());
        var loaded = BlockEntity.loadStatic(pos, t.getBlockState(SITE), tag, level.registryAccess());
        t.assertTrue(loaded instanceof BarrelBlockEntity, "工业壳读档仍对应原生库存");
        level.setBlockEntity(loaded);
        var restored = t.getBlockEntity(SITE, BarrelBlockEntity.class);
        t.assertTrue(ItemStack.matches(restored.getItem(26), sample), "最后一格与名称读回一致");

        var operator = new Operator(level);
        operator.setPos(Vec3.atBottomCenterOf(pos.south(2)));
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.SOUTH, pos, false);
        operator.gameMode.useItemOn(operator, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit);
        t.assertTrue(operator.containerMenu instanceof ChestMenu && WORKS_CRATE.get().getName().equals(operator.title),
                "打开原生容器，显示工业箱名称");
        t.assertBlockProperty(SITE, BarrelBlock.OPEN, true);
        var source = new ItemStack(Items.BARREL, 4);
        restored.setItem(0, source.copy());
        var slot = operator.containerMenu.getSlot(0);
        t.assertFalse(POWER_PROBE.get().overrideStackedOnOther(new ItemStack(POWER_PROBE.get()),
                slot, ClickAction.SECONDARY, operator), "不能借测电笔改机器或储箱内物品");
        t.assertTrue(ItemStack.matches(restored.getItem(0), source), "外仓不动");
        operator.containerMenu.removed(operator);
        t.assertBlockProperty(SITE, BarrelBlock.OPEN, false);
        t.assertValueEqual(t.getBlockState(SITE).getAnalogOutputSignal(level, pos, Direction.SOUTH), 1, "比较器读取原生料位");
        t.setBlock(SITE.above(), Blocks.HOPPER);
        var hopper = t.getBlockEntity(SITE.above(), HopperBlockEntity.class);
        hopper.setItem(0, new ItemStack(Items.COPPER_INGOT, 3));
        hopper.setChanged();
        t.startSequence()
                .thenWaitUntil(() -> t.assertValueEqual(restored.countItem(Items.COPPER_INGOT), 3, "漏斗真实入库"))
                .thenExecute(() -> {
                    t.assertTrue(hopper.isEmpty(), "交货后没有残件");
                    t.assertTrue(ItemStack.matches(restored.getItem(26), sample), "不覆盖留样");
                }).thenSucceed();
    }

    /// Both title paths must call the barrel's access check. After moving a
    /// labelled store, recover only the name on the shell and the stock once.
    private static void lockAndLabel(GameTestHelper t) {
        var level = t.getLevel();
        var access = level.registryAccess();
        var key = new ItemStack(Items.TRIPWIRE_HOOK);
        var filter = ItemPredicate.Builder.item().of(access.lookupOrThrow(Registries.ITEM), key.getItem()).build();
        var label = Component.literal("南支 · 返铜");
        var stock = new ItemStack(Items.COPPER_NUGGET, 7);
        stock.set(DataComponents.CUSTOM_NAME, Component.literal("检验批"));
        for (boolean named : List.of(false, true)) {
            var site = named ? SITE : SITE.west(2);
            var pos = t.absolutePos(site);
            t.setBlock(site, WORKS_CRATE.get());
            var original = t.getBlockEntity(site, BarrelBlockEntity.class);
            var packed = new ItemStack(WORKS_CRATE_ITEM.get());
            packed.set(DataComponents.LOCK, new LockCode(filter));
            if (named) packed.set(DataComponents.CUSTOM_NAME, label);
            original.applyComponentsFromItemStack(packed);
            original.setItem(26, stock.copy());
            var saved = original.saveWithFullMetadata(access);
            var state = t.getBlockState(site);
            var loaded = BlockEntity.loadStatic(pos, state, saved, access);
            t.assertTrue(loaded instanceof BarrelBlockEntity, "读回上锁储箱");
            level.setBlockEntity(loaded);

            var operator = new Operator(level);
            operator.setPos(Vec3.atBottomCenterOf(pos.south(2)));
            operator.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.SOUTH, pos, false);
            operator.gameMode.useItemOn(operator, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit);
            t.assertFalse(operator.containerMenu instanceof ChestMenu, "无钥匙不开放货格");
            t.assertBlockProperty(site, BarrelBlock.OPEN, false);
            operator.setItemInHand(InteractionHand.MAIN_HAND, key.copy());
            operator.gameMode.useItemOn(operator, level, operator.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
            t.assertTrue(operator.containerMenu instanceof ChestMenu, "持钥匙可取货");
            t.assertTrue((named ? label : WORKS_CRATE.get().getName()).equals(operator.title), "柜名与货签一致");
            t.assertTrue(ItemStack.matches(operator.containerMenu.getSlot(26).getItem(), stock), "货签与末格读档");
            operator.containerMenu.removed(operator);

            operator.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(named ? Items.STONE_PICKAXE : Items.WOODEN_PICKAXE));
            t.assertValueEqual(operator.hasCorrectToolForDrops(state), named, "石镐以上能拆下钢壳");
            t.assertTrue(operator.gameMode.destroyBlock(pos), "实际生存拆仓");
            int shells = 0, goods = 0;
            for (var drop : level.getEntitiesOfClass(ItemEntity.class, new AABB(pos))) {
                var stack = drop.getItem();
                if (stack.is(WORKS_CRATE_ITEM.get())) {
                    shells += stack.getCount();
                    t.assertTrue(label.equals(stack.get(DataComponents.CUSTOM_NAME)), "工业储箱保留自定义名称");
                    t.assertFalse(stack.has(DataComponents.LOCK) || stack.has(DataComponents.CONTAINER)
                            || stack.has(DataComponents.BLOCK_ENTITY_DATA), "回收储箱不打包内部货物或锁");
                } else if (ItemStack.isSameItemSameComponents(stack, stock)) goods += stack.getCount();
                else t.fail("拆仓出现额外物品 " + stack);
            }
            t.assertValueEqual(shells, named ? 1 : 0, "工具等级只决定外壳回收");
            t.assertValueEqual(goods, stock.getCount(), "两种镐都只掉出一份货物");
        }
        t.succeed();
    }

    /// The shutter is wired directly to a stock sensor, not to a mock:
    /// light the aisle below 16 raw iron, dark when supplied. Run a wooden
    /// control in parallel, then withdraw exactly one item from each store.
    private static void shortageBeacon(GameTestHelper t) {
        var steel = SITE.north();
        var oak = SITE.south();
        var stores = List.of(steel, oak);
        for (var store : stores) {
            t.setBlock(store, store.equals(steel) ? WORKS_CRATE.get() : Blocks.BARREL);
            var bin = t.getBlockEntity(store, BarrelBlockEntity.class);
            bin.setItem(0, new ItemStack(Items.RAW_IRON, 15));
            // A full stack of another ore must not light the "enough" contact.
            bin.setItem(1, new ItemStack(Items.RAW_COPPER, 64));
            t.setBlock(store.above(), Blocks.HOPPER);
            t.setBlock(store.east(), STOCK_SENSOR.get().defaultBlockState()
                    .setValue(StockSensorBlock.FACING, Direction.WEST));
            t.setBlock(store.east(2), INSET_LAMP.get().defaultBlockState()
                    .setValue(WorkLampBlock.FACING, Direction.UP));
        }
        t.startSequence().thenExecuteAfter(25, () -> {
            for (var store : stores) {
                checkBeacon(t, store, 15);
                var inlet = t.getBlockEntity(store.above(), HopperBlockEntity.class);
                inlet.setItem(0, new ItemStack(Items.RAW_IRON, 1));
                inlet.setChanged();
            }
        }).thenExecuteAfter(30, () -> {
            for (var store : stores) {
                checkBeacon(t, store, 16);
                t.assertTrue(t.getBlockEntity(store.above(), HopperBlockEntity.class).isEmpty(), "最后一件送达");
                t.setBlock(store.below(2), Blocks.STONE);
                t.setBlock(store.below(), Blocks.HOPPER);
                var outlet = t.getBlockEntity(store.below(), HopperBlockEntity.class);
                for (int i = 0; i < outlet.getContainerSize(); i++) {
                    outlet.setItem(i, new ItemStack(Items.RAW_IRON, i == 0 ? 63 : 64));
                }
                outlet.setChanged();
            }
        }).thenExecuteAfter(35, () -> {
            for (var store : stores) {
                checkBeacon(t, store, 15);
                var outlet = t.getBlockEntity(store.below(), HopperBlockEntity.class);
                t.assertValueEqual(outlet.countItem(Items.RAW_IRON), 320, "出仓一件，交给下方漏斗");
            }
        }).thenSucceed();
    }

    private static void checkBeacon(GameTestHelper t, BlockPos store, int expected) {
        var bin = t.getBlockEntity(store, BarrelBlockEntity.class);
        t.assertValueEqual(bin.countItem(Items.RAW_IRON), expected, "逐件核对粗铁");
        t.assertValueEqual(bin.countItem(Items.RAW_COPPER), 64, "铜料没有被取走");
        t.assertBlockProperty(store.east(), StockSensorBlock.POWERED, expected >= 16);
        var indicator = store.east(2);
        t.assertBlockProperty(indicator, WorkLampBlock.LIT, expected < 16);
        t.assertValueEqual(t.getBlockState(indicator).getLightEmission(t.getLevel(), t.absolutePos(indicator)),
                expected < 16 ? 11 : 0, "缺料才点亮通道嵌灯");
    }

    private static void light(GameTestHelper t) {
        var level = t.getLevel();
        var pos = t.absolutePos(SITE);
        var player = t.makeMockPlayer(GameType.CREATIVE);
        player.snapTo(Vec3.atBottomCenterOf(pos.south(2)), 180, 28);
        for (var face : Direction.values()) {
            var wall = SITE.relative(face.getOpposite());
            t.setBlock(wall, Blocks.STONE);
            var hit = new BlockHitResult(Vec3.atCenterOf(pos).relative(face, -.5), face, t.absolutePos(wall), false);
            var lamp = new ItemStack(INSET_LAMP_ITEM.get());
            player.setItemInHand(InteractionHand.MAIN_HAND, lamp);
            var context = new BlockPlaceContext(player, InteractionHand.MAIN_HAND, lamp, hit);
            t.assertTrue(INSET_LAMP_ITEM.get().place(context).consumesAction(), "嵌灯能贴六面：" + face);
            var state = t.getBlockState(SITE);
            t.assertBlockProperty(SITE, WorkLampBlock.FACING, face);
            t.assertTrue(state.isCollisionShapeFullBlock(level, pos), "嵌面与走道齐平");
            t.assertFalse(state.hasBlockEntity(), "不额外增加方块实体");
            t.assertValueEqual(state.getLightEmission(level, pos), 11, "嵌灯采用较低亮度");
            t.setBlock(wall, Blocks.REDSTONE_BLOCK);
            t.assertBlockProperty(SITE, WorkLampBlock.LIT, false);
            t.assertValueEqual(t.getBlockState(SITE).getLightEmission(level, pos), 0, "关百叶即熄灯");
            t.setBlock(wall, Blocks.STONE);
            t.assertBlockProperty(SITE, WorkLampBlock.LIT, true);
            t.setBlock(SITE, Blocks.AIR);
            t.setBlock(wall, Blocks.AIR);
        }
        t.succeed();
    }
}
