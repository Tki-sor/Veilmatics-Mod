package io.github.tki_sor.veilmatics.server;

import java.util.ArrayList;
import java.util.List;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

/// Short-lived flow evidence, not a fluid state or extra inventory. Pulses
/// come from real receipts, including rolled-back receipt isolation.
final class EtchRinseFlow {
    private static final int MAX_RECENT=6;

    record Pulse(boolean returned,int actualMb,long from,long until,List<EtchManifoldRoutes.Hop> path){
        Pulse{path=List.copyOf(path);}
        boolean active(long now){return now>=from&&now<until;}
    }

    private final Runnable published;
    private final ArrayList<Pulse> staged=new ArrayList<>();
    private final ArrayList<Pulse> active=new ArrayList<>();
    private final SnapshotJournal<List<Pulse>> visual=new SnapshotJournal<>(){
        @Override protected List<Pulse> createSnapshot(){return List.copyOf(staged);}
        @Override protected void revertToSnapshot(List<Pulse> older){staged.clear();staged.addAll(older);}
        @Override protected void onRootCommit(List<Pulse> before){
            if(staged.isEmpty())return;
            for(var pulse:staged)publish(pulse);
            staged.clear();published.run();
        }
    };

    EtchRinseFlow(Runnable published){this.published=published;}

    void receipt(boolean returned,int accepted,List<EtchManifoldRoutes.Hop> path,long tick,TransactionContext context){
        if(accepted<=0||path.isEmpty()||path.size()>VoxelPlant.PART_LIMIT)return;
        visual.updateSnapshots(context);
        var next=new Pulse(returned,accepted,tick,tick+Math.clamp(4+3*path.size(),10,36),path);
        add(staged,next);
    }

    List<Pulse> visible(long gameTime){
        active.removeIf(p->!p.active(gameTime));return List.copyOf(active);
    }

    void clear(){active.clear();}

    private void publish(Pulse pulse){
        active.removeIf(p->!p.active(pulse.from));add(active,pulse);
    }

    private static void add(ArrayList<Pulse> pulses,Pulse next){
        for(int i=0;i<pulses.size();i++){
            var older=pulses.get(i);
            if(older.returned==next.returned&&older.from==next.from&&older.path.equals(next.path)){
                int credited=(int)Math.min(Integer.MAX_VALUE,(long)older.actualMb+next.actualMb);
                pulses.set(i,new Pulse(next.returned,credited,next.from,Math.max(older.until,next.until),next.path));
                return;
            }
        }
        if(pulses.size()>=MAX_RECENT)pulses.removeFirst();
        pulses.add(next);
    }
}
