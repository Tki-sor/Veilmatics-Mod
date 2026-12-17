package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/// Example construction only. Actual warehouses accept arbitrary occupied
/// positions and never consult these two examples to decide what will form.
public final class WarehouseLayouts {
    private WarehouseLayouts() {}
    public record Example(Map<BlockPos,BlockState> cells,BlockPos inlet,BlockPos lowGate,List<BlockPos> shelves,
                          List<BlockPos> drives,@org.jspecify.annotations.Nullable BlockPos upperGate,int width){}
    /// Two physically separate aisles in one stepped shell. Used only as a
    /// placeable exhibit; formation never compares a machine to this layout.
    public static Example aisles(){
        var cells=new LinkedHashMap<BlockPos,BlockState>();
        var frame=PLANT_FRAME.get().defaultBlockState();
        var port=WAREHOUSE_PORT.get().defaultBlockState();
        var rail=WAREHOUSE_TRACK.get().defaultBlockState().setValue(WarehouseBlock.Track.AXIS,Direction.Axis.Z);
        for(int z=0;z<5;z++)for(int x=0;x<5;x++)cells.put(new BlockPos(x,0,z),frame);
        cells.put(new BlockPos(2,0,1),WAREHOUSE_CONTROLLER.get().defaultBlockState());
        var entry=new BlockPos(1,1,0);
        var upper=new BlockPos(3,2,0);
        var shelves=List.of(new BlockPos(0,1,2),new BlockPos(4,2,2));
        var stackers=List.of(entry.south(2),upper.south(2));
        for(var end:List.of(entry,upper)){
            cells.put(end,port.setValue(WarehouseBlock.Port.FACING,Direction.NORTH));
            cells.put(end.south(4),port.setValue(WarehouseBlock.Port.FACING,Direction.SOUTH).setValue(WarehouseBlock.Port.OUTLET,true));
            cells.put(end.south(),rail);cells.put(end.south(3),rail);
        }
        for(int z=0;z<5;z++)cells.put(new BlockPos(3,1,z),frame);
        cells.put(new BlockPos(4,1,2),frame);cells.put(new BlockPos(4,3,2),frame);
        for(var cell:stackers)cells.put(cell,WAREHOUSE_SHUTTLE.get().defaultBlockState());
        for(var cell:shelves)cells.put(cell,WAREHOUSE_BAY.get().defaultBlockState());
        return new Example(Collections.unmodifiableMap(cells),entry,entry.south(4),shelves,stackers,upper.south(4),5);
    }

    public static Example example(int n){
        if(n!=3&&n!=5)throw new IllegalArgumentException("example width");
        var cells=new LinkedHashMap<BlockPos,BlockState>();
        var frame=PLANT_FRAME.get().defaultBlockState();
        for(int y=0;y<n;y++)for(int z=0;z<n;z++)for(int x=0;x<n;x++){
            if(n==3 && (x==1&&z==1&&y>=1 || y==2&&x==2&&z<2))continue;
            if(n==5 && (z==2&&y<=2 || y>=1&&x>=3&&z<2 || y==4&&x>1&&z<3
                    || x==2&&z==0&&y>=1))continue;
            cells.put(new BlockPos(x,y,z),frame);
        }
        cells.put(BlockPos.ZERO,WAREHOUSE_CONTROLLER.get().defaultBlockState());
        var inlet=new BlockPos(0,1,0);var low=new BlockPos(n-1,0,1);
        var upper=n==5?new BlockPos(2,2,4):null;
        var gate=WAREHOUSE_PORT.get().defaultBlockState();
        cells.put(inlet,gate.setValue(WarehouseBlock.Port.FACING,Direction.NORTH));
        cells.put(low,gate.setValue(WarehouseBlock.Port.FACING,Direction.EAST).setValue(WarehouseBlock.Port.OUTLET,true));
        if(upper!=null)cells.put(upper,gate.setValue(WarehouseBlock.Port.FACING,Direction.SOUTH).setValue(WarehouseBlock.Port.OUTLET,true));
        var shelves=n==3?List.of(new BlockPos(2,0,0),new BlockPos(0,1,2),new BlockPos(1,2,0))
                :List.of(new BlockPos(3,0,1),new BlockPos(0,1,1),new BlockPos(0,1,3),new BlockPos(4,1,3),
                         new BlockPos(0,2,3),new BlockPos(0,3,3),new BlockPos(2,1,4),new BlockPos(3,2,4));
        var drives=n==3?List.of(new BlockPos(1,1,0)):List.of(new BlockPos(1,1,1),new BlockPos(1,1,3),new BlockPos(3,1,4));
        for(var p:shelves)cells.put(p,WAREHOUSE_BAY.get().defaultBlockState());
        for(var p:drives)cells.put(p,WAREHOUSE_SHUTTLE.get().defaultBlockState());
        return new Example(Collections.unmodifiableMap(cells),inlet,low,shelves,drives,upper,n);
    }
}
