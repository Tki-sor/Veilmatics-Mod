package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/// Material bridge for any formed press driven by a shared shaft. The
/// assembly chooses the actual dies and when their tools are safe; the
/// fitted path still owns every parcel until the existing die accepts it.
final class PressBedMaterial implements PortalPressRun.Material {
    private final PressBedDispatch tracks;

    PressBedMaterial(PressBedDispatch tracks){this.tracks=tracks;}

    /// Reserve only the actual first pusher. A finite empty side arm is
    /// usable before its outside belt is fitted; a failed real hand-off
    /// then blocks new admissions to all dies sharing that terminal.
    boolean canAdmit(ServerLevel level,VoxelPlant.Snapshot shape,PressBayEntity bed){
        var at=bed.getBlockPos();
        return tracks.ejectRequested(at)?bed.deliverTo(level,tracks.previewReceiver(level,at),false)
                :bed.deliver(level,shape,false);
    }

    @Override public boolean canStart(ServerLevel level,VoxelPlant.Snapshot shape,PressHallPlan.Bay seat,PressBayEntity bed){
        return seat.die().equals(bed.getBlockPos())&&canAdmit(level,shape,bed);
    }

    @Override public void receive(ServerLevel level,VoxelPlant.Snapshot shape,PressHallPlan.Bay seat,PressBayEntity bed){
        var at=seat.die();
        if(!at.equals(bed.getBlockPos()))return;
        if(tracks.feedRequested(at))bed.loadFrom(level,tracks.supplier(level,at));
        else bed.load(level,shape);
    }

    @Override public boolean discharge(ServerLevel level,VoxelPlant.Snapshot shape,PressHallPlan.Bay seat,PressBayEntity bed){
        var at=seat.die();
        if(!at.equals(bed.getBlockPos()))return false;
        return tracks.ejectRequested(at)?bed.deliverTo(level,tracks.receiver(level,at),true)
                :bed.deliver(level,shape,true);
    }

    @Override public boolean clear(ServerLevel level,BlockPos die){return tracks.dieClear(level,die);}
}
