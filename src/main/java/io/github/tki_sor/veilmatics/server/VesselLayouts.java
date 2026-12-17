package io.github.tki_sor.veilmatics.server;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import java.util.LinkedHashMap;
import java.util.Map;
import io.github.tki_sor.veilmatics.simulation.VesselCourses;
import net.minecraft.world.level.block.state.BlockState;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;

/// Two example installations shared by the technology exhibit and commissioning yard.
/// They never determine whether a real player's build is allowed or how large it may be.
public final class VesselLayouts {
    public record Example(Map<BlockPos,BlockState> cells, VesselCourses courses,BlockPos core,BlockPos inlet,BlockPos lowOutlet,BlockPos highOutlet,
                       List<BlockPos> windows,List<BlockPos> motors,int width){}
    public static boolean occupied(int n,int x,int y,int z){
        if(x<0||x>=n||y<0||y>=n||z<0||z>=n)return false;
        if(n==3)return !(x==1&&z==1&&y>=1);
        // A through passage along X; the front-right wing is only one storey high.
        return !(z==2 && (y==1||y==2)) && !(x>=3 && z<=1 && y>=1) && !(z==0 && y==4);
    }
    public static Example choose(BlockPos p,int n){
        if(n!=3 && n!=5)throw new IllegalArgumentException("fixture size");
        var volume=new ArrayList<BlockPos>();
        for(int y=0;y<n;y++)for(int x=0;x<n;x++)for(int z=0;z<n;z++)
            if(occupied(n,x,y,z))volume.add(p.offset(x,y,z));
        var core=p.offset(0,0,0);var in=p.offset(n-1,0,n-1);var low=p.offset(0,0,1);var high=p.offset(n-1,n-1,n-1);
        var motors=n==3?List.of(p.offset(1,2,0)):List.of(p.offset(2,3,0),p.offset(0,4,3));
        var glass=n==3?List.of(p.offset(0,1,0),p.offset(0,2,0)):
                List.of(p.offset(0,0,3),p.offset(0,1,3),p.offset(0,2,3),p.offset(0,3,3));
        Set<BlockPos> fixtures=new HashSet<>(List.of(core,in,low,high));fixtures.addAll(motors);fixtures.addAll(glass);
        if(!volume.containsAll(fixtures))throw new IllegalStateException("a fitting is in empty space");
        // Spread wet chambers across storeys; do not give equal layers to unequal shapes.
        var wet=new HashSet<BlockPos>();int chambers=n==3?6:20;
        var candidates=volume.stream().filter(v->!fixtures.contains(v)).sorted(Comparator.comparingInt(BlockPos::getY)).toList();
        for(int i=0;i<chambers;i++)wet.add(candidates.get(i*candidates.size()/chambers));
        var port=VESSEL_PORT.get().defaultBlockState();
        var cells=new LinkedHashMap<BlockPos,BlockState>();
        var courses=new VesselCourses.Builder();
        for(var cell:volume){
            BlockState s;
            if(cell.equals(core))s=WATERWORKS_CORE.get().defaultBlockState();
            else if(cell.equals(in))s=port.setValue(WaterworksBlock.Port.FACING,EAST);
            else if(cell.equals(low))s=port.setValue(WaterworksBlock.Port.FACING,WEST).setValue(WaterworksBlock.Port.OUTLET,true);
            else if(cell.equals(high))s=port.setValue(WaterworksBlock.Port.FACING,EAST).setValue(WaterworksBlock.Port.OUTLET,true);
            else if(glass.contains(cell))s=VESSEL_GLASS.get().defaultBlockState();
            else if(motors.contains(cell))s=VESSEL_IMPELLER.get().defaultBlockState();
            else if(wet.contains(cell))s=VESSEL_CHAMBER.get().defaultBlockState();
            else s=PLANT_FRAME.get().defaultBlockState();
            cells.put(cell,s);
            if(s.is(WATERWORKS_CORE.get())) courses.add(cell.getY(),VesselCourses.SUMP_MB);
            else if(s.is(VESSEL_CHAMBER.get())) courses.add(cell.getY(),VesselCourses.CHAMBER_MB);
            else if(s.is(VESSEL_GLASS.get())) courses.add(cell.getY(),VesselCourses.SIGHT_MB);
        }
        return new Example(Map.copyOf(cells),courses.build(),core,in,low,high,glass,motors,n);
    }
}
