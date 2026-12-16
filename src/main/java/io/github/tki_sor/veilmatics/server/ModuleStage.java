package io.github.tki_sor.veilmatics.server;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.util.BlockSnapshot;

/// Stage one shell using NeoForge's normal snapshot capture. The plain
/// UPDATE_SKIP_ALL_SIDEEFFECTS mask still calls markAndNotifyBlock on 26.4:
/// it updates POIs and invokes state listeners, even on an unpaid change.
/// A speculative barrel removal, for example, would lose a fisher's claim
/// even if an unsupported torch later vetoes the whole order.
///
/// Scope capture to each setBlock call, never to permissions, place events,
/// equipment installation or interactions with another mod. Only the caller
/// notifies neighbours and POIs, once, after the inventory operation.
final class ModuleStage {
    private ModuleStage() {}

    static boolean write(ServerLevel level, List<BlockSnapshot> previous, BlockPos pos, BlockState next) {
        if (level.captureBlockSnapshots || level.restoringBlockSnapshots) return false;
        int start = level.capturedBlockSnapshots.size();
        level.captureBlockSnapshots = true;
        try {
            return level.setBlock(pos, next, Block.UPDATE_SKIP_ALL_SIDEEFFECTS)
                    && level.capturedBlockSnapshots.size() == start + 1;
        } finally {
            level.captureBlockSnapshots = false;
            var captured = level.capturedBlockSnapshots;
            if (captured.size() == start + 1) {
                previous.add(captured.remove(start));
            } else if (captured.size() > start) {
                // An unexpected nested change must also be unwound, never
                // treated as part of the quoted equipment.
                var nested = captured.subList(start, captured.size());
                previous.addAll(nested);
                nested.clear();
            }
        }
    }

    static void restore(ServerLevel level, BlockSnapshot previous) {
        // The forward change did not touch POIs. The reverse must not
        // announce a second workstation or duplicate machine callbacks.
        boolean outer = level.captureBlockSnapshots;
        int start = level.capturedBlockSnapshots.size();
        level.captureBlockSnapshots = true;
        try {
            previous.restore(Block.UPDATE_SKIP_ALL_SIDEEFFECTS | Block.UPDATE_CLIENTS);
        } finally {
            level.captureBlockSnapshots = outer;
            var captured = level.capturedBlockSnapshots;
            if (captured.size() > start) captured.subList(start, captured.size()).clear();
        }
    }
}
