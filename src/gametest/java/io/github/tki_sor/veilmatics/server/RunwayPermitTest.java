package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.ModuleIssue.*;
import static net.minecraft.core.Direction.*;

import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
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
public final class RunwayPermitTest {
    private static final Identifier KEY = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "crane_survey");

    @SubscribeEvent public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, r -> r.register(KEY, RunwayPermitTest::install));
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

    private static RunwayPermit.Reply ask(FakePlayer player, BlockPos motor, BlockPos end, int old, long token) {
        player.tickCount += 3;
        var packet = new RunwayPermit.Ask(player.tickCount, motor, end, old, token);
        var reply = RunwayPermit.process(player, wire(RunwayPermit.Ask.CODEC, packet));
        return wire(RunwayPermit.Reply.CODEC, reply);
    }

    private static void install(GameTestHelper t) {
        var level = t.getLevel();
        var drive = new BlockPos(1, 4, 3);
        var origin = t.absolutePos(drive);
        for (int n = 0; n <= 6; n++) t.setBlock(drive.east(n).below(3), MILL_FLOOR.get());
        var worker = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "rigger"));
        worker.setPos(Vec3.atBottomCenterOf(origin.below(2)));
        var reach = worker.getAttribute(Attributes.BLOCK_INTERACTION_RANGE);
        WorkshopReach.update(reach, true);
        t.assertFalse(worker.hasInfiniteMaterials(), "Charge survival inventory");
        var bag = worker.getInventory();
        var rails = CRANE_RAIL_ITEM.get();
        bag.setItem(0, new ItemStack(rails, 2));
        t.setBlock(drive, BRIDGE_CRANE.get().defaultBlockState().setValue(BridgeCraneBlock.FACING, EAST));
        t.setBlock(drive.east(2).south(), PIER_COLUMN.get());
        var middle = origin.east(3);
        var end = origin.east(6);
        t.assertValueEqual(ask(worker, origin, middle, 0, 0).issue(), STOCK, "Short by one, never fit half a beam");
        bag.setItem(11, new ItemStack(rails, 7));
        t.assertValueEqual(ask(worker, origin, middle.south(), 0, 0).issue(), SIZE, "No sideways spur");
        t.assertValueEqual(ask(worker, origin, middle.above(), 0, 0).issue(), SIZE, "No slope");
        t.assertValueEqual(ask(worker, origin, origin.east(13), 0, 0).issue(), SIZE, "No extended load");
        var bid = ask(worker, origin, middle, 0, 0);
        t.assertTrue(bid.ticket() > 0 && bid.issue() == CLEAR, "Drive to first berth: " + bid);
        t.assertValueEqual(ask(worker, origin, end, 0, bid.ticket()).issue(), CHANGED, "Cannot lengthen a signed order");
        t.assertValueEqual(ask(worker, origin, middle, 0, bid.ticket()).issue(), EXPIRED, "No duplicate attempt");
        bid = ask(worker, origin, middle, 0, 0);
        t.setBlock(drive.east(2).below(), Blocks.GLASS);
        t.assertValueEqual(ask(worker, origin, middle, 0, bid.ticket()).issue(), SUPPORT, "Claw clearance changed");
        t.assertTrue(level.isEmptyBlock(middle) && bag.countItem(rails) == 9, "Obstruction is free");
        t.setBlock(drive.east(2).below(), Blocks.AIR);
        bid = ask(worker, origin, middle, 0, 0);
        var accepted = ask(worker, origin, middle, 0, bid.ticket());
        t.assertTrue(accepted.issue() == CLEAR && accepted.ticket() == 0, "First section failed: " + accepted);
        t.assertValueEqual(bag.countItem(rails), 6, "Paid for three");
        t.assertTrue(level.getBlockState(origin.east(2)).getValue(CraneRailBlock.RIGHT), "Saddle meets column");
        t.assertTrue(level.getBlockState(middle).getValue(CraneRailBlock.HIGH), "Old buffer");
        // The selected stack can run out during a successful payment.
        int rest = bag.countItem(rails);
        bag.clearContent();
        bag.setItem(0, new ItemStack(rails, rest));
        var survey = RunwayPermit.locate(level, origin.east(2));
        t.assertTrue(survey != null && survey.motor().equals(origin) && survey.built() == 3, "Pick up from a rail");
        bid = ask(worker, origin, end, 3, 0);
        t.setBlock(drive.east(7), BRIDGE_CRANE.get().defaultBlockState().setValue(BridgeCraneBlock.FACING, WEST));
        t.assertValueEqual(ask(worker, origin, end, 3, bid.ticket()).issue(), CROSSED, "Do not bind an opposing drive");
        t.setBlock(drive.east(7), Blocks.AIR);
        bid = ask(worker, origin, end, 3, 0);
        t.setBlock(drive.east(5).below(3), Blocks.AIR);
        t.assertValueEqual(ask(worker, origin, end, 3, bid.ticket()).issue(), RANGE, "Disconnected deck");
        t.setBlock(drive.east(5).below(3), MILL_FLOOR.get());
        bid = ask(worker, origin, end, 3, 0);
        t.assertTrue(bid.ticket() > 0, "A real deck reaches the second berth: " + bid);
        accepted = ask(worker, origin, end, 3, bid.ticket());
        t.assertValueEqual(accepted.issue(), CLEAR, "Second section");
        t.assertTrue(!level.getBlockState(middle).getValue(CraneRailBlock.HIGH)
                && level.getBlockState(end).getValue(CraneRailBlock.HIGH), "Relocate end stop");
        t.assertValueEqual(bag.countItem(rails), 3, "Reuse three existing rails at no cost");
        t.assertValueEqual(ask(worker, origin, end, 3, bid.ticket()).issue(), EXPIRED, "No replay charge");
        WorkshopReach.update(reach, false);
        t.succeed();
    }
}
