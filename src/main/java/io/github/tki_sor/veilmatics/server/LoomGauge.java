package io.github.tki_sor.veilmatics.server;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jspecify.annotations.Nullable;

/// Instruments read across the pane. They are not pipe ends: they need no
/// artificial T-junction and cannot make two parallel water lines neighbours.
/// The sensing head is centred on the fitted face. Its closest bore wins;
/// ties are stable across list reordering, rotation and blueprint mirrors.
public final class LoomGauge {
    private LoomGauge() {}

    static boolean exposed(BlockState rack, Direction side) {
        return side != Direction.UP || !(Conduits.deck(rack) || rack.getValueOrElse(TransportBlock.UNDER, false));
    }

    static int pick(List<LoomPart> layout, Direction side) {
        int closest = Integer.MAX_VALUE, selected = -1;
        for (int i = 0; i < layout.size(); i++) {
            var line = layout.get(i);
            if (line.kind() != LoomPart.Kind.WATER) continue;
            // Use the same 2.5 px low seat as the mesh. Twice-pixel units
            // avoid allocating vectors, hit shapes or sorting candidate lists.
            int dx = 2 * line.x() - 16 - 16 * side.getStepX();
            int dy = (line.y() == 3 ? 5 : 2 * line.y()) - 16 - 16 * side.getStepY();
            int dz = 2 * line.z() - 16 - 16 * side.getStepZ();
            int d = 2 * (dx*dx + dy*dy + dz*dz) + (line.fixed() ? 0 : 1);
            if (d < closest || d == closest && line.id() < layout.get(selected).id()) {
                closest = d;
                selected = i;
            }
        }
        return selected;
    }

    public static int id(Level level, BlockPos at, Direction side) {
        var rack = PowerCableBlock.loaded(level, at);
        if (rack == null || !Conduits.is(rack) || !exposed(rack, side)) return -1;
        var lanes = Conduits.at(level, at);
        int n = pick(lanes, side);
        return n < 0 ? -1 : lanes.get(n).id();
    }

    static boolean head(@Nullable BlockState state, Direction side) {
        if (state == null) return false;
        var block = state.getBlock();
        return (block instanceof PipePickupBlock || block instanceof DoseMeterBlock
                || block instanceof MakeupValveBlock || block instanceof EqualizingValveBlock)
                && state.getValue(BlockStateProperties.FACING) == side.getOpposite();
    }

    /// One derived bit per lane (at most 27). Rebuild this only as part of
    /// the existing contact-geometry invalidation, never on a flow packet.
    static int bands(BlockState rack, List<LoomPart> layout, BlockState[] shell) {
        int mask = 0;
        for (var side : Conduits.FACES) {
            if (!head(shell[side.ordinal()], side) || !exposed(rack, side)) continue;
            int n = pick(layout, side);
            if (n >= 0) mask |= 1 << n;
        }
        return mask;
    }

    static int mouths(ServerLevel level, BlockPos at, Direction side) {
        var part = Conduits.find(level, at, id(level, at, side));
        if (part == null) return 0;
        int mask = 0;
        for (var dir : Conduits.FACES) {
            if (dir == side || !part.open(dir)) continue;
            var peer = at.relative(dir);
            var state = PowerCableBlock.loaded(level, peer);
            if (state == null || !PowerCableBlock.activePosition(level, peer)) continue;
            if (FluidPipeBlock.hasTerminal(state) || state.getBlock() instanceof PenstockBlock) {
                if (LoomHydraulics.port(level, at, part, dir, state) != null) mask |= LoomPart.bit(dir);
            } else if (Conduits.is(state) ? LoomLinks.mate(level, at, part, dir) > 0
                    : LoomLinks.mate(level, at, part, dir) == 0
                    && FluidPipeBlock.inlet(level, peer, state, dir.getOpposite()))
                mask |= LoomPart.bit(dir);
        }
        return mask;
    }

    static Component label(ServerLevel level, BlockPos pos, BlockState state, Component reading) {
        var face = state.getValue(BlockStateProperties.FACING);
        int id = id(level, pos.relative(face), face.getOpposite());
        return id <= 0 ? reading : Component.translatable("status.veilmatics.flow_probe.lane", id, reading);
    }
}
