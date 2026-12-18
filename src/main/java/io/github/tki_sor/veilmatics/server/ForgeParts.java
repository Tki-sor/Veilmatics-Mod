package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import org.jspecify.annotations.Nullable;

public class ForgeParts extends VoxelPlantBlock {
    static final String KEY="status.veilmatics.drop_forging.";
    ForgeParts(Properties p,String role,boolean c){super(p,"drop_forging",role,c);}
    public static ForgeParts upright(Properties p){return new ForgeParts(p,"upright",false);}
    public static ForgeParts beam(Properties p){return new ForgeParts(p,"beam",false);}
    public static ForgeParts weight(Properties p){return new ForgeParts(p.noCollision(),"weight",false);}
    /// A column is continuous only when another column actually sits on it.
    /// Unlike a generic cabinet, a nearby charge tray or a drum resting on a
    /// capital does not grow a spurious load-bearing arch. Snapshot projection
    /// is shared with the blueprint and manual; no per-frame world reads.
    @Override public BlockState formSurface(BlockState state,BlockPos pos,java.util.function.Function<BlockPos,@Nullable BlockState> near){
        if (!role().equals("upright") || !state.getValue(FORMED)) return state;
        for (var side:Direction.values()){
            boolean connected=joined(state,side);
            var neighbor=connected?near.apply(pos.relative(side)):null;
            boolean pier=neighbor!=null && neighbor.getBlock() instanceof ForgeParts part &&
                (part.role().equals("upright") || (side.getAxis().isHorizontal() &&
                (part.role().equals("beam") || part.role().equals("hoist"))));
            state=state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side),pier);
        }
        return state;
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){var snap=VoxelPlant.read(l,p);var f=ForgeFrame.read(snap);
        if(!snap.formed()||f==null)return Component.translatable(KEY+"form");var ent=TransportBlockEntity.present(l,f.head());
        return ent instanceof ForgingHammer h?h.display(l,f):Component.translatable(KEY+"form");}
    public static class Face extends ForgeParts{
        public static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
        final String role;
        Face(Properties p,String r,boolean c){super(p,r,c);role=r;registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH));}
        public static Face drum(Properties p){return new Face(p,"rope_drum",false);}
        public static Face sheave(Properties p){return new Face(p,"running_block",false);}
        public static Face hearth(Properties p){return new Face(p,"hearth",false);}
        public static Face anvil(Properties p){return new Face(p,"anvil",false);}
        public static Face fuller(Properties p){return new Face(p,"fuller",false);}
        @Override protected boolean admitsJoint(BlockState s,Direction d){return role.equals("fuller")||s.getValue(FACING)!=d;}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(FACING);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){var d=c.getClickedFace();return defaultBlockState().setValue(FACING,d.getAxis().isHorizontal()?d:c.getHorizontalDirection().getOpposite());}
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));}
    }
    public static final class Hoist extends Face implements EnergyBuffer.Host,PowerInlet{
        public Hoist(Properties p){super(p,"hoist",true);}
        @Override public boolean acceptsPower(BlockState s,Direction d){return d==s.getValue(FACING)&&!joined(s,d);}
        @Override public ForgingHammer newBlockEntity(BlockPos p,BlockState s){return new ForgingHammer(p,s);}
        @Override protected boolean accepts(VoxelPlant.Snapshot s){return ForgeFrame.read(s)!=null;}
        @Override protected @Nullable Component layoutHint(VoxelPlant.Snapshot s){return s.formed()?null:Component.translatable(KEY+"form");}
        @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot s){if(TransportBlockEntity.present(l,p) instanceof ForgingHammer h){h.bind(l,s);
            if(s.formed()&&!l.getBlockTicks().hasScheduledTick(p,this))l.scheduleTick(p,this,2);}}
        @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,net.minecraft.util.RandomSource r){super.tick(s,l,p,r);
            if(TransportBlockEntity.present(l,p) instanceof ForgingHammer h&&s.getValue(FORMED)){h.drive(l);l.scheduleTick(p,this,h.falling()?1:5);}}
    }
}
