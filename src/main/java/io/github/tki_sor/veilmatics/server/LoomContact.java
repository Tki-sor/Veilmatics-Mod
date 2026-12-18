package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.LoomPart.Kind;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/// The same seat that would receive a real transfer. Room in a face is not
/// proof of a socket. A second conductor on a cabinet must not displace the
/// first wire or become an unmetered bypass through the charging terminal.
final class LoomContact {
    private LoomContact() {}
    static final String KEY = "loom_sockets";

    static int role(Level level, BlockPos pos, List<LoomPart> lanes, LoomPart p,
                    Direction side, BlockState neighbor) {
        if (!p.open(side) || neighbor == null || neighbor.isAir() || Conduits.is(neighbor)) return 0;
        var at = pos.relative(side);
        var back = side.getOpposite();
        if (p.kind() == Kind.SIGNAL) return SignalLanes.contact(lanes,p,side,neighbor);
        if (p.kind() == Kind.WATER) {
            var r = LoomHydraulics.port(level,pos,p,side,neighbor,lanes);
            return r == null ? 0 : LoomHydraulics.hotInlet(neighbor,r) ? 3 :
                    r == Role.PRODUCT || r == Role.BYPRODUCT || r == Role.HEAT_OUT ? 2 : 1;
        }
        if (p.kind() == Kind.STEAM) {
            if (LoomLinks.entry(lanes,Kind.STEAM,side) != p.id()
                    || !SteamDuctBlock.socket(level,at,neighbor,back)) return 0;
            return neighbor.getBlock() instanceof SteamGeneratorBlock || neighbor.getBlock() instanceof GeothermalWell.Valve ? 2 : 1;
        }
        boolean twin = PowerCableBlock.paired(level,at,neighbor,back);
        if (twin) {
            if (LoomLinks.terminal(lanes,side,true,true) == p.id()) return 1;
            if (LoomLinks.terminal(lanes,side,true,false) == p.id()) return 2;
            return 0;
        }
        if (LoomLinks.terminal(lanes,side,false,true) != p.id()
                || !PowerCableBlock.connects(level,at,side,neighbor)) return 0;
        return PowerCableBlock.supplyPort(level,at,neighbor,side) ? 2 : 1;
    }

    /// Only the visual seat roles are sent. No machine internals, cargo,
    /// flowing quantity, network IDs or stale bindings enter the world save.
    static void stamp(ServerLevel level, BlockPos pos, List<LoomPart> parts, CompoundTag tag) {
        int[] bits = null;
        for (var side : Conduits.FACES) {
            var state = PowerCableBlock.loaded(level,pos.relative(side));
            if (state == null || state.isAir() || Conduits.is(state) || Conduits.raw(state) != null) continue;
            for (int i = 0; i < parts.size(); i++) {
                int slot = role(level,pos,parts,parts.get(i),side,state);
                if (slot == 0) continue;
                if (bits == null) bits = new int[parts.size()];
                bits[i] |= slot << (2*side.ordinal());
            }
        }
        if (bits != null) tag.putIntArray(KEY,bits);
    }

    /// A machine can change its saved face map without changing block state.
    static void refresh(ServerLevel level, BlockPos pos) {
        for (var d : Conduits.FACES) {
            var at = pos.relative(d);
            var state = PowerCableBlock.loaded(level,at);
            if (state != null && Conduits.is(state))
                level.sendBlockUpdated(at,state,state,net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
        }
    }
}
