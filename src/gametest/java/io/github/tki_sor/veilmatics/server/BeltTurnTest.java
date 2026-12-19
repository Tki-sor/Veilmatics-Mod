package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.server.BeltLayout.Step;
import io.github.tki_sor.veilmatics.server.TransportBlock.Slope;
import java.util.List;
import java.util.UUID;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.Container;
import io.github.tki_sor.veilmatics.server.BeltTurn.Fault;
import io.github.tki_sor.veilmatics.server.BeltTurnPermit.Ask;
import io.github.tki_sor.veilmatics.server.BeltTurnPermit.Reply;
import io.netty.buffer.Unpooled;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class BeltTurnTest {
    private static final Identifier TEST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "rewind_belt");
    private static final Identifier TEMPLATE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");
    private static final BlockPos SITE = new BlockPos(2, 2, 2);
    private BeltTurnTest() {}

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> registry.register(TEST, BeltTurnTest::check));
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var data = new TestData<>(event.registerEnvironment(TEST), TEMPLATE, 200, 0, true);
        event.registerTest(TEST, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, TEST), data));
    }

    private static Reply send(FakePlayer player, BeltTurn.Route route, long token) {
        player.tickCount += 4;
        var packet = Unpooled.buffer();
        try {
            var old = route.before();
            BeltTurnPermit.Ask.CODEC.encode(packet, new Ask(player.tickCount, old.getFirst().pos(),
                    BeltLayout.encode(old), route.docks(), token));
            var answer = BeltTurnPermit.process(player, BeltTurnPermit.Ask.CODEC.decode(packet));
            BeltTurnPermit.Reply.CODEC.encode(packet, answer);
            var decoded = BeltTurnPermit.Reply.CODEC.decode(packet);
            if (packet.isReadable() || !decoded.equals(answer)) throw new AssertionError("Changed maintenance ticket");
            return decoded;
        } finally {
            packet.release();
        }
    }

    private static void check(GameTestHelper t) {
        var level = t.getLevel();
        var a = t.absolutePos(SITE);
        var b = a.east();
        var c = b.east().above();
        var d = c.east();
        var e = d.south();
        var f = e.south().below();
        var g = f.south();
        var before = List.of(new Step(a, Direction.EAST, Slope.FLAT, true, false),
                new Step(b, Direction.EAST, Slope.UP, true, true),
                new Step(c, Direction.EAST, Slope.FLAT, true, false),
                new Step(d, Direction.SOUTH, Slope.FLAT, true, true),
                new Step(e, Direction.SOUTH, Slope.FLAT, true, false),
                new Step(f, Direction.SOUTH, Slope.DOWN, true, false),
                new Step(g, Direction.SOUTH, Slope.FLAT, true, false));
        var after = List.of(new Step(g, Direction.NORTH, Slope.FLAT, true, false),
                new Step(f, Direction.NORTH, Slope.UP, true, false),
                new Step(e, Direction.NORTH, Slope.FLAT, true, false),
                new Step(d, Direction.WEST, Slope.FLAT, true, true),
                new Step(c, Direction.WEST, Slope.FLAT, true, false),
                new Step(b, Direction.WEST, Slope.DOWN, true, true),
                new Step(a, Direction.WEST, Slope.FLAT, true, false));
        var crossing = new Step(c.below(), Direction.SOUTH, Slope.FLAT, true, true);
        for (var step : before) level.setBlockAndUpdate(step.pos(), step.state());
        level.setBlockAndUpdate(crossing.pos(), crossing.state());
        var original = level.getBlockEntity(crossing.pos());
        var start = a.west();
        var end = g.south();
        level.setBlockAndUpdate(start, Blocks.BARREL.defaultBlockState());
        level.setBlockAndUpdate(end, Blocks.BARREL.defaultBlockState());
        var worker = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "switchback"));
        worker.setPos(Vec3.atBottomCenterOf(a.east(2).south(2)));
        worker.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(BELT_ITEM.get(), 3));
        var reach = worker.getAttribute(Attributes.BLOCK_INTERACTION_RANGE);
        var run = BeltTurn.survey(level, c);
        t.assertTrue(run.reversible() && run.before().equals(before) && run.after().equals(after) &&
                run.docks() == 3 && run.upgrades() == 2, "Scan from the bridge: " + run.fault() + " at " + run.spot());
        t.assertTrue(send(worker, run, 0).fault() == Fault.PROTECTED, "Plain first-person is not a workshop edit");
        WorkshopReach.update(reach, true);
        var denied = send(worker, run, 0);
        t.assertTrue(denied.fault() == Fault.READY && denied.token() != 0, "First ticket: " + denied.fault());
        var other = new Step(a.north(), Direction.SOUTH, Slope.FLAT, true, false);
        level.setBlockAndUpdate(other.pos(), other.state());
        t.assertTrue(BeltTurn.survey(level, c).fault() == Fault.FORK, "New side feed at a warehouse mouth");
        t.assertTrue(send(worker, run, denied.token()).fault() == Fault.STALE, "Route changed after preview");
        level.removeBlock(other.pos(), false);
        t.assertTrue(send(worker, run, denied.token()).fault() == Fault.STALE, "Rejected token is spent");
        var oldStore = send(worker, run, 0);
        level.removeBlock(end, false);
        level.setBlockAndUpdate(end, Blocks.BARREL.defaultBlockState());
        t.assertTrue(oldStore.token() != 0 && send(worker, run, oldStore.token()).fault() == Fault.STALE,
                "A new barrel in the same cell is not the same endpoint");
        var w = (TransportBlockEntity) level.getBlockEntity(a);
        w.setFilter(new ItemStack(Items.COPPER_INGOT));
        t.assertTrue(send(worker, run, 0).fault() == Fault.MARK, "Never migrate an intake stamp to an output");
        w.setFilter(ItemStack.EMPTY);
        var fast = send(worker, run, 0);
        level.setBlockAndUpdate(g, before.getLast().state().setValue(TransportBlock.UPGRADED, true));
        t.assertTrue(fast.token() != 0 && send(worker, run, fast.token()).fault() == Fault.STALE,
                "Even a speed change invalidates the old quote");
        level.setBlockAndUpdate(g, before.getLast().state());
        level.setBlockAndUpdate(b.above(), Blocks.GLASS.defaultBlockState());
        t.assertTrue(BeltTurn.survey(level, d).fault() == Fault.GRADE, "Roof above ramp");
        level.removeBlock(b.above(), false);
        var stand=RollStandBlock.align(level,a.above(),ROLL_STAND.get().defaultBlockState());
        t.assertTrue(stand!=null,"The low straight section has a clear recessed bed");
        level.setBlockAndUpdate(a.above(),stand);
        t.assertTrue(BeltTurn.survey(level, c).fault() == Fault.TOOL, "Fitted stand still attached");
        level.removeBlock(a.above(), false);
        var expiry = send(worker, run, 0);
        worker.tickCount += BeltTurnPermit.LIFETIME;
        t.assertTrue(expiry.token() != 0 && send(worker, run, expiry.token()).fault() == Fault.STALE,
                "Preview deadline is authoritative");
        for (var step : before) t.assertTrue(level.getBlockState(step.pos()) == step.state(), "No partial writes");
        var token = send(worker, run, 0);
        var applied = send(worker, run, token.token());
        t.assertTrue(token.token() != 0 && applied.fault() == Fault.READY && applied.token() == 0,
                "Accepted the exact reviewed inverse: " + applied.fault());
        t.assertTrue(send(worker, run, token.token()).fault() == Fault.STALE, "Commit ticket cannot be replayed");
        for (var step : after) t.assertTrue(level.getBlockState(step.pos()) == step.state(), "Incorrect shape: " + step);
        t.assertTrue(level.getBlockEntity(a) == w && worker.getMainHandItem().getCount() == 3,
                "No replacement, equipment refund or construction charge");
        WorkshopReach.update(reach, false);
        var oldInput = (Container) level.getBlockEntity(start);
        var oldOutput = (Container) level.getBlockEntity(end);
        oldOutput.setItem(0, new ItemStack(Items.GOLD_INGOT));
        t.runAfterDelay(18, () -> t.assertTrue(BeltTurn.survey(level, g).fault() == Fault.LOADED,
                "A moving load blocks a second turn"));
        t.runAfterDelay(112, () -> {
            t.assertTrue(oldInput.countItem(Items.GOLD_INGOT) == 1 && oldOutput.isEmpty(),
                    "Gold went back via the reversed bend and both original pitches");
            t.assertTrue(level.getBlockEntity(crossing.pos()) == original
                    && level.getBlockState(crossing.pos()) == crossing.state(), "Lower line unaffected");
            var back = BeltTurn.survey(level, e);
            t.assertTrue(back.before().equals(after) && back.after().equals(before), "Reversal is an involution");
            t.succeed();
        });
    }
}
