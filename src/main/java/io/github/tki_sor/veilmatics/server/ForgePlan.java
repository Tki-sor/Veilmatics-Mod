package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.block.state.BlockState;

/// Two viable drawings; neither is a formation pattern. The physical solver
/// also accepts off-center spans, layouts rotated by the player and odd-shaped weights.
public final class ForgePlan{
    public record View(Map<BlockPos,BlockState> skin, ForgeFrame.Frame frame){}
    public static Map<BlockPos,BlockState> sample(boolean broad){
        int lift=broad?2:1,r=broad?2:1;var m=new LinkedHashMap<BlockPos,BlockState>();var c=BlockPos.ZERO.above(lift+2);
        m.put(BlockPos.ZERO,SWAGE_ANVIL.get().defaultBlockState().setValue(ForgeParts.Face.FACING,SOUTH));
        m.put(BlockPos.ZERO.north(),FORGE_HEARTH.get().defaultBlockState().setValue(ForgeParts.Face.FACING,NORTH));
        for(int sign:new int[]{-1,1}){
            for(int y=0;y<=c.getY();y++)m.put(new BlockPos(sign*r,y,0),FORGE_UPRIGHT.get().defaultBlockState());
            for(int x=1;x<r;x++){
                m.put(new BlockPos(sign*x,c.getY(),0),FORGE_CROSSBEAM.get().defaultBlockState());
                m.put(new BlockPos(sign*x,0,0),RING_FULLER.get().defaultBlockState().setValue(ForgeParts.Face.FACING,sign<0?EAST:WEST));
            }
        }
        if(broad){
            // A player can walk through the open side: the entire eastern
            // portal forks back onto two offset piers rather than filling a 5³ shell.
            for(int y=0;y<=c.getY();y++)m.remove(new BlockPos(r,y,0));
            for(int z=-2;z<=2;z++){
                if(Math.abs(z)==2){for(int y=0;y<=c.getY();y++)m.put(new BlockPos(r,y,z),FORGE_UPRIGHT.get().defaultBlockState());}
                else{m.put(new BlockPos(r,c.getY(),z),FORGE_CROSSBEAM.get().defaultBlockState());m.put(new BlockPos(r,0,z),FORGE_CROSSBEAM.get().defaultBlockState());}
            }
        }
        m.put(c,FORGE_HOIST.get().defaultBlockState().setValue(ForgeParts.Face.FACING,NORTH));
        for(int x=1-r;x<r;x++)m.put(c.offset(x,-1,0),HAMMER_TUP.get().defaultBlockState());
        return Collections.unmodifiableMap(m);
    }
    public static View exhibit(boolean broad){
        var raw=sample(broad);var skin=new LinkedHashMap<BlockPos,BlockState>();var parts=new LinkedHashMap<BlockPos,VoxelPlant.Part>();
        raw.forEach((p,s)->{int bits=0;for(var d:Direction.values())if(VoxelPlantBlock.structuralJoint(s,d,raw.get(p.relative(d))))bits|=1<<d.get3DDataValue();
            var a=(VoxelPlantBlock)s.getBlock();skin.put(p,a.formSurface(VoxelPlantBlock.shell(s,true,bits),p,raw::get));parts.put(p,new VoxelPlant.Part(p,s,a.role(),~bits&63));});
        int size=broad?2:1;var top=BlockPos.ZERO.above(size+2);var bounds=new VoxelPlant.Bounds(new BlockPos(-size,0,broad?-2:-1),new BlockPos(size,top.getY(),broad?2:0));
        var f=ForgeFrame.read(new VoxelPlant.Snapshot(VoxelPlant.Phase.FORMED,top,"drop_forging",Map.copyOf(parts),bounds,Set.of()));
        if(f==null)throw new IllegalStateException("Unworkable forge drawing");return new View(Map.copyOf(skin),f);
    }
    public record Roped(View view,int[] ropes,int[] crown,int falls,int pull){}
    public static Roped rigged(){return rigged(2);}
    public static Roped rigged(int returns){
        if(returns<0||returns>2)throw new IllegalArgumentException("Unknown example");
        var m=new LinkedHashMap<>(sample(true));var head=BlockPos.ZERO.above(4);var roof=head.above();
        m.put(roof.east(2),FORGE_ROPE_DRUM.get().defaultBlockState().setValue(ForgeParts.Face.FACING,EAST));
        var sheave=FORGE_RUNNING_BLOCK.get().defaultBlockState().setValue(ForgeParts.Face.FACING,SOUTH);
        if(returns>=1)m.put(roof,sheave);if(returns==2)m.put(roof.west(),sheave);
        var v=VoxelPlant.preview(head,m.get(head),p->m.getOrDefault(p,net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()));
        var frame=ForgeFrame.read(v);var rig=frame==null?null:ForgeRigging.plan(v,frame);
        if(!v.formed()||rig==null||rig.drum()==null||rig.blocks().size()!=returns)throw new IllegalStateException("Incomplete tackle drawing");
        var skin=new LinkedHashMap<BlockPos,BlockState>();for(var a:v.parts().values())skin.put(a.pos(),VoxelPlant.projected(v,a,m.get(a.pos())));
        return new Roped(new View(Map.copyOf(skin),frame),rig.pose(head),rig.crown(),rig.ratio(),rig.teeth());
    }
    private ForgePlan(){}
}
