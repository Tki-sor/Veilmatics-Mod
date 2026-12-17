package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.LoomPart.Kind;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidUtil;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.transfer.TransferPreconditions;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import org.jspecify.annotations.Nullable;

/// A short-lived view of attached machine tanks. No item exchange, capacity or fluid stock of its own.
record PipeTap(ServerLevel level, BlockPos pos, @Nullable Direction face, int lane)
        implements ResourceHandler<FluidResource> {
    PipeTap(ServerLevel level, BlockPos pos, @Nullable Direction face) { this(level, pos, face, 0); }

    static @Nullable PipeTap hosted(ServerLevel level, BlockPos pos, @Nullable Direction face) {
        var tap = new PipeTap(level, pos.immutable(), face);
        return tap.socket(true) != 0 || tap.socket(false) != 0 ? tap : null;
    }

    static InteractionResult use(ServerLevel level, BlockPos pos, int id, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (!ProcessBuffer.bucket(stack) && !stack.is(Items.LAVA_BUCKET)) return InteractionResult.PASS;
        if (!(player instanceof ServerPlayer actor) || !MachinePorts.permitted(actor, level, pos)
                || !stack.isComponentsPatchEmpty() || Transaction.getLifecycle() != Transaction.Lifecycle.NONE)
            return InteractionResult.FAIL;
        var part = Conduits.find(level, pos, id);
        if (part == null || part.kind() != Kind.WATER) return InteractionResult.PASS;
        var tap = new PipeTap(level, pos.immutable(), null, id);
        if (!FluidUtil.interactWithFluidHandler(actor, hand, pos, tap, null)) {
            actor.sendOverlayMessage(Component.translatable("status.veilmatics.line." + (stack.is(Items.LAVA_BUCKET)
                    ? "core" : stack.is(Items.BUCKET) ? "draw" : "fill")));
        }
        return InteractionResult.SUCCESS;
    }

    /// Unsided automation must not silently splice two different water lines.
    /// A player can aim at an exact lane; a sided capability uses the same
    /// unique physical mate as a neighbouring pump.
    private int socket(boolean draw) {
        if (lane > 0) return lane;
        var parts = Conduits.at(level, pos);
        if (face != null) {
            int id = LoomLinks.entry(parts, Kind.WATER, face);
            var part = id > 0 ? Conduits.find(level, pos, id) : null;
            return part != null && (draw ? LoomLinks.sends(part, face) : LoomLinks.receives(part, face)) ? id : 0;
        }
        int id = 0;
        for (var part : parts) if (part.kind() == Kind.WATER) {
            if (id != 0) return 0;
            id = part.id();
        }
        return id;
    }

    private @Nullable FluidLine route(int slot, boolean draw) {
        if (slot != 0) return null;
        var state = PowerCableBlock.loaded(level, pos);
        if (state == null) return null;
        if (lane == 0 && (state.getBlock() instanceof CisternValveBlock || state.getBlock() instanceof BlastStoveBlock.Jacket)) {
            var front = state.getValue(state.getBlock() instanceof BlastStoveBlock.Jacket
                    ? BlastStoveBlock.FACING : CisternValveBlock.FACING);
            if (face != null && face != front) return null;
            var line = draw ? FluidLine.intake(level, pos, front) : FluidLine.fromPump(level, pos, front);
            return line.capacity() == 0 ? null : line;
        }
        int id = 0;
        if (Conduits.is(state)) {
            id = socket(draw);
            if (id <= 0) return null;
        } else if (lane > 0 || !(state.getBlock() instanceof FluidPipeBlock)
                || face != null && !state.getValue(FluidPipeBlock.JOINT).passes(face)) return null;
        var line = FluidLine.tapped(level, pos, id, draw);
        return line.capacity() == 0 ? null : line;
    }
    @Override public int size() { return 1; }
    @Override public FluidResource getResource(int slot) {
        var line = route(slot, true);
        return line == null || line.available() == 0 ? FluidResource.EMPTY : line.medium();
    }
    @Override public long getAmountAsLong(int slot) {
        var line = route(slot, true);
        return line == null ? 0 : line.available();
    }
    @Override public long getCapacityAsLong(int slot, FluidResource resource) {
        var line = route(slot, false);
        if (line == null) line = route(slot, true);
        return line == null || !resource.isEmpty() && !line.medium().equals(resource) ? 0 : line.room() + line.available();
    }
    @Override public boolean isValid(int slot, FluidResource fluid) {
        var line = route(slot, false);
        return line != null && (fluid.isEmpty() || line.medium().equals(fluid));
    }
    @Override public int insert(int slot, FluidResource resource, int amount, TransactionContext tx) {
        TransferPreconditions.checkNonEmptyNonNegative(resource, amount);
        var line = route(slot, false);
        return line == null || !line.medium().equals(resource) ? 0 : line.supply(amount, tx);
    }
    @Override public int extract(int slot, FluidResource resource, int amount, TransactionContext tx) {
        TransferPreconditions.checkNonEmptyNonNegative(resource, amount);
        var line = route(slot, true);
        return line == null || !line.medium().equals(resource) ? 0 : line.draw(amount, tx);
    }
}
