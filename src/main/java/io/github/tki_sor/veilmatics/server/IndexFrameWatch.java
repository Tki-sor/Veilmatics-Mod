package io.github.tki_sor.veilmatics.server;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.block.BreakBlockEvent;

/// Four short external branches; invalidate nearby indexers, not the factory.
/// Callback tables retain coordinates rather than levels, chunks or entities.
@EventBusSubscriber(modid="veilmatics")
final class IndexFrameWatch {
    static final Map<ServerLevel,Map<Long,Set<BlockPos>>> grids=new WeakHashMap<>();
    private static long k(int x,int z){return (long)x<<32|Integer.toUnsignedLong(z);}
    static void track(ServerLevel l,BlockPos p){
        grids.computeIfAbsent(l,x->new HashMap<>()).computeIfAbsent(k(p.getX()>>4,p.getZ()>>4),x->new HashSet<>()).add(p.immutable());
    }
    static void forget(ServerLevel l,BlockPos p){
        var g=grids.get(l);if(g==null)return;long k=k(p.getX()>>4,p.getZ()>>4);var s=g.get(k);
        if(s!=null&&s.remove(p)&&s.isEmpty())g.remove(k);
    }
    private static void wake(ServerLevel l,int cx,int cz,BlockPos edit){
        var g=grids.get(l);if(g==null)return;
        for(int x=cx-1;x<=cx+1;x++)for(int z=cz-1;z<=cz+1;z++){
            var b=g.get(k(x,z));if(b==null)continue;
            for(var p:b)if((edit==null||p.distManhattan(edit)<=16)&&TransportBlockEntity.present(l,p) instanceof IndexCarrier c)c.topologyChanged();
        }
    }
    static void edit(ServerLevel l,BlockPos p){wake(l,p.getX()>>4,p.getZ()>>4,p);}
    @SubscribeEvent static void place(BlockEvent.EntityPlaceEvent e){if(e.getLevel() instanceof ServerLevel l)edit(l,e.getPos());}
    @SubscribeEvent static void dig(BreakBlockEvent e){if(e.getPlayer().level() instanceof ServerLevel l)edit(l,e.getPos());}
    private static void chunk(ChunkEvent e){if(e.getLevel() instanceof ServerLevel l){var p=e.getChunk().getPos();wake(l,p.x(),p.z(),null);}}
    @SubscribeEvent static void load(ChunkEvent.Load e){chunk(e);}
    @SubscribeEvent static void unload(ChunkEvent.Unload e){chunk(e);}
}
