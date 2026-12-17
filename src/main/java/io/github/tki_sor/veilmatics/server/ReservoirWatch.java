package io.github.tki_sor.veilmatics.server;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;

/// Only gates near the player's excavation are invalidated; an edit at another
/// factory never forces all water surfaces to search their valley again.
@EventBusSubscriber(modid="veilmatics")
final class ReservoirWatch {
    private static final Map<ServerLevel,Map<Long,Set<BlockPos>>> OWNERS=new WeakHashMap<>();
    private static long key(int x,int z){return ((long)x<<32)|(z&0xffffffffL);}
    static void track(ServerLevel l,BlockPos p){OWNERS.computeIfAbsent(l,k->new HashMap<>()).computeIfAbsent(key(p.getX()>>4,p.getZ()>>4),k->new HashSet<>()).add(p.immutable());}
    static void forget(ServerLevel l,BlockPos p){var m=OWNERS.get(l);if(m==null)return;long k=key(p.getX()>>4,p.getZ()>>4);var v=m.get(k);if(v!=null){v.remove(p);if(v.isEmpty())m.remove(k);}}
    public static void changed(ServerLevel l,BlockPos p){var m=OWNERS.get(l);if(m==null)return;
        for(int x=(p.getX()-33)>>4;x<=((p.getX()+33)>>4);x++)for(int z=(p.getZ()-33)>>4;z<=((p.getZ()+33)>>4);z++){
            var group=m.get(key(x,z));if(group==null)continue;
            for(var q:group)if(Math.abs(p.getX()-q.getX())<=33&&Math.abs(p.getZ()-q.getZ())<=33&&Math.abs(p.getY()-q.getY())<=24&&TransportBlockEntity.present(l,q) instanceof ReservoirEntity e){e.dirty();DamPlant.Gate.wake(l,q,2);}
        }
    }
    private static void chunk(net.neoforged.neoforge.event.level.ChunkEvent e){
        if(!(e.getLevel() instanceof ServerLevel l))return;var m=OWNERS.get(l);if(m==null)return;
        var c=e.getChunk().getPos();for(int x=c.x()-3;x<=c.x()+3;x++)for(int z=c.z()-3;z<=c.z()+3;z++){
            var batch=m.get(key(x,z));if(batch==null)continue;
            for(var q:batch)if(TransportBlockEntity.present(l,q) instanceof ReservoirEntity body)body.dirty();
        }
    }
    @SubscribeEvent public static void loaded(net.neoforged.neoforge.event.level.ChunkEvent.Load e){chunk(e);}
    @SubscribeEvent public static void unloaded(net.neoforged.neoforge.event.level.ChunkEvent.Unload e){chunk(e);}
    @SubscribeEvent public static void place(BlockEvent.EntityPlaceEvent e){if(e.getLevel() instanceof ServerLevel l)changed(l,e.getPos());}
    @SubscribeEvent public static void dig(net.neoforged.neoforge.event.level.block.BreakBlockEvent e){if(e.getPlayer().level() instanceof ServerLevel l)changed(l,e.getPos());}
}
