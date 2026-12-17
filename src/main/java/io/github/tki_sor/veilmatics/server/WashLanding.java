package io.github.tki_sor.veilmatics.server;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;

/// Every screen owns its two real cuts. With a belt below the tail drops
/// separately; without it an ordinary front bin still collects both products.
final class WashLanding {
    private WashLanding(){}
    static VoxelPlant.@Nullable Part part(ServerLevel l,BlockPos p){
        var s=VoxelPlant.read(l,p);var a=s.formed()?s.parts().get(p):null;return a!=null&&a.state().getBlock() instanceof GravityWash.Deck?a:null;
    }
    static WorkshopHatch.Admission admit(ServerLevel l,ProcessBuffer b,Direction d,ItemStack stack,boolean commit){
        var a=part(l,b.getBlockPos());
        if(a==null||!a.exposed(d)||d==a.state().getValue(GravityWash.Deck.FACING)||d==Direction.DOWN)
            return WorkshopHatch.Admission.WRONG_FACE;
        int n=GravityWash.feedLimit(a.state(),stack.getItem());
        return n>0?WorkshopHatch.collect(b,FEED,stack,n,commit):WorkshopHatch.Admission.WRONG_RECIPE;
    }
    private static @Nullable TransportBlockEntity line(ServerLevel l,BlockPos p,Direction d){
        var be=TransportBlockEntity.present(l,p.relative(d));
        return be instanceof TransportBlockEntity b&&b.getBlockState().getBlock() instanceof TransportBlock.Belt?b:null;
    }
    private static boolean ready(WorkshopHatch.Tray tray,ElectricWorkshopBlock.Batch tx){
        return tray.isEmpty()&&tx.changes().stream().noneMatch(s->s.box()==tray);
    }
    static boolean reserve(ServerLevel l,VoxelPlant.Part a,ProcessBuffer b,@Nullable Container box,
                           ElectricWorkshopBlock.Batch tx,Item main,int amount,Item tail,int residue){
        var p=a.pos();var face=a.state().getValue(GravityWash.Deck.FACING);
        var front=line(l,p,face);var under=a.exposed(Direction.DOWN)?line(l,p,Direction.DOWN):null;
        if(box==null&&front==null)return false;
        // No belt attached: retain the previous native, atomic two-fraction bin transaction.
        if(front==null&&under==null)return tx.sharedReserve(box,p.relative(face),main,amount)&&tx.sharedReserve(box,p.relative(face),tail,residue);
        var h=b.workshop();var primary=h.tray(PRODUCT);var secondary=h.tray(BYPRODUCT);
        if(!ready(primary,tx)||!ready(secondary,tx))return false;
        if(front!=null&&(!front.receiveWashCut(l,p,face,main.getDefaultInstance(),false)
                ||!tx.sharedReserve(primary,p,main,amount)))return false;
        if(front==null&&!tx.sharedReserve(box,p.relative(face),main,amount))return false;
        if(under!=null&&!under.receiveWashCut(l,p,Direction.DOWN,tail.getDefaultInstance(),false))return false;
        return tx.sharedReserve(secondary,p,tail,residue);
    }
    static void wake(ServerLevel l,BlockPos p){
        var b=ProcessBuffer.get(l,p,false);
        if(b!=null&&b.hatch!=null&&(!b.hatch.tray(PRODUCT).isEmpty()||!b.hatch.tray(BYPRODUCT).isEmpty()))
            l.scheduleTick(p,b.getBlockState().getBlock(),1);
    }
    static void drain(ServerLevel l,BlockPos p){
        var b=ProcessBuffer.get(l,p,false);if(b==null||b.hatch==null)return;var a=part(l,p);if(a==null)return;
        var h=b.hatch;var main=h.tray(PRODUCT);var tail=h.tray(BYPRODUCT);var face=a.state().getValue(GravityWash.Deck.FACING);
        if(!SignalLanes.held(l,p)){
            send(l,a,main,face);
            send(l,a,tail,a.exposed(Direction.DOWN)&&line(l,p,Direction.DOWN)!=null?Direction.DOWN:face);
        }
        if(!main.isEmpty()||!tail.isEmpty())l.scheduleTick(p,b.getBlockState().getBlock(),4);
    }
    private static void send(ServerLevel l,VoxelPlant.Part a,WorkshopHatch.Tray tray,Direction d){
        if(tray.isEmpty()||!a.exposed(d))return;
        var p=a.pos();var one=tray.getItem(0).copyWithCount(1);var belt=line(l,p,d);
        if(belt==null){
            var at=p.relative(d);if(!ComparatorOutput.canNotify(l,at))return;var box=MechanicalPressBlock.inventory(l,at);if(box==null)return;
            var tx=new ElectricWorkshopBlock.Batch(l);
            if(tx.sharedReserve(tray,p,one.getItem(),-1)&&tx.sharedReserve(box,at,one.getItem(),1))tx.release();
        }else if(belt.receiveWashCut(l,p,d,one,false)){
            var moved=tray.removeItem(0,1);
            if(!belt.receiveWashCut(l,p,d,moved,true))tray.setItem(0,one.copyWithCount(tray.getItem(0).getCount()+1));
        }
    }
}
