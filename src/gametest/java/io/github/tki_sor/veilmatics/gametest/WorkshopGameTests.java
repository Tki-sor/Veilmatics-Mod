package io.github.tki_sor.veilmatics.gametest;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.DemoWorkshop;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.TransportBlockEntity;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class WorkshopGameTests {
    private static final Identifier TEST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_repair");
    private static final Identifier TEMPLATE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");

    private WorkshopGameTests() {}

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> registry.register(TEST, WorkshopGameTests::repairLine));
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var environment = event.registerEnvironment(TEST);
        var data = new TestData<>(environment, TEMPLATE, 900, 0, true);
        event.registerTest(TEST, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, TEST), data));
    }

    private static void repairLine(GameTestHelper test) {
        BlockPos gap = new BlockPos(7, 1, 9);
        BlockPos worldGap = test.absolutePos(gap);
        DemoWorkshop.productionLine(test.getLevel(), worldGap);
        test.assertBlockPresent(Blocks.BARREL, gap.west(6).above(2));
        for (int i : new int[]{1, 2, 4, 5}) {
            test.assertBlockPresent(ContentRegistry.BELT.get(), gap.north(i));
            test.assertBlockProperty(gap.north(i), TransportBlock.FACING, Direction.NORTH);
        }
        var incoming = test.getBlockEntity(gap.north(2), TransportBlockEntity.class);
        var outgoing = test.getBlockEntity(gap.north(4), TransportBlockEntity.class);
        test.assertBlockPresent(ContentRegistry.WORKS_CRATE.get(), gap.north(6));
        var output = test.getBlockEntity(gap.north(6), BarrelBlockEntity.class);
        var player = test.makeMockPlayer(GameType.CREATIVE);
        player.snapTo(Vec3.atBottomCenterOf(worldGap.south()), 180, 28);
        var stack = ContentRegistry.BELT_ITEM.get().getDefaultInstance();
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var hit = new BlockHitResult(Vec3.atBottomCenterOf(worldGap), Direction.UP, worldGap.below(), false);
        test.startSequence()
                .thenWaitUntil(() -> test.assertBlockProperty(gap.west(), TransportBlock.OCCUPIED, true))
                .thenExecuteAfter(40, () -> {
                    test.assertTrue(incoming.cargo().isEmpty() && outgoing.cargo().isEmpty(), "缺口未修复时压机两侧都无料");
                    test.assertContainerEmpty(gap.north(6));
                    var context = new BlockPlaceContext(player, InteractionHand.MAIN_HAND, stack, hit);
                    ContentRegistry.BELT_ITEM.get().place(context);
                    test.assertBlockProperty(gap, TransportBlock.FACING, Direction.NORTH);
                    test.assertBlockProperty(gap, TransportBlock.SLOPE, TransportBlock.Slope.FLAT);
                })
                .thenWaitUntil(() -> test.assertTrue(incoming.cargo().is(Items.IRON_INGOT), "原料直接从带面进机"))
                .thenWaitUntil(() -> test.assertTrue(outgoing.cargo().is(ContentRegistry.IRON_PLATE.get()), "压头另一侧看见铁板"))
                .thenWaitUntil(() -> test.assertValueEqual(output.countItem(ContentRegistry.IRON_PLATE.get()), 8, "交付八张铁板"))
                .thenExecuteAfter(60, () -> {
                    test.assertContainerEmpty(gap.west(6).above(2));
                    for (int i = 0; i <= 5; i++) {
                        if (i != 3) test.assertBlockProperty(gap.north(i), TransportBlock.OCCUPIED, false);
                    }
                    test.assertItemEntityNotPresent(ContentRegistry.IRON_PLATE.get());
                    test.assertItemEntityNotPresent(Items.IRON_INGOT);
                    test.assertValueEqual(output.countItem(ContentRegistry.IRON_PLATE.get()), 8, "停机后数量不变");
                })
                .thenSucceed();
    }
}
