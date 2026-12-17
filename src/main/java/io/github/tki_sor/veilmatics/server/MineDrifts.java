package io.github.tki_sor.veilmatics.server;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.shapes.*;
import net.minecraft.tags.BlockTags;
import org.jspecify.annotations.Nullable;

/// A surveyed shaft can follow its installed underground haulage instead of
/// prospecting the winding house's coordinates. Work is charged for the shortest
/// continuous haul, including bends and changes of level, never for the bounds.
public final class MineDrifts {
    private MineDrifts(){}
    public static final String TRACK="mine_drift", BELL="drawbell";
    public static final int HAUL_J=200;
    private static final Direction[] D=Direction.values();
    public record Face(BlockPos wall,BlockPos bell,int steps){
        int work(){return steps*HAUL_J;}
    }
    static boolean drift(VoxelPlant.Snapshot s,BlockPos pos){
        var p=s.parts().get(pos);return p!=null&&p.role().equals(TRACK);
    }
    /// Called at topology rebuild, not once per machine per tick. The BFS only
    /// follows connected mine tracks under this collar, not frames or adjacent
    /// equipment; a loop cannot enqueue another copy of the same ore face.
    static List<Face> faces(VoxelPlant.Snapshot s,BlockPos collar){
        var start=collar.below();if(!drift(s,start))return List.of();
        var distances=new HashMap<BlockPos,Integer>();var stack=new ArrayDeque<BlockPos>();var result=new ArrayList<Face>();
        distances.put(start,1);stack.add(start);
        while(!stack.isEmpty()){
            var at=stack.remove();int n=distances.get(at);
            for(var d:D){
                var to=at.relative(d);if(to.getY()>=collar.getY())continue;
                var part=s.parts().get(to);if(part==null)continue;
                if(part.role().equals(TRACK)){
                    if(distances.putIfAbsent(to,n+1)==null)stack.add(to);
                }else if(part.role().equals(BELL)&&part.state().getValue(Drawbell.FACE)==d&&part.exposed(d)){
                    result.add(new Face(to.relative(d),to,n+1));
                }
            }
        }
        result.sort(Comparator.comparingInt(Face::steps).thenComparing(Face::bell));return List.copyOf(result);
    }
    static boolean wall(ServerLevel l,BlockPos p,Direction side){
        var b=PowerCableBlock.loaded(l,p);return b!=null&&!b.hasBlockEntity()&&(b.is(BlockTags.ORES)||GeologicSamplerItem.rock(b))
                &&b.isCollisionShapeFullBlock(l,p)&&b.isFaceSturdy(l,p,side);
    }
    public static final class Gallery extends VoxelPlantBlock{
        private static final VoxelShape[] SHAPE=new VoxelShape[64];
        static{
            var stem=Shapes.or(box(3,0,3,13,2,13),box(3,2,3,5,4,13),box(11,2,3,13,4,13));
            for(int mask=0;mask<64;mask++){var shape=stem;
                for(var d:D)if((mask&(1<<d.get3DDataValue()))!=0)shape=Shapes.or(shape,switch(d){
                    case DOWN->box(5,0,5,11,3,11);case UP->Shapes.or(box(4,4,4,6,16,6),box(10,4,10,12,16,12));
                    case NORTH->box(3,0,0,13,4,3);case SOUTH->box(3,0,13,13,4,16);
                    case WEST->box(0,0,3,3,4,13);case EAST->box(13,0,3,16,4,13);
                });SHAPE[mask]=shape;}
        }
        public Gallery(Properties p){super(p,PitWorks.FAMILY,TRACK,false);}
        @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){
            int m=0;for(var d:D)if(joined(s,d))m|=1<<d.get3DDataValue();return SHAPE[m];}
        @Override public BlockState formSurface(BlockState s,BlockPos p,java.util.function.Function<BlockPos,@Nullable BlockState> near){
            if(!s.getValue(FORMED))return s;
            int real=0;for(var d:D){var neighbor=near.apply(p.relative(d));if(neighbor==null)continue;
                var other=neighbor.getBlock();
                if(other instanceof Gallery||(d==Direction.UP&&other instanceof PitWorks.Collar)||
                       (other instanceof Drawbell&&neighbor.getValue(Drawbell.FACE)==d))real|=1<<d.get3DDataValue();}
            return shell(s,true,real);
        }
    }
    public static final class Drawbell extends VoxelPlantBlock{
        public static final EnumProperty<Direction> FACE=BlockStateProperties.HORIZONTAL_FACING;
        private static final Map<Direction,VoxelShape> SHAPE=Shapes.rotateHorizontal(Shapes.or(box(1,0,1,15,3,15),
                box(1,3,1,3,13,14),box(13,3,1,15,13,14),box(3,8,1,13,14,3),box(4,3,7,12,7,16)));
        public Drawbell(Properties p){super(p,PitWorks.FAMILY,BELL,false);registerDefaultState(defaultBlockState().setValue(FACE,Direction.NORTH));}
        @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return SHAPE.get(s.getValue(FACE));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(FACE);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACE,c.getHorizontalDirection());}
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACE,r.rotate(s.getValue(FACE)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACE,m.mirror(s.getValue(FACE)));}
        @Override protected boolean shapeChanged(BlockState a,BlockState b){return a.getValue(FACE)!=b.getValue(FACE);}
        @Override public BlockState formSurface(BlockState s,BlockPos p,java.util.function.Function<BlockPos,@Nullable BlockState> near){
            if(!s.getValue(FORMED))return s;var rear=s.getValue(FACE).getOpposite();var back=near.apply(p.relative(rear));
            return shell(s,true,back!=null&&back.getBlock() instanceof Gallery?1<<rear.get3DDataValue():0);
        }
        @Override protected @Nullable LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACE),Component.translatable("status.veilmatics.drift.face"));}
        @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState b){
            var s=VoxelPlant.read(l,p);if(!s.formed())return s.message();
            var face=b.getValue(FACE);var wall=p.relative(face);
            if(!wall(l,wall,face.getOpposite()))return Component.translatable("status.veilmatics.drift.rock");
            var number=DeepLodeReserves.observe(l,wall);
            if(number==null||number.remaining()==0)return Component.translatable("status.veilmatics.pit.empty");
            int n=PitWorks.haul(l,s,p);if(n<0)return Component.translatable("status.veilmatics.drift.route");
            return Component.translatable("status.veilmatics.drift.balance",PitWorks.ore(number).getDefaultInstance().getHoverName(),number.remaining(),n*HAUL_J);
        }
    }
}
