package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.Container;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import java.util.List;

import static net.minecraft.core.Direction.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Drive the actual die, arm, ports and mechanical stops. Nothing is
/// inserted into the outfeed itself, including in the save/reload check.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class TwinOutfeedTest {
    private static Identifier id(String key) { return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, key); }
    private static final Identifier PAIR = id("twin_outfeed_pair"), BRAKE = id("twin_outfeed_brake"),
            CROSS = id("twin_outfeed_cross");

    private TwinOutfeedTest() {}

    @SubscribeEvent
    public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, r -> {
            r.register(PAIR, TwinOutfeedTest::pair);
            r.register(BRAKE, TwinOutfeedTest::brake);
            r.register(CROSS, TwinOutfeedTest::cross);
        });
    }

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        var env = event.registerEnvironment(PAIR);
        for (var key : List.of(PAIR, BRAKE, CROSS)) {
            var data = new TestData<>(env, id("workshop_test"), 540, 0, true);
            event.registerTest(key, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, key), data));
        }
    }

    private static final int ENERGY = 32_000;

    private static void belt(ServerLevel level, BlockPos p, Direction to) {
        level.setBlockAndUpdate(p, BELT.get().defaultBlockState().setValue(TransportBlock.FACING, to));
    }

    private static void charge(GameTestHelper t, BlockPos p, Direction facing) {
        var level = t.getLevel();
        var state = POWER_ACCUMULATOR.get().defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, facing).setValue(PowerAccumulatorBlock.CHARGE, 1);
        level.setBlockAndUpdate(p, state);
        t.assertTrue(EnergyBuffer.storeJ(level, p, state, ENERGY), "Charge an independent feed");
    }

    private static Container bin(ServerLevel level, BlockPos p) { return (Container) level.getBlockEntity(p); }

    private static BlockPos cell(GameTestHelper t, int pairs) {
        var level = t.getLevel();
        var loc = t.absolutePos(new BlockPos(6, 2, 6));
        FittingWing.place(level, loc, pairs, true);
        var shelf = loc.east(2);
        level.setBlockAndUpdate(shelf, TWIN_OUTFEED.get().defaultBlockState().setValue(TwinOutfeedBlock.FACE, EAST));
        var ports = MachinePorts.resolve(level, shelf, level.getBlockState(shelf));
        t.assertTrue(ports.type() == PortStencil.TWIN && ports.side(FEED) == WEST && ports.side(PRODUCT) == NORTH
                && ports.side(BYPRODUCT) == SOUTH, "Fit latch faces back to die");
        var feed = loc.west(2);
        level.setBlockAndUpdate(feed, WORKS_CRATE.get().defaultBlockState());
        bin(level, feed).setItem(0, new ItemStack(IRON_PLATE.get(), pairs * 2));
        bin(level, feed).setChanged();
        charge(t, feed.below(), EAST);
        return shelf;
    }

    private static TwinOutfeedEntity table(ServerLevel level, BlockPos p) {
        return (TwinOutfeedEntity)level.getBlockEntity(p);
    }

    private static int trays(ServerLevel level, BlockPos p) { return bin(level, p).countItem(TRANSFER_TRAY_ITEM.get()); }

    private static int spent(ServerLevel level, BlockPos p) {
        var battery = p.west(4).below();
        return ENERGY - EnergyBuffer.storedJ(level, battery, level.getBlockState(battery));
    }

    private static void pair(GameTestHelper t) {
        var level = t.getLevel();
        var p = cell(t, 4);
        var table = table(level, p);
        table.toggle(level);
        for (var side : List.of(NORTH, SOUTH)) {
            belt(level, p.relative(side), side);
            level.setBlockAndUpdate(p.relative(side, 2), WORKS_CRATE.get().defaultBlockState());
        }
        t.startSequence().thenWaitUntil(() -> {
            t.assertValueEqual(trays(level, p.north(2)), 4, "One piece per left stroke");
            t.assertValueEqual(trays(level, p.south(2)), 4, "One piece per right stroke");
        }).thenExecuteAfter(35, () -> {
            t.assertValueEqual(spent(level, p), 11_200, "8 powered pickups + 4 paired batches");
            t.assertValueEqual(trays(level, p.north(2)) + trays(level, p.south(2)), 8, "No late duplicate");
            t.assertTrue(table.stowed() && bin(level, p.west(4)).isEmpty(), "Nothing left in feed or slides");
        }).thenSucceed();
    }

    private static FakePlayer actor(ServerLevel level, BlockPos p) {
        var actor = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "millwright"));
        actor.setPos(Vec3.atBottomCenterOf(p));
        WorkshopReach.update(actor.getAttribute(Attributes.BLOCK_INTERACTION_RANGE), true);
        return actor;
    }

    private static void brake(GameTestHelper t) {
        var level = t.getLevel();
        var p = cell(t, 1);
        var twin = table(level, p);
        twin.toggle(level);
        var state = level.getBlockState(p);
        level.setBlockAndUpdate(p.north(), WORKS_CRATE.get().defaultBlockState());
        t.startSequence().thenWaitUntil(() -> t.assertValueEqual(twin.signal(), 15, "Both shoes actually filled"))
                .thenExecuteAfter(25, () -> {
            t.assertTrue(twin.stalled() && trays(level, p.north()) == 0, "Coupled mode quotes both lanes first");
            t.assertValueEqual(twin.refusedMask(), 2, "Only the unconnected copper wing reports a jam");
            var reg = level.registryAccess();
            var save = twin.saveWithFullMetadata(reg);
            var restored = (TwinOutfeedEntity)BlockEntity.loadStatic(p, state, save, reg);
            t.assertTrue(restored != null && restored.coupled() && restored.signal() == 15, "Saved pair and coupling");
            t.assertTrue(!twin.getUpdateTag(reg).contains("lot"), "Only public render values go to clients");
            var plan = ModuleDrawing.capture(actor(level, p), p, p);
            var note = plan.parts.getFirst().note();
            t.assertTrue(note.numbers().equals(List.of(1)) && note.ids().isEmpty(), "Blueprint carries only the clutch");
            level.setBlockAndUpdate(p.east(), Blocks.REDSTONE_BLOCK.defaultBlockState());
            level.setBlockAndUpdate(p.above(), WORKS_CRATE.get().defaultBlockState());
            MachinePorts.resolve(level, p, state).with(BYPRODUCT, UP).write(level, p, state);
        }).thenExecuteAfter(25, () -> {
            t.assertTrue(twin.signal() == 15 && trays(level, p.north()) + trays(level, p.above()) == 0,
                    "Redstone keeps paid cargo on the shoes");
            t.assertTrue(twin.braked() && twin.refusedMask() == 0, "Paused shoes are not blocked outlets");
            level.setBlockAndUpdate(p.east(), Blocks.AIR.defaultBlockState());
        }).thenWaitUntil(() -> {
            t.assertTrue(trays(level, p.north()) == 1 && trays(level, p.above()) == 1, "Remapped live outlet applied");
            t.assertTrue(twin.stowed() && spent(level, p) == 2_800, "Brake never charges twice");
            t.assertTrue(!twin.braked() && twin.refusedMask() == 0, "Ready apron clears both stops");
        }).thenSucceed();
    }

    private static void cross(GameTestHelper t) {
        var level = t.getLevel();
        var p = cell(t, 1);
        var twin = table(level, p);
        level.setBlockAndUpdate(p.south(), WORKS_CRATE.get().defaultBlockState());
        var start = new long[1];
        t.startSequence().thenWaitUntil(() -> {
            t.assertTrue(twin.signal() == 7 && twin.returning() && trays(level, p.south()) == 1,
                    "Uncoupled pair crosses only after one hand-off");
            start[0] = level.getGameTime();
        }).thenWaitUntil(() -> {
            t.assertValueEqual(trays(level, p.south()), 2, "Second article arrives on same side");
            t.assertValueEqual(level.getGameTime() - start[0], (long)TwinOutfeedEntity.STROKE, "One real slide stroke");
            t.assertTrue(twin.stowed() && spent(level, p) == 2_800, "One complete batch");
        }).thenSucceed();
    }
}
