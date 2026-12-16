package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/// A powered machine's physical intake, also queried by the client before placement.
/// Face points from the machine to the adjacent conductor. This predicate must be
/// pure: a configurable POWER socket (if present) overrides it on the live machine.
/// Drawing through PowerCableBlock.transfer still requires a real, loaded intake.
public interface PowerInlet {
    boolean acceptsPower(BlockState state, Direction face);
}
