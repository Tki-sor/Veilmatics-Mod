package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;
import static io.github.tki_sor.veilmatics.server.MachinePortsMenu.OutletWait;

/// Rail for the solid mould arm of a real casting valve. It cannot conjure
/// overflow from an unfinished, unloaded or back-to-front hot run.
record FoundryCastingGate(BlockPos tap,Direction face,BlockPos valve,Direction branch,
                          BlockPos output,@Nullable FoundryLaunder hot) {
    static @Nullable FoundryCastingGate at(ServerLevel l,BlockPos tap,Direction d,@Nullable FoundryLaunder hot){
        var valve=tap.relative(d);var s=PowerCableBlock.loaded(l,valve);
        if(s==null||!(s.getBlock() instanceof CastingDiverterBlock)||s.getValue(CastingTroughBlock.FACING)!=d
                ||!l.isAreaLoaded(valve,2))return null;
        var branch=CastingDiverterBlock.branch(s);var out=valve.relative(branch);
        if(!TransportBlockEntity.available(l,out)||!ComparatorOutput.canNotify(l,out))return null;
        return new FoundryCastingGate(tap,d,valve,branch,out,hot);
    }

    boolean divert(ServerLevel l,Item item,int count,ElectricWorkshopBlock.Batch staged){
        if(l.hasNeighborSignal(valve)||item!=Items.IRON_INGOT&&item!=Items.COPPER_INGOT)return true;
        if(hot==null)return false;
        // A paused/full casting basin is a real reason to cast ingots; a
        // reversed or missing channel, wrong inlet or unloaded chunk is not.
        var admission=WorkshopHatch.admission(l,hot.receiver(),hot.inlet(),item.getDefaultInstance(),false);
        return admission==WorkshopHatch.Admission.PAUSED || admission==WorkshopHatch.Admission.OCCUPIED
                ||admission==WorkshopHatch.Admission.OPEN&&!hot.hasRoom(l,item,count,staged);
    }
    boolean beltOpen(ServerLevel l,Item item){
        return TransportBlockEntity.present(l,output) instanceof TransportBlockEntity belt
                && belt.getBlockState().getBlock() instanceof TransportBlock.Belt
                && belt.intake(l,valve,item)==OutletWait.QUEUED;
    }
    void deliverOne(ServerLevel l,WorkshopHatch.Tray tray){
        if(TransportBlockEntity.present(l,output) instanceof TransportBlockEntity belt)
            belt.takeCast(l,valve,branch,tray);
        else {
            var crate=MechanicalPressBlock.inventory(l,output);
            var slot=MechanicalPressBlock.findOutput(crate,tray.getItem(0).copyWithCount(1));
            if(slot!=null&&slot.canSetItem(l,output)){tray.removeItem(0,1);slot.apply();}
        }
    }
    void poured(ServerLevel l,Container destination,Item item,int count){
        var unit=ProcessBuffer.get(l,tap,false);
        if(unit!=null&&unit.hatch!=null&&destination==unit.hatch.tray(MachinePorts.Role.PRODUCT)){
            // This batch has solidified at its selected valve, so a signal that
            // changes mid-discharge must not turn the remainder back into heat.
            unit.casting=face.get3DDataValue()+1L;unit.setChanged();
        }
        CastingTroughBlock.pour(l,tap,face,item,count,false);
    }
}
