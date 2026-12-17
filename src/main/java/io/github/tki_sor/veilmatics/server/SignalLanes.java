package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DiodeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/// An insulated control pair. Only matching conductors share a signal;
/// the carrier itself is never a redstone source.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class SignalLanes {
    private SignalLanes() {}
    private static final Map<ServerLevel, Work> PENDING = new WeakHashMap<>();
    private static final class Work {
        final ArrayDeque<BlockPos> cells = new ArrayDeque<>();
        final HashSet<BlockPos> queued = new HashSet<>();
        long tick = Long.MIN_VALUE;
        int remaining;
        boolean updating;
        void add(BlockPos pos) {
            var key = pos.immutable();
            if (queued.add(key)) cells.addLast(key);
        }
    }

    static boolean receiver(BlockState state) {
        var block = state.getBlock();
        return block instanceof ElectricWorkshopBlock || block instanceof IndustrialAnalyzerBlock
                || block instanceof AlloyFurnaceBlock || block instanceof BlastStoveBlock.Jacket || PowerDisconnectBlock.automatic(state)
                || block instanceof EqualizingValveBlock || block instanceof MakeupValveBlock
                || block instanceof MeteredFeederBlock || block instanceof DemandFeederBlock
                || block instanceof LandingHeadBlock || state.is(ContentRegistry.CHUTE.get());
    }

    private static boolean source(BlockState s, Direction fromWire) {
        if (s.getBlock() instanceof StockSensorBlock)
            return fromWire == s.getValue(StockSensorBlock.FACING);
        if (s.getBlock() instanceof DemandWatchBlock)
            return fromWire == s.getValue(DemandWatchBlock.OUTPUT).getOpposite();
        if (s.getBlock() instanceof DiodeBlock)
            return fromWire == s.getValue(DiodeBlock.FACING);
        return s.isSignalSource() || s.is(Blocks.REDSTONE_BLOCK);
    }

    static int contact(List<LoomPart> parts, LoomPart p, Direction face, BlockState other) {
        if (LoomLinks.entry(parts, LoomPart.Kind.SIGNAL, face) != p.id()) return 0;
        if (p.accepts(face) && source(other, face)) return 2;
        if (other.getBlock() instanceof BlastStoveBlock.Jacket && other.getValue(BlastStoveBlock.FACING) != face.getOpposite()) return 0;
        return p.sends(face) && receiver(other) ? 1 : 0;
    }

    /// No steady-state tick. Native neighbour updates and wiring edits wake
    /// the affected cells; finite strength makes disconnected loops discharge.
    static void wake(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel server)) return;
        var lanes = Conduits.get(server,pos);
        if (lanes != null && lanes.hasSignal()) PENDING.computeIfAbsent(server,k -> new Work()).add(pos);
    }
    static void around(ServerLevel level, BlockPos pos) {
        var work = PENDING.computeIfAbsent(level,k -> new Work());
        work.add(pos);
        for (var face : Conduits.FACES) work.add(pos.relative(face));
    }

    @SubscribeEvent public static void finish(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel server) settle(server);
    }

    static void settle(ServerLevel level) {
        var work = PENDING.get(level);
        if (work == null || work.updating || work.cells.isEmpty()) return;
        long now = level.getGameTime();
        if (work.tick != now) {
            work.tick = now;
            work.remaining = 4096;
        }
        work.updating = true;
        try {
            propagate(level, work);
        } finally {
            work.updating = false;
        }
    }

    private static void propagate(ServerLevel level, Work work) {
        while (work.remaining > 0 && !work.cells.isEmpty()) {
            work.remaining--;
            var at = work.cells.removeFirst();
            work.queued.remove(at);
            var live = Conduits.get(level,at);
            if (live == null || !live.hasSignal()) continue;
            var here = live.parts();
            boolean changed = false, light = false;
            for (int j=0; j<here.size(); j++) {
                var wire = here.get(j);
                if (wire.kind() != LoomPart.Kind.SIGNAL) continue;
                int value = 0;
                for (var face : Conduits.FACES) {
                    if (!wire.accepts(face)) continue;
                    var near = at.relative(face);
                    var state = PowerCableBlock.loaded(level,near);
                    if (state == null) continue;
                    if (Conduits.is(state)) {
                        var peer = Conduits.get(level,near);
                        if (peer == null || !peer.hasSignal()) continue;
                        var parts = peer.parts();
                        int mate = LoomLinks.mate(here,parts,wire,face);
                        for (int k=0; k<parts.size(); k++) if (parts.get(k).id()==mate) {
                            if (parts.get(k).sends(face.getOpposite())) value=Math.max(value,peer.signal(k)-1);
                            break;
                        }
                    } else if (contact(here,wire,face,state)==2) {
                        int strength=state.is(Blocks.REDSTONE_BLOCK)?15:state.getSignal(level,near,face);
                        value=Math.max(value,Math.clamp(strength,0,15));
                    }
                    if (value==15) break;
                }
                int old=live.signal(j);
                if (value!=old) {
                    changed=true;
                    light|=(value==0)!=(old==0);
                    live.setSignal(j,value);
                }
            }
            if (!changed) continue;
            var state=live.owner().getBlockState();
            if (light) level.sendBlockUpdated(at,state,state,Block.UPDATE_CLIENTS);
            for (var face:Conduits.FACES) {
                var near=at.relative(face);
                var peer=PowerCableBlock.loaded(level,near);
                if (peer==null) continue;
                if (Conduits.is(peer)) wake(level,near);
                else if (receiver(peer)) level.neighborChanged(near,state.getBlock(),null);
            }
        }

    }

    static boolean held(Level level, BlockPos pos) {
        if (level.hasNeighborSignal(pos)) return true;
        var device=PowerCableBlock.loaded(level,pos);
        if (device==null || !receiver(device)) return false;
        for (var face : Conduits.FACES) if (connected(level, pos, face)) return true;
        return false;
    }

    /// For devices with a dedicated external socket. The face is viewed from the device.
    static boolean held(Level level, BlockPos pos, Direction face) {
        var neighbor = pos.relative(face);
        var state = PowerCableBlock.loaded(level,neighbor);
        return state != null && (level.hasSignal(neighbor, face) || connected(level, pos, face));
    }

    private static boolean connected(Level level, BlockPos pos, Direction face) {
        var near = pos.relative(face);
        var block = PowerCableBlock.loaded(level, near);
        if (block == null || !Conduits.is(block) || !(level.getBlockEntity(near) instanceof ConduitHost host)) return false;
        var lanes = host.conduits();
        if (!lanes.hasSignal()) return false;
        var parts = lanes.parts();
        var toward = face.getOpposite();
        int id = LoomLinks.entry(parts, LoomPart.Kind.SIGNAL, toward);
        for (int i = 0; i < parts.size(); i++)
            if (parts.get(i).id()==id && parts.get(i).sends(toward) && lanes.signal(i)>0) return true;
        return false;
    }
    public static Component reading(Level level, BlockPos pos, int id) {
        var live=Conduits.get(level,pos);
        if (live!=null) for (int i=0; i<live.parts().size(); i++)
            if(live.parts().get(i).id()==id && live.parts().get(i).kind()==LoomPart.Kind.SIGNAL)
                return live.signal(i)==0 ? Component.translatable("meter.veilmatics.signal.off")
                        : Component.translatable("meter.veilmatics.signal.on",live.signal(i));
        return Component.empty();
    }
}
