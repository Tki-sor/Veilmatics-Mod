package io.github.tki_sor.veilmatics.client.processscene;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;

import io.github.tki_sor.veilmatics.client.WorkshopMotion;
import io.github.tki_sor.veilmatics.server.ClayWorks;
import io.github.tki_sor.veilmatics.server.VoxelPlantBlock;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

/// Open sectional view of an actual connected floor: it turns, drops one
/// level and has independent filters. A wire beside the lower filter cuts only its output.
public final class ClayFloorExhibit {
    public static final int BATCH_TICKS=ClayWorks.STAGE.getPossibleValues().getLast()*ClayWorks.STEP;
    private static final BlockPos HEAD=BlockPos.ZERO,HIGH=HEAD.east(),TURN=HIGH.south(),LOW=TURN.below();
    private static final double CX=.4,CY=.6,CZ=.3;
    private record Tile(BlockPos pos,BlockState state){}
    private final List<Tile> built;
    private final boolean mud,cut;
    public ClayFloorExhibit(boolean mud,boolean cut){
        this.mud=mud;this.cut=cut;
        var roles=new LinkedHashMap<BlockPos,BlockState>();
        roles.put(HEAD,face(CLAY_WASHER.get(),EAST));
        for(var p:List.of(HIGH,TURN,LOW))roles.put(p,SETTLING_BED.get().defaultBlockState());
        roles.put(HIGH.below(),face(FILTER_PLATEN.get(),NORTH));
        roles.put(LOW.below(),face(FILTER_PLATEN.get(),SOUTH));
        if(cut)roles.put(LOW.below().west(),face(CLAY_CUTTER.get(),EAST));
        var all=new ArrayList<Tile>();
        roles.forEach((pos,state)->{
            var formed=state.setValue(VoxelPlantBlock.FORMED,true);
            for(var d:Direction.values())
                formed=formed.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d),
                       VoxelPlantBlock.structuralJoint(formed,d,roles.get(pos.relative(d))));
            all.add(new Tile(pos,((VoxelPlantBlock)state.getBlock()).formSurface(formed,pos,roles::get)));
        });
        all.add(new Tile(HEAD.west(),Blocks.BARREL.defaultBlockState()));
        all.add(new Tile(HEAD.south(),SHAFT.get().defaultBlockState().setValue(RotatedPillarBlock.AXIS,Axis.Z)));
        if(!mud)all.add(new Tile(HEAD.north(),SURGE_TANK.get().defaultBlockState()));
        built=List.copyOf(all);
    }
    private static BlockState face(Block b,Direction d){return b.defaultBlockState().setValue(ClayWorks.FACING,d);}
    public BenchStand stand(){return new BenchStand(4.6,5.3,-1.95);}
    public void draw(BenchRenderer.Canvas c,float tick){
        drawPhase(c,Math.floorMod((int)tick,BATCH_TICKS+ClayWorks.STEP)/(float)(BATCH_TICKS+ClayWorks.STEP));
    }
    void drawPhase(BenchRenderer.Canvas c,float t){
        float phase=WorkshopMotion.reduced()?.66f:Math.clamp(t,0,1);
        BlockPos bed=cut?LOW:HIGH;
        for(var p:built){
            var s=p.state;
            if(p.pos.equals(bed)&&phase>=.12f&&phase<.82f)
                s=s.setValue(ClayWorks.STAGE,phase<.36f?1:phase<.59f?2:3).setValue(ClayWorks.RINSED,!mud);
            if(p.pos.equals(HEAD))s=s.setValue(ClayWorks.RUNNING,phase>=.10f&&phase<.20f);
            place(c,p.pos,s,0,0,0,1);
        }
        if(phase<.12f)
            place(c,HEAD,(mud?Blocks.MUD:Blocks.DIRT).defaultBlockState(),.54-phase*3.4,.53,0,.26);
        else if(phase>=.82f){
            BlockPos press=bed.below();double out=.34+(phase-.82f)*2.7;
            if(!cut)place(c,press,Blocks.CLAY.defaultBlockState(),0,.13,out,.30);
            else {
                double x=CX-press.getX(),z=CZ-press.getZ()-out,y=CY+press.getY()+.13;
                c.solid(m->{
                    for(int i=0;i<ClayWorks.PIECES;i++){
                        double col=x+(i%2==0?-.13:.13),row=z-(i/2)*.16;
                        m.box(i%2==0?0xff88959e:0xff788993,col-.068,y-.045,row-.066,col+.068,y+.05,row+.066);
                    }
                });
            }
        }
    }
    private static void place(BenchRenderer.Canvas c,BlockPos p,BlockState s,double dx,double dy,double dz,double size){
        c.block(s,CX-p.getX()+dx,CY+p.getY()+dy,CZ-p.getZ()+dz,size);
    }
}
