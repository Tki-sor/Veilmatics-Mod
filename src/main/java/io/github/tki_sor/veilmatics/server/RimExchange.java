package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

/// A pallet changer bolted to a rotary fixture is a physical transfer station.
/// The outward-facing pocket loads marked work only. A pulse requests unloading
/// to a different side or underneath. The original cutting datum never travels.
final class RimExchange {
    static int indication(ProcessBuffer b){
        if(b.turn==null||!b.turn.hasRing)return 0;
        return 1+14*Math.clamp(b.joules(),0,TurnWork.RIM_WORK)/TurnWork.RIM_WORK;
    }
    static void report(ServerLevel l,ProcessBuffer b){
        if(b.turn==null||b.isRemoved())return;
        int now=indication(b);
        if(now!=b.turn.lastComparator){b.turn.lastComparator=now;l.updateNeighbourForOutputSignal(b.getBlockPos(),b.getBlockState().getBlock());}
    }
    static boolean requested(ServerLevel l,PalletChanger.Fit fit,ProcessBuffer b){
        boolean signal=SignalLanes.held(l,fit.body());
        if(signal&&b.turn!=null&&b.turn.hasRing&&!b.turn.unloadRequested){b.turn.unloadRequested=true;b.setChanged();}
        return signal||b.turn!=null&&b.turn.unloadRequested;
    }
    private static @Nullable ResourceHandler<ItemResource> contact(ServerLevel l,PalletChanger.Fit fit,VoxelPlant.Snapshot s,Direction outward,boolean output){
        var p=fit.body();var part=s.parts().get(p);var q=p.relative(outward);
        if(part==null||!part.exposed(outward)||!TransportBlockEntity.available(l,q))return null;
        var side=outward.getOpposite();var belt=BeltPortTransfer.at(l,q,side,output);
        return belt==null?l.getCapability(Capabilities.Item.BLOCK,q,side):belt;
    }
    static boolean receive(ServerLevel l,PalletChanger.Fit fit,ProcessBuffer bed,TurnWork.Ring shape,VoxelPlant.Snapshot snapshot){
        if(bed.turn==null||bed.turn.engaged()||bed.turn.hasRing||bed.joules()!=0||!shape.fits(FormedBoring.WHEEL_RIM)
           ||Transaction.getLifecycle()!=Transaction.Lifecycle.NONE)return false;
        var h=contact(l,fit,snapshot,fit.outward(),false);if(h==null)return false;
        try(var tx=Transaction.openRoot()){
            for(int i=0;i<h.size();i++){
                var article=h.getResource(i);if(article.isEmpty())continue;
                int work=RimHandling.paid(article.toStack(1));if(work<=0||h.extract(i,article,1,tx)!=1)continue;
                if(bed.isRemoved()||VoxelPlant.read(l,bed.getBlockPos())!=snapshot||bed.turn.engaged()||bed.turn.hasRing||requested(l,fit,bed))return false;
                // The outside handler's real transaction is still open. Move
                // ownership before its inventory/comparator callbacks are published.
                bed.turn.lock(shape);bed.turn.hasRing=true;bed.machiningJob=FormedBoring.WHEEL_RIM;bed.store(work);bed.setChanged();tx.commit();
                break;
            }
        }
        if(!bed.isRemoved()&&bed.turn.hasRing){bed.portalChanged();return true;}
        return false;
    }
    static int unload(ServerLevel l,PalletChanger.Fit fit,ProcessBuffer bed,TurnWork.Ring shape,BlockPos drive,int peak,VoxelPlant.Snapshot snapshot){
        var t=bed.turn;
        if(t==null||!t.hasRing||!t.fits(shape)||Transaction.getLifecycle()!=Transaction.Lifecycle.NONE)return 0;
        if(t.step!=0)return t.advance(l,bed,shape,drive,0,peak,snapshot);
        // Wait until the settling move finishes before an adjacent roller can take
        // the work. Full inventory, sealed route, or an unloaded chunk holds it.
        if(t.moved>0&&l.getGameTime()-t.moved<8)return 0;
        var piece=ItemResource.of(RimHandling.piece(bed.joules()));
        for(var d:new Direction[]{Direction.DOWN,fit.outward().getClockWise(),fit.outward().getCounterClockWise()}){
            var h=contact(l,fit,snapshot,d,true);if(h==null)continue;
            // Only feed a real side belt, a downward receiver or a hopper facing away.
            // A random supply chest beside the loader must not receive a workpiece.
            if(d.getAxis().isHorizontal()){
                var q=fit.body().relative(d);var s=l.getBlockState(q);
                if(BeltPortTransfer.at(l,q,d.getOpposite(),true)==null&&!(s.is(net.minecraft.world.level.block.Blocks.HOPPER)&&s.getValue(net.minecraft.world.level.block.HopperBlock.FACING)==d))continue;
            }
            try(var tx=Transaction.openRoot()){
                for(int n=0;n<h.size();n++){
                    if(h.insert(n,piece,1,tx)!=1)continue;
                    if(bed.isRemoved()||t!=bed.turn||!t.hasRing||VoxelPlant.read(l,bed.getBlockPos())!=snapshot)return 0;
                    t.clear();bed.store(0);bed.machiningJob=FormedBoring.BEARING;bed.setChanged();tx.commit();break;
                }
            }
            if(!t.hasRing){if(!bed.isRemoved())bed.portalChanged();break;}
        }
        return 0;
    }
    private RimExchange(){}
}
