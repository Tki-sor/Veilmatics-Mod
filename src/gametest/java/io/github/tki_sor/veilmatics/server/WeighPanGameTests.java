package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// The stop is a physical inventory limit, not permission to shrink an
/// incoming stack, a hanging load, or the booth next to this one.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class WeighPanGameTests {
    private static final Identifier HOIST = id("scale_on_hoist");
    private static final Identifier DIE = id("scale_at_die");
    private static final Identifier REPLICA = id("scale_drawing");
    private static final BlockPos HEAD = new BlockPos(3, 2, 5), TRAY = HEAD.east(4).below(2);
    private static final BlockPos BED = new BlockPos(6, 2, 5), BANK = BED.west(2).below();

    private WeighPanGameTests() {}

    private static Identifier id(String test) {
        return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, test);
    }

    @SubscribeEvent public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, reg -> {
            reg.register(HOIST, WeighPanGameTests::interrupt);
            reg.register(DIE, WeighPanGameTests::twinned);
            reg.register(REPLICA, WeighPanGameTests::replicate);
        });
    }

    @SubscribeEvent public static void tests(RegisterGameTestsEvent event) {
        for (var name : List.of(HOIST, DIE, REPLICA)) {
            var data = new TestData<>(event.registerEnvironment(name), id("workshop_test"), 650, 0, true);
            event.registerTest(name, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, name), data));
        }
    }

    private static void reload(GameTestHelper test, BlockPos pos) {
        var world = test.getLevel();
        var real = test.absolutePos(pos);
        var registry = world.registryAccess();
        var old = world.getBlockEntity(real);
        var loaded = BlockEntity.loadStatic(real, test.getBlockState(pos), old.saveWithFullMetadata(registry), registry);
        test.assertTrue(loaded != null, "Reload fixture");
        world.removeBlockEntity(real);
        world.setBlockEntity(loaded);
    }

    private static WeighPanEntity at(GameTestHelper t, BlockPos p) {
        return t.getBlockEntity(p, WeighPanEntity.class);
    }

    /// Change the receiving stop AFTER the take. A five-piece parcel cannot
    /// enter a two-place stop, even after the hoist and its tray are restored.
    private static void interrupt(GameTestHelper t) {
        var first = HEAD.below(2);
        t.setBlock(first, WORKS_CRATE.get());
        var source = (Container) t.getLevel().getBlockEntity(t.absolutePos(first));
        var item = TRANSFER_TRAY_ITEM.get();
        source.setItem(0, new ItemStack(item, 9));
        t.setBlock(TRAY, WEIGH_PAN.get());
        t.assertTrue(at(t,TRAY).setLimit(5), "Set the first five-piece lot");
        for (int i = 1; i <= 4; i++) t.setBlock(HEAD.east(i), CRANE_RAIL.get()
                .defaultBlockState().setValue(CraneRailBlock.AXIS, EAST.getAxis()));
        t.setBlock(HEAD.west(2), STEAM_GENERATOR.get().defaultBlockState()
                .setValue(SteamGeneratorBlock.FACING,EAST).setValue(SteamGeneratorBlock.CHARGE,7));
        t.setBlock(HEAD.west(), POWER_CABLE.get());
        t.setBlock(HEAD, BRIDGE_CRANE.get().defaultBlockState().setValue(BridgeCraneBlock.FACING,EAST));
        t.onEachTick(new Runnable() {
            int stage, held, removed;
            @Override public void run() {
                var pan = at(t,TRAY);
                var crane = t.getBlockEntity(HEAD, BridgeCraneEntity.class);
                int hook = crane.cargo().getCount(), in = pan.countItem(item);
                t.assertValueEqual(source.countItem(item) + hook + in + removed, 9, "One owner per unit");
                if (stage == 0 && hook > 0) {
                    t.assertValueEqual(hook, 5, "Only take what fits");
                    t.assertTrue(pan.setLimit(2), "Lower the rail while the pan is still empty");
                    stage++;
                } else if (stage == 1 && crane.status() == BridgeCraneEntity.Status.FULL) {
                    t.assertValueEqual(hook, 5, "Keep the whole lot on the hook");
                    t.assertValueEqual(in, 0, "No partial drop");
                    if (++held == 8) {
                        reload(t, HEAD);
                        reload(t, TRAY);
                    } else if (held == 32) {
                        t.assertValueEqual(pan.limit(), 2, "Limit persisted");
                        t.assertTrue(pan.setLimit(5), "Let the load land");
                        stage++;
                    }
                } else if (stage == 2 && in > 0) {
                    t.assertValueEqual(in, 5, "One deposit after interruption");
                    t.assertValueEqual(pan.signal(), 15, "Full-contact output");
                    t.assertTrue(!pan.setLimit(2) && pan.limit() == 5, "Never trim paid goods");
                    removed = pan.removeItem(0, 4).getCount();
                    t.assertValueEqual(pan.room(), 4, "Partial collection exposes exactly four places");
                    stage++;
                } else if (stage == 3 && in == 5) {
                    t.assertTrue(source.isEmpty() && crane.cargo().isEmpty(), "Final four units settled");
                    t.succeed();
                }
            }
        });
    }

    /// A real two-piece die, a two-place end stop and two batches. No
    /// additional power may be consumed while the second batch is blocked.
    private static void twinned(GameTestHelper t) {
        var world = t.getLevel();
        int energy = Electrical.STORAGE_STEP_J * PowerAccumulatorBlock.CAPACITY;
        FittingWing.place(world, t.absolutePos(BED), 2);
        var out = BED.east(2);
        t.setBlock(out, WEIGH_PAN.get());
        t.assertTrue(at(t,out).setLimit(2), "One real die stroke per load");
        t.setBlock(BANK, POWER_ACCUMULATOR.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,EAST)
                .setValue(PowerAccumulatorBlock.CHARGE, PowerAccumulatorBlock.CAPACITY));
        t.assertTrue(EnergyBuffer.storeJ(world, t.absolutePos(BANK), t.getBlockState(BANK), energy), "Charge the cell");
        t.setBlock(BED.west(3), WORKS_CRATE.get());
        var stock = (Container) world.getBlockEntity(t.absolutePos(BED.west(3)));
        stock.setItem(0, new ItemStack(IRON_PLATE.get(),4));
        t.setBlock(BED.west(2), BELT.get().defaultBlockState().setValue(TransportBlock.FACING,EAST));
        t.runAfterDelay(195, () -> {
            var pan = at(t,out);
            t.assertValueEqual(pan.countItem(TRANSFER_TRAY_ITEM.get()), 2, "Actual product, not a proxy");
            t.assertValueEqual(pan.signal(), 15, "End stop under a paired machine");
            reload(t, out);
        });
        t.runAfterDelay(247, () -> {
            var pan = at(t,out);
            t.assertValueEqual(pan.limit(), 2, "Stop stays on the machine");
            t.assertValueEqual(pan.removeItem(0,64).getCount(), 2, "First load secured");
        });
        t.runAfterDelay(449, () -> {
            t.assertValueEqual(at(t,out).countItem(TRANSFER_TRAY_ITEM.get()), 2, "Second pair arrived without manual restart");
            t.assertTrue(stock.isEmpty(), "Only four plates spent");
            int spent = energy - EnergyBuffer.storedJ(world, t.absolutePos(BANK), t.getBlockState(BANK));
            t.assertValueEqual(spent, 2 * (JigTableEntity.WORK_J + 4 * PickerArmEntity.STROKE_J), "No second charge for retry");
            t.succeed();
        });
    }

    /// A template carries a setting, never the plate, count, spring motion,
    /// sample item or its arbitrary data. A regular belt sees the new limit.
    private static void replicate(GameTestHelper t) {
        var world = t.getLevel();
        var outer = BED.east(2);
        t.setBlock(BED, WEIGH_PAN.get().defaultBlockState().setValue(WeighPanBlock.FACE, NORTH));
        var original = at(t,BED);
        t.assertTrue(!original.setLimit(0) && !original.setLimit(65) && original.setLimit(3), "Setting range");
        var cargo = new ItemStack(Items.COPPER_INGOT,2);
        cargo.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Lot 799"));
        original.setItem(0,cargo);
        original.publish(world);
        var visual = original.getUpdateTag(world.registryAccess());
        t.assertTrue(!visual.contains("stock") && !visual.toString().contains("Lot 799"), "Only a visible silhouette");
        var rule = new AssemblyModules();
        var source = new ModuleRule.Source(world, t.absolutePos(BED), t.getBlockState(BED), null, p -> false);
        var note = rule.read(source);
        t.assertTrue(note.equals(ModuleRule.Note.of(3)), "Copy only the stop");
        var turned = rule.rotate(rule.shell(source.live()), Rotation.CLOCKWISE_90);
        t.setBlock(outer, turned);
        t.assertValueEqual(turned.getValue(WeighPanBlock.FACE), EAST, "The handle rotates with the floor plan");
        var site = new ModuleRule.Site(world,t.absolutePos(outer),turned,note,Rotation.CLOCKWISE_90,null,new ModuleRule.Draft() {
            public BlockState planned(BlockPos p) { return null; }
            public MachinePorts plannedPorts(BlockPos p) { return null; }
        });
        var shelf = at(t,outer);
        t.assertTrue(rule.valid(site) && rule.install(site) && shelf.limit() == 3 && shelf.isEmpty(), "Install empty");
        t.assertValueEqual(original.getItem(0).getCount(), 2, "Original stock untouched");
        reload(t, BED);
        t.assertTrue(ItemStack.matches(at(t,BED).getItem(0), cargo), "Reload keeps the original lot");
        t.setBlock(BED.east(), BELT.get().defaultBlockState().setValue(TransportBlock.FACING,EAST));
        t.runAfterDelay(60, () -> {
            t.assertTrue(at(t,BED).isEmpty() && ItemStack.matches(cargo,shelf.getItem(0)), "Real belt transfer");
            t.assertTrue(shelf.signal() > 0 && shelf.signal() < 15 && shelf.room() == 1, "Leave a single place");
            t.assertTrue(shelf.setLimit(2) && shelf.signal() == 15, "Lower a stop onto, not through, the goods");
            t.succeed();
        });
    }
}
