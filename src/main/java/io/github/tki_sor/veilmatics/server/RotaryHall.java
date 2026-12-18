package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/// A short single return and a long, offset twin-return machine; these are
/// examples, never patterns used to determine formation.
public final class RotaryHall {
    public record Gallery(Map<BlockPos,BlockState> raw,Map<BlockPos,BlockState> skin,RotaryField.Plan plant){}
    private static void axial(Map<BlockPos,BlockState> m,BlockPos p,Block b,Direction.Axis a){m.put(p,b.defaultBlockState().setValue(BlockStateProperties.AXIS,a));}
    private static void face(Map<BlockPos,BlockState> m,BlockPos p,Block b,Direction d){m.put(p,b.defaultBlockState().setValue(RotaryParts.Face.FACE,d));}
    private static void circuit(Map<BlockPos,BlockState> m,BlockPos h,Direction pole,Direction around,int radius){
        for(int side:new int[]{-1,1}){for(int i=1;i<radius;i++)m.put(h.relative(pole,side*i),ARMATURE_CHEEK.get().defaultBlockState());
            var p=h.relative(pole,side*radius);face(m,p,FIELD_POLE.get(),side>0?pole.getOpposite():pole);
            for(int r=1;r<=radius;r++)m.put(p.relative(around,r),RETURN_YOKE.get().defaultBlockState());}
        var back=h.relative(around,radius);for(int j=1-radius;j<radius;j++)m.put(back.relative(pole,j),RETURN_YOKE.get().defaultBlockState());
        axial(m,back,WOUND_YOKE.get(),pole.getAxis());
    }
    public static Gallery show(boolean large){return show(large,false);}
    public static Gallery show(boolean large,boolean coupled){
        var m=new LinkedHashMap<BlockPos,BlockState>();var c=BlockPos.ZERO;face(m,c,DYNAMO_BEARING.get(),WEST);
        int end=large?4:2;for(int i=1;i<end;i++)axial(m,c.east(i),ARMATURE_STACK.get(),Axis.X);face(m,c.east(end),coupled?THROUGH_BEARING.get():DYNAMO_TAIL_BEARING.get(),EAST);
        circuit(m,c.east(),UP,SOUTH,large?2:1);if(large)circuit(m,c.east(3),SOUTH,DOWN,2);face(m,c.north(),DYNAMO_BRUSH.get(),NORTH);
        var b=VoxelPlant.preview(c,m.get(c),p->m.getOrDefault(p,Blocks.AIR.defaultBlockState()));var plant=RotaryField.read(b);
        if(!b.formed()||plant==null||plant.strength()!=(large?4:1))throw new IllegalStateException("Incomplete armature gallery");
        var skin=new LinkedHashMap<BlockPos,BlockState>();for(var p:b.parts().values())skin.put(p.pos(),VoxelPlant.projected(b,p,m.get(p.pos())));
        return new Gallery(Map.copyOf(m),Map.copyOf(skin),plant);
    }
    /// A real player-buildable powered contact interrupts only the near return.
    public static Gallery switched(){
        var raw=new LinkedHashMap<>(show(true).raw());var p=new BlockPos(1,1,2);
        raw.put(p,FIELD_CONTACTOR.get().defaultBlockState().setValue(RotaryParts.Axial.AXIS,Axis.Y).setValue(RotaryParts.Contactor.OPEN,true));
        var core=BlockPos.ZERO;var s=VoxelPlant.preview(core,raw.get(core),q->raw.getOrDefault(q,Blocks.AIR.defaultBlockState()));
        var plan=RotaryField.read(s);if(!s.formed()||plan==null||plan.strength()!=2)throw new IllegalStateException("Disconnected field example");
        var skin=new LinkedHashMap<BlockPos,BlockState>();for(var k:s.parts().values())skin.put(k.pos(),VoxelPlant.projected(s,k,raw.get(k.pos())));
        return new Gallery(Map.copyOf(raw),Map.copyOf(skin),plan);
    }
    private RotaryHall(){}
}
