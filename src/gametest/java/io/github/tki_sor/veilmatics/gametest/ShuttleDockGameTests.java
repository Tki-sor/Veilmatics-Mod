package io.github.tki_sor.veilmatics.gametest;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.EnergyBuffer;
import io.github.tki_sor.veilmatics.server.ShuttleDockEntity;
import io.github.tki_sor.veilmatics.server.ShuttleDockEntity.State;
import io.github.tki_sor.veilmatics.server.SteamGeneratorBlock;
import io.github.tki_sor.veilmatics.server.ShuttleDockBlock;
import io.github.tki_sor.veilmatics.simulation.RailBill;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.level.block.RailBlock;
import net.minecraft.world.level.block.DetectorRailBlock;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.block.state.properties.RailShape;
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

/// An ordinary minecart must roll to the opposite buffer and return under
/// vanilla physics. No cart teleport, launch task or item injection after dispatch.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class ShuttleDockGameTests {
    private static final Identifier LOAD = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "shuttle_return");
    private static final Identifier BLOCK = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "shuttle_hold");
    private static final Identifier SEALED = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "shuttle_sealed");
    private static final Identifier TOPUP = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "siding_fill");
    private static final Identifier RESERVE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "siding_reserve");
    private static final Identifier PASS = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "siding_pass");
    private static final BlockPos A = new BlockPos(2, 2, 4);
    private static final BlockPos B = A.east(6);
    private ShuttleDockGameTests() {}

    @SubscribeEvent public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            registry.register(TOPUP, t -> siding(t, true, false));
            registry.register(RESERVE, t -> siding(t, false, false));
            registry.register(PASS, t -> siding(t, true, true));
            registry.register(SEALED, ShuttleDockGameTests::sealed);
            registry.register(LOAD, t -> run(t, false));
            registry.register(BLOCK, t -> run(t, true));
        });
    }

    @SubscribeEvent public static void registerTests(RegisterGameTestsEvent event) {
        var template = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");
        for (var id : new Identifier[] { LOAD, BLOCK, SEALED, TOPUP, RESERVE, PASS }) {
            var data = new TestData<>(event.registerEnvironment(id), template, 360, 0, true);
            event.registerTest(id, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, id), data));
        }
    }

    private static void adjust(GameTestHelper t, FakePlayer player, BlockPos where, boolean sample) {
        var pos = t.absolutePos(where);
        player.setPos(Vec3.atBottomCenterOf(pos.south(2).below()));
        player.setShiftKeyDown(sample);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.SOUTH, pos, false);
        var result = player.gameMode.useItemOn(player, t.getLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit);
        t.assertTrue(result.consumesAction(), "空手换挡 " + where + " sample=" + sample + " → " + result);
    }

    private static int energy(GameTestHelper t, BlockPos dock) {
        var source = dock.north(2);
        return EnergyBuffer.storedJ(t.getLevel(), t.absolutePos(source), t.getBlockState(source));
    }

    private static ShuttleDockEntity dock(GameTestHelper t, BlockPos p, Direction out) {
        t.setBlock(p.north(2), STEAM_GENERATOR.get().defaultBlockState()
                .setValue(SteamGeneratorBlock.FACING, Direction.SOUTH).setValue(SteamGeneratorBlock.CHARGE, 7));
        t.setBlock(p.north(), POWER_CABLE.get());
        t.setBlock(p, SHUTTLE_DOCK.get().defaultBlockState().setValue(ShuttleDockBlock.FACING, out));
        return t.getBlockEntity(p, ShuttleDockEntity.class);
    }

    private static void sealed(GameTestHelper t) {
        var source = A.west();
        t.setBlock(source, WORKS_CRATE.get());
        var bay = t.getBlockEntity(source, BarrelBlockEntity.class);
        bay.setItem(0, new ItemStack(Items.IRON_INGOT, 64));
        for (int i = 1; i <= 3; ++i) {
            var rail = A.east(i);
            t.setBlock(rail.below(), Blocks.STONE);
            t.setBlock(rail, Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE, RailShape.EAST_WEST));
        }
        dock(t, A, Direction.EAST);
        var wagon = new MinecartChest(EntityTypes.CHEST_MINECART, t.getLevel());
        wagon.setContainerLootTable(BuiltInLootTables.ABANDONED_MINESHAFT);
        wagon.setPos(Vec3.atBottomCenterOf(t.absolutePos(A.east())).add(0, .08, 0));
        t.assertTrue(t.getLevel().addFreshEntity(wagon), "遗迹运输矿车");
        t.runAfterDelay(40, () -> {
            t.assertValueEqual(energy(t,A), 28_000, "未开箱不耗电");
            t.assertValueEqual(bay.countItem(Items.IRON_INGOT), 64, "未开箱不装车");
            t.assertTrue(wagon.getContainerLootTable() == BuiltInLootTables.ABANDONED_MINESHAFT, "不提前生成战利品");
            t.succeed();
        });
    }

    private static void run(GameTestHelper t, boolean block) {
        var source = A.west();
        var dest = B.east();
        t.setBlock(source, WORKS_CRATE.get());
        t.setBlock(dest, WORKS_CRATE.get());
        var from = t.getBlockEntity(source, BarrelBlockEntity.class);
        var to = t.getBlockEntity(dest, BarrelBlockEntity.class);
        var personal = new ItemStack(Items.DIAMOND);
        personal.set(DataComponents.CUSTOM_NAME, Component.literal("private"));
        from.setItem(0, personal);
        from.setItem(1, new ItemStack(Items.IRON_INGOT, 32));
        from.setItem(2, new ItemStack(Items.COPPER_INGOT, 16));
        for (int i = 1; i < 6; i++) {
            var pos = A.east(i);
            t.setBlock(pos.below(), Blocks.STONE);
            t.setBlock(pos, Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE, RailShape.EAST_WEST));
        }
        var a = dock(t, A, Direction.EAST);
        var b = dock(t, B, Direction.WEST);
        var worker = new FakePlayer(t.getLevel(), new GameProfile(UUID.randomUUID(), "shuttle"));
        worker.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.COPPER_INGOT));
        adjust(t, worker, A, true);
        worker.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        for (int i = 0; i < 12 && b.limit() != 0; i++) adjust(t, worker, B, false);
        t.assertValueEqual(b.limit(), 0, "收货站");
        var cart = new MinecartChest(EntityTypes.CHEST_MINECART, t.getLevel());
        cart.setPos(Vec3.atBottomCenterOf(t.absolutePos(A.east())).add(0, .08, 0));
        t.assertTrue(t.getLevel().addFreshEntity(cart), "原版运输矿车");
        if (block) {
            t.setBlock(A.south(), Blocks.REDSTONE_BLOCK);
            for (int i = 0; i < to.getContainerSize(); i++) to.setItem(i, new ItemStack(Items.STONE, 64));
        }
        t.onEachTick(new Runnable() {
            int stage;
            int age;
            @Override public void run() {
                age++;
                int cargo = cart.countItem(Items.COPPER_INGOT);
                int remainder = from.countItem(Items.COPPER_INGOT);
                int arrived = to.countItem(Items.COPPER_INGOT);
                t.assertValueEqual(remainder + cargo + arrived, 16, "每刻核对在途和两端");
                t.assertValueEqual(from.countItem(Items.DIAMOND), 1, "私人件不装车");
                t.assertValueEqual(from.countItem(Items.IRON_INGOT), 32, "副手选铜");
                if (block && stage == 0 && age == 25) {
                    t.assertValueEqual(a.state(), State.HELD, "站端刹车");
                    t.assertValueEqual(cargo, 0, "未进货");
                    t.setBlock(A.south(), Blocks.AIR);
                    t.setBlock(A.east().above(), Blocks.GLASS);
                    stage = 1;
                } else if (stage == 1 && age == 45) {
                    t.assertValueEqual(a.state(), State.ROOF, "限高");
                    t.assertValueEqual(energy(t, A), 28_000, "制动与限高不耗电");
                    t.setBlock(A.east().above(), Blocks.AIR);
                    stage = 2;
                } else if (stage == 2 && cargo == 8) {
                    t.setBlock(A.east(2), Blocks.AIR);
                    stage = 3;
                } else if (stage == 3 && a.state() == State.JAM) {
                    t.assertValueEqual(cargo, 16, "车内保留");
                    t.assertValueEqual(energy(t,A), 28_000 - RailBill.JOULES * 2, "断轨不扣返程的钱");
                    t.setBlock(A.east(2), Blocks.RAIL.defaultBlockState()
                            .setValue(RailBlock.SHAPE, RailShape.EAST_WEST));
                    stage = 4;
                } else if (stage == 4 && b.state() == State.FULL) {
                    t.assertValueEqual(cargo, 16, "目标满仓不能预扣");
                    t.assertValueEqual(energy(t,B), 28_000, "满仓不计费");
                    to.clearContent();
                    stage = 5;
                }
                if (age == 235) t.assertTrue(arrived == 16, "未交齐：" + stage + "/" + a.state() + "/" +
                        b.state() + "/" + cart.position() + " cargo=" + cargo);
                if (arrived == 16 && cargo == 0 && a.state() == State.STOCK) {
                    t.assertTrue(!block || stage == 5, "完整中断序列");
                    t.assertTrue(cart.getCurrentBlockPosOrRailBelow().equals(t.absolutePos(A.east())), "空车折返");
                    t.assertValueEqual(energy(t, A), 28_000 - 3 * RailBill.JOULES, "装车与出发");
                    t.assertValueEqual(energy(t, B), 28_000 - 3 * RailBill.JOULES, "卸车与回程");
                    t.succeed();
                }
            }
        });
    }

    private static void siding(GameTestHelper t, boolean unloading, boolean full) {
        var pos = A.east(2);
        var rear = pos.west();
        var rail = pos.east();
        int direction = unloading ? 1 : -1;
        for (int z = -3; z <= 4; z++) {
            var cell = rail.south(z);
            t.setBlock(cell.below(), Blocks.STONE);
            t.setBlock(cell, z == 0 ? Blocks.DETECTOR_RAIL.defaultBlockState()
                    .setValue(DetectorRailBlock.SHAPE, RailShape.NORTH_SOUTH)
                    : Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE, RailShape.NORTH_SOUTH));
        }
        t.setBlock(rear, WORKS_CRATE.get());
        var bay = t.getBlockEntity(rear, BarrelBlockEntity.class);
        bay.setItem(0, new ItemStack(Items.COPPER_INGOT, full ? 16 : unloading ? 4 : 27));
        var body = dock(t, pos, Direction.EAST);
        t.setBlock(pos.above(), WAYSIDE_LOADER.get().defaultBlockState().setValue(ShuttleDockBlock.FACING, Direction.EAST));
        var worker = new FakePlayer(t.getLevel(), new GameProfile(UUID.randomUUID(), "siding"));
        worker.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.COPPER_INGOT));
        adjust(t, worker, pos, true);
        worker.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        if (unloading) for (int i = 0; i < 12 && body.limit() != 0; i++) adjust(t, worker, pos, false);
        t.assertValueEqual(body.limit(), unloading ? 0 : 16, "调挡");
        var cart = new MinecartChest(EntityTypes.CHEST_MINECART, t.getLevel());
        var center = Vec3.atBottomCenterOf(t.absolutePos(rail));
        cart.setPos(center.add(0, .08, -2 * direction));
        cart.setDeltaMovement(0, 0, .34 * direction);
        cart.setItem(0, new ItemStack(Items.IRON_INGOT, 3));
        if (unloading) cart.setItem(1, new ItemStack(Items.COPPER_INGOT, 24));
        t.assertTrue(t.getLevel().addFreshEntity(cart), "原版运输矿车");
        t.onEachTick(new Runnable() {
            int age;
            int stopped = -1;
            int withdrawn;
            @Override public void run() {
                age++;
                int stock = bay.countItem(Items.COPPER_INGOT), cargo = cart.countItem(Items.COPPER_INGOT);
                t.assertValueEqual(cart.countItem(Items.IRON_INGOT), 3, "只动签样");
                t.assertValueEqual(stock + cargo + withdrawn, full ? 40 : unloading ? 28 : 27, "原料守恒");
                if (unloading && !full && stopped == -1 && cargo == 16) {
                    t.setBlock(pos.above().north(), Blocks.REDSTONE_BLOCK);
                    withdrawn = bay.removeItem(0, 8).getCount();
                    t.assertValueEqual(withdrawn, 8, "中途仓被取货");
                    stopped = age;
                }
                if (stopped != -1 && age <= stopped + 21) {
                    t.assertValueEqual(cargo, 16, "急停保留本车");
                    t.assertValueEqual(energy(t, pos), 28_000 - RailBill.JOULES, "停机不付费");
                    if (age == stopped + 21) t.setBlock(pos.above().north(), Blocks.AIR);
                }
                if ((cart.getZ() - center.z) * direction > 1.25) {
                    t.assertValueEqual(stock, full || !unloading ? 16 : 8, "不蚕食途中动态缺口");
                    t.assertValueEqual(cargo, full ? 24 : unloading ? 12 : 11, "分站留车");
                    t.assertValueEqual(energy(t, pos), 28_000 - (full ? 0 : 3 * RailBill.JOULES), "仅两次交货和一次放车");
                    t.succeed();
                }
                if (age == 130) t.fail("分站未出发 " + body.state() + " " + stock + "/" + cargo
                        + " @" + cart.position() + " v=" + cart.getDeltaMovement());
            }
        });
    }
}
