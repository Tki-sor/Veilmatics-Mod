package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.function.UnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;

/// A vertical, sealed downcomer. Not a pipe capability, tank or pump. Ordinary
/// pipes cannot push water up the shaft, tap it from the side or join the two
/// independent lines of a weir. Only the two gravity appliances can draw.
public final class PenstockBlock extends PipeBlock implements PowerProbeItem.LocalReadout {
    public static final int LIMIT = io.github.tki_sor.veilmatics.simulation.HeadDrop.MAX_PENSTOCK;

    public PenstockBlock(Properties properties) {
        super(6f,properties.noOcclusion());
        var bare = defaultBlockState();
        for (var side : FluidPipeBlock.SIDES) bare = bare.setValue(PROPERTY_BY_DIRECTION.get(side),false);
        registerDefaultState(bare);
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(DOWN,UP,NORTH,SOUTH,WEST,EAST);
    }

    public static int bore(BlockState state) {
        int mask=0;
        for (var side : FluidPipeBlock.SIDES)
            if (state.getValue(PROPERTY_BY_DIRECTION.get(side))) mask |= 1 << side.ordinal();
        return mask;
    }

    private static boolean joins(Level level, BlockPos neighbour, BlockState state, Direction side) {
        if (state.getBlock() instanceof PenstockBlock) return side.getAxis().isVertical();
        if (side == Direction.UP) {
            if (!(state.getBlock() instanceof SurgeTankBlock)) return false;
        } else if (!(state.getBlock() instanceof HeadRunnerBlock || state.getBlock() instanceof WeirBlock)) return false;
        return MachinePorts.resolve(level,neighbour,state).side(Role.WATER)==side.getOpposite();
    }

    static BlockState connect(Level level, BlockPos pos, BlockState state) {
        for (var side : FluidPipeBlock.SIDES) {
            var at=pos.relative(side);
            var near=PowerCableBlock.loaded(level,at);
            state=state.setValue(PROPERTY_BY_DIRECTION.get(side),near!=null && joins(level,at,near,side));
        }
        return state;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return connect(context.getLevel(),context.getClickedPos(),defaultBlockState());
    }

    /// GameTest, structure placement and commands do not run getStateForPlacement.
    /// One local fixup after installation; an idle column never schedules work.
    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (!old.is(this) && level instanceof ServerLevel server) server.scheduleTick(pos,this,1);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        var next=connect(level,pos,state);
        if (next!=state) level.setBlock(pos,next,Block.UPDATE_CLIENTS);
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
            BlockPos pos, Direction side, BlockPos other, BlockState next, RandomSource random) {
        if (!(level instanceof ServerLevel server)) return state;
        return state.setValue(PROPERTY_BY_DIRECTION.get(side),joins(server,other,next,side));
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return turn(state,rotation::rotate);
    }
    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return turn(state,mirror::mirror);
    }
    private static BlockState turn(BlockState state, UnaryOperator<Direction> rotate) {
        var changed=state;
        for (var side : Direction.Plane.HORIZONTAL) changed=changed.setValue(
                PROPERTY_BY_DIRECTION.get(rotate.apply(side)),state.getValue(PROPERTY_BY_DIRECTION.get(side)));
        return changed;
    }

    @Override protected boolean triggerEvent(BlockState state, Level level, BlockPos pos, int type, int data) {
        return GlassPulse.handle(level,pos,type,data);
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var header=FluidLine.gravity(level,pos,Direction.DOWN);
        if (header==null) return Component.translatable("status.veilmatics.penstock.feed",LIMIT);
        return Component.translatable("status.veilmatics.penstock.draw",header.line().length(),
                EngineeringUnits.volume(header.line().available()));
    }
}
