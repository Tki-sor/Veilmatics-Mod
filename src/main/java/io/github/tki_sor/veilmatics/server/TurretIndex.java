package io.github.tki_sor.veilmatics.server;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

/// A quarter-turn is a real motor operation. A single cutter cannot act as
/// both tools and one physical cutting unit cannot work for a second slide.
final class TurretIndex {
    static final int STEPS=4,STEP_J=100;
    static boolean installation(VoxelPlant.Snapshot s,BlockPos turret,List<BlockPos> stock){
        boolean fitted=false;
        for(var d:List.of(Direction.EAST,Direction.SOUTH)){
            var a=turret.relative(d);var b=turret.relative(d.getOpposite());
            var x=s.parts().get(a);var y=s.parts().get(b);
            if(stock.contains(a)&&stock.contains(b)&&x!=null&&y!=null&&
                    PortalTraverse.joint(s,turret,d)&&PortalTraverse.joint(s,turret,d.getOpposite())
                    &&(x.role().equals("spindle")&&y.role().equals("profile_spindle")
                       ||y.role().equals("spindle")&&x.role().equals("profile_spindle"))) fitted=true;
        }
        // Even when partly dismantled, the remaining head belongs to its
        // physical holder. Never fall back to a stationary remote milling job.
        for(var d:Direction.Plane.HORIZONTAL)if(PortalTraverse.joint(s,turret,d))stock.remove(turret.relative(d));
        return fitted;
    }
    static int advance(ServerLevel l,ProcessBuffer h,BlockPos drive,int goal,int peak,VoxelPlant.Snapshot s){
        int due=Math.max(0,STEP_J-h.turretCredit);
        int paid=due==0?0:PowerCableBlock.transfer(l,drive,null,Math.min(due,peak),peak,true);
        if(h.isRemoved())return paid;
        h.turretCredit+=paid;if(paid>0)h.setChanged();
        if(h.turretCredit>=STEP_J&&VoxelPlant.read(l,drive)==s){
            h.turretCredit-=STEP_J;h.turretPrevious=h.turretSteps;
            h.turretSteps+=Integer.signum(goal-h.turretSteps);h.turretMoved=l.getGameTime();h.portalChanged();
        }
        return paid;
    }
    private TurretIndex(){}
}
