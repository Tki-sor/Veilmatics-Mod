package io.github.tki_sor.veilmatics.server;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkEvent;
import org.jspecify.annotations.Nullable;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;

/// The arms themselves move over air and therefore have no block collision
/// shape. Look up the few tables physically near the swept area, even if a
/// service gap separates their electrical networks. Never request a chunk.
@EventBusSubscriber(modid=Veilmatics.MOD_ID)
final class TurnClearance {
    private static final Map<ServerLevel,Map<ChunkPos,Map<ProcessBuffer,TurnWork.Ring>>> ROOMS=new WeakHashMap<>();
    static void register(ServerLevel l,ProcessBuffer bed,TurnWork.@Nullable Ring ring){
        var at=bed.getBlockPos();var chunk=new ChunkPos(at.getX()>>4,at.getZ()>>4);
        var rooms=ROOMS.computeIfAbsent(l,k->new HashMap<>());
        if(ring==null){var old=rooms.get(chunk);if(old!=null){old.remove(bed);if(old.isEmpty())rooms.remove(chunk);}return;}
        rooms.computeIfAbsent(chunk,k->new WeakHashMap<>()).put(bed,ring);
    }
    @SubscribeEvent static void unload(ChunkEvent.Unload e){
        if(e.getLevel() instanceof ServerLevel l){var rooms=ROOMS.get(l);if(rooms!=null)rooms.remove(e.getChunk().getPos());}
    }
    static @Nullable BlockPos occupied(ServerLevel l,ProcessBuffer self,Set<BlockPos> sweep){
        var rooms=ROOMS.get(l);if(rooms==null)return null;
        var at=self.getBlockPos();int limit=2*TurnWork.LIMIT+1;
        for(int x=(at.getX()-limit)>>4;x<=(at.getX()+limit)>>4;x++)for(int z=(at.getZ()-limit)>>4;z<=(at.getZ()+limit)>>4;z++){
            var locals=rooms.get(new ChunkPos(x,z));if(locals==null||locals.isEmpty())continue;
            for(var e:locals.entrySet()){
                var peer=e.getKey();if(peer==null||peer==self||peer.isRemoved()||peer.turn==null)continue;
                var ring=e.getValue();var p=peer.getBlockPos();
                if(p.getY()!=at.getY()||Math.abs(p.getX()-at.getX())>limit||Math.abs(p.getZ()-at.getZ())>limit)continue;
                var turn=peer.turn;
                // A paid motion occupies its entire sweep while the head is
                // between detents. Otherwise only its actual parked spokes count.
                var used=turn.previous!=turn.step&&l.getGameTime()-turn.moved<8?
                    ring.swept().get(turn.previous):ring.parked().get(turn.step);
                var small=sweep.size()<=used.size()?sweep:used;var large=small==sweep?used:sweep;
                for(var cell:small)if(large.contains(cell))return cell;
            }
        }return null;
    }
    private TurnClearance(){}
}
