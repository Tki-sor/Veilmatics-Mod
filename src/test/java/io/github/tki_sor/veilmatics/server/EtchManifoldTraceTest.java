package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.EtchManifoldRoutes.*;
import static net.minecraft.core.Direction.*;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.neoforged.neoforge.transfer.transaction.Transaction;

public final class EtchManifoldTraceTest {
    private static void require(boolean pass){if(!pass)throw new AssertionError("incorrect physical manifold trajectory");}
    public static void main(String[] args){
        var a=BlockPos.ZERO;var b=a.east();var c=b.south();var unused=a.above();var port=a.west();var vat=c.east();var raisedVat=c.above();
        var network=Map.of(a,List.of(b,unused),b,List.of(a,c),c,List.of(b),unused,List.of(a));
        var tapas=List.of(new Tap(c,vat,EAST));var terminal=List.of(new Terminal(port,WEST));
        var supply=new Circuit(Kind.SUPPLY,List.of(a,b,c,unused),tapas,terminal,network);
        var recovery=new Circuit(Kind.DRAIN,List.of(a,b,c,unused),List.of(new Tap(c,raisedVat,UP)),terminal,network);
        var mixed=new Circuit(Kind.MIXED,List.of(a,b,c,unused),tapas,terminal,network);
        var plan=new Plan(Map.of(a,supply),Map.of(port,supply),Map.of(port,recovery),Map.of(vat,List.of(supply)),Map.of(raisedVat,List.of(recovery)));
        require(plan.freshTrace(port,vat).equals(List.of(new Hop(a,WEST,EAST),new Hop(b,WEST,SOUTH),new Hop(c,NORTH,EAST))));
        require(plan.rinseTrace(raisedVat,port).equals(List.of(new Hop(c,UP,NORTH),new Hop(b,SOUTH,WEST),new Hop(a,EAST,WEST))));
        require(plan.freshTrace(port,a.north()).isEmpty()&&plan.freshTrace(a.east(5),vat).isEmpty());
        var uphill=new Circuit(Kind.SUPPLY,List.of(a,b,c,unused),List.of(new Tap(c,raisedVat,UP)),terminal,network);
        var passive=new Plan(Map.of(a,uphill),Map.of(port,uphill),Map.of(),Map.of(raisedVat,List.of(uphill)),Map.of());
        require(!passive.connectedSupply(port,raisedVat));
        var blocked=new Plan(Map.of(a,mixed),Map.of(port,mixed),Map.of(port,mixed),Map.of(),Map.of());
        require(blocked.freshTrace(port,vat).isEmpty()&&blocked.rinseTrace(vat,port).isEmpty());
        int[] published={0};
        var pulse=new EtchRinseFlow(()->published[0]++);
        var path=plan.freshTrace(port,vat);
        try(var tx=Transaction.openRoot()){
            pulse.receipt(false,51,path,50,tx);
            try(var child=Transaction.open(tx)){pulse.receipt(false,12,path,50,child);child.commit();}
        }
        require(published[0]==0&&pulse.visible(50).isEmpty());
        try(var tx=Transaction.openRoot()){
            pulse.receipt(false,0,path,50,tx);
            pulse.receipt(false,100,path,50,tx);
            pulse.receipt(false,39,path,50,tx);
            tx.commit();
        }
        require(published[0]==1&&pulse.visible(50).size()==1&&pulse.visible(50).getFirst().actualMb()==139);
        require(pulse.visible(68).isEmpty()); // last paid movement expired
        System.out.println("ETCH_MANIFOLD_TRACE_PASS Lturn=true exact3PhysicalSections=true unusedBranchDark=true reverseReturn=true mixedAndMissingSilent=true passiveNoFreeLift=true noPreviewPulse=true exact139mBCommit=true stoppedAfterExpiry=true");
    }
}
