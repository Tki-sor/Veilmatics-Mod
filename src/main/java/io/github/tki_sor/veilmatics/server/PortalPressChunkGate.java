package io.github.tki_sor.veilmatics.server;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

/// Only real load-bearing and operating pieces determine where a portal
/// press may work. Neither a client's view distance nor the empty yard
/// inside an asymmetric layout can start, stop, or load the machine.
final class PortalPressChunkGate {
    private final List<BlockPos> witnesses;
    PortalPressChunkGate(PortalPressPlan.Bridge bridge){
        var used=new LinkedHashMap<ChunkPos,BlockPos>();
        add(used,bridge.link());
        // Only placed beds, rear castings and bearings are witnesses.
        // No front pillars or moving frame occupy unbuilt space.
        for(var casting:bridge.loadBearing())add(used,casting);
        for(var station:bridge.stations()){
            add(used,station.ram());add(used,station.die());
        }
        witnesses=List.copyOf(used.values());
    }
    private static void add(LinkedHashMap<ChunkPos,BlockPos> used,BlockPos block){
        used.putIfAbsent(ChunkPos.containing(block),block.immutable());
    }
    boolean active(Predicate<BlockPos> ticking){
        for(var actual:witnesses)if(!ticking.test(actual))return false;
        return true;
    }
}
