package io.github.tki_sor.veilmatics.client.processscene;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;

import io.github.tki_sor.veilmatics.client.WorkshopMotion;
import io.github.tki_sor.veilmatics.server.RailTankCart;
import io.github.tki_sor.veilmatics.server.RailFluidJunction;
import io.github.tki_sor.veilmatics.server.ShuttleDockBlock;
import io.github.tki_sor.veilmatics.server.VesselLayouts;
import io.github.tki_sor.veilmatics.server.VoxelPlant;
import io.github.tki_sor.veilmatics.server.VoxelPlantBlock;
import io.github.tki_sor.veilmatics.server.WaterworksBlock;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;

/// Actual native blocks. The demonstration compresses idle time, not the
/// shared liquid capacity: 6 B of room for two 4 B arrivals leaves 2 B waiting.
public final class RailJunctionExhibit {
    public static final int LOT=4_000, ROOM=6_000, CYCLE=150;
    public record Flow(int first,int second,int stored,int waiting){}
    private record Piece(BlockPos p,BlockState state){}
    private record Platform(BlockPos arm,Direction face){
        BlockPos dock(){return arm.relative(face);}
        BlockPos along(int n){return dock().relative(face,n);}
    }
    private final boolean high;
    private final double cx,cy,cz;
    private final BenchStand stand;
    private final List<Piece> parts;
    private final List<Platform> stops;
    private final VesselLayouts.Example vessel=VesselLayouts.choose(BlockPos.ZERO,3);

    public RailJunctionExhibit(boolean high){
        this.high=high;cx=high?3.6:2.34;cy=high?2.0:1.17;cz=high?2.0:-1.2;
        stand=new BenchStand(high?8.7:6.1,high?13.3:9.2,-cy-1);
        var raw=new LinkedHashMap<BlockPos,BlockState>(vessel.cells());
        var root=vessel.inlet().east();
        var a=new Platform(root.offset(1,0,-2),NORTH);
        raw.put(root,face(RAIL_FLUID_HEADER.get(),WEST));
        raw.put(root.east(),RAIL_FLUID_RISER.get().defaultBlockState());
        raw.put(a.arm.south(),RAIL_FLUID_RISER.get().defaultBlockState());
        raw.put(a.arm,face(RAIL_FLUID_COUPLER.get(),a.face));
        for(int y=0;y<3;y++)raw.put(root.offset(2,y,-1),PLANT_FRAME.get().defaultBlockState());
        if(high){
            var b=new Platform(root.offset(4,4,2),SOUTH);
            for(int x=2;x<=4;x++)raw.put(root.east(x),RAIL_FLUID_RISER.get().defaultBlockState());
            for(int y=1;y<=4;y++)raw.put(root.offset(4,y,0),RAIL_FLUID_RISER.get().defaultBlockState());
            raw.put(b.arm.north(),RAIL_FLUID_RISER.get().defaultBlockState());
            raw.put(b.arm,face(RAIL_FLUID_COUPLER.get(),b.face));
            stops=List.of(a,b);
        }else stops=List.of(a);
        var built=new ArrayList<Piece>();
        var empty=Blocks.AIR.defaultBlockState();
        for(var part:List.of(VoxelPlant.preview(root,at->raw.getOrDefault(at,empty)),
                VoxelPlant.preview(vessel.core(),at->raw.getOrDefault(at,empty)))){
            for(var x:part.parts().values()){
                var state=VoxelPlant.projected(part,x,raw.get(x.pos()));
                built.add(new Piece(x.pos(),state));
            }
        }
        var rail=Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE,RailShape.NORTH_SOUTH);
        for(var stop:stops){
            built.add(new Piece(stop.dock(),SHUTTLE_DOCK.get().defaultBlockState().setValue(ShuttleDockBlock.FACING,stop.face)));
            for(int i=1;i<=3;i++){
                var at=stop.along(i);built.add(new Piece(at,rail));built.add(new Piece(at.below(),MILL_FLOOR.get().defaultBlockState()));
            }
        }
        parts=List.copyOf(built);
    }

    private static BlockState face(Block b,Direction to){return b.defaultBlockState().setValue(RailFluidJunction.FACING,to);}
    public BenchStand stand(){return stand;}
    public static Flow flow(boolean high,float t){
        int first=LOT-(t>=.35f?2000:0)-(t>=.54f?2000:0);
        int second=high?LOT-(t>=.66f?2000:0):0;
        int load=LOT+(high?LOT:0)-first-second;
        return new Flow(first,second,load,load==ROOM?second:0);
    }
    public void draw(BenchRenderer.Canvas c,float tick){
        drawPhase(c,Math.floorMod((int)tick,CYCLE)/(float)CYCLE);
    }
    void drawPhase(BenchRenderer.Canvas c,float phase){
        final float t=WorkshopMotion.reduced()?.76f:Math.clamp(phase,0,1);
        var flows=flow(high,t);int reserve=vessel.courses().capacity()-ROOM+flows.stored();
        for(var cell:parts){
            var s=cell.state;var p=cell.p;
            if(s.getBlock() instanceof WaterworksBlock.Glass)
                s=s.setValue(WaterworksBlock.Glass.LEVEL,Math.ceilDiv(vessel.courses().wet16(p.getY(),reserve),4));
            c.block(s,cx-p.getX(),p.getY()-cy,cz-p.getZ(),1);
        }
        for(int i=0;i<stops.size();i++){
            var station=stops.get(i);
            int n=i==0?flows.first():flows.second();
            float start=i==0?.02f:.25f;
            float travel=Math.clamp((t-start)*4,0,1);
            float returned=n==0?Math.clamp((t-.78f)*5,0,1):0;
            double from=1+2*(1-travel*travel*(3-2*travel))+2*returned;
            var cart=RAIL_TANK_HULL.get().defaultBlockState().setValue(RailTankCart.Hull.BAND,Math.ceilDiv(n,4000));
            c.block(cart,cx-station.dock().getX(),station.dock().getY()-cy+.10,
                    cz-station.dock().getZ()-station.face.getStepZ()*from,.78);
        }
    }
}
