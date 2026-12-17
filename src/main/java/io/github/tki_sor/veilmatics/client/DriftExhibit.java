package io.github.tki_sor.veilmatics.client;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.server.MineDrifts;
import io.github.tki_sor.veilmatics.server.PitWorks;
import io.github.tki_sor.veilmatics.server.SteamGeneratorBlock;
import io.github.tki_sor.veilmatics.server.VoxelPlantBlock;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

/// The rock face, not the coordinates of the winding engine, determines the ore.
/// Removing the surrounding rock in this cutaway leaves precisely the six joined
/// haulage pieces reaching the copper face used by the same underground rig.
final class DriftExhibit{
    private record Tile(BlockPos cell,BlockState idle,BlockState live){}
    private final List<Tile> parts;
    DriftExhibit(){
        var states=new LinkedHashMap<BlockPos,BlockState>();var foot=BlockPos.ZERO;
        var down=foot.below();var floor=foot.below(2);var crown=foot.above(2);
        for(var r:List.of(down,down.north(),floor.north(),floor.north().east(),floor.east()))
            states.put(r,MINE_GALLERY.get().defaultBlockState());
        states.put(floor.east(2),ORE_DRAWBELL.get().defaultBlockState().setValue(MineDrifts.Drawbell.FACE,Direction.EAST));
        states.put(floor.east(3),Blocks.DEEPSLATE_COPPER_ORE.defaultBlockState());
        states.put(floor.east(3).north(),Blocks.DEEPSLATE.defaultBlockState());
        states.put(foot,SHAFT_COLLAR.get().defaultBlockState());states.put(foot.above(),SKIP_GUIDE.get().defaultBlockState());
        states.put(crown,HEAD_SHEAVE.get().defaultBlockState());
        states.put(crown.north(),ORE_TIPPLER.get().defaultBlockState().setValue(PitWorks.Tippler.FACE,Direction.NORTH));
        states.put(crown.north(2),WORKS_CRATE.get().defaultBlockState());
        for(int i=0;i<2;i++)states.put(foot.north(2).above(i),PIER_COLUMN.get().defaultBlockState());
        var power=foot.west();states.put(power,PIT_WINDER.get().defaultBlockState());
        states.put(power.south(),STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,Direction.NORTH));
        var made=new ArrayList<Tile>();for(var entry:states.entrySet()){
            var pos=entry.getKey();var state=entry.getValue();
            if(state.getBlock() instanceof VoxelPlantBlock plant){state=state.setValue(VoxelPlantBlock.FORMED,true);
                for(var face:Direction.values())state=state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(face),
                        VoxelPlantBlock.structuralJoint(state,face,states.get(pos.relative(face))));
                state=plant.formSurface(state,pos,states::get);
            }
            var live=state.getBlock() instanceof PitWorks.Sheave?state.setValue(PitWorks.Sheave.ROLLING,true):state;
            made.add(new Tile(pos,state,live));
        }parts=List.copyOf(made);
    }
    void draw(BenchRenderer.Canvas c,float tick){
        // A representative cycle only; the level owns all real spending, delivery and tick state.
        boolean lift=!WorkshopMotion.reduced()&&Math.floorMod((int)tick,128)<106;
        for(var part:parts){var p=part.cell();c.block(lift?part.live():part.idle(),1.-p.getX(),p.getY(),-.5-p.getZ(),1);}
    }
}
