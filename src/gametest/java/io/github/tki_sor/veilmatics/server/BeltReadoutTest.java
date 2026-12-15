package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.BELT;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.POWER_PROBE;

import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.BeltReadout.Probe;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class BeltReadoutTest {
    private static final Identifier TEST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "meter_belt_deliveries");
    private static final Identifier TEMPLATE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");
    private static final BlockPos SITE = new BlockPos(7, 3, 6);
    private BeltReadoutTest() {}

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> registry.register(TEST, BeltReadoutTest::check));
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var data = new TestData<>(event.registerEnvironment(TEST), TEMPLATE, 200, 0, true);
        event.registerTest(TEST, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, TEST), data));
    }

    private static void check(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(SITE);
        test.setBlock(SITE, BELT.get());
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "belt-probe"));
        var near = Vec3.atBottomCenterOf(pos.south(2));
        player.setPos(near);
        var read = new Probe(pos, 11);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(POWER_PROBE.get()));
        test.assertTrue(BeltReadout.read(player, read) == null, "Factory view required");
        WorkshopReach.update(player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE), true);
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        test.assertTrue(BeltReadout.read(player, read) == null, "Probe required");
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(POWER_PROBE.get()));
        var sample = BeltReadout.read(player, read);
        test.assertTrue(sample != null && sample.ticket() == 11 && sample.spans() == 0
                && sample.samples() == 0 && sample.pos().equals(pos), "Fresh sample starts empty");
        test.setBlock(SITE.south(), Blocks.STONE);
        test.setBlock(SITE.south().above(), Blocks.STONE);
        test.assertTrue(BeltReadout.read(player, read) == null, "Do not observe through walls");
        test.setBlock(SITE.south(), Blocks.AIR);
        test.setBlock(SITE.south().above(), Blocks.AIR);
        player.setPos(near.add(12, 0, 0));
        test.assertTrue(BeltReadout.read(player, read) == null, "Do not measure remotely");
        player.setPos(near);
        test.runAfterDelay(20, () -> {
            var empty = BeltReadout.read(player, read);
            test.assertTrue(empty != null && empty.spans() == 2 && empty.samples() == 0, "One second idle");
            test.setBlock(SITE, Blocks.AIR);
            test.assertTrue(BeltReadout.read(player, read) == null, "A removed belt cannot be read");
            test.setBlock(SITE, BELT.get());
            var fresh = BeltReadout.read(player, read);
            test.assertTrue(fresh != null && fresh.spans() == 0, "Replacement cannot inherit samples");
            test.succeed();
        });
    }
}
