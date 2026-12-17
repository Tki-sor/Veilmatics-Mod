package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.EAST;
import static net.minecraft.core.Direction.SOUTH;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// A rolling update must not cost a running workshop its signed queue, nor
/// turn the order book into an alternative way of learning the technology.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class DieTicketTest {
    private static final Identifier ID = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "die_inherited_order");

    private DieTicketTest() {}

    @SubscribeEvent public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> registry.register(ID, DieTicketTest::resume));
    }

    @SubscribeEvent public static void tests(RegisterGameTestsEvent event) {
        var data = new TestData<>(event.registerEnvironment(ID),
                Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test"), 120, 0, true);
        event.registerTest(ID, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, ID), data));
    }

    private static void reload(GameTestHelper test, BlockPos pos, boolean old, boolean wrongTicket) {
        var level = test.getLevel();
        var at = test.absolutePos(pos);
        var drum = test.getBlockEntity(pos, DieDrumEntity.class);
        var tag = drum.saveWithFullMetadata(level.registryAccess());
        var serial = tag.getLongOr("signed", 0);
        test.assertTrue(serial != 0 && drum.line() == 1, "The first die signed a real shipment");
        if (old) tag.remove("inherited");
        if (wrongTicket) tag.putLong("signed", serial ^ 2);
        var restored = BlockEntity.loadStatic(at, level.getBlockState(at), tag, level.registryAccess());
        test.assertTrue(restored instanceof DieDrumEntity, "Reload indexing head");
        level.removeBlockEntity(at);
        level.setBlockEntity(restored);
        level.scheduleTick(at, DIE_DRUM.get(), 1);
    }

    private static void resume(GameTestHelper t) {
        var level = t.getLevel();
        var old = new BlockPos(3, 1, 1);
        var current = old.south(2);
        var stale = old.south(4);
        var bill = new KitDocketItem.Bill(List.of(new KitOrder(BELT_ITEM.get(), 1), new KitOrder(SPLITTER_ITEM.get(), 1)));
        for (var pos : List.of(old, current, stale)) {
            var bed = pos.south();
            t.setBlock(bed, JIG_TABLE.get().defaultBlockState().setValue(TransferTrayBlock.FACE, EAST));
            t.setBlock(bed.east(), Blocks.BARREL);
            var store = t.getBlockEntity(bed.east(), BarrelBlockEntity.class);
            store.setItem(0, new ItemStack(BELT_ITEM.get()));
            store.setItem(1, new ItemStack(SPLITTER_ITEM.get()));
            t.setBlock(pos, DIE_DRUM.get().defaultBlockState().setValue(DieDrumBlock.FACING, SOUTH));
            t.getBlockEntity(pos, DieDrumEntity.class).mount(level, bill);
        }
        t.runAfterDelay(27, () -> {
            reload(t, old, true, false);
            reload(t, old, false, false);
            reload(t, current, false, false);
            reload(t, stale, true, true);
        });
        t.runAfterDelay(63, () -> {
            var inherited = t.getBlockEntity(old, DieDrumEntity.class);
            t.assertTrue(inherited.phase() == DieDrumEntity.Phase.DONE, "Old machine finished its own queue");
            t.assertTrue(t.getBlockEntity(stale, DieDrumEntity.class).phase() == DieDrumEntity.Phase.LOST,
                    "A head on the wrong machine cannot inherit");
            t.assertTrue(t.getBlockEntity(current, DieDrumEntity.class).phase() == DieDrumEntity.Phase.RESEARCH,
                    "Modern sheets still require the next technology after a save");
            inherited.mount(level, new KitDocketItem.Bill(List.of(new KitOrder(ELECTRIC_MOTOR_ITEM.get(), 1))));
        });
        t.runAfterDelay(96, () -> {
            t.assertTrue(t.getBlockEntity(old, DieDrumEntity.class).phase() == DieDrumEntity.Phase.RESEARCH,
                    "A new docket cannot reuse an old ticket");
            t.assertTrue(Manufacturing.missing(level, SPLITTER_ITEM.get()) != null, "No global unlock");
            t.succeed();
        });
    }
}
