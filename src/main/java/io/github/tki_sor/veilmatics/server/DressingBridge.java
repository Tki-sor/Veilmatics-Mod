package io.github.tki_sor.veilmatics.server;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.shapes.*;
import org.jspecify.annotations.Nullable;

/// An open room, not a solid multiblock box: a pair of metal rails passes
/// above the cutting aisles. Each continuous track has one physical blade.
public final class DressingBridge {
    static final String HEAD="bridge_carriage",RAIL="overhead_runway";
    static final int REACH=VoxelPlant.PART_LIMIT, STEP_J=200;
    public record Span(BlockPos home,Direction along,int low,int high,NavigableMap<Integer,BlockPos> bays){
        BlockPos rail(int index){return home.relative(along,index);}
        boolean contains(int k){return k>=low&&k<=high;}
        boolean pass(ServerLevel l,int from,int target){
            if(!contains(from)||!contains(target))return false;
            var here=PowerCableBlock.loaded(l,rail(from).below());var there=PowerCableBlock.loaded(l,rail(from+Integer.compare(target,from)).below());
            return here!=null&&there!=null&&here.isAir()&&there.isAir();
        }
    }
    static List<Span> discover(VoxelPlant.Snapshot g){
        var out=new ArrayList<Span>();
        for (var head:g.parts().values()){
            if(!head.role().equals(HEAD))continue;
            Direction front=head.state().getValue(DressingMill.FACE),along=front.getClockWise();
            int[] ends={0,0};boolean clash=false;
            for(int j=0;j<2;j++){int sign=j==0?-1:1;
                for(int i=1;i<=REACH+1;i++){var neighbor=g.parts().get(head.pos().relative(along,i*sign));
                    if(neighbor==null)break;
                    if(neighbor.role().equals(HEAD)&&neighbor.state().getValue(DressingMill.FACE).getClockWise().getAxis()==along.getAxis()){clash=true;break;}
                    if(!neighbor.role().equals(RAIL)||neighbor.state().getValue(Runway.AXIS)!=along.getAxis())break;
                    if(i==REACH+1){clash=true;break;}ends[j]=i*sign;
                }
            }
            if(clash||ends[0]==ends[1])continue;var beds=new TreeMap<Integer,BlockPos>();
            for(int i=ends[0];i<=ends[1];i++){var at=head.pos().relative(along,i);
                var bed=g.parts().get(at.below(2));
                if(bed!=null&&bed.role().equals(DressingMill.TABLE)&&front.getAxis()==bed.state().getValue(DressingMill.FACE).getAxis()
                        &&bed.exposed(front)&&bed.exposed(front.getOpposite())&&!g.parts().containsKey(at.below()))beds.put(i,bed.pos());
            }
            if(!beds.isEmpty())out.add(new Span(head.pos(),along,ends[0],ends[1],Collections.unmodifiableNavigableMap(beds)));
        }
        out.sort(Comparator.comparing(Span::home));return List.copyOf(out);
    }
    public static final class Runway extends VoxelPlantBlock{
        public static final EnumProperty<Direction.Axis> AXIS=BlockStateProperties.HORIZONTAL_AXIS;
        private static final Map<Direction.Axis,VoxelShape> SHAPES=Map.of(Direction.Axis.Z,Shapes.or(box(1.7,7.9,0,4.2,13.7,16),box(11.8,7.9,0,14.3,13.7,16),box(2.8,12.5,5.5,13.2,14.1,10.5)),Direction.Axis.X,Shapes.or(box(0,7.9,1.7,16,13.7,4.2),box(0,7.9,11.8,16,13.7,14.3),box(5.5,12.5,2.8,10.5,14.1,13.2)));
        public Runway(Properties p){super(p,DressingMill.FAMILY,RAIL,false);registerDefaultState(defaultBlockState().setValue(AXIS,Direction.Axis.Z));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(AXIS);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(AXIS,c.getHorizontalDirection().getAxis());}
        @Override protected BlockState rotate(BlockState s,Rotation r){var a=r.rotate(s.getValue(AXIS)==Direction.Axis.X?Direction.EAST:Direction.SOUTH).getAxis();return super.rotate(s,r).setValue(AXIS,a);}
        @Override protected VoxelShape getShape(BlockState s,BlockGetter w,BlockPos p,CollisionContext c){return SHAPES.get(s.getValue(AXIS));}
    }
    public static final class Drive extends DressingMill.Part implements EntityBlock{
        public Drive(Properties p){super(p,HEAD);}
        @Override public SawTrolley newBlockEntity(BlockPos p,BlockState s){return new SawTrolley(p,s);}
        @Override protected VoxelShape getShape(BlockState s,BlockGetter w,BlockPos p,CollisionContext c){return Runway.SHAPES.get(s.getValue(DressingMill.FACE).getClockWise().getAxis());}
        @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
            if(!(l.getBlockEntity(p) instanceof SawTrolley b))return DressingMill.word("bridge_layout");
            var g=VoxelPlant.read(l,p);var owner=g.core()==null?null:l.getBlockEntity(g.core());
            var line=owner instanceof DressingDrive d?d.line(p):null;
            return line==null?DressingMill.word("bridge_layout"):DressingMill.word(line.contains(b.at())?"bridge_span":"bridge_offrail",line.bays().size(),line.high()-line.low()+1,b.at());
        }
    }
    private DressingBridge(){}
}
