package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

/// One real cutter can never spend a machining stroke at two tables.
abstract class CutterMotion {
    final BlockPos tool;
    @Nullable BlockPos target,lastFinished;
    CutterMotion(BlockPos tool){this.tool=tool;}
    abstract boolean serves(BlockPos table);
    abstract boolean docked(BlockPos table);
    abstract boolean trackOccupied();
    abstract int advance(ServerLevel level,BlockPos drive,BlockPos table,int limit,VoxelPlant.Snapshot works);
    boolean ready(ServerLevel level,BlockPos table){return true;}
}
