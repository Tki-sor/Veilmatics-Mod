package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.shapes.*;
import org.jspecify.annotations.Nullable;

/// Spring points for a tooling aisle. A signal sends the next spindle up the
/// rack instead of down the main way; a stranded spindle can always trail
/// back through the points. Power, workpieces and tools never move by signal.
public final class SpindleTurnoutBlock extends VoxelPlantBlock implements ProcessBuffer.Host,TraverseTrack {
    public static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty RAISED=BooleanProperty.create("raised");
    private static final VoxelShape NORTH=Shapes.or(box(1,1,1,15,4,15),box(3,4,0,5,8,16),box(11,4,0,13,8,16),
            box(3,8,6,5,16,9),box(11,8,6,13,16,9),box(12,4,9,16,8,13));
    private static final java.util.Map<Direction,VoxelShape> OUTLINES=Shapes.rotateHorizontal(NORTH);
    public SpindleTurnoutBlock(Properties p){super(p,"precision","traverse",false);registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(RAISED,false));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FACING,RAISED);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getHorizontalDirection()).setValue(RAISED,SignalLanes.held(c.getLevel(),c.getClickedPos()));}
    @Override public int tankCapacity(){return 0;}
    @Override public boolean leads(BlockState s,Direction d){return d==Direction.UP||d.getAxis()==s.getValue(FACING).getAxis();}
    // The back port is always open on a trailing move.
    boolean dispatch(BlockState s,Direction d){return d==s.getValue(FACING).getOpposite()||d==(s.getValue(RAISED)?Direction.UP:s.getValue(FACING));}
    @Override protected void onPlace(BlockState s,Level l,BlockPos p,BlockState old,boolean moving){super.onPlace(s,l,p,old,moving);if(l instanceof ServerLevel sl&&!old.is(this))sl.scheduleTick(p,this,1);}
    @Override protected void neighborChanged(BlockState s,Level l,BlockPos p,Block b,@Nullable Orientation from,boolean moving){if(l instanceof ServerLevel sl)sl.scheduleTick(p,this,1);}
    @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource rand){
        boolean up=SignalLanes.held(l,p);if(up==s.getValue(RAISED))return;
        l.setBlock(p,s.setValue(RAISED,up),UPDATE_CLIENTS|UPDATE_KNOWN_SHAPE);
        VoxelPlant.changed(l,p);
    }
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));}
    @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(RAISED,false);}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return OUTLINES.get(s.getValue(FACING));}
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){return FormedBoring.guideStatus(l,p,Component.translatable("status.veilmatics.spindle_turnout."+(s.getValue(RAISED)?"upper":"main")));}
}
