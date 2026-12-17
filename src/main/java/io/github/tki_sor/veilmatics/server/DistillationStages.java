package io.github.tki_sor.veilmatics.server;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/// Installed chamber/condenser pairs share steam from an adjacent effect, not
/// merely from sharing a frame. Every pair is attributed to one physical train.
final class DistillationStages {
    record Effect(BlockPos evaporator,BlockPos condenser) {}
    record Bank(List<List<Effect>> trains,List<VoxelPlant.Part> intake,
                List<VoxelPlant.Part> fresh,List<VoxelPlant.Part> outfall) {
        int depths(){return trains.stream().mapToInt(List::size).max().orElse(0);}
        int units(){return trains.stream().mapToInt(List::size).sum();}
    }
    private record Fork(BlockPos hot,List<Effect> train) {}
    private static final Direction[] FACES=Direction.values();
    private static List<BlockPos> neighbors(VoxelPlant.Snapshot shape, BlockPos at, String role) {
        var found=new ArrayList<BlockPos>();
        for(var face:FACES){
            var p=shape.parts().get(at.relative(face));
            if(p!=null&&p.role().equals(role)&&!shape.parts().get(at).exposed(face))found.add(p.pos());
        }
        found.sort(Comparator.comparingLong(BlockPos::asLong));return found;
    }
    static Bank survey(VoxelPlant.Snapshot shape){
        var in=new ArrayList<VoxelPlant.Part>();var fresh=new ArrayList<VoxelPlant.Part>();var waste=new ArrayList<VoxelPlant.Part>();
        var components=shape.parts().values().stream().sorted(Comparator.comparingLong(p->p.pos().asLong())).toList();
        for(var p:components){
            var s=p.state();
            if(s.getBlock() instanceof CoastalStillBlock.Port&&p.exposed(s.getValue(CoastalStillBlock.Port.FACING))){
                switch(s.getValue(CoastalStillBlock.Port.MODE)){case 0->in.add(p);case 1->fresh.add(p);case 2->waste.add(p);}
            }
        }
        var results=new ArrayList<List<Effect>>();var used=new HashSet<BlockPos>();
        if(shape.core()!=null){
            var queue=new ArrayDeque<Fork>();
            for(var q:neighbors(shape,shape.core(),CoastalStillBlock.VESSEL))queue.add(new Fork(q,new ArrayList<>()));
            while(!queue.isEmpty()){
                var fork=queue.removeFirst();
                if(used.contains(fork.hot)||fork.train.size()>=4)continue;
                var cold=neighbors(shape,fork.hot,CoastalStillBlock.BUNDLE).stream().filter(p->!used.contains(p)).findFirst().orElse(null);
                if(cold==null)continue;
                used.add(fork.hot);used.add(cold);if(fork.train.isEmpty())results.add(fork.train);
                fork.train.add(new Effect(fork.hot,cold));
                // Parallel trains must each touch the steam head. A condenser can
                // feed just one downstream effect; no splitting one heat credit.
                var next=neighbors(shape,cold,CoastalStillBlock.VESSEL).stream().filter(q->!used.contains(q)&&
                    neighbors(shape,q,CoastalStillBlock.BUNDLE).stream().anyMatch(p->!used.contains(p))).findFirst();
                next.ifPresent(p->queue.add(new Fork(p,fork.train)));
            }
        }
        return new Bank(results.stream().map(List::copyOf).toList(),List.copyOf(in),List.copyOf(fresh),List.copyOf(waste));
    }
}
