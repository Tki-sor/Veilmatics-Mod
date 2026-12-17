package io.github.tki_sor.veilmatics.client.processscene;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import io.github.tki_sor.veilmatics.client.WorkshopMotion;
import io.github.tki_sor.veilmatics.server.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

/// Geological cutaway for Surveying. The two assemblies stand apart but tap
/// the same bed: it holds water in pores rather than an open underground lake.
public final class WellGalleryExhibit {
    private record Fixture(BlockPos p,BlockState state){}
    private final List<Fixture> fixtures=new ArrayList<>();
    public WellGalleryExhibit(){
        var bed=new LinkedHashMap<BlockPos,BlockState>();
        BlockPos head=new BlockPos(-2,1,0),returnWell=new BlockPos(2,1,1);
        bed.put(head,WELL_HEAD.get().defaultBlockState().setValue(WellGalleryBlock.FACING,Direction.WEST));
        bed.put(head.below(),PLANT_FRAME.get().defaultBlockState());
        var screen=WELL_SCREEN.get().defaultBlockState();
        bed.put(head.below(2),screen);bed.put(head.below(2).east(),screen);
        bed.put(head.below(2).east().south(),screen);
        bed.put(returnWell,WELL_RECHARGE.get().defaultBlockState().setValue(WellGalleryBlock.FACING,Direction.EAST));
        bed.put(returnWell.below(),screen);bed.put(returnWell.below().south(),screen);
        bed.forEach((p,b)->{var s=b.setValue(VoxelPlantBlock.FORMED,true);
            for(var d:Direction.values())s=s.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d),bed.containsKey(p.relative(d)));
            fixtures.add(new Fixture(p,s));
        });
    }
    public void draw(BenchRenderer.Canvas c,float tick){
        for(var f:fixtures)c.block(f.state,-f.p.getX(),f.p.getY(),-f.p.getZ()+.45,1);
        // Keep the foreground cut away so all three buried limbs remain visible.
        // This is a slow explanatory replay, not a second runtime water simulation.
        double fill=WorkshopMotion.reduced()?.5:.5-.5*Math.cos((tick%300)/300*Math.TAU);
        c.solid(m->{
            for(int i=0;i<6;i++){
                double x=i-3.;double y=i==0||i==5?.63:.49;
                m.box(0x343b40,x,-1.70,-.64,x+1,-1.20,.61);
                m.box(0x716c59,x,-1.20,-.64,x+1,.08,-.20);
                m.box(0x615745,x,.08,-.64,x+1,y,-.20);
                m.box(0x697252,x,y,-.64,x+1,y+.09,-.20);
                // The cut bank exposes the shared porous layer and its changing
                // saturation; there is no blue plane in the solid walking surface.
                for(int j=0;j<5;j++)for(int k=0;k<3;k++){
                    double a=x+.04+j*.19+(k%2)*.06, b=-1.14+k*.33+.03*((i+j)%3);
                    int tint=b<(-1.02+fill*.92)?0x4f8181:0x938773;
                    m.box(tint,a,b,-.20,a+.13,b+.1,-.175);
                }
            }
        });
    }
}
