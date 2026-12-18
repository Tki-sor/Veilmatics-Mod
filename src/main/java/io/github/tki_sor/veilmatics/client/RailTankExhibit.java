package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.client.processscene.BenchStand;
import io.github.tki_sor.veilmatics.server.RailTankCart;
import io.github.tki_sor.veilmatics.server.ShuttleDockBlock;
import io.github.tki_sor.veilmatics.server.VesselLayouts;
import io.github.tki_sor.veilmatics.server.VoxelPlantBlock;
import io.github.tki_sor.veilmatics.server.WaterworksBlock;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.RailShape;

/// Inspect two legal formed hulls and the exact faces where the tanker
/// exchanges water. The bench loops an illustrative trip, not world stock.
final class RailTankExhibit {
    private static final int CAPACITY=RailTankCart.CAPACITY;
    private static final double CENTER_X=-4.5,CENTER_Y=1.0,CENTER_Z=.5;
    private record Piece(BlockPos p,BlockState s,int plant){}
    private final VesselLayouts.Example source=VesselLayouts.choose(BlockPos.ZERO,3);
    private final VesselLayouts.Example receiver=VesselLayouts.choose(new BlockPos(-11,0,-1),3);
    private final int dead;
    private final List<Piece> parts;
    private final BlockState tank=ContentRegistry.RAIL_TANK_HULL.get().defaultBlockState();

    RailTankExhibit(){
        var scene=new ArrayList<Piece>();
        var depot=ContentRegistry.SHUTTLE_DOCK.get().defaultBlockState();
        var end=source.lowOutlet().west();var arrival=receiver.inlet().east();
        dead=source.courses().below16(source.lowOutlet().getY()*16+8);
        body(scene,source,0);
        body(scene,receiver,1);
        scene.add(new Piece(end,depot.setValue(ShuttleDockBlock.FACING,Direction.WEST),-1));
        scene.add(new Piece(arrival,depot.setValue(ShuttleDockBlock.FACING,Direction.EAST),-1));
        var rail=Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE,RailShape.EAST_WEST);
        for(int x=arrival.getX()+1;x<end.getX();x++){
            var p=new BlockPos(x,0,end.getZ());
            scene.add(new Piece(p,rail,-1));
            scene.add(new Piece(p.below(),ContentRegistry.MILL_FLOOR.get().defaultBlockState(),-1));
        }
        parts=List.copyOf(scene);
    }

    private static void body(List<Piece> out,VesselLayouts.Example body,int plant){
        body.cells().forEach((p,s)->{
            var s1=s.setValue(VoxelPlantBlock.FORMED,true);
            boolean exposed=false;
            for(var face:Direction.values()){
                boolean joined=body.cells().containsKey(p.relative(face));
                s1=s1.setValue(switch(face){case DOWN->BlockStateProperties.DOWN;case UP->BlockStateProperties.UP;
                    case NORTH->BlockStateProperties.NORTH;case SOUTH->BlockStateProperties.SOUTH;
                    case WEST->BlockStateProperties.WEST;case EAST->BlockStateProperties.EAST;},joined);
                exposed|=!joined;
            }
            if(exposed)out.add(new Piece(p,s1,plant));
        });
    }
    ResearchScene.Layout layout(){return new ResearchScene.Layout(-21,32,14,4.1f,4,.14f);}
    BenchStand stand(){return new BenchStand(14,4,-2.5);}
    private static float glide(float t){return t*t*(3-2*t);}

    void draw(BenchRenderer.Canvas c,float ticks){
        float t=WorkshopMotion.reduced()?99:ticks%220;
        int volume, delivered, shipped;
        double x;
        if(t<80){volume=2000*((int)t/10);x=-2;delivered=0;shipped=volume;}
        else if(t<110){volume=CAPACITY;x=-2-5*glide((t-80)/30);delivered=0;shipped=CAPACITY;}
        else if(t<190){delivered=2000*((int)(t-110)/10);volume=CAPACITY-delivered;x=-7;shipped=CAPACITY;}
        else {volume=0;delivered=CAPACITY;shipped=CAPACITY;x=-7+5*glide((t-190)/30);}
        for(var piece:parts){
            var p=piece.p();var block=piece.s();
            if(block.getBlock() instanceof WaterworksBlock.Glass){
                var courses=piece.plant()==0?source.courses():receiver.courses();
                int storage=piece.plant()==0?dead+CAPACITY-shipped:delivered;
                block=block.setValue(WaterworksBlock.Glass.LEVEL,Math.ceilDiv(courses.wet16(p.getY(),storage),4));
            }
            c.block(block,CENTER_X-p.getX(),p.getY()-CENTER_Y,CENTER_Z-p.getZ(),1);
        }
        // Water-level shape identical to the native train renderer. Rotate
        // the longitudinal shell to actually sit along the sample's X rails.
        var pose=c.pose();
        pose.pushPose();
        pose.translate((float)(CENTER_X-x),-.74f,(float)(CENTER_Z-1));
        pose.rotateDegrees(com.mojang.math.Axis.YP,90);
        c.block(tank.setValue(RailTankCart.Hull.BAND,Math.ceilDiv(volume,4000)),0,0,0,.74);
        pose.popPose();
    }
}
