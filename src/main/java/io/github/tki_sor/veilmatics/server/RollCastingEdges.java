package io.github.tki_sor.veilmatics.server;

import java.util.HashSet;
import java.util.WeakHashMap;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/// An owner and its outer toe can straddle two chunks (even diagonally). On
/// re-entry reconcile boundary castings only. Never periodically scan a factory
/// and never load a sleeping neighbour just to tear down a stand.
@EventBusSubscriber(modid=Veilmatics.MOD_ID)
final class RollCastingEdges {
    private RollCastingEdges(){}
    private static final WeakHashMap<ServerLevel,HashSet<ChunkPos>> CHANGED=new WeakHashMap<>();
    @SubscribeEvent static void loaded(ChunkEvent.Load e){
        if(e.getLevel() instanceof ServerLevel w)CHANGED.computeIfAbsent(w,k->new HashSet<>()).add(e.getChunk().getPos());
    }
    @SubscribeEvent static void settle(LevelTickEvent.Post e){
        if(!(e.getLevel() instanceof ServerLevel w))return;
        var changes=CHANGED.remove(w);if(changes==null)return;
        var edges=new java.util.HashMap<ChunkPos,Integer>();
        for(var p:changes){
            edges.put(p,15);
            for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
                if(dx==0&&dz==0)continue;
                int sides=(dx<0?2:dx>0?1:0)|(dz<0?8:dz>0?4:0);
                edges.merge(new ChunkPos(p.x()+dx,p.z()+dz),sides,(a,b)->a|b);
            }
        }
        for(var entry:edges.entrySet()){
            var pos=entry.getKey();var chunk=w.getChunkSource().getChunkNow(pos.x(),pos.z());if(chunk==null)continue;
            int sides=entry.getValue(),bottom=chunk.getMinY();var sections=chunk.getSections();
            for(int i=0;i<sections.length;i++){
                var sec=sections[i];
                if(sec.hasOnlyAir()||!sec.maybeHas(s->s.getBlock() instanceof RollCastingBlock))continue;
                for(int x=0;x<16;x++)for(int z=0;z<16;z++){
                    if(!(x==0&&(sides&1)!=0||x==15&&(sides&2)!=0||z==0&&(sides&4)!=0||z==15&&(sides&8)!=0))continue;
                    for(int y=0;y<16;y++){
                        var state=sec.getBlockState(x,y,z);
                        if(state.getBlock() instanceof RollCastingBlock cast)
                            w.scheduleTick(new BlockPos(pos.x()*16+x,bottom+i*16+y,pos.z()*16+z),cast,1);
                    }
                }
            }
        }
    }
}
