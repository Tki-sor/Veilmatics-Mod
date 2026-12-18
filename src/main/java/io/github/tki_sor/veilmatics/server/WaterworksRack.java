package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.VesselCourses;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;

/// Derived once from the same occupied, exposed shape that renders the formed skin.
record WaterworksRack(VesselCourses courses,List<BlockPos> motors,List<BlockPos> ports,List<BlockPos> windows,List<BlockPos> shores){
    static final WaterworksRack EMPTY=new WaterworksRack(new VesselCourses.Builder().build(),List.of(),List.of(),List.of(),List.of());
    static WaterworksRack form(VoxelPlant.Snapshot view){
        if (!view.formed()||!"water".equals(view.family()))return EMPTY;
        var builder=new VesselCourses.Builder();
        var motors=new ArrayList<BlockPos>();var ports=new ArrayList<BlockPos>();var windows=new ArrayList<BlockPos>();var shores=new ArrayList<BlockPos>();
        for(var part:view.parts().values()){
            var p=part.pos();switch(part.role()){
                case "core"->builder.add(p.getY(),VesselCourses.SUMP_MB);
                case "chamber"->builder.add(p.getY(),VesselCourses.CHAMBER_MB);
                case "sight"->{builder.add(p.getY(),VesselCourses.SIGHT_MB);windows.add(p);}
                case "shore_intake"->{if(part.exposed(part.state().getValue(ShoreIntake.FACING)))shores.add(p);}
                case "pump"->motors.add(p);
                case "water_port"->{if(part.exposed(part.state().getValue(WaterworksBlock.Port.FACING)))ports.add(p);}
                default->{}
            }
        }
        if(view.count("chamber")==0)return EMPTY;
        Comparator<BlockPos> cmp=Comparator.comparingLong(BlockPos::asLong); motors.sort(cmp);ports.sort(cmp);windows.sort(cmp);shores.sort(cmp);
        return new WaterworksRack(builder.build(),List.copyOf(motors),List.copyOf(ports),List.copyOf(windows),List.copyOf(shores));
    }
}
