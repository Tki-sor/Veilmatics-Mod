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
import io.github.tki_sor.veilmatics.simulation.SolarArc;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import com.mojang.authlib.GameProfile;
import java.util.UUID;

import static net.minecraft.core.Direction.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Quarter-turn a hot tower. Even a successful preflight doesn't grant
/// ownership of a mirror that is already directed to a neighbouring tower.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class SunFieldCopyTest {
    private static final Identifier TEST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "solar_field_copy");
    private static final Identifier SITE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");

    private SunFieldCopyTest() {}

    @SubscribeEvent
    public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> registry.register(TEST, SunFieldCopyTest::check));
    }

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        var data = new TestData<>(event.registerEnvironment(TEST), SITE, 60, 0, true);
        event.registerTest(TEST, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, TEST), data));
    }

    private static void check(GameTestHelper t) {
        var level = t.getLevel();
        var from = t.absolutePos(new BlockPos(1, 0, 2));
        var to = t.absolutePos(new BlockPos(9, 0, 2));
        var actor = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "sunwright"));
        actor.setPos(Vec3.atBottomCenterOf(from.south(2)));
        WorkshopReach.update(actor.getAttribute(Attributes.BLOCK_INTERACTION_RANGE), true);

        var well = SUNWELL.get().defaultBlockState();
        var panel = HELIOSTAT.get().defaultBlockState();
        var support = SUN_RISER.get().defaultBlockState();
        var crown = SUN_CROWN.get().defaultBlockState();
        level.setBlockAndUpdate(from, well);
        level.setBlockAndUpdate(from.above(), support);
        level.setBlockAndUpdate(from.above(2), crown);
        SunRiserBlock.glow(level, from.above(2), SolarArc.MAX_W);
        level.setBlockAndUpdate(from.east(), DUSK_GLASS.get().defaultBlockState().setValue(DuskGlassBlock.SOCKET, WEST));
        level.setBlockAndUpdate(from.east(3), panel.setValue(HeliostatBlock.AIM, 6));
        level.setBlockAndUpdate(from.east(2).south(2), panel.setValue(HeliostatBlock.AIM, 7));
        level.setBlockAndUpdate(from.south(3), panel); // receiving, but outside the drawing
        t.assertTrue(MachinePorts.resolve(level, from, well).with(MachinePorts.Role.WATER, DOWN)
                .with(MachinePorts.Role.POWER_OUT, WEST).write(level, from, well), "Independent inlet and outlet");
        var water = level.getCapability(Capabilities.Fluid.BLOCK, from, DOWN);
        t.assertTrue(water != null, "Real water port");
        try (var tx = Transaction.openRoot()) {
            t.assertValueEqual(water.insert(0, FluidResource.of(Fluids.WATER), 750, tx), 750, "Fill old machine");
            tx.commit();
        }
        t.assertTrue(EnergyBuffer.storeJ(level, from, well, 6_000), "Preheat");
        var old = (SandReservoir) level.getBlockEntity(from.east());
        old.toggle(level);
        var sand = SandReservoir.plan(level, from, 100, 0, false);
        t.assertTrue(sand != null, "Warm the original reservoir");
        sand.commit(level);
        sand.publish(level);
        var heat = old.usableJ();
        t.assertTrue(heat > 0 && old.follow(), "Original is charged and set to assist");
        t.assertValueEqual(SolarField.inspect(level, from).plates(), 3, "All physical mirrors receive light");

        var corner = from.east(3).above(2).south(2);
        try {
            ModuleDrawing.capture(actor, from, corner.below());
            t.fail("Incomplete tower accepted");
        } catch (ModuleDrawing.Refused refused) {
            t.assertValueEqual(refused.issue, ModuleIssue.SPLIT, "Do not copy a tower minus its crown");
        }
        var group = ModuleDrawing.capture(actor, from, corner);
        t.assertValueEqual(group.supplyWatts, 2 * SolarArc.PANEL_W, "Only the two selected mirrors contribute");
        t.assertValueEqual(group.parts.size(), 6, "Three tower blocks, two mirrors and one thermal store");
        t.assertValueEqual(ModuleDrawing.capture(actor, from, from.above(2)).supplyWatts, 0,
                "A bare tower isn't a free 8 kW source");
        int slot = 9;
        for (var part : group.bill) actor.getInventory().setItem(slot++, new ItemStack(part.item(), part.count()));
        actor.setPos(Vec3.atBottomCenterOf(to.east(2).south()));

        var turn = Rotation.CLOCKWISE_90;
        var post = to.south(2).above();
        level.setBlockAndUpdate(post, Blocks.STONE.defaultBlockState());
        var blocked = new ModulePlacement(actor, group, to, turn);
        t.assertValueEqual(blocked.issue, ModuleIssue.OPTICAL, "A seated tower still needs an open beam");
        t.assertTrue(blocked.problem.equals(to.south(3)), "Mark the affected rotated mirror");
        level.removeBlock(post, false);
        var existing = to.west(3);
        level.setBlockAndUpdate(existing, well);
        level.setBlockAndUpdate(existing.above(), support);
        level.setBlockAndUpdate(existing.above(2), support);
        level.setBlockAndUpdate(existing.above(3), crown);
        level.setBlockAndUpdate(to.east(3), panel.setValue(HeliostatBlock.AIM, 6));
        var crossed = new ModulePlacement(actor, group, to, turn);
        t.assertValueEqual(crossed.issue, ModuleIssue.OPTICAL, "Never redirect an existing neighbour");
        t.assertTrue(crossed.problem.equals(to), "Mark the intercepting receiver");
        t.assertValueEqual(new ModuleStock(actor, group.bill).missing, 0, "Survey never spends parts");
        level.removeBlock(to.east(3), false);

        var plan = new ModulePlacement(actor, group, to, turn);
        t.assertValueEqual(plan.issue, ModuleIssue.CLEAR, "Rotated two-facet station");
        plan.build();
        t.assertValueEqual(new ModuleStock(actor, group.bill).missing, 6, "Every shell paid once");
        t.assertValueEqual(SolarField.inspect(level, to).plates(), 2, "Diagonal and cardinal mirrors moved");
        var copy = (SandReservoir) level.getBlockEntity(to.south());
        t.assertTrue(copy.follow() && copy.usableJ() == 0 && old.usableJ() == heat, "Setting but no sand charge");
        t.assertTrue(level.getBlockState(to.south()).getValue(DuskGlassBlock.SOCKET) == NORTH,
                "Sand fitting still points to this well");
        t.assertValueEqual(SunRiserBlock.Crown.brightness(level.getBlockState(to.above(2))), 0, "Cold hood");
        var ports = MachinePorts.resolve(level, to, level.getBlockState(to));
        t.assertValueEqual(ports.side(MachinePorts.Role.POWER_OUT), NORTH, "Rotated outlet");
        t.assertValueEqual(ports.side(MachinePorts.Role.WATER), DOWN, "Water remains below");
        t.assertTrue(ProcessBuffer.water(level, from) == 750 && ProcessBuffer.water(level, to) == 0,
                "No copied water");
        t.assertTrue(EnergyBuffer.storedJ(level, from, well) == 6_000 && EnergyBuffer.storedJ(level, to, well) == 0,
                "No copied heat");
        t.succeed();
    }
}
