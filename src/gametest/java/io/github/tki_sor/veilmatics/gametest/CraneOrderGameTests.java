package io.github.tki_sor.veilmatics.gametest;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.BridgeCraneBlock;
import io.github.tki_sor.veilmatics.server.BridgeCraneEntity;
import io.github.tki_sor.veilmatics.server.CraneRailBlock;
import io.github.tki_sor.veilmatics.server.CraneStopBlock;
import io.github.tki_sor.veilmatics.server.CraneStopEntity;
import io.github.tki_sor.veilmatics.server.EnergyBuffer;
import io.github.tki_sor.veilmatics.server.ParcelItem;
import io.github.tki_sor.veilmatics.server.SteamGeneratorBlock;
import io.github.tki_sor.veilmatics.simulation.OverheadTravel;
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

/// Two signed columns and one ordinary endpoint on the same real, powered rail.
/// Buttons, cards and bins are accessed just like the player's, not via a test-only route.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class CraneOrderGameTests {
    private static final Identifier ID = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "crane_replenish");
    private static final Identifier LOTS = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "crane_band_receipt");
    private static final BlockPos MOTOR = new BlockPos(3, 2, 5);
    private static final BlockPos BOILER = MOTOR.west(2);
    private static final BlockPos A = MOTOR.east(2).above();
    private static final BlockPos B = MOTOR.east(4).above();

    private CraneOrderGameTests() {}

    @SubscribeEvent public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            registry.register(ID, CraneOrderGameTests::line);
            registry.register(LOTS, CraneOrderGameTests::lots);
        });
    }

    @SubscribeEvent public static void registerTests(RegisterGameTestsEvent event) {
        var template = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");
        for (var id : new Identifier[] { ID, LOTS }) {
            var data = new TestData<>(event.registerEnvironment(id), template, 650, 0, true);
            event.registerTest(id, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, id), data));
        }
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
