package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.CastingRun;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/// A complete path from an exposed metal tap to the casting basin. No inventory
/// lives in the channel: the heat and metal are delivered together, and only
/// when the independently re-surveyed furnace transaction actually commits.
record FoundryLaunder(BlockPos tap, Direction face, Direction inlet, ProcessBuffer receiver, WorkshopHatch.Tray tray) {
    static @Nullable FoundryLaunder connect(ServerLevel level,BlockPos tap,Direction face) {
        var first=tap.relative(face);
        var state=PowerCableBlock.loaded(level,first);
        boolean gate=state!=null&&state.getBlock() instanceof CastingDiverterBlock;
        if(state==null||!(state.getBlock() instanceof CastingTroughBlock)&&!gate
                ||gate&&state.getValue(CastingTroughBlock.FACING)!=face)return null;
        var route=CastingTroughBlock.trace(level,first,face.getOpposite(),null);
        if(route.failure()!=null||!ComparatorOutput.canNotify(level,route.end()))return null;
        var basin=ProcessBuffer.get(level,route.end(),false);
        if(basin==null||!(basin.getBlockState().getBlock() instanceof ContinuousCasterBlock)
                ||MachinePorts.resolve(level,route.end(),basin.getBlockState()).side(MachinePorts.Role.FEED)!=route.inlet())return null;
        return new FoundryLaunder(tap,face,route.inlet(),basin,basin.workshop().tray(MachinePorts.Role.FEED));
    }

    boolean accepts(ServerLevel level,Item item,int count,ElectricWorkshopBlock.Batch shadow) {
        var first=tap.relative(face);
        if(level.getBlockState(first).getBlock() instanceof CastingDiverterBlock && level.hasNeighborSignal(first))return false;
        return hasRoom(level,item,count,shadow);
    }

    boolean hasRoom(ServerLevel level,Item item,int count,ElectricWorkshopBlock.Batch shadow) {
        if(item!=Items.IRON_INGOT&&item!=Items.COPPER_INGOT || count<=0
                ||WorkshopHatch.admission(level,receiver,inlet,item.getDefaultInstance(),false)!=WorkshopHatch.Admission.OPEN)return false;
        var previous=tray.getItem(0);
        for(var slot:shadow.changes())if(slot.box()==tray&&slot.slot()==0){previous=slot.replacement();break;}
        return (previous.isEmpty()||previous.is(item))&&previous.getCount()+count<=CastingRun.INTAKE;
    }

    void poured(ServerLevel level,Item item,int count) {
        if(tray.pourHeat(count))CastingTroughBlock.pour(level,tap,face,item,count,true);
    }
}
