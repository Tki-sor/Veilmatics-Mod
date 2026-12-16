package io.github.tki_sor.veilmatics.gametest;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.BELT;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.SPUR_ARM;
import static io.github.tki_sor.veilmatics.server.TransportBlock.Slope.FLAT;

import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.TransportBlockEntity;
import io.github.tki_sor.veilmatics.server.BeltSeam;
import io.github.tki_sor.veilmatics.server.SpurArmBlock;
import io.github.tki_sor.veilmatics.server.SpurArmEntity;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// A slotted fork never owns the item under its pad. Verify the bed itself,
/// the optional spur, and both receiving boxes on either side of a jam.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class SpurArmGameTests {
    private static final Identifier CAM = id("spur_ratchet");
    private static final Identifier STOP = id("spur_bypass");
    private static final Identifier PAIR = id("spur_pairs");
    private static final Identifier CLIP = id("spur_retrofit");

    private SpurArmGameTests() {}

    private static Identifier id(String key) { return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, key); }

    @SubscribeEvent public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            registry.register(CAM, SpurArmGameTests::ratio);
            registry.register(STOP, SpurArmGameTests::bypass);
            registry.register(PAIR, SpurArmGameTests::pairs);
            registry.register(CLIP, SpurArmGameTests::retrofit);
        });
    }

    @SubscribeEvent public static void tests(RegisterGameTestsEvent event) {
        var environment = event.registerEnvironment(CAM);
        for (var key : List.of(CAM, STOP, CLIP, PAIR)) {
            var data = new TestData<>(environment, id("workshop_test"), 560, 0, true);
            event.registerTest(key, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, key), data));
        }
    }

    private static final BlockPos START = new BlockPos(1, 1, 1);
    private static final BlockPos MIRROR = new BlockPos(3, 1, 3);

    private record Lane(GameTestHelper test, BlockPos at, Direction spur, BarrelBlockEntity in,
                        BarrelBlockEntity main, BarrelBlockEntity out) {
        void setup(int cam) {
            test.setBlock(at.above(), SPUR_ARM.get().defaultBlockState()
                    .setValue(SpurArmBlock.FACING, spur).setValue(SpurArmBlock.CAM, cam));
        }

        void supply(int n) { in.setItem(0, new ItemStack(Items.IRON_INGOT, n)); }

        int bed(BlockPos p) {
            var cargo = test.getBlockEntity(p, TransportBlockEntity.class).cargo();
            test.assertTrue(cargo.isEmpty() || cargo.is(Items.IRON_INGOT), "支路不接收用于封仓的石料");
            return cargo.getCount();
        }

        void total(int n) {
            test.assertValueEqual(in.countItem(Items.IRON_INGOT) + main.countItem(Items.IRON_INGOT)
                    + out.countItem(Items.IRON_INGOT) + bed(at) + bed(at.relative(spur)), n, "无丢件、无二次投递");
            test.assertItemEntityNotPresent(Items.IRON_INGOT);
        }

        void verify(int a, int b) {
            total(a + b);
            test.assertValueEqual(main.countItem(Items.IRON_INGOT), a, "直行实收");
            test.assertValueEqual(out.countItem(Items.IRON_INGOT), b, "侧送实收");
        }
    }

    private static Lane line(GameTestHelper test, BlockPos at, Direction through, Direction spur, boolean fast) {
        var in = store(test, at.relative(through.getOpposite()));
        var main = store(test, at.relative(through));
        var out = store(test, at.relative(spur, 2));
        var belt = BELT.get().defaultBlockState().setValue(TransportBlock.SLOPE, FLAT)
                .setValue(TransportBlock.UPGRADED, fast);
        test.setBlock(at, belt.setValue(TransportBlock.FACING, through));
        test.setBlock(at.relative(spur), belt.setValue(TransportBlock.FACING, spur));
        return new Lane(test, at, spur, in, main, out);
    }

    private static BarrelBlockEntity store(GameTestHelper test, BlockPos at) {
        test.setBlock(at, Blocks.BARREL);
        return test.getBlockEntity(at, BarrelBlockEntity.class);
    }

    private static void ratio(GameTestHelper test) {
        var a = line(test, START, Direction.EAST, Direction.SOUTH, false);
        var b = line(test, MIRROR, Direction.WEST, Direction.NORTH, true);
        a.setup(0);
        b.setup(1);
        a.supply(6);
        b.supply(6);
        test.startSequence().thenExecuteAfter(20, () -> {
            a.total(6);
            b.total(6);
            var pos = START.above();
            var arm = test.getBlockEntity(pos, SpurArmEntity.class);
            var registries = test.getLevel().registryAccess();
            var loaded = BlockEntity.loadStatic(test.absolutePos(pos), test.getBlockState(pos),
                    arm.saveWithFullMetadata(registries), registries);
            test.assertTrue(loaded instanceof SpurArmEntity saved && saved.branchDue(),
                    "存读保留下件应去的支路，不存货物");
        }).thenExecuteAfter(110, () -> {
            a.verify(3, 3);
            b.verify(4, 2);
            a.setup(2);
            b.setup(3);
            a.supply(10);
            b.supply(10);
        }).thenExecuteAfter(216, () -> {
            a.verify(3 + 8, 3 + 2);
            b.verify(4 + 10, 2);
        }).thenSucceed();
    }

    private static void fill(BarrelBlockEntity box) {
        for (int i = 0; i < box.getContainerSize(); i++)
            box.setItem(i, new ItemStack(Items.COBBLESTONE, 64));
    }

    private static void pairs(GameTestHelper test) {
        var a = line(test, START, Direction.EAST, Direction.SOUTH, false);
        a.setup(4);
        fill(a.out);
        a.supply(12);
        test.startSequence().thenExecuteAfter(140, () -> {
            a.total(12);
            var head = test.getBlockEntity(START.above(), SpurArmEntity.class);
            test.assertValueEqual(a.main.countItem(Items.IRON_INGOT), 2, "甲线只领第一对");
            test.assertValueEqual(a.bed(START.south()), 1, "乙线先领一片");
            test.assertValueEqual(a.bed(START), 1, "另一片留在原带，不因堵塞错送到甲线");
            test.assertValueEqual(head.teeth(), 3, "第二对实收一件，第四齿待命");
            var belt = test.getBlockEntity(START, TransportBlockEntity.class);
            test.assertTrue(!head.mainStopped() && head.sideStopped()
                    && head.heldLine(test.getLevel().getGameTime()) == Direction.EAST, "只亮侧线");
            test.assertTrue(head.heldLine(belt.receivedAt() + belt.travelTicks()) == null, "新件到位不沿用旧止挡");
            var registries = test.getLevel().registryAccess();
            var saved = BlockEntity.loadStatic(test.absolutePos(START.above()), test.getBlockState(START.above()),
                    head.saveWithFullMetadata(registries), registries);
            test.assertTrue(saved instanceof SpurArmEntity copy && copy.branchDue() && copy.teeth() == 3,
                    "重进时仍补乙线第二片");
            a.out.clearContent();
        }).thenExecuteAfter(240, () -> {
            a.verify(6, 6);
            var head = test.getBlockEntity(START.above(), SpurArmEntity.class);
            test.assertTrue(!head.mainStopped() && !head.sideStopped(), "通料后两侧复位");
        }).thenSucceed();
    }

    private static void bypass(GameTestHelper test) {
        var a = line(test, START, Direction.EAST, Direction.SOUTH, false);
        a.setup(0);
        fill(a.main);
        test.setBlock(START.above().west(), Blocks.REDSTONE_BLOCK);
        a.supply(4);
        test.startSequence().thenExecuteAfter(40, () -> {
            a.total(4);
            test.assertValueEqual(a.bed(START), 1, "红石只准直行，主仓已满时在原带保留货物");
            test.assertValueEqual(a.bed(START.south()), 0, "锁住侧线");
            test.setBlock(START.above().west(), Blocks.AIR);
        }).thenExecuteAfter(100, () -> {
            a.verify(0, 4);
            a.out.clearContent();
            fill(a.out);
            a.supply(3);
        }).thenExecuteAfter(80, () -> {
            a.total(3);
            test.assertValueEqual(a.bed(START), 1, "两路封仓时主带停");
            test.assertValueEqual(a.bed(START.south()), 1, "两路封仓时侧带停");
            var head = test.getBlockEntity(START.above(), SpurArmEntity.class);
            test.assertValueEqual(head.teeth(), 0, "失败试投不推进棘齿");
            test.assertTrue(head.mainStopped() && head.sideStopped(), "双路拒收，两侧止挡同时亮");
            a.out.clearContent();
            a.main.clearContent();
        }).thenExecuteAfter(100, () -> a.verify(1, 2)).thenSucceed();
    }

    private static void retrofit(GameTestHelper test) {
        var a = line(test, START, Direction.EAST, Direction.SOUTH, false);
        var level = test.getLevel();
        var origin = test.absolutePos(START);
        for (var side : List.of(Direction.NORTH, Direction.SOUTH)) {
            var hit = new BlockHitResult(Vec3.atCenterOf(origin).add(0, 0, .31 * side.getStepZ()),
                    Direction.UP, origin, false);
            var stack = SPUR_ARM.get().asItem().getDefaultInstance();
            var held = new BlockPlaceContext(level, null, InteractionHand.MAIN_HAND, stack, hit);
            var state = SPUR_ARM.get().getStateForPlacement(held);
            test.assertTrue(state != null && SpurArmBlock.sideTo(state, side), "点左向左、点右向右");
        }
        a.supply(2);
        test.startSequence().thenExecuteAfter(9, () -> {
            test.assertValueEqual(a.bed(START), 1, "在带中间夹装");
            a.setup(0);
            test.assertValueEqual(a.bed(START), 1, "夹装不弹料");
            var spur = START.south();
            test.setBlock(spur, Blocks.AIR);
            var suggested = BeltSeam.suggest(level, test.absolutePos(spur), Direction.WEST, Direction.WEST,
                    (p, b, d) -> 0);
            test.assertValueEqual(suggested, Direction.SOUTH, "拨叉引导侧带走向");
            // A passing parallel line is not a valid spur.
            test.setBlock(spur, BELT.get().defaultBlockState().setValue(TransportBlock.FACING, Direction.EAST));
        }).thenExecuteAfter(62, () -> {
            a.verify(2, 0);
            a.supply(1);
        }).thenExecuteAfter(10, () -> {
            a.total(3);
            test.setBlock(START.above(), Blocks.AIR);
            test.assertBlockPresent(BELT.get(), START);
        }).thenExecuteAfter(62, () -> a.verify(3, 0)).thenSucceed();
    }
}
