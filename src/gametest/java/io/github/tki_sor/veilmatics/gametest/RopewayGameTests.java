package io.github.tki_sor.veilmatics.gametest;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.EnergyBuffer;
import io.github.tki_sor.veilmatics.server.RopeMastBlock;
import io.github.tki_sor.veilmatics.server.RopeLoaderBlock;
import io.github.tki_sor.veilmatics.server.RopeLoaderEntity;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.TransportBlockEntity;
import io.github.tki_sor.veilmatics.server.RopeTurnBlock;
import io.github.tki_sor.veilmatics.server.RopeTurnEntity;
import io.github.tki_sor.veilmatics.server.RopewayStationEntity;
import io.github.tki_sor.veilmatics.server.RopewayStationEntity.State;
import io.github.tki_sor.veilmatics.server.SteamGeneratorBlock;
import io.github.tki_sor.veilmatics.simulation.RopeClearance;
import io.github.tki_sor.veilmatics.simulation.RopeSpan;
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
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// A return shipment is independent: a full upper landing may hold the
/// climbing load but must not undo delivery of the downhill cargo.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class RopewayGameTests {
    private static final Identifier ID = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "ropeway_counterload");
    private static final Identifier CUT = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "ropeway_cut");
    private static final Identifier MAST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "ropeway_mast");
    private static final Identifier TURN = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "ropeway_transfer");
    private static final Identifier LOADER = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "ropeway_loader");
    private static final BlockPos A = new BlockPos(2, 2, 5);
    private static final BlockPos B = A.east(6).above(2);
    private static final BlockPos SOURCE = A.north(2);
    private static final BlockPos ROAD = A.east(3).above();
    private static final RopeSpan PROFILE = new RopeSpan(6, 2);

    private RopewayGameTests() {}

    @SubscribeEvent public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            registry.register(ID, t -> run(t, false));
            registry.register(CUT, t -> run(t, true));
            registry.register(MAST, RopewayGameTests::hoist);
            registry.register(TURN, RopewayGameTests::junction);
            registry.register(LOADER, RopewayGameTests::loader);
        });
    }

    @SubscribeEvent public static void registerTests(RegisterGameTestsEvent event) {
        var template = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");
        for (var id : new Identifier[] { ID, CUT, MAST, TURN, LOADER }) {
            var data = new TestData<>(event.registerEnvironment(id), template, id == LOADER ? 640 : 380, 0, true);
            event.registerTest(id, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, id), data));
        }
    }

    private static void select(GameTestHelper t, FakePlayer player, BlockPos where) {
        var pos = t.absolutePos(where);
        player.setPos(Vec3.atBottomCenterOf(pos.south(2).below()));
        player.setShiftKeyDown(true);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.SOUTH, pos, false);
        var result = player.gameMode.useItemOn(player, t.getLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit);
        t.assertTrue(result.consumesAction(), "空手选桩");
    }

    private static BarrelBlockEntity bin(GameTestHelper t, BlockPos pos) {
        t.setBlock(pos, WORKS_CRATE.get());
        return t.getBlockEntity(pos, BarrelBlockEntity.class);
    }

    private static int energy(GameTestHelper t) {
        return EnergyBuffer.storedJ(t.getLevel(), t.absolutePos(SOURCE), t.getBlockState(SOURCE));
    }

    /// The middle two stations are on different ropes, each powered from the
    /// valley floor. The mountain pass itself has neither a motor nor a chest.
    /// Hold just one clutch during a transfer and reopen its saved tray.
    private static void junction(GameTestHelper t) {
        var west = new BlockPos(2, 2, 2);
        var turn = west.east(4);
        var bend = turn.east();
        var south = bend.south(6);
        var first = new RopeSpan(4, 0);
        var second = new RopeSpan(6, 0);
        var fromWest = bin(t, west.west());
        var fromSouth = bin(t, south.south());
        var toWest = bin(t, west.below());
        var toSouth = bin(t, south.below());
        var rear = bin(t, bend.north());
        fromWest.setItem(0, new ItemStack(Items.IRON_INGOT, 16));
        fromSouth.setItem(0, new ItemStack(Items.COPPER_INGOT, 10));
        rear.setItem(0, new ItemStack(Items.AMETHYST_SHARD, 1));
        var left = turn.below();
        var right = bend.below();
        t.setBlock(left, ROPE_TURN.get().defaultBlockState().setValue(RopeTurnBlock.FACING, Direction.EAST));
        t.setBlock(right, ROPE_TURN.get().defaultBlockState().setValue(RopeTurnBlock.FACING, Direction.WEST));
        for (var pos : new BlockPos[]{west, turn, bend, south}) t.setBlock(pos, ROPEWAY_STATION.get());
        var powerA = west.south(2);
        var powerB = south.east(2);
        var generator = STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.CHARGE, 7);
        t.setBlock(powerA, generator.setValue(SteamGeneratorBlock.FACING, Direction.NORTH));
        t.setBlock(powerB, generator.setValue(SteamGeneratorBlock.FACING, Direction.WEST));
        t.setBlock(west.south(), POWER_CABLE.get());
        t.setBlock(south.east(), POWER_CABLE.get());
        var level = t.getLevel();
        var operator = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "rope_pass"));
        for (var pos : new BlockPos[]{west, turn, south, bend}) select(t, operator, pos);
        var a = t.getBlockEntity(west, RopewayStationEntity.class);
        var b = t.getBlockEntity(turn, RopewayStationEntity.class);
        var c = t.getBlockEntity(bend, RopewayStationEntity.class);
        var d = t.getBlockEntity(south, RopewayStationEntity.class);
        t.assertTrue(first.equals(a.span()) && second.equals(d.span()), "转角两侧分别挂索");
        t.onEachTick(new Runnable() {
            long firstArrival = -1, secondArrival = -1;
            boolean reloaded, unlocked, backAtWest;

            @Override public void run() {
                var ab = t.getBlockEntity(left, RopeTurnEntity.class);
                var dc = t.getBlockEntity(right, RopeTurnEntity.class);
                long now = level.getGameTime();
                t.assertValueEqual(rear.countItem(Items.AMETHYST_SHARD), 1, "中转站不能误取后方货物");
                t.assertValueEqual(fromWest.countItem(Items.IRON_INGOT) + a.cargo().getCount() + ab.pieces()
                        + c.cargo().getCount() + toSouth.countItem(Items.IRON_INGOT), 16, "西来的铁锭全程守恒");
                t.assertValueEqual(fromSouth.countItem(Items.COPPER_INGOT) + d.cargo().getCount() + dc.pieces()
                        + b.cargo().getCount() + toWest.countItem(Items.COPPER_INGOT), 10, "南来的铜锭全程守恒");

                if (!ab.empty() && firstArrival < 0) {
                    firstArrival = now;
                    t.setBlock(left.north(), Blocks.REDSTONE_BLOCK);
                }
                if (!dc.empty() && secondArrival < 0) secondArrival = now;
                if (firstArrival < 0) return;
                if (!reloaded && now - firstArrival >= 8) {
                    var saved = ab.saveWithFullMetadata(level.registryAccess());
                    var reload = BlockEntity.loadStatic(t.absolutePos(left), t.getBlockState(left), saved, level.registryAccess());
                    t.assertTrue(reload instanceof RopeTurnEntity, "中转货物应随组件存取");
                    level.setBlockEntity(reload);
                    reloaded = true;
                    return;
                }
                if (secondArrival >= 0 && now - secondArrival < RopeTurnEntity.TICKS) {
                    t.assertValueEqual(dc.pieces(), 10, "铜锭必须等到吊篮接稳再离开");
                }
                if (!unlocked) {
                    t.assertValueEqual(ab.pieces(), 16, "红石锁定时铁锭应原地待发");
                    if (toWest.countItem(Items.COPPER_INGOT) == 10) {
                        backAtWest = true;
                        t.assertTrue(secondArrival >= 0 && now - firstArrival > RopeTurnEntity.TICKS,
                                "对向货物可独立完成中转");
                        t.setBlock(left.north(), Blocks.AIR);
                        unlocked = true;
                    }
                    return;
                }
                if (toSouth.countItem(Items.IRON_INGOT) < 16) return;
                t.assertTrue(backAtWest && reloaded && ab.empty() && dc.empty(), "解除单向制动后两台都清空");
                int costA = first.energyJ(16, 0) + first.energyJ(0, 10);
                int costB = second.energyJ(10, 0) + second.energyJ(0, 16);
                t.assertValueEqual(EnergyBuffer.storedJ(level, t.absolutePos(powerA), t.getBlockState(powerA)),
                        28_000 - costA, "西段只扣两趟电费");
                t.assertValueEqual(EnergyBuffer.storedJ(level, t.absolutePos(powerB), t.getBlockState(powerB)),
                        28_000 - costB, "南段只扣两趟电费");
                t.succeed();
            }
        });
    }

    /// One ordinary input belt, one full basket, a short tail, no crate
    /// at either terminal. The downstream tray is held through a reload
    /// and isolated by a full output belt even after the clutch opens.
    private static void loader(GameTestHelper t) {
        var west = new BlockPos(4, 2, 4);
        var east = west.east(4).above();
        var stage = west.west();
        var unload = east.below();
        var power = west.north(2);
        var inlet = stage.west();
        var outlet = unload.south();
        var source = bin(t, inlet.west());
        var sink = bin(t, outlet.south());
        source.setItem(0, new ItemStack(Items.IRON_INGOT, 11));
        for (int i = 0; i < sink.getContainerSize(); i++)
            sink.setItem(i, new ItemStack(Items.COPPER_INGOT, 64));
        t.setBlock(west, ROPEWAY_STATION.get());
        t.setBlock(east, ROPEWAY_STATION.get());
        t.setBlock(power, STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.CHARGE, 7)
                .setValue(SteamGeneratorBlock.FACING, Direction.SOUTH));
        t.setBlock(west.north(), POWER_CABLE.get());
        var level = t.getLevel();
        var operator = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "rope_dock"));
        select(t, operator, west);
        select(t, operator, east);
        var drive = t.getBlockEntity(west, RopewayStationEntity.class);
        var line = new RopeSpan(4, 1);
        t.assertTrue(line.equals(drive.span()), "索道已挂好");
        t.setBlock(inlet.below(), Blocks.STONE);
        t.setBlock(outlet.below(), Blocks.STONE);
        t.setBlock(inlet, BELT.get().defaultBlockState().setValue(TransportBlock.FACING, Direction.EAST));
        t.setBlock(outlet, BELT.get().defaultBlockState().setValue(TransportBlock.FACING, Direction.SOUTH));
        for (var pos : new BlockPos[]{stage, unload})
            t.setBlock(pos, RopeLoaderBlock.aim(level, t.absolutePos(pos), ROPE_LOADER.get().defaultBlockState(),
                    Direction.NORTH));
        t.assertTrue(t.getBlockState(stage).getValue(RopeLoaderBlock.FACING) == Direction.WEST
                && t.getBlockState(unload).getValue(RopeLoaderBlock.FACING) == Direction.SOUTH, "装卸口各对着传送带");
        t.onEachTick(new Runnable() {
            long loaded = -1, stalled = -1;
            int age;
            boolean opened, restored, cleared, full, shortBatch;
            @Override public void run() {
                var loading = t.getBlockEntity(stage, RopeLoaderEntity.class);
                var landing = t.getBlockEntity(unload, RopeLoaderEntity.class);
                var input = t.getBlockEntity(inlet, TransportBlockEntity.class);
                var output = t.getBlockEntity(outlet, TransportBlockEntity.class);
                long now = level.getGameTime();
                int delivered = sink.countItem(Items.IRON_INGOT);
                int basket = drive.cargo().getCount();
                t.assertValueEqual(source.countItem(Items.IRON_INGOT) + input.cargo().getCount() + loading.pieces()
                        + basket + landing.pieces() + output.cargo().getCount() + delivered, 11, "跨谷各环节的铁锭总数不变");
                if (++age > 620) {
                    t.assertTrue(false, "装卸异常 " + drive.state() + " 依序为 " + source.countItem(Items.IRON_INGOT)
                            + "/" + input.cargo().getCount() + "/" + loading.pieces() + "/" + basket
                            + "/" + landing.pieces() + "/" + output.cargo().getCount() + "/" + delivered);
                }
                if (basket == 8) full = true;
                if (basket == 3) shortBatch = true;
                if (landing.pieces() == 8 && loaded < 0) {
                    loaded = now;
                    t.setBlock(unload.east(), Blocks.REDSTONE_BLOCK);
                }
                if (loaded < 0) return;
                if (!restored && now - loaded >= 5) {
                    var saved = landing.saveWithFullMetadata(level.registryAccess());
                    var reload = BlockEntity.loadStatic(t.absolutePos(unload), t.getBlockState(unload), saved, level.registryAccess());
                    t.assertTrue(reload instanceof RopeLoaderEntity, "装卸机存档保持方向和货物");
                    level.setBlockEntity(reload);
                    restored = true;
                    return;
                }
                if (!opened) {
                    t.assertValueEqual(landing.pieces(), 8, "暂停时不能向传送带发货");
                    t.assertTrue(!landing.blocked(), "红石暂停不是下游拒收");
                    if (now - loaded >= 16) {
                        t.setBlock(unload.east(), Blocks.AIR);
                        opened = true;
                    }
                    return;
                }
                if (!cleared) {
                    if (output.cargo().isEmpty()) return;
                    if (stalled < 0) stalled = now;
                    t.assertTrue(landing.pieces() == 7 && basket == 0,
                            "出口堵塞时，首批剩余 7 件在装卸机内，下一篮在出发前等候");
                    if (now - stalled <= 8)
                        t.assertTrue(!landing.blocked(), "皮带正常占用不拦料");
                    if (now - stalled > 50) {
                        t.assertTrue(landing.blocked(), "连续拒收后只抬卸料口挡板");
                        t.assertTrue(landing.getUpdateTag(level.registryAccess()).getBooleanOr("stop", false),
                                "卸料口将拒收状态发送给客户端");
                        t.assertTrue(!landing.saveWithFullMetadata(level.registryAccess()).contains("stop"),
                                "卸料口挡板不写入存档");
                        sink.setItem(0, ItemStack.EMPTY);
                        cleared = true;
                    }
                    return;
                }
                if (delivered != 11) return;
                t.assertTrue(!landing.blocked(), "皮带接收后清除旧拒收状态");
                t.assertTrue(full && shortBatch && restored && loading.empty() && landing.empty(),
                        "首批 8 件，末批 3 件。两头均已清空");
                t.assertValueEqual(EnergyBuffer.storedJ(level, t.absolutePos(power), t.getBlockState(power)),
                        28_000 - line.energyJ(8, 0) - line.energyJ(3, 0), "按两批货物的实际载重扣电");
                t.succeed();
            }
        });
    }

    private static void hoist(GameTestHelper t) {
        // The template has five usable layers. Keep the extended crown
        // below the roof, never replace the GameTest boundary itself.
        var foot = A.below();
        var bank = B.below();
        var inlet = SOURCE.below();
        var arch = ROAD.below();
        var left = bin(t, foot.west());
        var right = bin(t, bank.east());
        var above = bin(t, bank.below());
        var below = bin(t, foot.below());
        left.setItem(0, new ItemStack(Items.COPPER_INGOT, 13));
        right.setItem(0, new ItemStack(Items.IRON_INGOT, 6));
        t.setBlock(inlet, STEAM_GENERATOR.get().defaultBlockState()
                .setValue(SteamGeneratorBlock.FACING, Direction.SOUTH).setValue(SteamGeneratorBlock.CHARGE, 7));
        t.setBlock(foot.north(), POWER_CABLE.get());
        t.setBlock(foot, ROPEWAY_STATION.get());
        t.setBlock(bank, ROPEWAY_STATION.get());
        var worker = new FakePlayer(t.getLevel(), new GameProfile(UUID.randomUUID(), "tower"));
        var a = t.getBlockEntity(foot, RopewayStationEntity.class);
        var b = t.getBlockEntity(bank, RopewayStationEntity.class);
        t.setBlock(arch, Blocks.STONE);
        select(t, worker, foot);
        select(t, worker, bank);
        t.assertTrue(a.span() == null && b.span() == null, "两岸原高度被挡");
        var advice = RopeClearance.rig(6, 2, 0, 0,
                (x, y) -> t.getBlockState(foot.east(x).above(y)).isAir()).orElseThrow();
        t.assertTrue(advice.near() + advice.far() > 0 && advice.near() + advice.far() <= 3, "抬桩消耗有界");
        for (int i = 1; i <= 2; i++) t.setBlock(foot.above(i), ROPE_MAST.get());
        t.setBlock(bank.above(), ROPE_MAST.get());
        select(t, worker, bank.above());
        var line = new RopeSpan(6, 1, 2, 1);
        t.assertTrue(line.equals(a.span()) && a.pairedWith(b), "背靠低岸座定位高岸上举臂");
        t.assertTrue(t.getBlockState(foot.above(2)).getValue(RopeMastBlock.CROWN)
                && !t.getBlockState(foot.above()).getValue(RopeMastBlock.CROWN)
                && !t.getBlockState(bank).getValue(RopeMastBlock.CROWN), "每站仅一个绞盘");
        var output = ROPE_MAST.get().preview(t.getLevel(), t.absolutePos(foot.above(3)));
        t.assertTrue(output == null, "不能通过继续堆高改变正在使用的索道");
        t.onEachTick(new Runnable() {
            int step, age, paid;
            @Override public void run() {
                if (step == 0 && a.signal() >= 5) {
                    t.assertTrue(left.isEmpty() && right.isEmpty(), "两斗已装车");
                    paid = EnergyBuffer.storedJ(t.getLevel(), t.absolutePos(inlet), t.getBlockState(inlet));
                    t.setBlock(foot.above(2), Blocks.AIR);
                    step = 1;
                } else if (step == 1 && ++age == 28) {
                    t.assertTrue(a.state() == State.MAST && b.state() == State.MAST, "索塔缺失应立即联锁");
                    t.assertTrue(a.cargo().getCount() == 13 && b.cargo().getCount() == 6
                            && EnergyBuffer.storedJ(t.getLevel(), t.absolutePos(inlet), t.getBlockState(inlet)) == paid && above.isEmpty() && below.isEmpty(), "维修时保留在途货与已付冲程");
                    var part = ROPE_MAST.get().preview(t.getLevel(), t.absolutePos(foot.above(2)));
                    t.assertTrue(part != null, "允许按原定高度修复");
                    t.setBlock(foot.above(2), part);
                    step = 2;
                } else if (step == 2 && a.state() == State.ARRIVED) {
                    t.assertTrue(a.cargo().isEmpty() && b.cargo().isEmpty(), "完成落斗后不留重复件");
                    t.assertTrue(above.countItem(Items.COPPER_INGOT) == 13 && below.countItem(Items.IRON_INGOT) == 6,
                            "分别落到两岸低机位");
                    t.assertValueEqual(EnergyBuffer.storedJ(t.getLevel(), t.absolutePos(inlet), t.getBlockState(inlet)), 28000 - line.energyJ(13, 6), "只收一趟跨沟与两座塔的钱");
                    t.succeed();
                }
            }
        });
    }

    private static void run(GameTestHelper t, boolean cut) {
        var front = bin(t, A.west());
        var back = bin(t, B.east());
        var low = bin(t, A.below());
        var high = bin(t, B.below());
        front.setItem(0, new ItemStack(Items.COPPER_INGOT, 16));
        front.setItem(1, new ItemStack(Items.IRON_INGOT, 7));
        var personal = new ItemStack(Items.DIAMOND);
        personal.set(DataComponents.CUSTOM_NAME, Component.literal("manual"));
        back.setItem(0, personal);
        back.setItem(1, new ItemStack(Items.QUARTZ, 10));
        t.setBlock(SOURCE, STEAM_GENERATOR.get().defaultBlockState()
                .setValue(SteamGeneratorBlock.FACING, Direction.SOUTH).setValue(SteamGeneratorBlock.CHARGE, 7));
        t.setBlock(A.north(), POWER_CABLE.get());
        t.setBlock(A, ROPEWAY_STATION.get());
        t.setBlock(B, ROPEWAY_STATION.get());
        var a = t.getBlockEntity(A, RopewayStationEntity.class);
        var b = t.getBlockEntity(B, RopewayStationEntity.class);
        var worker = new FakePlayer(t.getLevel(), new GameProfile(UUID.randomUUID(), "rope"));
        select(t, worker, A);
        t.setBlock(ROAD, Blocks.GLASS);
        select(t, worker, B);
        t.assertTrue(a.span() == null && b.span() == null, "薄玻璃也不能穿过货斗");
        t.setBlock(ROAD, Blocks.AIR);
        select(t, worker, B);
        t.assertTrue(a.drive() && !b.drive() && PROFILE.equals(a.span()) && PROFILE.reverse().equals(b.span()),
                "不依赖放置方向，第一桩为驱动端");
        t.onEachTick(new Runnable() {
            int stage;
            int frozen;
            int age;

            @Override public void run() {
                age++;
                if (stage == 0 && a.state() == State.MOVING) {
                    t.assertTrue(a.cargo().getCount() == 16 && b.cargo().getCount() == 10, "双向各一斗");
                    t.assertValueEqual(back.countItem(Items.DIAMOND), 1, "跳过私人件");
                    frozen = energy(t);
                    t.assertValueEqual(frozen, 28_000 - PROFILE.nextCost(PROFILE.energyJ(16, 10), 0), "首拍扣费");
                    t.setBlock(ROAD, Blocks.GLASS);
                    stage = 1;
                    age = 0;
                } else if (stage == 1 && age == 25) {
                    t.assertValueEqual(a.state(), State.BLOCKED, "斗道复验");
                    t.assertValueEqual(energy(t), frozen, "停在障碍前不扣电");
                    if (cut) {
                        t.setBlock(A, Blocks.AIR);
                        t.assertTrue(b.cargo().isEmpty() && b.span() == null, "断索两斗各回原站");
                        t.assertTrue(high.isEmpty() && low.isEmpty(), "拆动不能算送达");
                        t.assertValueEqual(energy(t), frozen, "拆接不额外计费");
                        t.succeed();
                        return;
                    }
                    t.setBlock(ROAD, Blocks.AIR);
                    t.setBlock(B.south(), Blocks.REDSTONE_BLOCK);
                    stage = 2;
                    age = 0;
                } else if (stage == 2 && age == 25) {
                    t.assertValueEqual(a.state(), State.BRAKED, "从动站红石制停双斗");
                    t.assertValueEqual(energy(t), frozen, "制动不耗电");
                    t.setBlock(B.south(), Blocks.AIR);
                    for (int i = 0; i < high.getContainerSize(); i++) high.setItem(i, new ItemStack(Items.STONE, 64));
                    stage = 3;
                } else if (stage == 3 && a.state() == State.FULL) {
                    t.assertValueEqual(low.countItem(Items.QUARTZ), 10, "高站满仓不影响下行到货");
                    t.assertTrue(b.cargo().isEmpty() && a.cargo().getCount() == 16, "只清已收货斗");
                    t.assertTrue(a.awaitingLanding() && !b.awaitingLanding() && !a.holdingBay() && !b.holdingBay(),
                            "到站滞留与发车前满仓分开表示");
                    t.assertValueEqual(energy(t), 28_000 - PROFILE.energyJ(16, 10), "双斗共一份上坡差额");
                    high.clearContent();
                    stage = 4;
                } else if (stage == 4 && high.countItem(Items.IRON_INGOT) == 7) {
                    t.assertValueEqual(low.countItem(Items.QUARTZ), 10, "不可重复签收");
                    t.assertValueEqual(high.countItem(Items.COPPER_INGOT), 16, "第一趟整斗入库");
                    t.assertValueEqual(energy(t), 28_000 - PROFILE.energyJ(16,10) - PROFILE.energyJ(7,0), "空斗回程");
                    t.assertTrue(!a.otherLane() && !b.otherLane(), "两趟轮换归位");
                    frozen = energy(t);
                    for (var bin : new net.minecraft.world.Container[]{high, low})
                        for (int i = 0; i < bin.getContainerSize(); i++) bin.setItem(i, new ItemStack(Items.STONE, 64));
                    front.setItem(0, new ItemStack(Items.COPPER_INGOT, 1));
                    stage = 5;
                } else if (stage == 5 && a.state() == State.FULL) {
                    t.assertTrue(!a.holdingBay() && b.holdingBay(), "发车前只有拒收铜锭的高站提示满仓");
                    var registry = t.getLevel().registryAccess();
                    t.assertTrue(b.getUpdateTag(registry).getBooleanOr("bay_hold", false)
                            && !b.saveWithFullMetadata(registry).contains("bay_hold"), "仅给客户端标出满仓侧");
                    back.setItem(1, new ItemStack(Items.QUARTZ, 1));
                    stage = 6;
                } else if (stage == 6 && a.holdingBay()) {
                    t.assertTrue(b.holdingBay(), "另一方向也拒收时两岸都亮灯");
                    front.setItem(0, ItemStack.EMPTY);
                    stage = 7;
                } else if (stage == 7 && !b.holdingBay()) {
                    t.assertTrue(a.holdingBay(), "高站不再需要收货，低站仍拒收");
                    back.setItem(1, ItemStack.EMPTY);
                    stage = 8;
                } else if (stage == 8 && a.state() == State.EMPTY) {
                    t.assertTrue(!a.holdingBay() && !b.holdingBay(), "停止申请后两侧均复位");
                    t.assertValueEqual(energy(t), frozen, "未发车未耗电");
                    t.succeed();
                }
            }
        });
    }
}
