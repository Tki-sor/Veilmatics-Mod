package io.github.tki_sor.veilmatics.client.processscene;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import io.github.tki_sor.veilmatics.client.WorkshopMotion;
import io.github.tki_sor.veilmatics.server.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/// A small legal catchment shown as a geological section. The low bench holds
/// four buckets and the upper bench seven; neither width nor height is a recipe.
public final class TerraceExhibit {
    private record Fixture(BlockPos p,BlockState state){}
    private static final int[][] LOWER={{-1,-1},{0,-1},{-1,-2},{0,-2}};
    private static final int[][] UPPER={{-1,-1},{0,-1},{1,-1},{-1,-2},{0,-2},{1,-2},{0,-3}};
    private final List<Fixture> fixtures=new ArrayList<>();
    public TerraceExhibit(){
        var parts=new LinkedHashMap<BlockPos,BlockState>();var c=BlockPos.ZERO;
        parts.put(c,RESERVOIR_GATE.get().defaultBlockState().setValue(DamPlant.Gate.FACING,Direction.SOUTH));
        parts.put(c.above(),DAM_CREST.get().defaultBlockState());
        parts.put(c.west(),DAM_INTAKE.get().defaultBlockState().setValue(DamPlant.Intake.FACING,Direction.WEST));
        parts.put(c.east(),DAM_WALL.get().defaultBlockState());
        // A short freeform face against the hillside, not a freestanding leaking wall.
        parts.put(c.east().above(),DAM_WALL.get().defaultBlockState());parts.put(c.west().above(),DAM_WALL.get().defaultBlockState());
        parts.forEach((p,s)->{
            var mesh=s.setValue(VoxelPlantBlock.FORMED,true);
            for(var d:Direction.values())mesh=mesh.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d),parts.containsKey(p.relative(d)));
            fixtures.add(new Fixture(p,mesh));
        });
        fixtures.add(new Fixture(c.south(),FLUID_PIPE.get().defaultBlockState().setValue(BlockStateProperties.NORTH,true).setValue(BlockStateProperties.SOUTH,true)));
        fixtures.add(new Fixture(c.south(2),SURGE_TANK.get().defaultBlockState()));
    }
    private static boolean includes(int[][] shelf,int x,int z){for(var q:shelf)if(x==q[0]&&z==q[1])return true;return false;}
    public void draw(BenchRenderer.Canvas c,float tick){
        // Hold the two endpoints. The receiving vessel always gains exactly the water
        // lost upstream. The jump between cycles resets the demonstration, not a pump.
        double time=WorkshopMotion.reduced()?.5:Math.floorMod((long)tick,200)/200d;
        double t=Math.clamp((time-.16)/.61,0.,1.), total=10000-7000*t;
        c.solid(m->{
            for(int x=-2;x<=2;x++)for(int z=-4;z<=0;z++){
                double h=z==0&&Math.abs(x)<2?-.52:includes(LOWER,x,z)?-.50:includes(UPPER,x,z)?.50:1.50;
                // Brown-gray till at the cut bank, fine green cap, separate darker bed.
                double a=-x-.5,b=-z-1.50;
                m.box(0x38434a,a,-1.42,b,a+1,-1.01,b+1);
                m.box(0x716853,a,-1.01,b,a+1,h-.09,b+1);
                m.box(h>1?0x657455:0x76715d,a,h-.09,b,a+1,h,b+1);
            }
        });
        for(var f:fixtures){var p=f.p;var s=f.state;
            if(s.getBlock() instanceof DamPlant.Gate)s=s.setValue(DamPlant.Gate.OPENING,t>0&&t<1?2:0);
            c.block(s,-p.getX(),p.getY(),-p.getZ()-1,1);
        }
        var shelf=total>4000?UPPER:LOWER;double height=total>4000?.5+(total-4000)/7000:-.5+total/4000;
        c.glass(m->{
            // Share a single level across the wet contour. Only the upper surface is
            // visible; full translucent boxes would leave dark seams between cells.
            for(var q:shelf){double x=-q[0]-.5,z=-q[1]-1.50;
                m.vertex(0xab43868c,x,height,z);m.vertex(0xab43868c,x,height,z+1);
                m.vertex(0xab43868c,x+1,height,z+1);m.vertex(0xab43868c,x+1,height,z);
            }
            if(t>0&&t<1)m.block(0xba4f9cad,0,-.13,-2,.13,.13,.98);
        });
    }
}
