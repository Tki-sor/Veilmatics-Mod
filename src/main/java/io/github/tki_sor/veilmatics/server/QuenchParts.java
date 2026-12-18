package io.github.tki_sor.veilmatics.server;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import org.jspecify.annotations.Nullable;

public class QuenchParts extends VoxelPlantBlock {
    static final String K="status.veilmatics.quench.";
    QuenchParts(Properties p,String role,boolean core){super(p,"quench",role,core);}
    public static QuenchParts trough(Properties p){return new Trough(p);}
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState st){
        var s=VoxelPlant.read(l,p);return s.formed()&&s.core()!=null&&TransportBlockEntity.present(l,s.core()) instanceof QuenchBath b?b.read(l):Component.translatable(K+"form");
    }
    static final class Trough extends QuenchParts{
        Trough(Properties p){super(p,"quench_trough",false);}
        @Override public BlockState formSurface(BlockState s,BlockPos p,java.util.function.Function<BlockPos,@Nullable BlockState> next){
            if(!s.getValue(FORMED))return s;
            for(var d:QuenchFloor.SIDES){var n=next.apply(p.relative(d));s=s.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d),n!=null&&n.getBlock() instanceof Trough);}
            return s;
        }
    }
    public static QuenchParts rail(Properties p){return new Rail(p);}
    static final class Rail extends QuenchParts{
        Rail(Properties p){super(p,ForgeTongs.RAIL,false);}
        @Override public BlockState formSurface(BlockState s,BlockPos p,java.util.function.Function<BlockPos,@Nullable BlockState> near){
            if(s.getValue(FORMED))for(var d:QuenchFloor.SIDES){
                var n=near.apply(p.relative(d));boolean link=n!=null&&(n.getBlock() instanceof Rail||n.getBlock() instanceof Hook)&&structuralJoint(s,d,n);
                s=s.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d),link);
            }
            return s;
        }
        @Override protected net.minecraft.world.phys.shapes.VoxelShape getShape(BlockState s,net.minecraft.world.level.BlockGetter w,BlockPos p,net.minecraft.world.phys.shapes.CollisionContext c){
            var v=box(5,10,5,11,15,11);if(!s.getValue(FORMED))return net.minecraft.world.phys.shapes.Shapes.or(v,box(0,10,6,16,15,10));
            for(var d:QuenchFloor.SIDES)if(joined(s,d))v=net.minecraft.world.phys.shapes.Shapes.or(v,switch(d){case NORTH->box(6,10,0,10,15,8);case SOUTH->box(6,10,8,10,15,16);case EAST->box(8,10,6,16,15,10);default->box(0,10,6,8,15,10);});
            return v;
        }
    }
    public static class Face extends QuenchParts{
        public static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
        Face(Properties p,String role,boolean core){super(p,role,core);registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH));}
        public static Face drain(Properties p){return new Face(p,"quench_drain",false);}
        public static Face pickup(Properties p){return new Face(p,ForgeTongs.PICK,false);}
        public static Face apron(Properties p){return new Face(p,"quench_apron",false);}
        public static Face manifold(Properties p){return new Face(p,"quench_manifold",false);}
        @Override protected boolean admitsJoint(BlockState s,Direction d){return s.getValue(FACING)!=d;}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(FACING);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){var d=c.getClickedFace();return defaultBlockState().setValue(FACING,d.getAxis().isHorizontal()?d:c.getHorizontalDirection().getOpposite());}
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));}
    }
    public static final class Hook extends Face implements EnergyBuffer.Host,PowerInlet{
        public Hook(Properties p){super(p,"quench_hook",true);}
        @Override public boolean acceptsPower(BlockState s,Direction d){return d!=Direction.DOWN&&d!=s.getValue(FACING)&&!VoxelPlantBlock.joined(s,d);}
        @Override public QuenchBath newBlockEntity(BlockPos p,BlockState s){return new QuenchBath(p,s);}
        @Override protected boolean accepts(VoxelPlant.Snapshot s){return QuenchFloor.read(s)!=null;}
        @Override protected @Nullable Component layoutHint(VoxelPlant.Snapshot s){return s.formed()?null:Component.translatable(K+"form");}
        @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot s){if(TransportBlockEntity.present(l,p) instanceof QuenchBath h){h.bind(l,s);if(s.formed())l.scheduleTick(p,this,3);}}
        @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,net.minecraft.util.RandomSource r){super.tick(s,l,p,r);if(TransportBlockEntity.present(l,p) instanceof QuenchBath h&&s.getValue(FORMED)){h.step(l);l.scheduleTick(p,this,h.active()?5:20);}}
    }
}
