package io.github.tki_sor.veilmatics.server;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/// Settle an existing bank after a player changes its floor or retaining walls.
/// Process a bounded frontier, not the whole yard every tick. Lowering a feed
/// chute does not destabilize a physically retained pile.
final class StockyardSlump {
    private final LinkedHashSet<BlockPos> pending=new LinkedHashSet<>();
    void rescan(Stockyard.Shape s){pending.clear();pending.addAll(s.cap().keySet());}
    private void touch(BlockPos p,Stockyard.Shape s){
        if(s.cap().containsKey(p))pending.add(p);for(var d:Stockyard.SIDES){var n=p.relative(d);if(s.cap().containsKey(n))pending.add(n);}
    }
    record Vent(BlockPos at,int head){}
    /// A real retaining course can be landformed independently of inlet height.
    /// Ordinary adjacent terrain stops a spill, but is never cleared by the yard.
    private static Vent edge(ServerLevel l,BlockPos p,Direction side,Stockyard.Shape s){
        var adjacent=p.relative(side);if(s.cap().containsKey(adjacent)||!l.hasChunkAt(adjacent))return null;
        int h=0;for(int i=1;i<=Stockyard.LAYERS;i++){
            if(l.getBlockState(adjacent.above(i)).getBlock() instanceof Stockyard.Revetment)h++;else break;
        }
        var lip=l.getBlockState(adjacent.above(h+1));if(lip.getBlock() instanceof YardCascade && lip.getValue(Stockyard.FACE)==side)return null;
        var spill=adjacent.above(h+1);var ground=l.getBlockState(spill.below());
        if(!l.getBlockState(spill).isAir()||!ground.isFaceSturdy(l,spill.below(),Direction.UP))return null;
        return new Vent(spill,h==0?Stockyard.BARE_EDGE:h*Stockyard.COURSE);
    }
    boolean step(ServerLevel l,Stockyard.Shape sh){
        for(int examined=0;examined<16&&!pending.isEmpty();examined++){
            var p=pending.removeFirst();var src=Stockyard.column(l,p);
            if(src.units()<=Stockyard.BARE_EDGE||src.grain()==null)continue;
            // First settle onto the lower adjoining bed; every transferred grain
            // remains a block-state unit, and unrelated material is never mixed.
            for(var d:Stockyard.SIDES){
                var n=p.relative(d);if(!sh.cap().containsKey(n))continue;var dst=Stockyard.column(l,n);
                if(!dst.surveyed()||dst.grain()!=null&&dst.grain()!=src.grain()||dst.units()>=Stockyard.COURSE*Stockyard.LAYERS
                   ||src.units()<=dst.units()+Stockyard.ANGLE+1)continue;
                if(!Stockyard.take(l,p,src,src.grain()))break;
                if(!Stockyard.add(l,n,dst,src.grain()))refund(l,p,src.grain());touch(p,sh);touch(n,sh);return true;
            }
            for(var d:Stockyard.SIDES){var vent=edge(l,p,d,sh);if(vent==null||src.units()<=vent.head)continue;
                // A loose spill is a pickable item. If an entity-spawn hook
                // vetoes it, reinsert the very same unit; no deleted inventory.
                if(!Stockyard.take(l,p,src,src.grain()))break;
                var at=vent.at;var drop=new ItemEntity(l,at.getX()+.5,at.getY()+.12,at.getZ()+.5,new ItemStack(src.grain().material.get()));
                drop.setDeltaMovement(Vec3.ZERO);drop.setDefaultPickUpDelay();
                if(!l.addFreshEntity(drop))refund(l,p,src.grain());touch(p,sh);return true;
            }
        }
        return !pending.isEmpty();
    }
    static void refund(ServerLevel l,BlockPos p,Stockyard.Grain grain){
        var now=Stockyard.column(l,p);if(!Stockyard.add(l,p,now,grain))net.minecraft.world.level.block.Block.popResource(l,p.above(),new ItemStack(grain.material.get()));
    }
}
