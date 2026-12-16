package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Rotation.*;

import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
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
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class ModuleBuildTest {
    private static final Identifier TURN = id("module_paid_turn");
    private static final Identifier EDGE = id("module_seams");
    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, name); }

    @SubscribeEvent public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, r -> {
            r.register(TURN, ModuleBuildTest::turn);
            r.register(EDGE, ModuleBuildTest::edge);
        });
    }

    @SubscribeEvent public static void register(RegisterGameTestsEvent event) {
        var env = event.registerEnvironment(TURN);
        for (var key : List.of(TURN, EDGE)) {
            var test = new TestData<>(env, id("workshop_test"), 60, 0, true);
            event.registerTest(key, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, key), test));
        }
    }

    private static FakePlayer worker(GameTestHelper t, BlockPos near) {
        var player = new FakePlayer(t.getLevel(), new GameProfile(UUID.randomUUID(), "millwright"));
        player.setPos(Vec3.atBottomCenterOf(near));
        WorkshopReach.update(player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE), true);
        t.assertFalse(player.hasInfiniteMaterials(), "Real material payment required");
        return player;
    }

    private static void supply(FakePlayer player, ModuleDrawing plan) {
        int index = 9;
        for (var need : plan.bill) player.getInventory().setItem(index++, new ItemStack(need.item(), need.count()));
    }

    private static void turn(GameTestHelper t) {
        var level = t.getLevel();
        var from = new BlockPos(2, 2, 2);
        var to = new BlockPos(7, 2, 2);
        var src = t.absolutePos(from);
        var dst = t.absolutePos(to);
        var player = worker(t, src.south(2).east(2));
        var belt = BELT.get().defaultBlockState().setValue(TransportBlock.FACING, EAST).setValue(TransportBlock.UPGRADED, true);
        var press = MECHANICAL_PRESS.get().defaultBlockState().setValue(MechanicalPressBlock.FACING, EAST)
                .setValue(MechanicalPressBlock.UPGRADED, true).setValue(MechanicalPressBlock.PROGRESS, 5);
        var split = SPLITTER.get().defaultBlockState().setValue(TransportBlock.FACING, EAST);
        t.setBlock(from, belt);
        t.setBlock(from.east(), press);
        t.setBlock(from.east(2), split);
        t.setBlock(from.east(3), Blocks.BARREL);
        t.setBlock(from.east().above(2), CRANE_RAIL.get());
        t.setBlock(to.south().above(2), CRANE_RAIL.get());
        var marker = BuiltInRegistries.ITEM.getKey(Items.COPPER_INGOT);
        var old = (TransportBlockEntity)level.getBlockEntity(src.east(2));
        t.assertTrue(old != null && old.restoreFilter(marker, 12), "Source parcel label");
        var bin = (Container)level.getBlockEntity(src.east(3));
        bin.setItem(0, new ItemStack(Items.COPPER_INGOT, 17));
        var wiring = MachinePorts.resolve(level, src.east(), press).with(FEED, UP).with(PRODUCT, SOUTH);
        t.assertTrue(wiring.write(level, src.east(), press), "Explicit two-face press");
        var group = ModuleDrawing.capture(player, src, src.east(3));
        t.assertValueEqual(group.parts.size(), 4, "The occupied deck, not the rail above");
        t.assertValueEqual(group.bill.size(), 6, "Four shells, one piece of moon steel and one belt drive");
        t.assertTrue(group.bill.stream().noneMatch(c -> c.item() == Items.COPPER_INGOT), "No fake purchase of stock");
        var check = new ModulePlacement(player, group, dst, CLOCKWISE_90);
        t.assertValueEqual(check.issue, ModuleIssue.STOCK, "Missing shell or upgrade must hold the whole build");
        t.assertValueEqual(check.stock.missing, 6, "Short parts including paid upgrades");
        t.assertTrue(level.getBlockState(dst).isAir(), "A quote never writes");
        supply(player, group);
        var first = new ModulePlacement(player, group, dst, CLOCKWISE_90);
        t.assertValueEqual(first.issue, ModuleIssue.CLEAR, "Open site");
        t.setBlock(to.south(3), Blocks.BRICKS);
        boolean refused = false;
        try { first.build(); } catch (ModuleDrawing.Refused denied) { refused = true; }
        t.assertTrue(refused && level.getBlockState(dst.south(3)).is(Blocks.BRICKS), "Do not overwrite a late obstruction");
        for (int i = 0; i < 3; i++) t.assertTrue(level.isEmptyBlock(dst.south(i))
                && level.getBlockEntity(dst.south(i)) == null, "No unpaid shell, entity or cargo left behind");
        t.assertValueEqual(new ModuleStock(player, group.bill).missing, 0, "No partial withdrawal");
        t.setBlock(to.south(3), Blocks.AIR);
        var plan = new ModulePlacement(player, group, dst, CLOCKWISE_90);
        plan.build();
        t.assertTrue(player.getInventory().isEmpty(), "Paid exactly once");
        t.assertValueEqual(level.getBlockState(dst), belt.setValue(TransportBlock.FACING, SOUTH), "Southbound fast belt");
        var moved = level.getBlockState(dst.south());
        t.assertTrue(moved.is(MECHANICAL_PRESS.get()) && moved.getValue(MechanicalPressBlock.FACING) == SOUTH
                && moved.getValue(MechanicalPressBlock.UPGRADED)
                && moved.getValue(MechanicalPressBlock.PROGRESS) == 0, "Copy the upgrade, not a half-made plate");
        var newPorts = MachinePorts.resolve(level, dst.south(), moved);
        t.assertTrue(newPorts.side(FEED) == UP && newPorts.side(PRODUCT) == WEST, "Custom ports turn with the machine");
        var fresh = (TransportBlockEntity)level.getBlockEntity(dst.south(2));
        t.assertTrue(fresh != null && marker.equals(fresh.filterKey()) && fresh.parcelSize() == 12
                && fresh.cargo().isEmpty(), "Exact bundle filter without cargo");
        var copy = (Container)level.getBlockEntity(dst.south(3));
        t.assertTrue(copy != null && copy.isEmpty() && bin.getItem(0).getCount() == 17, "No stock in the replica");
        t.assertTrue(level.getBlockState(src.east()) == press && level.getBlockState(dst.south().above(2)).is(CRANE_RAIL.get()),
                "Source and overhead left intact");
        System.out.println("MODULE/TURN shells=4 charged=6 source_ore=17 new_ore=0 rail=kept parcel=12");
        t.succeed();
    }

    private static void edge(GameTestHelper t) {
        var level = t.getLevel();
        var from = new BlockPos(2, 2, 2);
        var to = new BlockPos(6, 2, 2);
        var src = t.absolutePos(from);
        var dst = t.absolutePos(to);
        var player = worker(t, src.east(2).south(2));
        var belt = BELT.get().defaultBlockState().setValue(TransportBlock.FACING, EAST);
        t.setBlock(from, belt);
        var lab = ELECTROLYSIS_CELL.get().defaultBlockState().setValue(ElectricWorkshopBlock.FACING, EAST)
                .setValue(ElectricWorkshopBlock.RECIPE, 3);
        t.setBlock(from.east(), lab);
        var group = ModuleDrawing.capture(player, src, src.east());
        supply(player, group);
        t.setBlock(to.east(), belt.setValue(TransportBlock.FACING, WEST));
        var clash = new ModulePlacement(player, group, dst, CLOCKWISE_90);
        t.assertValueEqual(clash.issue, ModuleIssue.CROSSED, "An unsurveyed side feed cannot merge silently");
        t.assertTrue((clash.marks.getFirst().conflict() & ModuleRule.bit(EAST)) != 0, "Flag the exact side");
        t.setBlock(to.east(), Blocks.AIR);
        t.setBlock(to.north(), belt.setValue(TransportBlock.FACING, SOUTH));
        var clear = new ModulePlacement(player, group, dst, CLOCKWISE_90);
        t.assertValueEqual(clear.issue, ModuleIssue.CLEAR, "Existing supply reaches the real inlet");
        t.assertTrue((clear.marks.getFirst().joined() & ModuleRule.bit(NORTH)) != 0, "Show the join, not a warning");
        clear.build();
        var state = level.getBlockState(dst.south());
        t.assertTrue(state.is(ELECTROLYSIS_CELL.get()) && state.getValue(ElectricWorkshopBlock.RECIPE) == 3
                && state.getValue(ElectricWorkshopBlock.FACING) == SOUTH, "Keep recipe settings");
        t.assertValueEqual(ProcessBuffer.water(level, dst.south()), 0, "No borrowed process water");
        t.assertTrue(!group.rated.isEmpty() && group.drawWatts > 0, "Nameplate estimate independent of real transfers");
        System.out.println("MODULE/SEAM rejected_side=E accepted_inlet=N recipe=3 nameplate=" + group.drawWatts);
        t.succeed();
    }
}
