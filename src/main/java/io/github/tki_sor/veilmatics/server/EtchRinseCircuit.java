package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.EtchingPart.*;
import static io.github.tki_sor.veilmatics.server.EtchBathPlan.*;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

/// Once-per-formation map from real inlet terminals to physical basins.
/// A legacy unplumbed hall can still use its original shared rinse vat.
/// Installing an inlet manifold makes water routing an explicit engineering choice.
final class EtchRinseCircuit {
    record Branch(Cell entrance,int hops, List<EtchManifoldRoutes.Hop> trace){}
    static final EtchRinseCircuit EMPTY=new EtchRinseCircuit(BlockPos.ZERO,EtchBathLayout.EMPTY,
            EtchManifoldRoutes.Plan.NONE,false,Map.of());
    private final BlockPos core;
    private final EtchBathLayout vessels;
    private final EtchManifoldRoutes.Plan pipes;
    private final boolean metered;
    private final Map<BlockPos,List<Branch>> branches;

    private EtchRinseCircuit(BlockPos core,EtchBathLayout vessels,EtchManifoldRoutes.Plan pipes,
                            boolean metered,Map<BlockPos,List<Branch>> branches){
        this.core=core;this.vessels=vessels;this.pipes=pipes;this.metered=metered;this.branches=Map.copyOf(branches);
    }

    static EtchRinseCircuit read(VoxelPlant.Snapshot shape,EtchBathLayout layout){
        if(!shape.formed()||shape.core()==null)return EMPTY;
        var anchor=shape.core();var pipes=EtchManifoldRoutes.read(shape);
        var paths=new HashMap<BlockPos,List<Branch>>();
        boolean metered=false;
        for(var terminal:shape.parts().values()){
            if(!terminal.role().equals(WATER)||!reaches(terminal))continue;
            var inlet=terminal.pos();
            boolean asManifold=EtchManifoldRoutes.hasInwardManifold(shape,inlet);
            metered|=asManifold;
            if(!asManifold){
                var direction=terminal.state().getValue(Port.FACING);
                var direct=EtchManifoldRoutes.cell(anchor,inlet.relative(direction.getOpposite()));
                if(!terminal.exposed(direction.getOpposite())&&layout.basins().occupies(direct))
                    paths.put(inlet,List.of(new Branch(direct,0,List.of())));
                continue;
            }
            var route=pipes.supplyPorts().get(inlet);
            if(route==null)continue;
            var chosen=new LinkedHashMap<Basin,Branch>();
            for(var tap:route.taps()){
                var cell=EtchManifoldRoutes.cell(anchor,tap.bath());
                var basin=layout.basins().index().get(cell);
                var trace=pipes.freshTrace(inlet,tap.bath());
                if(basin==null||trace.isEmpty())continue;
                var option=new Branch(cell,trace.size(),trace);
                var current=chosen.get(basin);
                if(current==null||compare(current,option)>0)chosen.put(basin,option);
            }
            paths.put(inlet,chosen.values().stream().sorted(EtchRinseCircuit::compare).toList());
        }
        return new EtchRinseCircuit(anchor,layout,pipes,metered,paths);
    }

    private static int compare(Branch a,Branch b){
        int byDistance=Integer.compare(a.hops,b.hops);return byDistance!=0?byDistance:a.entrance.compareTo(b.entrance);
    }

    boolean metered(){return metered;}
    EtchBathLayout vessels(){return vessels;}
    Cell cell(BlockPos at){return EtchManifoldRoutes.cell(core,at);}
    List<EtchManifoldRoutes.Terminal> returns(BlockPos bath){return pipes.returnTraps(bath);}
    List<EtchManifoldRoutes.Hop> returnTrace(BlockPos bath,BlockPos trap){return pipes.rinseTrace(bath,trap);}

    int amount(EtchBasinInventory tank,BlockPos inlet){
        return branches.getOrDefault(inlet,List.of()).stream().mapToInt(b->tank.amount(b.entrance())).sum();
    }
    int capacity(EtchBasinInventory tank,BlockPos inlet){
        return branches.getOrDefault(inlet,List.of()).stream().mapToInt(b->tank.capacity(b.entrance())).sum();
    }

    /// A callback may record the confirmed physical stretches under the same root
    /// transaction. It receives actual accepted amounts, never requested volume.
    int push(EtchBasinInventory tank,BlockPos inlet,int amount,TransactionContext tx,FlowEffect receipt){
        if(amount<=0)return 0;
        int moved=0;
        for(var branch:branches.getOrDefault(inlet,List.of())){
            if(moved==amount)break;
            int n=tank.insert(branch.entrance,amount-moved,tx);
            if(n>0){moved+=n;receipt.accepted(n,branch.trace,tx);}
        }
        return moved;
    }

    @FunctionalInterface interface FlowEffect {
        void accepted(int actualMb,List<EtchManifoldRoutes.Hop> trace,TransactionContext tx);
        static FlowEffect quiet(){return (a,b,c)->{};}
    }
}
