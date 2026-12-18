package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.client.processscene.BenchStand;
import io.github.tki_sor.veilmatics.server.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/// Two independent views of a usable irrigation line. The high gate and
/// reel still face their actual source and first bed rather than a GUI camera.
final class ReedTerraceExhibit {
    private record Piece(BlockPos at,BlockState state,int type){}
    private static final int STILL=0,BED=1,REEL=2,SHOE=3;
    private final List<Piece> fixed; private final boolean high,roof;
    ReedTerraceExhibit(boolean secondLevel,boolean autoPlant){
        this(secondLevel,autoPlant,false);
    }
    ReedTerraceExhibit(boolean secondLevel,boolean autoPlant,boolean roof){
        high=secondLevel;this.roof=roof;
        var raw=new LinkedHashMap<BlockPos,BlockState>();var out=new ArrayList<Piece>();
        row(raw,out,BlockPos.ZERO,3,false,autoPlant);
        if(high){
            // The upper gate is one block north of the lower gate, above
            // its own frame. Bare gaps under a bed edge are spillways.
            var upper=BlockPos.ZERO.north().above();
            raw.put(upper.below(),PLANT_FRAME.get().defaultBlockState());
            row(raw,out,upper,2,true,false);
        }
        if(roof){
            var p=BlockPos.ZERO;
            for(int y=1;y<3;y++)raw.put(p.above(y),PLANT_FRAME.get().defaultBlockState());
            var a=p.above(3);raw.put(a,NURSERY_LAMP.get().defaultBlockState().setValue(ReedTerrace.FACING,EAST));
            for(int i=1;i<=3;i++)raw.put(a.east(i),NURSERY_GLAZING.get().defaultBlockState().setValue(ReedTerrace.FACING,EAST));
            raw.put(a.east().south(),NURSERY_GLAZING.get().defaultBlockState().setValue(ReedTerrace.FACING,NORTH));
            raw.put(a.east(4),CONDENSATE_GUTTER.get().defaultBlockState().setValue(ReedTerrace.FACING,SOUTH));
            out.add(new Piece(a.east(4).south(),AQUEDUCT.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,SOUTH).setValue(AqueductBlock.WATER,1),STILL));
            out.add(new Piece(a.east(4).south().below(),AQUEDUCT_PIER.get().defaultBlockState(),STILL));
            out.add(new Piece(a.north(),POWER_CABLE.get().defaultBlockState().setValue(PipeBlock.SOUTH,true).setValue(PipeBlock.NORTH,true),STILL));
            out.add(new Piece(a.north(2),POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,SOUTH).setValue(PowerAccumulatorBlock.CHARGE,1),STILL));
        }
        raw.forEach((at,state)->{
            var skin=state.setValue(VoxelPlantBlock.FORMED,true);
            for(var dir:Direction.values())
                skin=skin.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(dir),raw.containsKey(at.relative(dir)));
            int type=state.is(REED_TERRACE.get())?BED:state.is(CANE_REEL.get())?REEL:state.is(CANE_PLANTER.get())?SHOE:STILL;
            out.add(new Piece(at,skin,type));
        });fixed=List.copyOf(out);
    }
    private static void row(Map<BlockPos,BlockState> parts,List<Piece> fixtures,BlockPos gate,int n,boolean raised,boolean automatic){
        parts.put(gate,(raised?TERRACE_INLET.get():TERRACE_HEADGATE.get()).defaultBlockState().setValue(ReedTerrace.FACING,WEST));
        for(int i=1;i<=n;i++)parts.put(gate.east(i),REED_TERRACE.get().defaultBlockState());
        var reel=gate.east(n+1);parts.put(reel,CANE_REEL.get().defaultBlockState().setValue(ReedTerrace.FACING,WEST));
        if(automatic)parts.put(reel.above(),CANE_PLANTER.get().defaultBlockState().setValue(CanePlanter.MOUTH,UP));
        fixtures.add(new Piece(gate.west(),AQUEDUCT.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,EAST)
                .setValue(PipeBlock.EAST,true).setValue(PipeBlock.WEST,true).setValue(AqueductBlock.WATER,3),STILL));
        if(raised)fixtures.add(new Piece(gate.west().below(),AQUEDUCT_PIER.get().defaultBlockState(),STILL));
        fixtures.add(new Piece(reel.east(),Blocks.BARREL.defaultBlockState(),STILL));
        var shaftDirection=raised?NORTH:SOUTH;
        fixtures.add(new Piece(reel.relative(shaftDirection),SHAFT.get().defaultBlockState().setValue(BlockStateProperties.AXIS,Direction.Axis.Z),STILL));
    }
    ResearchScene.Layout layout(){return new ResearchScene.Layout(151,roof?23:30,7,roof?6:high?4:3,roof?5:high?4:3,.04f);}
    BenchStand stand(){return new BenchStand(7,roof?5:high?4:3,-.5);}
    void draw(BenchRenderer.Canvas c,float ticks){
        float t=WorkshopMotion.reduced()?.68f:Math.floorMod((int)ticks,144)/144f;
        for(var v:fixed){
            var p=v.at();var b=v.state();
            float cut=.76f+p.getX()*.047f;
            if(roof&&(b.is(NURSERY_LAMP.get())||b.is(CONDENSATE_GUTTER.get())))b=b.setValue(NurseryRoof.LIT,t>.22f&&t<.43f);
            if(v.type==BED){
                int growth=t<.17f?1:t<.36f?2:t<.55f?3:t<cut?4:1;
                b=b.setValue(ReedTerrace.GROWTH,growth);
            }else if(v.type==REEL)b=b.setValue(ReedTerrace.CUTTING,t>=.78f&&t<.95f);
            c.block(b,2-p.getX(),p.getY(),-.5-p.getZ(),1);
        }
    }
}
