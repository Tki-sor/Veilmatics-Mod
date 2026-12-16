package io.github.tki_sor.veilmatics.gametest;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.BridgeCraneBlock;
import io.github.tki_sor.veilmatics.server.BridgeCraneEntity;
import io.github.tki_sor.veilmatics.server.CraneRailBlock;
import io.github.tki_sor.veilmatics.server.CraneIndexerBlock;
import io.github.tki_sor.veilmatics.server.CraneStopBlock;
import io.github.tki_sor.veilmatics.server.CraneStopEntity;
import io.github.tki_sor.veilmatics.server.EnergyBuffer;
import io.github.tki_sor.veilmatics.server.GalleryTrussBlock;
import io.github.tki_sor.veilmatics.server.ParcelItem;
import io.github.tki_sor.veilmatics.server.SteamGeneratorBlock;
import io.github.tki_sor.veilmatics.simulation.OverheadTravel;
import java.util.UUID;
import net.minecraft.world.level.block.entity.BlockEntity;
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
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Two signed columns and one ordinary endpoint on the same real, powered rail.
/// Buttons, cards and bins are accessed just like the player's, not via a test-only route.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class CraneOrderGameTests {
    private static final Identifier ID = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "crane_replenish");
    private static final Identifier LOTS = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "crane_band_receipt");
    private static final Identifier COLLECT = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "crane_collection");
    private static final Identifier DEEP = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "crane_long_chain");
    private static final Identifier INDEX = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "crane_indexer");
    private static final Identifier SEATS = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "crane_bearing");
    private static final BlockPos MOTOR = new BlockPos(3, 2, 5);
    private static final BlockPos BOILER = MOTOR.west(2);
    private static final BlockPos A = MOTOR.east(2).above();
    private static final BlockPos B = MOTOR.east(4).above();

    private CraneOrderGameTests() {}

    @SubscribeEvent public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            registry.register(DEEP, CraneOrderGameTests::deep);
            registry.register(INDEX, CraneOrderGameTests::index);
            registry.register(SEATS, CraneOrderGameTests::supports);
            registry.register(COLLECT, CraneOrderGameTests::collect);
            registry.register(ID, CraneOrderGameTests::line);
            registry.register(LOTS, CraneOrderGameTests::lots);
        });
    }

    @SubscribeEvent public static void registerTests(RegisterGameTestsEvent event) {
        var template = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");
        for (var id : new Identifier[] { ID, LOTS, COLLECT, SEATS, DEEP, INDEX }) {
            var data = new TestData<>(event.registerEnvironment(id), template, id == COLLECT || id == INDEX ? 980 : 650, 0, true);
            event.registerTest(id, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, id), data));
        }
    }

    /// A cast shoe belongs to the load-bearing side, not permanently to
    /// north or south. Check every transformed cap/seat pair and a live bay.
    private static void supports(GameTestHelper t) {
        var p = MOTOR.east();
        var rail = CRANE_RAIL.get().defaultBlockState().setValue(CraneRailBlock.AXIS, Direction.Axis.X);
        t.setBlock(p, rail);
        t.setBlock(p.north(), PIER_COLUMN.get());
        t.setBlock(p.south(), GALLERY_TRUSS.get().defaultBlockState().setValue(GalleryTrussBlock.AXIS, Direction.Axis.X));
        t.setBlock(p.west(), BRIDGE_CRANE.get().defaultBlockState().setValue(BridgeCraneBlock.FACING, Direction.EAST));
        var live = t.getBlockState(p);
        t.assertTrue(live.getValue(CraneRailBlock.LEFT) && !live.getValue(CraneRailBlock.RIGHT), "单侧托架，平行梁不可误接");
        t.assertTrue(!live.getValue(CraneRailBlock.LOW) && live.getValue(CraneRailBlock.HIGH), "只装末端缓冲");
        t.setBlock(p.south(), GALLERY_TRUSS.get().defaultBlockState().setValue(GalleryTrussBlock.AXIS, Direction.Axis.Z));
        t.assertTrue(t.getBlockState(p).getValue(CraneRailBlock.RIGHT), "横梁接入南侧");
        t.setBlock(p.north(), Blocks.AIR);
        t.assertTrue(!t.getBlockState(p).getValue(CraneRailBlock.LEFT), "撤柱拆托架");
        t.setBlock(p.east(), rail);
        t.assertTrue(!t.getBlockState(p).getValue(CraneRailBlock.HIGH), "加长移走原缓冲");
        t.setBlock(p.east(), Blocks.AIR);
        t.assertTrue(t.getBlockState(p).getValue(CraneRailBlock.HIGH), "断接复位缓冲");
        for (var axis : new Direction.Axis[]{ Direction.Axis.X, Direction.Axis.Z }) {
            for (int mask = 0; mask < 16; mask++) {
                var raw = rail.setValue(CraneRailBlock.AXIS, axis).setValue(CraneRailBlock.LOW, (mask & 1) != 0)
                        .setValue(CraneRailBlock.HIGH, (mask & 2) != 0).setValue(CraneRailBlock.LEFT, (mask & 4) != 0)
                        .setValue(CraneRailBlock.RIGHT, (mask & 8) != 0);
                for (var mirror : Mirror.values()) for (var turn : Rotation.values()) {
                    var next = raw.mirror(mirror).rotate(turn);
                    for (var face : Direction.Plane.HORIZONTAL) {
                        var target = turn.rotate(mirror.mirror(face));
                        boolean before = at(raw, face), after = at(next, target);
                        t.assertTrue(after == before, "旋转轨托与端挡");
                        t.assertTrue((next.getValue(CraneRailBlock.AXIS) == target.getAxis())
                                == (axis == face.getAxis()), "旋转吊轨轴");
                    }
                }
            }
        }
        // A future expansion may already have a pickup plate and no
        // receiving warehouse. One valid but empty source still takes
        // precedence over the unbuilt one, whichever was polled first.
        t.setBlock(p.east(), rail);
        t.setBlock(p.east(2), rail);
        crate(t, 0);
        crate(t, 3);
        t.setBlock(A, CRANE_STOP.get().defaultBlockState().setValue(CraneStopBlock.AXIS, Direction.Axis.X)
                .setValue(CraneStopBlock.SOURCE, true));
        t.runAfterDelay(42, () -> {
            var crane = t.getBlockEntity(MOTOR, BridgeCraneEntity.class);
            t.assertValueEqual(crane.status(), BridgeCraneEntity.Status.EMPTY, "未增建的中途库不要盖掉空料状态");
            t.setBlock(MOTOR.below(2), Blocks.AIR);
        });
        t.runAfterDelay(84, () -> {
            var crane = t.getBlockEntity(MOTOR, BridgeCraneEntity.class);
            t.assertValueEqual(crane.status(), BridgeCraneEntity.Status.NO_SOURCE, "全线没有进仓才报缺仓");
            t.succeed();
        });
    }

    private static boolean at(BlockState rail, Direction face) {
        boolean low = face.getAxisDirection() == Direction.AxisDirection.NEGATIVE;
        if (rail.getValue(CraneRailBlock.AXIS) == face.getAxis())
            return rail.getValue(low ? CraneRailBlock.LOW : CraneRailBlock.HIGH);
        return rail.getValue(low ? CraneRailBlock.LEFT : CraneRailBlock.RIGHT);
    }

    private static BarrelBlockEntity crate(GameTestHelper t, int column) {
        var pos = MOTOR.east(column).below(2);
        t.setBlock(pos, column == 2 ? Blocks.BARREL : WORKS_CRATE.get());
        return t.getBlockEntity(pos, BarrelBlockEntity.class);
    }

    private static void card(GameTestHelper t, BlockPos plate, int count) {
        card(t, plate, count, count == 0 ? ItemStack.EMPTY : new ItemStack(Items.COPPER_INGOT, count));
    }

    private static void card(GameTestHelper t, BlockPos plate, int count, ItemStack sample) {
        var player = new FakePlayer(t.getLevel(), new GameProfile(UUID.randomUUID(), "gantry"));
        var pos = t.absolutePos(plate);
        player.setPos(Vec3.atBottomCenterOf(pos.south(2).below()));
        player.setShiftKeyDown(true);
        player.setItemInHand(InteractionHand.OFF_HAND, sample.copy());
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.SOUTH, pos, false);
        var result = player.gameMode.useItemOn(player, t.getLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit);
        t.assertTrue(result.consumesAction() && ItemStack.matches(sample, player.getOffhandItem()), "写牌不吃样品");
        t.assertValueEqual(t.getBlockEntity(plate, CraneStopEntity.class).goal(), count, "实物设定库存目标");
    }

    private static ItemStack pack(int count) {
        return ParcelItem.seal(new ItemStack(Items.COPPER_INGOT, count));
    }

    private static void lots(GameTestHelper t) {
        var source = crate(t, 0);
        var near = crate(t, 2);
        var tail = crate(t, 3);
        var privateStock = pack(3);
        privateStock.set(DataComponents.CUSTOM_NAME, Component.literal("reserved"));
        source.setItem(0, privateStock.copy());
        source.setItem(1, pack(12));
        near.setItem(0, pack(8));
        for (int i = 1; i <= 3; i++)
            t.setBlock(MOTOR.east(i), CRANE_RAIL.get().defaultBlockState().setValue(CraneRailBlock.AXIS, Direction.Axis.X));
        t.setBlock(A, CRANE_STOP.get().defaultBlockState().setValue(CraneStopBlock.AXIS, Direction.Axis.X));
        card(t, A, 14, pack(14));
        t.setBlock(BOILER, STEAM_GENERATOR.get().defaultBlockState()
                .setValue(SteamGeneratorBlock.FACING, Direction.EAST).setValue(SteamGeneratorBlock.CHARGE, 7));
        t.setBlock(MOTOR.west(), POWER_CABLE.get());
        t.setBlock(MOTOR, BRIDGE_CRANE.get().defaultBlockState().setValue(BridgeCraneBlock.FACING, Direction.EAST));
        var crane = t.getBlockEntity(MOTOR, BridgeCraneEntity.class);
        t.onEachTick(new Runnable() {
            int stage, signals;

            @Override public void run() {
                var cargo = crane.cargo();
                t.assertTrue(ItemStack.matches(privateStock, source.getItem(0)), "改名捆不能拿");
                t.assertTrue(ItemStack.matches(pack(12), source.getItem(1)), "不多拿、不拆大捆");
                t.assertTrue(ItemStack.matches(pack(8), near.getItem(0)), "已有存货原签不变");
                t.assertTrue(tail.isEmpty(), "挂牌货物不能改投尾仓");
                if (t.getBlockState(A).getValue(CraneStopBlock.ARRIVAL)) signals++;
                if (stage == 0 && crane.status() == BridgeCraneEntity.Status.WHOLE_LOT) {
                    t.assertTrue(cargo.isEmpty(), "不足一捆不取");
                    source.setItem(2, pack(4));
                    source.setItem(3, new ItemStack(Items.COPPER_INGOT, 5));
                    stage++;
                } else if (stage == 1 && !cargo.isEmpty()) {
                    t.assertTrue(ItemStack.matches(pack(4), cargo), "整捆数量随车");
                    card(t, A, 10);
                    stage++;
                } else if (stage == 2 && crane.status() == BridgeCraneEntity.Status.STOCKED) {
                    t.assertTrue(near.getItem(1).isEmpty() && ItemStack.matches(pack(4), cargo), "减单不拆封");
                    card(t, A, 14);
                    stage++;
                } else if (stage == 3 && cargo.is(Items.COPPER_INGOT)) {
                    t.assertTrue(ItemStack.matches(pack(4), near.getItem(1)), "四锭捆原样交付");
                    t.assertValueEqual(cargo.getCount(), 2, "按内件算缺口，散货只补两锭");
                    stage++;
                } else if (stage == 4 && crane.travel().phase() == OverheadTravel.Phase.HOME) {
                    t.assertValueEqual(near.countItem(PARCEL.get()), 2, "两捆仍分立");
                    t.assertValueEqual(near.countItem(Items.COPPER_INGOT), 2, "正好补足十四锭");
                    t.assertValueEqual(source.countItem(Items.COPPER_INGOT), 3, "散件剩三锭");
                    t.assertValueEqual(signals, 20, "每次签收半秒，拒收不发信号");
                    int rest = EnergyBuffer.storedJ(t.getLevel(), t.absolutePos(BOILER), t.getBlockState(BOILER));
                    t.assertValueEqual(rest, 28_000 - 2 * 1_700, "整捆与散料两趟实付");
                    t.succeed();
                }
            }
        });
    }

    private static void reverse(GameTestHelper t, BlockPos plate) {
        var player = new FakePlayer(t.getLevel(), new GameProfile(UUID.randomUUID(), "stop"));
        var pos = t.absolutePos(plate);
        player.setPos(Vec3.atBottomCenterOf(pos.south(2).below()));
        player.setShiftKeyDown(true);
        var probe = new ItemStack(POWER_PROBE.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, probe);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.SOUTH, pos, false);
        boolean before = t.getBlockState(plate).getValue(CraneStopBlock.SOURCE);
        var result = player.gameMode.useItemOn(player, t.getLevel(), probe, InteractionHand.MAIN_HAND, hit);
        t.assertTrue(result.consumesAction() && t.getBlockState(plate).getValue(CraneStopBlock.SOURCE) != before,
                "测电笔潜行切换发货，原牌原样品");
    }

    private static void reload(GameTestHelper t) { reload(t, MOTOR); }

    private static void reload(GameTestHelper t, BlockPos drive) {
        var world = t.getLevel();
        var pos = t.absolutePos(drive);
        var old = t.getBlockEntity(drive, BridgeCraneEntity.class);
        var registry = world.registryAccess();
        var back = BlockEntity.loadStatic(pos, t.getBlockState(drive), old.saveWithFullMetadata(registry), registry);
        t.assertTrue(back instanceof BridgeCraneEntity, "保存并恢复运行中的行车");
        world.removeBlockEntity(pos);
        world.setBlockEntity(back);
        var fresh = t.getBlockEntity(drive, BridgeCraneEntity.class);
        t.assertTrue(old.travel().equals(fresh.travel()) && ItemStack.matches(old.cargo(), fresh.cargo())
                && old.chain().equals(fresh.chain()) && old.started() == fresh.started(), "方向、实际货物和已付行程必须保留");
    }

    /// Raise the runway, not the storage. Both stops live three below the
    /// rail. First obstruct the shaft, then change the outlet while loaded,
    /// fill it at the end of the last detent and reload the suspended crane.
    private static void deep(GameTestHelper t) {
        var drive = MOTOR.above();
        var pickup = drive.east(2).above();
        var drop = drive.east(4).above();
        var source = crate(t, 2);
        var tail = crate(t, 4);
        source.setItem(0, new ItemStack(Items.COPPER_INGOT, 4));
        for (int i = 1; i <= 4; i++)
            t.setBlock(drive.east(i), CRANE_RAIL.get().defaultBlockState().setValue(CraneRailBlock.AXIS, Direction.Axis.X));
        var marker = CRANE_STOP.get().defaultBlockState().setValue(CraneStopBlock.AXIS, Direction.Axis.X);
        t.setBlock(pickup, marker.setValue(CraneStopBlock.SOURCE, true));
        t.setBlock(drop, marker);
        wind(t, pickup);
        wind(t, drop);
        var blocked = drop.below(3);
        t.setBlock(blocked, Blocks.GLASS);
        t.setBlock(BOILER.above(), STEAM_GENERATOR.get().defaultBlockState()
                .setValue(SteamGeneratorBlock.FACING, Direction.EAST).setValue(SteamGeneratorBlock.CHARGE, 7));
        t.setBlock(drive.west(), POWER_CABLE.get());
        t.setBlock(drive, BRIDGE_CRANE.get().defaultBlockState().setValue(BridgeCraneBlock.FACING, Direction.EAST));
        t.onEachTick(new Runnable() {
            int stage, wait;
            @Override public void run() {
                var crane = t.getBlockEntity(drive, BridgeCraneEntity.class);
                var held = crane.cargo();
                var phase = crane.travel().phase();
                var status = crane.status();
                var chain = crane.chain();
                int ready = source.countItem(Items.COPPER_INGOT);
                int out = tail.countItem(Items.COPPER_INGOT);
                t.assertValueEqual(ready + held.getCount() + out, 4, "深井逐刻三处守恒");
                if (stage == 0 && status == BridgeCraneEntity.Status.OBSTACLE) {
                    t.assertValueEqual(ready, 4, "井中有玻璃时不发车");
                    t.setBlock(blocked, Blocks.AIR);
                    stage++;
                } else if (stage == 1 && phase == OverheadTravel.Phase.DESCEND && chain.index() == 1) {
                    t.assertValueEqual(ready, 4, "夹具抵达取货层前不预扣");
                    reload(t, drive);
                    stage++;
                } else if (stage == 2 && phase == OverheadTravel.Phase.PICK && chain.index() == 1) {
                    t.assertValueEqual(held.getCount(), 4, "第二档仍在提升同一批");
                    reload(t, drive);
                    t.setBlock(drop, marker);
                    t.setBlock(blocked, Blocks.BARREL);
                    stage++;
                } else if (stage == 3 && status == BridgeCraneEntity.Status.STATION_CHANGED) {
                    t.assertTrue(t.getBlockEntity(blocked, BarrelBlockEntity.class).isEmpty(), "途中调井不能改投另一层");
                    t.setBlock(blocked, Blocks.GLASS);
                    t.setBlock(drop, marker.setValue(CraneStopBlock.DROP, 3));
                    stage++;
                } else if (stage == 4 && status == BridgeCraneEntity.Status.OBSTACLE) {
                    t.assertValueEqual(held.getCount(), 4, "吊到井顶后仍需复核通道");
                    t.setBlock(blocked, Blocks.AIR);
                    stage++;
                } else if (stage == 5 && phase == OverheadTravel.Phase.LOWER && chain.index() == 1) {
                    for (int slot = 0; slot < tail.getContainerSize(); slot++)
                        tail.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
                    stage++;
                } else if (stage == 6 && status == BridgeCraneEntity.Status.FULL) {
                    t.assertValueEqual(held.getCount(), 4, "满仓托料，不投递第二份");
                    if (wait++ == 0) reload(t, drive);
                    if (wait == 23) {
                        tail.setItem(0, ItemStack.EMPTY);
                        stage++;
                    }
                } else if (stage == 7 && phase == OverheadTravel.Phase.OPEN && chain.index() == 1) {
                    t.assertValueEqual(out, 4, "回卷前只签收一次");
                    stage++;
                } else if (stage == 8 && phase == OverheadTravel.Phase.HOME) {
                    t.assertTrue(held.isEmpty() && ready == 0 && out == 4 && chain.index() == 0, "送妥复位");
                    t.succeed();
                }
            }
        });
    }

    private static void wind(GameTestHelper t, BlockPos plate) {
        var player = new FakePlayer(t.getLevel(), new GameProfile(UUID.randomUUID(), "chain"));
        var pos = t.absolutePos(plate);
        player.setPos(Vec3.atBottomCenterOf(pos.south(2).below()));
        var chain = new ItemStack(Items.IRON_CHAIN);
        player.setItemInHand(InteractionHand.MAIN_HAND, chain);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.SOUTH, pos, false);
        for (int depth : new int[]{3, 4, 5, 2, 3}) {
            var result = player.gameMode.useItemOn(player, t.getLevel(), chain, InteractionHand.MAIN_HAND, hit);
            t.assertTrue(result.consumesAction() && t.getBlockState(plate).getValue(CraneStopBlock.DROP) == depth
                    && chain.getCount() == 1, "铁链量深，不消耗或放置铁链");
        }
    }

    /// Both feeds stay live. The second is allowed to dispatch one copper
    /// article per trip. Interrupt one empty approach and one loaded trip.
    private static void collect(GameTestHelper t) {
        var start = crate(t, 0);
        var mid = crate(t, 2);
        var tail = crate(t, 4);
        start.setItem(0, new ItemStack(Items.IRON_INGOT, 17));
        mid.setItem(0, new ItemStack(Items.IRON_INGOT, 6));
        mid.setItem(1, new ItemStack(Items.COPPER_INGOT, 2));
        for (int i = 1; i <= 4; i++)
            t.setBlock(MOTOR.east(i), CRANE_RAIL.get().defaultBlockState().setValue(CraneRailBlock.AXIS, Direction.Axis.X));
        t.setBlock(A, CRANE_STOP.get().defaultBlockState().setValue(CraneStopBlock.AXIS, Direction.Axis.X));
        card(t, A, 1);
        reverse(t, A);
        t.setBlock(BOILER, STEAM_GENERATOR.get().defaultBlockState()
                .setValue(SteamGeneratorBlock.FACING, Direction.EAST).setValue(SteamGeneratorBlock.CHARGE, 7));
        t.setBlock(MOTOR.west(), POWER_CABLE.get());
        t.setBlock(MOTOR, BRIDGE_CRANE.get().defaultBlockState().setValue(BridgeCraneBlock.FACING, Direction.EAST));
        t.onEachTick(new Runnable() {
            int stage, pulses, waitTicks;

            @Override public void run() {
                var crane = t.getBlockEntity(MOTOR, BridgeCraneEntity.class);
                var flight = crane.travel();
                var phase = flight.phase();
                var held = crane.cargo();
                int sent = tail.countItem(Items.COPPER_INGOT);
                int iron = tail.countItem(Items.IRON_INGOT);
                t.assertValueEqual(sent + mid.countItem(Items.COPPER_INGOT)
                        + (held.is(Items.COPPER_INGOT) ? held.getCount() : 0), 2, "中途仓＋夹具＋末仓逐刻核铜");
                t.assertValueEqual(iron + start.countItem(Items.IRON_INGOT)
                        + (held.is(Items.IRON_INGOT) ? held.getCount() : 0), 17, "首站逐刻核铁");
                t.assertValueEqual(mid.countItem(Items.IRON_INGOT), 6, "青牌只取铜，不接收首站铁");
                if (t.getBlockState(A).getValue(CraneStopBlock.ARRIVAL)) {
                    pulses++;
                    t.assertTrue(held.is(Items.COPPER_INGOT) && held.getCount() == 1, "出仓后才举牌，不预收");
                }
                if (stage == 0 && phase == OverheadTravel.Phase.SEEK) {
                    t.assertValueEqual(iron, 16, "首仓仍有存货也要轮收");
                    t.assertTrue(held.isEmpty() && mid.countItem(Items.COPPER_INGOT) == 2, "不提前预扣");
                    reload(t);
                    stage++;
                } else if (stage == 1 && phase == OverheadTravel.Phase.DESCEND) {
                    t.setBlock(A.above(), Blocks.REDSTONE_BLOCK);
                    stage++;
                } else if (stage == 2 && phase == OverheadTravel.Phase.BACK) {
                    t.assertTrue(sent == 0 && held.isEmpty() && pulses == 0, "临时锁牌空返，不提货不签收");
                    t.setBlock(A.above(), Blocks.AIR);
                    stage++;
                } else if (stage == 3 && phase == OverheadTravel.Phase.PICK && held.is(Items.COPPER_INGOT)) {
                    t.assertTrue(flight.origin() == 2 && flight.column() == 2 && iron == 17, "轮回首仓再取中间站");
                    reload(t);
                    for (int slot = 1; slot < tail.getContainerSize(); slot++)
                        tail.setItem(slot, new ItemStack(Items.STONE, 64));
                    stage++;
                } else if (stage == 4 && crane.status() == BridgeCraneEntity.Status.FULL) {
                    t.assertTrue(held.is(Items.COPPER_INGOT) && sent == 0, "装满后夹具不松开");
                    if (waitTicks++ == 0) reload(t);
                    if (waitTicks == 25) {
                        tail.setItem(1, ItemStack.EMPTY);
                        stage++;
                    }
                } else if (stage == 5 && sent == 2 && phase == OverheadTravel.Phase.HOME) {
                    t.assertValueEqual(pulses, 20, "两次出库恰各报十刻");
                    int left = EnergyBuffer.storedJ(t.getLevel(), t.absolutePos(BOILER), t.getBlockState(BOILER));
                    // 2x full-route, aborted 2+2 empty, 2x (2 empty + lift + 2 full + 4 empty)
                    t.assertValueEqual(left, 28_000 - 2 * 2_900 - 400 - 2 * 2_100, "空跑与取货按段计价，重载不重付");
                    t.succeed();
                }
            }
        });
    }

    /// Both presses pull the ingot immediately. An always-empty first bay
    /// must no longer starve its neighbour; the unmarked tail never takes
    /// either order, even if both signs temporarily close.
    private static void index(GameTestHelper t) {
        var source = crate(t, 0);
        var near = crate(t, 2);
        var far = crate(t, 4);
        var tail = crate(t, 6);
        source.setItem(0, new ItemStack(Items.COPPER_INGOT, 5));
        for (int i = 1; i <= 6; i++)
            t.setBlock(MOTOR.east(i), CRANE_RAIL.get().defaultBlockState().setValue(CraneRailBlock.AXIS, Direction.Axis.X));
        var marker = CRANE_STOP.get().defaultBlockState().setValue(CraneStopBlock.AXIS, Direction.Axis.X);
        t.setBlock(A, marker);
        t.setBlock(B, marker);
        card(t, A, 1);
        card(t, B, 1);
        t.setBlock(BOILER, STEAM_GENERATOR.get().defaultBlockState()
                .setValue(SteamGeneratorBlock.FACING, Direction.EAST).setValue(SteamGeneratorBlock.CHARGE, 7));
        t.setBlock(MOTOR.west(), POWER_CABLE.get());
        t.setBlock(MOTOR, BRIDGE_CRANE.get().defaultBlockState().setValue(BridgeCraneBlock.FACING, Direction.EAST));
        t.setBlock(MOTOR.above(), CRANE_INDEXER.get());
        var crane = t.getBlockEntity(MOTOR, BridgeCraneEntity.class);
        var player = new FakePlayer(t.getLevel(), new GameProfile(UUID.randomUUID(), "index"));
        var pos = t.absolutePos(MOTOR.above());
        player.setPos(Vec3.atBottomCenterOf(pos.south(2).below()));
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.SOUTH, pos, false);
        t.onEachTick(new Runnable() {
            int stage, last, ticks, blocked;
            final int[] expected = {2, 4, 4, 2};

            private void change(boolean clear) {
                player.setShiftKeyDown(clear);
                var result = player.gameMode.useItemOn(player, t.getLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit);
                t.assertTrue(result.consumesAction(), "实际空手拨盘");
            }

            @Override public void run() {
                var index = t.getBlockState(MOTOR.above());
                var cargo = crane.cargo();
                int a = near.countItem(Items.COPPER_INGOT), b = far.countItem(Items.COPPER_INGOT);
                t.assertValueEqual(source.countItem(Items.COPPER_INGOT) + stage + a + b + cargo.getCount(), 5, "逐刻守恒");
                t.assertTrue(tail.isEmpty(), "轮送不可将已认领货物投入无牌尾仓");
                if (stage == expected.length) {
                    t.assertTrue(cargo.isEmpty(), "双牌闭锁不再交货");
                    if (++blocked == 190) {
                        change(true);
                        t.assertValueEqual(t.getBlockState(MOTOR.above()).getValue(CraneIndexerBlock.BERTH), 0, "清盘");
                        t.assertValueEqual(ticks, 40, "每趟一次十刻脉冲");
                        t.succeed();
                    } else if (index.getValue(CraneIndexerBlock.TRIP)) ticks++;
                    return;
                }
                if (!cargo.isEmpty()) t.assertValueEqual(crane.travel().span(), expected[stage], "实际分配站");
                if (a + b > 0) {
                    t.assertValueEqual(a + b, 1, "只补一个");
                    last = a > 0 ? 2 : 4;
                    t.assertValueEqual(last, expected[stage], "近远轮送与换档");
                    (a > 0 ? near : far).removeItem(0, 1);
                    stage++;
                    if (stage == 2 || stage == 3) change(false);
                    if (stage == expected.length) {
                        t.setBlock(A.above(), Blocks.REDSTONE_BLOCK);
                        t.setBlock(B.above(), Blocks.REDSTONE_BLOCK);
                    }
                }
                t.assertValueEqual(index.getValue(CraneIndexerBlock.BERTH), last, "未交货不变针");
                if (index.getValue(CraneIndexerBlock.TRIP)) ticks++;
            }
        });
    }

    private static void line(GameTestHelper t) {
        var source = crate(t, 0);
        var near = crate(t, 2);
        var far = crate(t, 4);
        var tail = crate(t, 6);
        source.setItem(0, new ItemStack(Items.COPPER_INGOT, 8));
        source.setItem(1, new ItemStack(Items.IRON_INGOT, 2));
        near.setItem(0, new ItemStack(Items.COPPER_INGOT, 1));
        for (int i = 1; i <= 6; i++)
            t.setBlock(MOTOR.east(i), CRANE_RAIL.get().defaultBlockState().setValue(CraneRailBlock.AXIS, Direction.Axis.X));
        var marker = CRANE_STOP.get().defaultBlockState().setValue(CraneStopBlock.AXIS, Direction.Axis.X);
        t.setBlock(A, marker);
        t.setBlock(B, marker);
        card(t, A, 4);
        card(t, B, 2);
        t.setBlock(BOILER, STEAM_GENERATOR.get().defaultBlockState()
                .setValue(SteamGeneratorBlock.FACING, Direction.EAST).setValue(SteamGeneratorBlock.CHARGE, 7));
        t.setBlock(MOTOR.west(), POWER_CABLE.get());
        t.setBlock(MOTOR, BRIDGE_CRANE.get().defaultBlockState().setValue(BridgeCraneBlock.FACING, Direction.EAST));
        var crane = t.getBlockEntity(MOTOR, BridgeCraneEntity.class);
        t.onEachTick(new Runnable() {
            int stage, ticksA, ticksB;

            @Override public void run() {
                var cargo = crane.cargo();
                var status = crane.status();
                int sentA = near.countItem(Items.COPPER_INGOT);
                int sentB = far.countItem(Items.COPPER_INGOT);
                int copper = source.countItem(Items.COPPER_INGOT) + sentA + sentB;
                t.assertValueEqual(copper + (cargo.is(Items.COPPER_INGOT) ? cargo.getCount() : 0), 9, "逐刻核铜，含夹爪");
                t.assertValueEqual(tail.countItem(Items.COPPER_INGOT), 0, "指定货不溢入尾仓");
                int iron = source.countItem(Items.IRON_INGOT) + tail.countItem(Items.IRON_INGOT);
                t.assertValueEqual(iron + (cargo.is(Items.IRON_INGOT) ? cargo.getCount() : 0), 2, "未指定的铁只入尾仓");
                if (t.getBlockState(A).getValue(CraneStopBlock.ARRIVAL)) {
                    ticksA++;
                    t.assertValueEqual(sentA, 4, "近站签收不得早报");
                }
                if (t.getBlockState(B).getValue(CraneStopBlock.ARRIVAL)) {
                    ticksB++;
                    t.assertValueEqual(sentB, 2, "远站签收不得早报");
                }
                if (stage == 0 && !cargo.isEmpty()) {
                    t.assertValueEqual(crane.travel().span(), 2, "近站优先");
                    t.assertValueEqual(cargo.getCount(), 3, "只提缺口");
                    card(t, A, 0);
                    stage++;
                } else if (stage == 1 && status == BridgeCraneEntity.Status.STATION_CHANGED) {
                    t.assertValueEqual(sentA, 1, "中途撤单不松爪");
                    card(t, A, 4);
                    t.setBlock(A.above(), Blocks.REDSTONE_BLOCK);
                    stage++;
                } else if (stage == 2 && status == BridgeCraneEntity.Status.STATION_HELD) {
                    t.assertValueEqual(cargo.getCount(), 3, "红石停靠不掉货");
                    t.setBlock(A.above(), Blocks.AIR);
                    stage++;
                } else if (stage == 3 && tail.countItem(Items.IRON_INGOT) == 2
                        && crane.travel().phase() == OverheadTravel.Phase.HOME) {
                    t.assertValueEqual(sentA, 4, "近站上限");
                    t.assertValueEqual(sentB, 2, "远站上限");
                    t.assertValueEqual(ticksA, 10, "近站只报半秒");
                    t.assertValueEqual(ticksB, 10, "远站只报半秒");
                    t.assertValueEqual(source.countItem(Items.COPPER_INGOT), 3, "多余铜留在源仓");
                    int rest = EnergyBuffer.storedJ(t.getLevel(), t.absolutePos(BOILER), t.getBlockState(BOILER));
                    t.assertValueEqual(rest, 28_000 - 1_700 - 2_900 - 4_100, "2 + 4 + 6 格实耗，不按全梁预扣");
                    t.succeed();
                }
            }
        });
    }
}
