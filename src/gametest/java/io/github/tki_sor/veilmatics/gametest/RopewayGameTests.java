package io.github.tki_sor.veilmatics.gametest;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.EnergyBuffer;
import io.github.tki_sor.veilmatics.server.RopeMastBlock;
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
        });
    }

    @SubscribeEvent public static void registerTests(RegisterGameTestsEvent event) {
        var template = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");
        for (var id : new Identifier[] { ID, CUT, MAST }) {
            var data = new TestData<>(event.registerEnvironment(id), template, 380, 0, true);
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
                    t.assertValueEqual(energy(t), 28_000 - PROFILE.energyJ(16, 10), "双斗共一份上坡差额");
                    high.clearContent();
                    stage = 4;
                } else if (stage == 4 && high.countItem(Items.IRON_INGOT) == 7) {
                    t.assertValueEqual(low.countItem(Items.QUARTZ), 10, "不可重复签收");
                    t.assertValueEqual(high.countItem(Items.COPPER_INGOT), 16, "第一趟整斗入库");
                    t.assertValueEqual(energy(t), 28_000 - PROFILE.energyJ(16,10) - PROFILE.energyJ(7,0), "空斗回程");
                    t.assertTrue(!a.otherLane() && !b.otherLane(), "两趟轮换归位");
                    t.succeed();
                }
            }
        });
    }
}
