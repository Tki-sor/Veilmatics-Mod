package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static net.minecraft.core.Direction.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;

/// Initial fixtures of the opt-in valley yard. The caller lays the
/// eastbound iron plate belt up to x=-2 and powers the cable at y=-1.
/// A cycle uses two real plates, two copper and one shaft for two trays.
public final class FittingWing {
    private FittingWing() {}

    public static void place(ServerLevel level, BlockPos locator) { place(level, locator, 16); }

    public static void place(ServerLevel level, BlockPos locator, int spareBatches) {
        place(level, locator, spareBatches, false);
    }

    /// Dedicated crate mouths are an explicit layout choice. A general
    /// purpose cell can still draw any unmarked input from either store.
    public static void place(ServerLevel level, BlockPos locator, int spareBatches, boolean markIntakes) {
        if (spareBatches < 0 || spareBatches > 32) throw new IllegalArgumentException("Oversized supply");
        // This is a one-time installation, never a restock on load. Reject
        // even an empty existing inventory rather than replacing a player build.
        for (int x = -1; x <= 2; x++) {
            if (!clear(level, locator.offset(x, 0, 0)) || x < 2 && !clear(level, locator.offset(x, -1, 0)))
                return;
        }
        for (int z = -3; z <= 3; z++) if (z != 0 && !clear(level, locator.offset(0, 0, z))) return;

        var arm = locator.west();
        var jig = locator.east();
        var shelf = jig.east();
        level.setBlock(arm, PICKER_ARM.get().defaultBlockState().setValue(PickerArmBlock.FACING, EAST), Block.UPDATE_ALL);
        level.setBlock(locator, LOCATOR_TABLE.get().defaultBlockState().setValue(TransferTrayBlock.FACE, SOUTH), Block.UPDATE_ALL);
        level.setBlock(jig, JIG_TABLE.get().defaultBlockState().setValue(TransferTrayBlock.FACE, SOUTH), Block.UPDATE_ALL);
        crate(level, shelf, UP, ItemStack.EMPTY);
        var state = level.getBlockState(arm);
        MachinePorts.resolve(level, arm, state).with(FEED, WEST).with(PRODUCT, EAST).with(POWER, DOWN)
                .write(level, arm, state);
        state = level.getBlockState(locator);
        MachinePorts.resolve(level, locator, state).with(FEED, WEST).with(REAGENT, NORTH).with(MEDIUM, SOUTH)
                .with(PRODUCT, EAST).with(POWER, DOWN).write(level, locator, state);
        state = level.getBlockState(jig);
        MachinePorts.resolve(level, jig, state).with(FEED, WEST).with(PRODUCT, EAST).with(POWER, DOWN)
                .write(level, jig, state);
        if (level.getBlockEntity(jig) instanceof JigTableEntity table)
            table.setSample(level, new ItemStack(TRANSFER_TRAY_ITEM.get()));
        if (level.getBlockEntity(arm) instanceof PickerArmEntity hand) hand.tune(level, IRON_PLATE.get());

        for (int x = -1; x <= 1; x++)
            level.setBlock(locator.offset(x, -1, 0), POWER_CABLE.get().defaultBlockState(), Block.UPDATE_ALL);
        for (int z = 1; z <= 2; z++) {
            level.setBlock(locator.north(z), BELT.get().defaultBlockState().setValue(TransportBlock.FACING, SOUTH), Block.UPDATE_ALL);
            level.setBlock(locator.south(z), BELT.get().defaultBlockState().setValue(TransportBlock.FACING, NORTH), Block.UPDATE_ALL);
        }
        crate(level, locator.north(3), SOUTH, new ItemStack(Items.COPPER_INGOT, 2 * spareBatches));
        crate(level, locator.south(3), NORTH, new ItemStack(SHAFT_ITEM.get(), spareBatches));
        if (markIntakes) {
            stencil(level, locator.north(2), new ItemStack(Items.COPPER_INGOT));
            stencil(level, locator.south(2), new ItemStack(SHAFT_ITEM.get()));
        }
    }

    private static void stencil(ServerLevel level, BlockPos pos, ItemStack sample) {
        if (level.getBlockEntity(pos) instanceof TransportBlockEntity mouth) mouth.toggleIntakeMark(level, sample);
    }

    private static boolean clear(ServerLevel level, BlockPos pos) {
        return level.hasChunkAt(pos) && !level.getBlockState(pos).hasBlockEntity();
    }

    private static void crate(ServerLevel level, BlockPos pos, Direction face, ItemStack stock) {
        level.setBlock(pos, WORKS_CRATE.get().defaultBlockState().setValue(BarrelBlock.FACING, face), Block.UPDATE_ALL);
        if (!stock.isEmpty() && level.getBlockEntity(pos) instanceof Container inventory) {
            inventory.setItem(0, stock);
            inventory.setChanged();
        }
    }
}
