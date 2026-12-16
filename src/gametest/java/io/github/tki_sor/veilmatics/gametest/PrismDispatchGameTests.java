package io.github.tki_sor.veilmatics.gametest;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.MoonPath;
import io.github.tki_sor.veilmatics.server.MoonPostBlock;
import io.github.tki_sor.veilmatics.server.MoonPostEntity;
import io.github.tki_sor.veilmatics.server.MoonPostEntity.Status;
import io.github.tki_sor.veilmatics.server.ParcelItem;
import io.github.tki_sor.veilmatics.server.PrismMirrorBlock;
import io.github.tki_sor.veilmatics.server.PrismMirrorBlock.Turn;
import io.github.tki_sor.veilmatics.server.PrismSelectorBlock;
import java.util.UUID;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// The balance is checked against the physical, bent route, not the straight
/// line between terminals. A newly pointed mirror is not a forwarding address.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class PrismDispatchGameTests {
    private static final Identifier ID = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "prism_dispatch");
    private static final Identifier RETURN = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "prism_recall");
    private static final Identifier SIGNAL = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "prism_turnout");
    private static final Identifier INDEX = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "prism_alternate");
    private static final BlockPos START = new BlockPos(2, 1, 3);
    private static final BlockPos CORNER = START.east(3);
    private static final BlockPos ROOF = CORNER.above(2);
    private static final BlockPos END = ROOF.south(5);
    private static final BlockPos OTHER = ROOF.east(3);

    private PrismDispatchGameTests() {}

    @SubscribeEvent public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            registry.register(ID, PrismDispatchGameTests::dispatch);
            registry.register(RETURN, PrismDispatchGameTests::recall);
            registry.register(SIGNAL, t -> turnout(t, false));
            registry.register(INDEX, t -> turnout(t, true));
        });
    }

    @SubscribeEvent public static void registerTests(RegisterGameTestsEvent event) {
        var template = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");
        for (var id : new Identifier[] { ID, RETURN, SIGNAL, INDEX }) {
            var data = new TestData<>(event.registerEnvironment(id), template, 370, 0, true);
            event.registerTest(id, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, id), data));
        }
    }

    private static void mirror(GameTestHelper t, BlockPos corner, Turn turn) {
        t.setBlock(corner, PRISM_MIRROR.get().defaultBlockState().setValue(PrismMirrorBlock.FOLD, turn));
    }

    private static BarrelBlockEntity bin(GameTestHelper t, BlockPos pos) {
        t.setBlock(pos, WORKS_CRATE.get());
        return t.getBlockEntity(pos, BarrelBlockEntity.class);
    }

    private static BarrelBlockEntity receive(GameTestHelper t, BlockPos pos, Direction front) {
        var bin = bin(t, pos.relative(front.getOpposite()));
        t.setBlock(pos, MOON_POST.get().defaultBlockState().setValue(MoonPostBlock.RECEIVING, true)
                .setValue(MoonPostBlock.FACING, front));
        return bin;
    }

    private static MoonPostEntity assemble(GameTestHelper t) {
        mirror(t, CORNER, Turn.WEST_UP);
        t.setBlock(CORNER.above(), Blocks.GLASS);
        mirror(t, ROOF, Turn.DOWN_SOUTH);
        t.setBlock(START, MOON_POST.get().defaultBlockState().setValue(MoonPostBlock.FACING, Direction.EAST));
        var trace = MoonPath.follow(t.getLevel(), t.absolutePos(START), Direction.EAST);
        t.assertTrue(trace.linked() && trace.stop().equals(t.absolutePos(END)), "透明窗和竖直转折");
        t.assertValueEqual(trace.flight().distance(), 10, "光程含两个弯折");
        t.assertValueEqual(trace.flight().turns(), 2, "实际两折");
        t.assertValueEqual(trace.flight().ticks(), 36, "出入镜与折镜停顿");
        var lower = PrismMirrorBlock.align(t.getLevel(), t.absolutePos(CORNER));
        t.assertTrue(lower != null && lower.exit(Direction.WEST) == Direction.UP, "隔窗寻回唯一竖弯");
        var upper = PrismMirrorBlock.align(t.getLevel(), t.absolutePos(ROOF));
        if (t.getBlockState(OTHER).is(MOON_POST.get())) {
            t.assertTrue(upper == null, "第三个端点存在时保留手调，不抢线");
        } else {
            t.assertTrue(upper != null && upper.exit(Direction.SOUTH) == Direction.DOWN, "双向镜面都能校准");
        }
        return t.getBlockEntity(START, MoonPostEntity.class);
    }

    private static void dispatch(GameTestHelper t) {
        var source = bin(t, START.west());
        var cell = bin(t, START.above());
        var drop = receive(t, END, Direction.NORTH);
        var decoy = receive(t, OTHER, Direction.WEST);
        var receiver = t.getBlockEntity(END, MoonPostEntity.class);
        var keep = new ItemStack(Items.AMETHYST_SHARD);
        keep.set(DataComponents.CUSTOM_NAME, Component.literal("Cabinet"));
        var pack = ParcelItem.seal(new ItemStack(Items.AMETHYST_SHARD, 12));
        source.setItem(0, keep.copy());
        source.setItem(1, new ItemStack(Items.COPPER_INGOT, 5));
        source.setItem(2, pack.copy());
        source.setItem(3, new ItemStack(Items.AMETHYST_SHARD, 3));
        cell.setItem(0, new ItemStack(CHARGED_MOON_CELL.get()));
        var send = assemble(t);
        t.setBlock(CORNER.above(), Blocks.TINTED_GLASS);
        t.onEachTick(new Runnable() {
            int phase, received, wait;
            float frozen;

            @Override public void run() {
                long now = t.getLevel().getGameTime();
                var cargo = send.cargo();
                var status = send.status();
                t.assertTrue(ItemStack.matches(keep, source.getItem(0)), "具名晶体不发运");
                t.assertValueEqual(source.countItem(Items.COPPER_INGOT), 5, "普通货不借光路");
                t.assertTrue(decoy.isEmpty(), "调镜不可截走已付费货物");
                t.assertValueEqual(source.countItem(PARCEL.get()) + (cargo.is(PARCEL.get()) ? 1 : 0)
                        + drop.countItem(PARCEL.get()), 1, "整捆只存在一处");
                if (receiver.signal(now) == 15) received++;
                if (phase == 0 && status == Status.INTERRUPTED) {
                    t.assertTrue(cargo.isEmpty() && send.reserveJ() == 0 && cell.countItem(CHARGED_MOON_CELL.get()) == 1,
                            "着色玻璃拦住光路时不拆满匣");
                    t.setBlock(CORNER.above(), Blocks.GLASS);
                    phase++;
                } else if (phase == 1 && send.age(now, 0) >= 9) {
                    t.assertTrue(ItemStack.matches(pack, cargo), "整捆封条不动");
                    t.assertValueEqual(send.reserveJ(), 17_200, "两折十格十二件，扣 2800 J");
                    mirror(t, ROOF, Turn.DOWN_EAST);
                    t.assertTrue(MoonPath.follow(t.getLevel(), t.absolutePos(START), Direction.EAST).linked(),
                            "另一条也是有效路径");
                    phase++;
                } else if (phase == 2 && status == Status.INTERRUPTED) {
                    frozen = send.age(now, 0);
                    phase++;
                } else if (phase == 3) {
                    t.assertTrue(send.age(now, 0) == frozen && drop.isEmpty(), "整捆停在光路中，不往异仓交付");
                    if (++wait < 24) return;
                    mirror(t, ROOF, Turn.SOUTH_DOWN);
                    t.setBlock(END.above(), Blocks.REDSTONE_BLOCK);
                    phase++;
                } else if (phase == 4 && status == Status.LATCHED) {
                    t.assertTrue(send.age(now, 0) == frozen && received == 0, "收端锁定不续费或签收");
                    t.setBlock(END.above(), Blocks.AIR);
                    phase++;
                } else if (phase == 5 && cargo.is(Items.AMETHYST_SHARD)) {
                    t.assertTrue(ItemStack.matches(pack, drop.getItem(0)), "签收不拆捆");
                    t.assertValueEqual(cargo.getCount(), 3, "下趟散货");
                    t.assertValueEqual(send.reserveJ(), 14_850, "散件只扣 2350 J");
                    for (int i = 1; i < drop.getContainerSize(); i++) drop.setItem(i, new ItemStack(Items.STONE, 64));
                    phase++;
                } else if (phase == 6 && status == Status.FULL) {
                    t.assertTrue(drop.countItem(Items.AMETHYST_SHARD) == 0 && cargo.getCount() == 3, "满仓不强塞");
                    t.assertValueEqual(received, 10, "满仓不签收");
                    drop.setItem(1, ItemStack.EMPTY);
                    phase++;
                } else if (phase == 7 && received >= 20 && receiver.signal(now) == 0) {
                    t.assertTrue(!send.laden() && source.getItem(2).isEmpty() && source.getItem(3).isEmpty(), "没有残留");
                    t.assertValueEqual(received, 20, "两次签收各半秒");
                    t.assertValueEqual(drop.countItem(Items.AMETHYST_SHARD), 3, "原样补交");
                    t.assertValueEqual(send.reserveJ(), 14_850, "堵塞重试不重复收费");
                    t.assertValueEqual(cell.countItem(MOON_CELL.get()), 1, "退一空匣");
                    t.succeed();
                }
            }
        });
    }

    /// One long southern leg and one short northern leg. A signal selects
    /// the opposite bay; in ratchet mode the same signal holds the detent.
    private static void turnout(GameTestHelper t, boolean indexed) {
        var feed = bin(t, START.west());
        var cell = bin(t, START.above());
        var south = receive(t, END, Direction.NORTH);
        var north = receive(t, ROOF.north(2), Direction.SOUTH);
        var item = Items.AMETHYST_SHARD;
        feed.setItem(0, new ItemStack(item, 24));
        cell.setItem(0, new ItemStack(CHARGED_MOON_CELL.get()));
        var send = assemble(t);
        var fork = PRISM_SELECTOR.get().defaultBlockState().setValue(PrismMirrorBlock.FOLD, Turn.DOWN_SOUTH)
                .setValue(PrismSelectorBlock.INDEXED, indexed);
        t.setBlock(ROOF, fork);
        t.onEachTick(new Runnable() {
            int stage, frozen;
            @Override public void run() {
                var state = t.getBlockState(ROOF);
                var side = PrismMirrorBlock.active(state).last();
                boolean waiting = state.getValue(PrismSelectorBlock.WAITING);
                int a = south.countItem(item), b = north.countItem(item);
                t.assertValueEqual(feed.countItem(item) + a + b + send.cargo().getCount(), 24, "待发、在途和已收逐刻守恒");
                if (stage == 0 && send.laden()) {
                    t.assertTrue(side == Direction.SOUTH && !waiting, "首票原向");
                    // Stop the receiver as well as requesting a turn. A
                    // blocked first handoff must not be called a receipt.
                    t.setBlock(END.above(), Blocks.REDSTONE_BLOCK);
                    t.setBlock(ROOF.above(), Blocks.REDSTONE_BLOCK);
                    stage++;
                } else if (stage == 1 && send.status() == Status.LATCHED) {
                    if (++frozen < 18) return;
                    t.assertTrue(side == Direction.SOUTH && a + b == 0, "未签收不换向");
                    t.assertValueEqual(waiting, !indexed, "轮送锁定不误报等待");
                    t.assertValueEqual(send.reserveJ(), 17_400, "锁定只付首趟长路");
                    t.setBlock(END.above(), Blocks.AIR);
                    stage++;
                } else if (stage == 2 && a == 8) {
                    t.assertTrue(!waiting && b == 0, "先签收再换向，近仓没有截走首票");
                    t.assertValueEqual(side, indexed ? Direction.SOUTH : Direction.NORTH, "红石按模式换向或锁住");
                    if (indexed) t.setBlock(ROOF.above(), Blocks.AIR);
                    stage++;
                } else if (stage == 3 && a + b == 16) {
                    t.assertTrue(side == Direction.NORTH && !waiting, "轮送每次只拨一齿");
                    t.assertValueEqual(a, indexed ? 16 : 8, "第二票落对仓");
                    if (!indexed) t.setBlock(ROOF.above(), Blocks.AIR);
                    stage++;
                } else if (stage == 4 && a + b == 24) {
                    t.assertTrue(!send.laden() && feed.isEmpty() && side == Direction.SOUTH, "最后一票签收后回原向");
                    t.assertTrue(a == 16 && b == 8, "长路两趟，短路一趟");
                    t.assertValueEqual(send.reserveJ(), 12_500, "2600 + 2600 + 2300 J");
                    t.assertValueEqual(cell.countItem(MOON_CELL.get()), 1, "只拆一匣");
                    t.succeed();
                }
            }
        });
    }

    private static void recall(GameTestHelper t) {
        var source = bin(t, START.west());
        var cell = bin(t, START.above());
        var drop = receive(t, END, Direction.NORTH);
        source.setItem(0, new ItemStack(Items.QUARTZ, 13));
        cell.setItem(0, new ItemStack(CHARGED_MOON_CELL.get()));
        var send = assemble(t);
        t.onEachTick(() -> {
            if (!send.laden()) return;
            t.assertValueEqual(send.cargo().getCount(), 8, "单次散货上限");
            t.assertValueEqual(source.countItem(Items.QUARTZ), 5, "只拿八件");
            t.setBlock(ROOF, Blocks.AIR);
            var player = new FakePlayer(t.getLevel(), new GameProfile(UUID.randomUUID(), "moon"));
            var pos = t.absolutePos(START);
            player.setPos(Vec3.atBottomCenterOf(pos.south(2)));
            player.setShiftKeyDown(true);
            var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.SOUTH, pos, false);
            var result = player.gameMode.useItemOn(player, t.getLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit);
            t.assertTrue(result.consumesAction() && !send.laden(), "镜丢失后可在源端召回");
            t.assertValueEqual(source.countItem(Items.QUARTZ), 13, "原箱复原");
            t.assertValueEqual(send.reserveJ(), 17_400, "召回不退已发运能量");
            t.assertTrue(drop.isEmpty() && send.front() == Direction.EAST, "召回不是重新定向");
            t.succeed();
        });
    }
}
