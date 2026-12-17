package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.ModuleRule.bit;
import static io.github.tki_sor.veilmatics.server.TransportBlock.Slope.*;
import static net.minecraft.core.Direction.EAST;
import static net.minecraft.core.Direction.SOUTH;
import static net.minecraft.world.level.block.Rotation.*;

import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.Container;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class ModuleBeltTest {
    private static final Identifier SEAMS = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "module_belt_seams");

    @SubscribeEvent public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, r -> r.register(SEAMS, ModuleBeltTest::seams));
    }

    @SubscribeEvent public static void register(RegisterGameTestsEvent event) {
        var scene = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");
        var test = new TestData<>(event.registerEnvironment(SEAMS), scene, 150, 0, true);
        event.registerTest(SEAMS, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, SEAMS), test));
    }

    private static BlockState belt(Direction flow, TransportBlock.Slope slope) {
        return BELT.get().defaultBlockState().setValue(TransportBlock.FACING, flow).setValue(TransportBlock.SLOPE, slope);
    }

    private static void seams(GameTestHelper t) {
        var level = t.getLevel();
        var source = new BlockPos(2, 2, 2);
        var deck = new BlockPos(6, 3, 5);
        var src = t.absolutePos(source);
        var dst = t.absolutePos(deck);
        var worker = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "surveyor"));
        worker.setPos(Vec3.atBottomCenterOf(t.absolutePos(new BlockPos(4, 2, 4))));
        WorkshopReach.update(worker.getAttribute(Attributes.BLOCK_INTERACTION_RANGE), true);
        worker.getInventory().setItem(9, new ItemStack(BELT_ITEM.get()));
        t.setBlock(source, belt(EAST, FLAT));
        var single = ModuleDrawing.capture(worker, src, src);
        var low = deck.below();

        // A flat belt between the two high ends is a usable bridge.
        // Moving the two ramps up one level instead exposes two *low* ends
        // pointing away. Their high lips must not be counted on this deck.
        for (var turn : Rotation.values()) {
            var out = turn.rotate(EAST);
            var in = out.getOpposite();
            var mask = bit(in) | bit(out);
            t.setBlock(deck.relative(in), belt(out, UP));
            t.setBlock(deck.relative(out), belt(out, DOWN));
            var wrong = new ModulePlacement(worker, single, dst, turn).marks.getFirst();
            t.setBlock(deck.relative(in), Blocks.AIR);
            t.setBlock(deck.relative(out), Blocks.AIR);
            t.setBlock(low.relative(in), belt(out, UP));
            t.setBlock(low.relative(out), belt(out, DOWN));
            var right = new ModulePlacement(worker, single, dst, turn).marks.getFirst();
            System.out.println("MODULE/LIPS " + out + " aligned=" + right.joined() + " displaced=" + wrong.joined());
            t.assertTrue(wrong.joined() == 0 && wrong.pending() == mask,
                    "A ramp is not a two-storey connector: " + out);
            t.assertTrue(right.joined() == mask && right.pending() == 0 && right.conflict() == 0,
                    "Both lower ramps meet the bridge: " + out);
            t.setBlock(low.relative(in), Blocks.AIR);
            t.setBlock(low.relative(out), Blocks.AIR);
        }

        // A demand head feeds a turn from the side. An M operation may
        // reproduce a surveyed tap, not manufacture a new one across a line.
        var feeder = DEMAND_FEEDER.get().defaultBlockState().setValue(DemandFeederBlock.FACING, SOUTH);
        t.setBlock(source.north(), feeder);
        var tapped = ModuleDrawing.capture(worker, src, src);
        t.setBlock(source.north(), Blocks.AIR);
        for (var turn : Rotation.values()) {
            var out = turn.rotate(SOUTH);
            var in = out.getOpposite();
            var head = feeder.setValue(DemandFeederBlock.FACING, out);
            var arm = STOCK_CAROUSEL.get().defaultBlockState().setValue(StockCarouselBlock.FACING, out);
            t.assertTrue(ModuleLinks.goods(head, null, in, arm, null)
                    && !ModuleLinks.goods(head, null, in, arm.setValue(StockCarouselBlock.FACING, in), null)
                    && ModuleLinks.goods(arm, null, out.getClockWise(), WORKS_CRATE.get().defaultBlockState(), null),
                    "Only the tail and the three real stock bays mate: " + out);
            t.assertTrue(ModuleLinks.goods(head, null, out, belt(out, UP), null)
                    && !ModuleLinks.goods(head, null, out, belt(out, DOWN), null),
                    "A raised inlet cannot pick up from this layer: " + out);
            t.setBlock(deck.relative(in), head);
            var toward = new BeltLayout.Step(dst, in, FLAT, false, false);
            t.assertTrue(BeltSeam.inspect(level, toward, false, (p, b, d) -> BeltSeam.UNKNOWN).fault()
                    == BeltLayout.Fault.OUTPUT, "Do not feed into a nozzle: " + out);
            var tap = new ModulePlacement(worker, tapped, dst, turn).marks.getFirst();
            var fresh = new ModulePlacement(worker, single, dst, turn).marks.getFirst();
            t.assertTrue(tap.joined() == bit(in) && tap.conflict() == 0 && fresh.conflict() == bit(in),
                    "Only the captured tap may divert onto this corner: " + out);
            t.setBlock(deck.relative(in), Blocks.AIR);
        }

        // A cell dock accepts level deliveries but can push across a corner
        // or onto the low end of a ramp. Its rack socket is independent of
        // this traffic and may be installed in the floor or ceiling.
        var dock = CELL_DOCK.get().defaultBlockState();
        var rack = CELL_RACK.get().defaultBlockState();
        for (var side : Direction.values()) {
            t.assertTrue(ModuleLinks.goods(dock, null, side, rack, null)
                    && ModuleLinks.goods(rack, null, side.getOpposite(), dock, null)
                    && !ModuleLinks.goods(dock, null, side, MOON_CAROUSEL.get().defaultBlockState(), null),
                    "Only exposed rack sockets reach the dock: " + side);
        }
        t.setBlock(source.north(), dock);
        var corner = ModuleDrawing.capture(worker, src, src);
        t.setBlock(source.north(), Blocks.AIR);
        for (var turn : Rotation.values()) {
            var out = turn.rotate(SOUTH);
            var in = out.getOpposite();
            t.assertTrue(ModuleLinks.goods(dock, null, out, belt(in, FLAT), null)
                    && !ModuleLinks.goods(dock, null, out, belt(in, DOWN), null)
                    && ModuleLinks.goods(dock, null, out, belt(out, UP), null)
                    && !ModuleLinks.goods(dock, null, out, belt(out.getClockWise(), UP), null),
                    "The dock needs a flat return and a straight climb: " + out);
            t.setBlock(deck.relative(in), dock);
            var sewn = new ModulePlacement(worker, corner, dst, turn).marks.getFirst();
            var blind = new ModulePlacement(worker, single, dst, turn).marks.getFirst();
            t.assertTrue(sewn.joined() == bit(in) && sewn.conflict() == 0 && blind.conflict() == bit(in),
                    "Do not turn an unsuspecting through belt into a lunar delivery line: " + out);
            t.setBlock(deck.relative(in), Blocks.AIR);
        }

        // The empty-looking block above a ramp belongs to the incline,
        // regardless of whether the drawing or the existing line owns it.
        t.setBlock(low, belt(EAST, UP));
        var blocked = new ModulePlacement(worker, single, dst, Rotation.NONE);
        t.assertValueEqual(blocked.issue, ModuleIssue.OBSTRUCTED, "Do not roof an existing ramp");
        var drawnRamp = ModuleDrawing.capture(worker, dst.below(), dst.below());
        t.setBlock(low, Blocks.AIR);
        t.setBlock(deck, Blocks.STONE);
        blocked = new ModulePlacement(worker, drawnRamp, dst.below(), Rotation.NONE);
        t.assertValueEqual(blocked.issue, ModuleIssue.OBSTRUCTED, "Do not put a ramp below an existing roof");
        t.setBlock(deck, Blocks.AIR);
        t.assertTrue(worker.getInventory().getItem(9).getCount() == 1, "Clearance checks cost nothing");

        // Real 90 degree turn into an unmodified pair of approaches.
        t.setBlock(low.north(), belt(SOUTH, UP));
        t.setBlock(low.south(), belt(SOUTH, DOWN));
        t.setBlock(low.north(2), WORKS_CRATE.get());
        t.setBlock(low.south(2), WORKS_CRATE.get());
        var quote = new ModulePlacement(worker, single, dst, CLOCKWISE_90);
        t.assertValueEqual(quote.issue, ModuleIssue.CLEAR, "The gap is ready");
        quote.build();
        t.assertTrue(worker.getInventory().getItem(9).isEmpty() && TransportBlock.output(level.getBlockState(dst)) == SOUTH,
                "Charge once and respect the preview");
        var joined = ModuleDrawing.capture(worker, dst.below().north(), dst.south());
        var bridge = joined.parts.stream().filter(p -> p.offset().equals(new BlockPos(0, 1, 1))).findFirst().orElseThrow();
        t.assertTrue(bridge.open() == 0 && bridge.links() == 0, "Two internal joins, not two reservations");

        var first = (Container) level.getBlockEntity(dst.below().north(2));
        var last = (Container) level.getBlockEntity(dst.below().south(2));
        first.setItem(0, new ItemStack(Items.AMETHYST_SHARD));
        t.runAfterDelay(90, () -> {
            t.assertTrue(first.isEmpty() && last.countItem(Items.AMETHYST_SHARD) == 1, "The two quoted joins deliver the item");
            System.out.println("MODULE/LIPS aligned=8 displaced=0 internal=0 paid=1 received=1");
            t.succeed();
        });
    }
}
