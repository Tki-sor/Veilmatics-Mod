package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.ModuleIssue.*;
import static io.github.tki_sor.veilmatics.simulation.RainDeck.*;
import static net.minecraft.core.Direction.*;

import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.simulation.RainLayout.Cut;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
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
public final class CanopyPermitTest {
    private static final Identifier KEY = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "hydraulic_roof_fitting");

    @SubscribeEvent public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, r -> r.register(KEY, CanopyPermitTest::install));
    }

    @SubscribeEvent public static void register(RegisterGameTestsEvent event) {
        var template = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");
        var test = new TestData<>(event.registerEnvironment(KEY), template, 60, 0, true);
        event.registerTest(KEY, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, KEY), test));
    }

    private static <T> T wire(net.minecraft.network.codec.StreamCodec<io.netty.buffer.ByteBuf,T> codec, T value) {
        var bytes = io.netty.buffer.Unpooled.buffer();
        try {
            codec.encode(bytes,value);
            var result = codec.decode(bytes);
            if (!value.equals(result) || bytes.isReadable()) throw new AssertionError("Drawing packet lost a field");
            return result;
        } finally {
            bytes.release();
        }
    }

    private static CanopyPermit.Reply ask(FakePlayer worker, BlockPos hub, Cut cut, long token) {
        worker.tickCount += 3;
        var site = CanopyPermit.survey(worker.level(), hub);
        var request = new CanopyPermit.Ask(worker.tickCount, hub, cut.flags(), site, token);
        var reply = CanopyPermit.process(worker, wire(CanopyPermit.Ask.CODEC, request));
        return wire(CanopyPermit.Reply.CODEC, reply);
    }

    private static void install(GameTestHelper t) {
        var level = t.getLevel();
        var drain = new BlockPos(4, 4, 4);
        var hub = t.absolutePos(drain);
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++)
            t.setBlock(drain.offset(dx, -3, dz), MILL_FLOOR.get());
        var worker = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "roofer"));
        worker.setPos(Vec3.atBottomCenterOf(hub.below(2).north(3)));
        var reach = worker.getAttribute(Attributes.BLOCK_INTERACTION_RANGE);
        WorkshopReach.update(reach, true);
        try {
            var bag = worker.getInventory();
            var item = RAIN_TROUGH_ITEM.get();
            var wide = new Cut(0);
            var narrow = wide.tap(CENTER);
            t.setBlock(drain, RAIN_CROWN.get());
            bag.setItem(0, new ItemStack(item, 23));
            t.assertValueEqual(ask(worker, hub, wide, 0).issue(), SUPPORT, "No tank, no drawing");
            t.setBlock(drain.below(), SURGE_TANK.get());
            t.assertValueEqual(ask(worker, hub, new Cut(HUB), 0).issue(), SIZE, "No forged hub");
            var bid = ask(worker, hub, wide, 0);
            t.assertTrue(bid.issue() == STOCK && bid.missing() == 1 && bid.ticket() == 0,
                    "Short one, never install part of a roof: " + bid);
            bag.setItem(12, new ItemStack(item, 4));
            bid = ask(worker, hub, wide, 0);
            t.assertTrue(bid.issue() == CLEAR && bid.ticket() > 0, "Quote all panels: " + bid);
            t.assertValueEqual(ask(worker, hub, narrow, bid.ticket()).issue(), CHANGED, "Cannot shrink after survey");
            t.assertValueEqual(ask(worker, hub, wide, bid.ticket()).issue(), EXPIRED, "Cannot replay quote");
            bid = ask(worker, hub, wide, 0);
            t.setBlock(drain.east(), PIER_COLUMN.get());
            t.assertValueEqual(ask(worker, hub, wide, bid.ticket()).issue(), CHANGED, "New pier forces redraw");
            t.assertTrue(level.isEmptyBlock(hub.west()) && bag.countItem(item) == 27, "No partial payment");
            t.setBlock(drain.east(), Blocks.AIR);
            bid = ask(worker, hub, narrow, 0);
            var result = ask(worker, hub, narrow, bid.ticket());
            t.assertTrue(result.issue() == CLEAR && result.ticket() == 0, "Fit a 3x3 starter roof: " + result);
            t.assertValueEqual(bag.countItem(item), 19, "Exactly eight items");
            var old = level.getBlockState(hub.north().east());
            t.assertTrue(old.getValue(RainTroughBlock.FACING) == WEST, "Old outlet");
            // A neighbouring half-finished bay points into this roof. Do
            // not capture it silently; a deliberate blank also survives.
            t.setBlock(drain.east(3), RAIN_TROUGH.get().defaultBlockState().setValue(RainTroughBlock.FACING, WEST));
            var gap = wide.axis().tap(index(-2, 2));
            bid = ask(worker, hub, gap, 0);
            t.assertValueEqual(ask(worker, hub, gap, bid.ticket()).issue(), CLEAR, "Extend around two omissions");
            t.assertValueEqual(bag.countItem(item), 5, "Paid for 14 panels, not old or skipped ones");
            t.assertTrue(level.isEmptyBlock(hub.east(2)) && level.isEmptyBlock(hub.west(2).south(2))
                    && level.getBlockState(hub.north().east()) == old, "Old directions and both openings");
            t.setBlock(drain.east(3), Blocks.AIR);
            bid = ask(worker, hub, wide, 0);
            t.assertValueEqual(ask(worker, hub, wide, bid.ticket()).issue(), CLEAR, "Patch both blanks");
            t.assertValueEqual(bag.countItem(item), 3, "Full deck costs 24");
            bag.clearContent();
            bag.setItem(0, new ItemStack(item, 3));
            t.assertValueEqual(ask(worker, hub, wide, 0).issue(), EMPTY, "Already built");
            t.setBlock(drain.west(), Blocks.AIR);
            bid = ask(worker, hub, wide, 0);
            t.assertValueEqual(ask(worker, hub, wide, bid.ticket()).issue(), CLEAR, "Fix one broken gutter");
            t.assertValueEqual(bag.countItem(item), 2, "Only the missing piece");
            for (int i = 0; i < AREA; i++) if (i != CENTER) {
                var tile = RainCrownBlock.tile(hub, i);
                t.assertTrue(hub.equals(RainTroughBlock.drain(level, tile)), "Actual path to outlet " + i);
            }
            t.assertValueEqual(ProcessBuffer.water(level, hub.below()), 0, "No water fabricated");
        } finally {
            WorkshopReach.update(reach, false);
        }
        t.succeed();
    }
}
