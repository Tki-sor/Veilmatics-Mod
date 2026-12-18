package io.github.tki_sor.veilmatics.server;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

import static io.github.tki_sor.veilmatics.server.EtchBathPlan.*;

/// Metered water for a formed gallery using individually plumbed baths. The
/// ledger belongs to installed cell coordinates, not an unstable basin index.
/// A re-cut bowl can split or join without duplicating or teleporting water.
final class EtchBasinInventory {
    private static final int LIMIT=VoxelPlant.PART_LIMIT*EtchBathLayout.CAPACITY_MB;
    private static final int VERSION=1;
    private final Map<Cell,Slot> cells=new HashMap<>();
    private final Slot service=new Slot();
    private final Runnable committed;
    private EtchBathLayout geometry=EtchBathLayout.EMPTY;
    private int total;
    private boolean fitted;

    EtchBasinInventory(Runnable committed){this.committed=committed;}

    private final class Slot extends SnapshotJournal<Integer>{
        private int amount;
        void assign(int next){total+=next-amount;amount=next;}
        void update(int next,TransactionContext tx){
            if(next==amount)return;updateSnapshots(tx);assign(next);
        }
        @Override protected Integer createSnapshot(){return amount;}
        @Override protected void revertToSnapshot(Integer before){assign(before);}
        @Override protected void onRootCommit(Integer before){if(before!=amount)committed.run();}
    }

    int total(){return total;}
    int inService(){return service.amount;}

    /// Call only for a fully formed survey. An unloaded or incomplete scan must
    /// not move installed water just because it could not see a floor.
    void fit(EtchBathLayout installed){geometry=installed;fitted=true;}

    /// Only an explicit structure inspection at a transaction boundary calls
    /// this after a deliberate edit. Removed bath water remains finite in the
    /// controller's service chamber instead of filling another run.
    void inspectEdits(){
        if(Transaction.getLifecycle()!=Transaction.Lifecycle.NONE)
            throw new IllegalStateException("Cannot rehouse an etching vessel inside a transfer");
        if(!fitted)return;
        int held=0;
        var it=cells.entrySet().iterator();
        while(it.hasNext()){
            var rem=it.next();if(geometry.basins().occupies(rem.getKey()))continue;
            held+=rem.getValue().amount;rem.getValue().assign(0);it.remove();
        }
        if(held>0){service.assign(service.amount+held);committed.run();}
    }

    private List<Cell> active(Cell tap){
        var basin=geometry.basins().index().get(tap);return basin==null?List.of():basin.cells();
    }

    int amount(Cell tap){
        int amount=0;for(var at:active(tap)){
            var slot=cells.get(at);if(slot!=null)amount+=slot.amount;
        }return amount;
    }

    int capacity(Cell tap){return active(tap).size()*EtchBathLayout.CAPACITY_MB;}

    int insert(Cell tap,int requested,TransactionContext tx){
        if(requested<0)throw new IllegalArgumentException("negative water transfer");
        int budget=Math.min(requested,LIMIT-total),used=0;
        if(budget<=0)return 0;
        for(var at:active(tap)){
            var slot=cells.computeIfAbsent(at,ignored->new Slot());
            int add=Math.min(budget-used,EtchBathLayout.CAPACITY_MB-slot.amount);
            slot.update(slot.amount+add,tx);used+=add;
            if(used==budget)break;
        }return used;
    }

    /// An isolated puddle in a different basin cannot satisfy this stroke.
    /// Partial funding never drains an idle station awaiting more water.
    boolean draw(Cell tap,int requested,TransactionContext tx){
        if(requested<0)throw new IllegalArgumentException("negative etching payment");
        if(amount(tap)<requested)return false;
        int left=requested;
        for(var at:active(tap)){
            if(left<=0)break;
            var slot=cells.get(at);if(slot==null)continue;
            int take=Math.min(left,slot.amount);slot.update(slot.amount-take,tx);left-=take;
        }
        return left==0;
    }

    int shelter(int realMb){
        if(Transaction.getLifecycle()!=Transaction.Lifecycle.NONE)throw new IllegalStateException("Cannot move unassigned rinse inside a transfer");
        int kept=Math.min(Math.max(realMb,0),LIMIT-total);
        if(kept>0){service.assign(service.amount+kept);committed.run();}
        return kept;
    }

    /// Exposing this volume requires a real external receiving service port;
    /// calling the visual or structure planner can never extract it.
    int drainService(int requested,TransactionContext tx){
        if(requested<0)throw new IllegalArgumentException("negative service drain");
        int took=Math.min(requested,service.amount);service.update(service.amount-took,tx);return took;
    }

    int[] visible(){
        int[] pools=new int[geometry.basins().basins().size()];
        for(var entry:geometry.basins().index().entrySet()){
            var slot=cells.get(entry.getKey());if(slot!=null)pools[entry.getValue().index()]+=slot.amount;
        }return pools;
    }

    int[] save(){
        var stored=cells.entrySet().stream().filter(e->e.getValue().amount>0)
                .sorted(Map.Entry.comparingByKey()).toList();
        int[] tags=new int[2+stored.size()*4];tags[0]=VERSION;tags[1]=service.amount;
        int at=2;for(var e:stored){var p=e.getKey();tags[at++]=p.x();tags[at++]=p.y();tags[at++]=p.z();tags[at++]=e.getValue().amount;}
        return tags;
    }

    /// Current-format load only. No compatibility surface for pre-routing saves.
    void load(int[] tags){
        if(Transaction.getLifecycle()!=Transaction.Lifecycle.NONE)
            throw new IllegalStateException("Cannot restore bath water during a transfer");
        cells.clear();total=0;service.amount=0;
        if(tags.length<2||tags[0]!=VERSION||(tags.length-2)%4!=0||tags.length>2+VoxelPlant.PART_LIMIT*4)return;
        service.assign(Math.clamp(tags[1],0,LIMIT));
        for(int i=2;i<tags.length;i+=4){
            if(Math.abs((long)tags[i])>VoxelPlant.PART_LIMIT||Math.abs((long)tags[i+1])>VoxelPlant.PART_LIMIT
                   ||Math.abs((long)tags[i+2])>VoxelPlant.PART_LIMIT)continue;
            int keep=Math.min(LIMIT-total,Math.clamp(tags[i+3],0,EtchBathLayout.CAPACITY_MB));
            if(keep<=0)continue;
            var key=new Cell(tags[i],tags[i+1],tags[i+2]);
            if(!cells.containsKey(key)){var saved=new Slot();saved.assign(keep);cells.put(key,saved);}
        }
    }
}
