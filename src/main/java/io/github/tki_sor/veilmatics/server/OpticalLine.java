package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock.Batch;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static io.github.tki_sor.veilmatics.server.ProcessBuffer.*;

/// The common dressing circuit runs only occupied beds. A dry or blocked bed may
/// idle without disabling the other spindles. All reservations share one ledger.
final class OpticalLine {
    static final int MAX_SPINDLES=4, EXTRA_WATER=250;
    private record Bed(BlockPos pos,BlockState state,MachinePorts ports) {}
    private record Seat(Bed bed,Item input,int program) {}
    private record Cut(List<Seat> seats,Batch batch) {}
    private OpticalLine() {}

    private static List<Bed> beds(ServerLevel l,BlockPos master,BlockState s,MachinePorts ports,java.util.function.Predicate<BlockPos> included) {
        var result=new ArrayList<Bed>(); result.add(new Bed(master,s,ports));
        for (var start:Direction.Plane.HORIZONTAL) {
            var direction=start; var p=master;
            while (result.size()<=MAX_SPINDLES) {
                p=p.relative(direction); if (!included.test(p)) break; var st=PowerCableBlock.loaded(l,p);
                if (!OpticalSpindleBlock.takes(st,direction) || !l.isAreaLoaded(p,1)) break;
                boolean used=false;
                for (var bed:result) if (bed.pos.equals(p)) { used=true; break; }
                if (used) break;
                result.add(new Bed(p,st,MachinePorts.resolve(l,p,st)));
                direction=st.getValue(OpticalSpindleBlock.OUT);
            }
        }
        return result;
    }
    static int wash(int extra) { return OpticalPolisherBlock.WATER_MB+Math.clamp(extra,0,MAX_SPINDLES)*EXTRA_WATER; }

    /// A construction bill describes only the shaft sections in this drawing;
    /// credit, sample stacks and previously earned products are never copied.
    static ModuleRule.Note sketch(ModuleRule.Source source) {
        var line=beds(source.level(),source.pos(),source.live(),source.ports(),source::inside);
        int base=0,total=0;boolean known=true;
        for (var bed:line) {
            var t=ProcessBuffer.get(source.level(),bed.pos,false);
            int pattern=t==null?0:t.recipe() & (OpticalPolisherBlock.CROWN|OpticalPolisherBlock.QUARTZ);
            if (bed.pos.equals(source.pos())) base=pattern;
            var n=OpticalPolisherBlock.blanks(pattern);
            known&=n>0;total+=n;
        }
        return line.size()==1?ModuleRule.Note.of(base):ModuleRule.Note.of(base,line.size()-1,known?total:0);
    }
    private static void signal(ServerLevel l,Bed bed,int mode,int program,int progress,MachinePorts.@Nullable Role fault) {
        MineralMillBlock.report(l,bed.pos,bed.ports,mode,program,progress,fault);
    }
    private static Cut plan(OpticalPolisherBlock mill,ServerLevel l,List<Bed> beds,boolean feedback) {
        var seats=new ArrayList<Seat>(beds.size()); var plan=new Batch(l);
        for (var bed:beds) {
            var p=bed.pos; var ports=bed.ports; var t=ProcessBuffer.get(l,p,false);
            if (t==null) continue;
            if (l.hasNeighborSignal(p)) { if (feedback) signal(l,bed,PAUSED,0,0,null); continue; }
            var in=p.relative(ports.side(FEED)); var out=p.relative(ports.side(PRODUCT));
            if (!ComparatorOutput.canNotify(l,in) || !ComparatorOutput.canNotify(l,out)) continue;
            var source=WorkshopHatch.input(l,p,FEED,in);
            Item raw=mill.raw(t,source);
            if (source==null || raw==null) { if (feedback) signal(l,bed,NO_STOCK,0,0,FEED); continue; }
            var cuts=mill.cuts(bed.state,raw);
            var trial=new Batch(l,new ArrayList<>(plan.changes()));
            if (!trial.sharedReserve(source,in,raw,-1)) {
                if (feedback) signal(l,bed,NO_STOCK,cuts.program(),0,FEED);
                continue;
            }
            var target=WorkshopHatch.output(l,p,PRODUCT,out,cuts.product(),cuts.count());
            if (target==null || !trial.sharedReserve(target,out,cuts.product(),cuts.count())) {
                if (feedback) signal(l,bed,JAMMED,cuts.program(),0,PRODUCT);
                continue;
            }
            plan=trial; seats.add(new Seat(bed,raw,cuts.program()));
        }
        return new Cut(seats,plan);
    }
    private static void group(ServerLevel l,Bed master,Cut cut,int mode,int progress,MachinePorts.@Nullable Role why,boolean paid) {
        boolean masterWorked=false;
        for (var seat:cut.seats) {
            boolean root=seat.bed.pos.equals(master.pos); masterWorked|=root;
            int program=seat.program|(paid?(root?MineralMillBlock.PAID:OpticalSpindleBlock.PAID):0);
            signal(l,seat.bed,mode,program,progress,why);
            var t=ProcessBuffer.get(l,seat.bed.pos,false);
            if (t!=null && mode==RUNNING) WorkshopMeter.observe(t,l.getGameTime(),ContentRegistry.LENS_BLANK.get(),
                    paid?OpticalPolisherBlock.blanks(program):0,true);
        }
        // The drive can be running while its own cradle is empty. Never invent
        // a local workpiece or show an output event for a different spindle.
        if (!masterWorked && why!=null) signal(l,master,mode,0,progress,why);
    }
    static boolean run(OpticalPolisherBlock mill,ServerLevel l,BlockPos p,BlockState s,ProcessBuffer drive,MachinePorts ports) {
        var beds=beds(l,p,s,ports,at->true);
        drive.opticalSeats=0;
        if (beds.size()==1) return false;
        for (int i=1;i<beds.size();i++) {
            var t=ProcessBuffer.get(l,beds.get(i).pos,false);
            if (t!=null && t.hatch!=null) t.hatch.flush(l);
        }
        if (l.hasNeighborSignal(p)) { for (var b:beds) signal(l,b,PAUSED,0,0,null); return true; }
        var cut=plan(mill,l,beds,true); int n=cut.seats.size();
        drive.opticalSeats=n;
        if (n==0) return true;
        int water=wash(n-1);
        int energy=n*OpticalPolisherBlock.WORK_J; int before=drive.joules();
        int progress=Math.min(before,energy)*100/energy;
        if (drive.waterMb()<water) { group(l,beds.getFirst(),cut,DRY,progress,WATER,false); return true; }
        if (!mill.reserveReagent(cut.batch,p,ports)) { group(l,beds.getFirst(),cut,NO_STOCK,progress,REAGENT,false); return true; }
        var stage=GridWork.advance(l,p,s,energy,OpticalPolisherBlock.CYCLE);
        if (!ports.holds(l,p,s) || drive.isRemoved()) return true;
        if (stage!=GridWork.READY) {
            boolean moving=drive.joules()>before;
            group(l,beds.getFirst(),cut,moving?RUNNING:UNPOWERED,Math.min(energy,drive.joules())*100/energy,moving?null:POWER,false);
            return true;
        }
        // A power draw can synchronously rewire a line, close a gate or replace
        // an inventory. Rebuild the exact paid set before touching physical stock.
        if (l.hasNeighborSignal(p) || !beds.equals(beds(l,p,s,ports,at->true))) return true;
        try (var waterBill=ProcessBuffer.reserveWater(l,p,water)) {
            if (waterBill==null) return true;
            var live=plan(mill,l,beds,false);
            if (!live.seats.equals(cut.seats) || !mill.reserveReagent(live.batch,p,ports) || drive.joules()<energy) return true;
            GridWork.spend(l,p,s,energy); live.batch.release(); waterBill.commit();
        }
        if (WashGalleryBlock.drains(s)) RefluxStillBlock.collect(l,p,water);
        group(l,beds.getFirst(),cut,RUNNING,100,null,true);
        return true;
    }
}
