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
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DiodeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jspecify.annotations.Nullable;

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
        return block instanceof SteamTrainBlock.Port || block instanceof RotaryParts.Contactor || block instanceof DressingMill || block instanceof ReheatParts.Charger || block instanceof QuenchParts.Hook || block instanceof ForgeParts.Hoist || block instanceof ForgeParts.Face fp&&fp.role().equals("rope_drum") || block instanceof PlateRollBlock.Drive || block instanceof MillwheelBlock.Main || block instanceof MillwheelBlock.Face f&&f.job!=MillwheelBlock.Job.BUCKET || block instanceof PavilionBlock.Head || block instanceof PavilionBlock.Bay || block instanceof EnginePumpBlock || block instanceof PalletChanger || block instanceof PortalLandingBlock || block instanceof EngineHouseBlock.Bed || block instanceof EngineHouseBlock.Fitting || block instanceof PneumaticBlock.Header || block instanceof PneumaticBlock.Port || block instanceof PneumaticBlock.Dock || block instanceof SpindleTurnoutBlock || block instanceof GearCaseBlock.Port || block instanceof InertiaBlock.Spindle || block instanceof InertiaBlock.Clutch || block instanceof SwitchyardBlock.Terminal || block instanceof ElectricWorkshopBlock || block instanceof IndustrialAnalyzerBlock
                || block instanceof EtchingPart.Head || block instanceof EtchingPart.Port || block instanceof EtchDiverter || block instanceof WarehouseBlock.Port || block instanceof WarehouseBlock.Controller || block instanceof LunariumPart || block instanceof LunarTemperBlock || block instanceof ResonantEtchBlock || block instanceof LunarGridTapBlock || block instanceof LunarHeatReceiverBlock || block instanceof InductionHearth
                || block instanceof YardReclaimGallery || block instanceof YardCascade || block instanceof YardStackway.Spout || block instanceof Stockyard.Port || block instanceof WireQuarry || block instanceof KilnRecuperator || block instanceof FiringTower || block instanceof FiringTower.Port || block instanceof GeothermalWell || block instanceof GeothermalWell.Valve
                || block instanceof PitWorks || block instanceof PitWorks.Collar || block instanceof PitWorks.Tippler
                || block instanceof PoweredMineBlock || block instanceof HydroHoistBlock
                || block instanceof WireMillBlock || block instanceof GearLatheBlock
                || block instanceof AlloyFurnaceBlock || block instanceof BlastStoveBlock.Jacket || PowerDisconnectBlock.automatic(state)
                || block instanceof EqualizingValveBlock || block instanceof MakeupValveBlock
                || block instanceof MeteredFeederBlock || block instanceof DemandFeederBlock
                || block instanceof LandingHeadBlock || block instanceof ShuttleDockBlock || state.is(ContentRegistry.CHUTE.get());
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

    private static boolean rearPin(BlockState state, Direction fromWire) {
        return state.is(Blocks.REPEATER) && state.getValue(DiodeBlock.FACING) == fromWire.getOpposite();
    }

    /// A repeater may read its back pin, never its side lock. No dust, solid block
    /// or neighbouring machine receives ordinary redstone from a composite carrier.
    static int toRepeater(BlockGetter view, BlockPos pos, Direction pin) {
        if (!(view instanceof Level level) || pin.getAxis().isVertical()) return 0;
        var toward = pin.getOpposite();
        var target = PowerCableBlock.loaded(level, pos.relative(toward));
        if (target == null || !rearPin(target, toward)) return 0;
        var lanes = Conduits.get(level, pos);
        if (lanes == null || !lanes.hasSignal()) return 0;
        return output(lanes, toward);
    }

    static int contact(List<LoomPart> parts, LoomPart p, Direction face, BlockState other) {
        if (LoomLinks.entry(parts, LoomPart.Kind.SIGNAL, face) != p.id()) return 0;
        if (p.accepts(face) && source(other, face)) return 2;
        if (other.getBlock() instanceof BlastStoveBlock.Jacket && other.getValue(BlastStoveBlock.FACING) != face.getOpposite()) return 0;
        return p.sends(face) && (receiver(other) || rearPin(other, face)) ? 1 : 0;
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
                        int k = upstream(here, wire, face, peer);
                        if (k >= 0) value = Math.max(value, peer.signal(k) - 1);
                    } else if (contact(here,wire,face,state)==2) {
                        value = Math.max(value, strength(level, near, state, face));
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
                else if (receiver(peer) || rearPin(peer, face)) level.neighborChanged(near,state.getBlock(),null);
            }
        }

    }

    /// Shared mechanical brake state; renderers read the already-synced on/off bit.
    public static boolean held(Level level, BlockPos pos) {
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
        return output(lanes, face.getOpposite()) > 0;
    }

    private static int output(LoomContents lanes, Direction toward) {
        var parts = lanes.parts();
        int id = LoomLinks.entry(parts, LoomPart.Kind.SIGNAL, toward);
        for (int i = 0; i < parts.size(); i++)
            if (parts.get(i).id()==id && parts.get(i).sends(toward)) return lanes.signal(i);
        return 0;
    }
    private static int upstream(List<LoomPart> here, LoomPart wire, Direction face, LoomContents peer) {
        var parts = peer.parts();
        int mate = LoomLinks.mate(here, parts, wire, face);
        for (int i = 0; i < parts.size(); i++)
            if (parts.get(i).id() == mate && parts.get(i).sends(face.getOpposite())) return i;
        return -1;
    }

    private static int strength(Level level, BlockPos at, BlockState source, Direction face) {
        return source.is(Blocks.REDSTONE_BLOCK) ? 15 : Math.clamp(source.getSignal(level, at, face), 0, 15);
    }

    /// An inspection walks up the measured strength gradient, never across a neighbouring channel.
    static @Nullable BlockPos origin(Level level, BlockPos at, int id) {
        var live = Conduits.get(level, at);
        if (live == null) return null;
        var first = Conduits.find(live.parts(), id);
        if (first == null || first.kind() != LoomPart.Kind.SIGNAL) return null;
        int index = live.parts().indexOf(first);
        for (int value = live.signal(index); value > 0 && value <= 15; value++) {
            var here = live.parts();
            var wire = here.get(index);
            BlockPos next = null;
            LoomContents nextLive = null;
            int nextIndex = -1;
            for (var face : Conduits.FACES) {
                if (!wire.accepts(face)) continue;
                var near = at.relative(face);
                var state = PowerCableBlock.loaded(level, near);
                if (state == null) continue;
                if (!Conduits.is(state)) {
                    if (contact(here, wire, face, state) == 2 && strength(level, near, state, face) == value) return near;
                } else if (next == null && value < 15) {
                    var peer = Conduits.get(level, near);
                    if (peer == null || !peer.hasSignal()) continue;
                    int k = upstream(here, wire, face, peer);
                    if (k >= 0 && peer.signal(k) == value + 1) {
                        next = near; nextLive = peer; nextIndex = k;
                    }
                }
            }
            if (next == null || nextLive == null) break;
            at = next; live = nextLive; index = nextIndex;
        }
        return null;
    }

    public static Component reading(Level level, BlockPos pos, int id) {
        var live = Conduits.get(level,pos);
        if (live != null) for (int i = 0; i < live.parts().size(); i++) {
            var wire = live.parts().get(i);
            if (wire.id() != id || wire.kind() != LoomPart.Kind.SIGNAL) continue;
            int strength = live.signal(i);
            if (strength == 0) return Component.translatable("meter.veilmatics.signal.off");
            var at = origin(level, pos, id);
            var block = at == null ? null : PowerCableBlock.loaded(level, at);
            if (block != null) return Component.translatable("meter.veilmatics.signal.source",
                    strength, block.getBlock().getName(), at.getX(), at.getY(), at.getZ());
            return Component.translatable("meter.veilmatics.signal.on", strength);
        }
        return Component.empty();
    }
}
