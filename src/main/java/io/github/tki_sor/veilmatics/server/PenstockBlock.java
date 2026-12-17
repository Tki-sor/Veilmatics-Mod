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
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/// A vertical, sealed downcomer. Not a pipe capability, tank or pump. Ordinary
/// pipes cannot push water up the shaft, tap it from the side or join the two
/// independent lines of a weir. Only the two gravity appliances can draw.
public final class PenstockBlock extends PipeBlock implements PowerProbeItem.LocalReadout {
    public static final int LIMIT = io.github.tki_sor.veilmatics.simulation.HeadDrop.MAX_PENSTOCK;

    static final int LATERAL = 8;

    public static final BooleanProperty SHUT = BooleanProperty.create("shut");
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    private static final VoxelShape[] OUTLINES = outlines();

    /// Even a capped stack has two reachable ends. The bare pipe superclass
    /// only extends its central shape towards connected neighbours.
    private static VoxelShape[] outlines() {
        var outlines=new VoxelShape[16];
        for(int i=0;i<16;i++) {
            var body=box(4.6,0,4.6,11.4,16,11.4);
            if ((i&1)!=0) body=Shapes.or(body,box(4.45,4.45,0,11.55,11.55,5));
            if ((i&2)!=0) body=Shapes.or(body,box(11,4.45,4.45,16,11.55,11.55));
            if ((i&4)!=0) body=Shapes.or(body,box(4.45,4.45,11,11.55,11.55,16));
            if ((i&8)!=0) body=Shapes.or(body,box(0,4.45,4.45,5,11.55,11.55));
            outlines[i]=body;
        }
        return outlines;
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return OUTLINES[(state.getValue(NORTH)?1:0) | (state.getValue(EAST)?2:0)
                | (state.getValue(SOUTH)?4:0) | (state.getValue(WEST)?8:0)];
    }

    public static boolean closed(BlockState state) {
        return state.getValue(SHUT) || state.getValue(POWERED);
    }

    public PenstockBlock(Properties properties) {
        super(6f,properties.noOcclusion());
        var bare = defaultBlockState().setValue(SHUT,false).setValue(POWERED,false);
        for (var side : FluidPipeBlock.SIDES) bare = bare.setValue(PROPERTY_BY_DIRECTION.get(side),false);
        registerDefaultState(bare);
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(DOWN,UP,NORTH,SOUTH,WEST,EAST,SHUT,POWERED);
    }

    public static int bore(BlockState state) {
        if (closed(state)) return 0;
        int mask=0;
        for (var side : FluidPipeBlock.SIDES)
            if (state.getValue(PROPERTY_BY_DIRECTION.get(side))) mask |= 1 << side.ordinal();
        return mask;
    }

    static boolean joins(Level level, BlockPos neighbour, BlockState state, Direction side) {
        if (state.getBlock() instanceof PenstockBlock) return side.getAxis().isVertical();
        if (Conduits.is(state)) return side.getAxis().isHorizontal()
                && LoomLinks.entry(Conduits.at(level,neighbour),LoomPart.Kind.WATER,side.getOpposite()) > 0;
        if (state.getBlock() instanceof DamPlant.Gate) return side.getAxis().isHorizontal() && state.getValue(DamPlant.Gate.FACING)==side.getOpposite();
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
        return state.setValue(POWERED,level.hasNeighborSignal(pos));
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return connect(context.getLevel(),context.getClickedPos(),defaultBlockState());
    }

    /// GameTest, structure placement and commands do not run getStateForPlacement.
    /// One local fixup after installation; an idle column never schedules work.
    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (!old.is(this) && level instanceof ServerLevel server) server.scheduleTick(pos,this,1);
    }

    @Override protected boolean shouldRedstoneWireConnectTo(BlockState state, BlockGetter level, BlockPos pos,
                                                            @Nullable Direction toward) {
        return toward != null;
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block changed,
                                              @Nullable Orientation orientation, boolean moved) {
        if (level instanceof ServerLevel server && server.hasNeighborSignal(pos)!=state.getValue(POWERED))
            server.scheduleTick(pos,this,1);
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
        int inlet=data&7;
        int ports=(type&63) | (inlet<6 ? 1 << inlet : 0);
        return ports!=0 && (bore(state)&ports)==ports && GlassPulse.handle(level,pos,type,data);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server) {
            if (actor.isSecondaryUseActive()) {
                if (!MachinePorts.permitted(actor,server,pos)) return InteractionResult.FAIL;
                server.setBlock(pos,state.cycle(SHUT),Block.UPDATE_ALL);
                state = server.getBlockState(pos);
                if (!state.is(this)) return InteractionResult.SUCCESS;
            }
            actor.sendOverlayMessage(readStatus(server,pos,state));
        }
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.getValue(SHUT)) return Component.translatable("status.veilmatics.penstock.locked");
        if (state.getValue(POWERED)) return Component.translatable("status.veilmatics.penstock.pilot");
        var header=FluidLine.gravity(level,pos,Direction.DOWN);
        if (header==null) return Component.translatable("status.veilmatics.penstock.feed",LIMIT);
        if (header.closed()) return Component.translatable("status.veilmatics.penstock.upstream");
        return Component.translatable("status.veilmatics.penstock.draw",header.line().length(),
                EngineeringUnits.volume(header.line().available()));
    }
}
