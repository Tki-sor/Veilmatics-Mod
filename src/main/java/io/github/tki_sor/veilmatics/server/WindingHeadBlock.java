package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.WireRun;
import io.github.tki_sor.veilmatics.simulation.MillTooling;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A spindle attaches to the face it was fitted on. Even a head
/// sandwiched between two benches can work for just one of them.
public final class WindingHeadBlock extends Block implements net.minecraft.world.level.block.EntityBlock, PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    public static final net.minecraft.world.level.block.state.properties.BooleanProperty SHORT_RAIL =
            net.minecraft.world.level.block.state.properties.BooleanProperty.create("short_rail");
    private static final Direction[] FACES = Direction.values();

    public WindingHeadBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.DOWN).setValue(SHORT_RAIL, false));
    }

    @Override public WindingCharge newBlockEntity(BlockPos pos, BlockState state) { return new WindingCharge(pos,state); }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, SHORT_RAIL);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return (state.getValue(SHORT_RAIL)?MillToolingShapes.SHORT:MillToolingShapes.REEL).get(state.getValue(FACING));
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var face = context.getClickedFace().getOpposite();
        return defaultBlockState().setValue(FACING, face);
    }

    @Override protected BlockState rotate(BlockState state, Rotation turn) {
        return state.setValue(FACING, turn.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    static boolean pointsAt(BlockState state, Direction toward) {
        return state.getBlock() instanceof WindingHeadBlock && state.getValue(FACING) == toward;
    }

    static int sockets(Level level, BlockPos center) {
        int mask = 0;
        for (var side : FACES) {
            var state = PowerCableBlock.loaded(level, center.relative(side));
            if (state != null && state.getBlock() instanceof WindingHeadBlock && state.getValue(FACING) == side.getOpposite())
                mask |= 1 << side.ordinal();
        }
        return mask;
    }

    static int usable(Level level, BlockPos center, int mounted) {
        int mask=mounted;
        for(int bits=mounted;bits!=0;bits&=bits-1){
            Direction side=FACES[Integer.numberOfTrailingZeros(bits)];
            var head=PowerCableBlock.loaded(level,center.relative(side));
            if(head==null || !pointsAt(head,side.getOpposite()) || !MillTooling.canWind(head.getValue(SHORT_RAIL)))
                mask &= ~(1<<side.ordinal());
        }
        return mask;
    }
    static Component shortfall(BlockPos pos){
        return Component.translatable(WireMillBlock.KEY+"short_guide",pos.toShortString(),
                (int)Math.round(MillTooling.missingTravel(true)*16));
    }
    private static @Nullable BlockPos attached(ServerLevel world, BlockPos pos, BlockState state) {
        var target = pos.relative(state.getValue(FACING));
        var base = PowerCableBlock.loaded(world, target);
        return base != null && base.getBlock() instanceof WireMillBlock ? target : null;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
            Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server) {
            var base = attached(server, pos, state);
            if (base != null && MachinePorts.permitted(actor, server, base)) {
                if (actor.isSecondaryUseActive() && actor.getMainHandItem().isEmpty() && actor.getOffhandItem().isEmpty()
                        && actor.mayBuild() && !actor.isSpectator() && server.mayInteract(actor,pos)) {
                    var next=state.cycle(SHORT_RAIL);
                    if (!server.setBlockAndUpdate(pos,next)) return InteractionResult.FAIL;
                    actor.sendOverlayMessage(readStatus(server,pos,next));
                } else MachinePortsMenu.open(actor,base);
            }
            else actor.sendOverlayMessage(readStatus(server, pos, state));
        }
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var base = attached(level, pos, state);
        if (base == null) {
            var roll = PowerCableBlock.loaded(level, pos.relative(state.getValue(FACING)));
            if (roll != null && roll.getBlock() instanceof AnnealingRollBlock)
                return Component.translatable("status.veilmatics.glass_kiln.spindle");
            return Component.translatable(WireMillBlock.KEY + "detached");
        }
        if (!MillTooling.canWind(state.getValue(SHORT_RAIL))) return shortfall(pos);
        var unit = ProcessBuffer.get(level, base, false);
        if(level.getBlockEntity(pos) instanceof WindingCharge spindle){
            if(spindle.loaded()){
                String status=unit==null?"held":switch(unit.mode()){
                    case ProcessBuffer.UNPOWERED -> "no_drive";
                    case ProcessBuffer.JAMMED -> "blocked";
                    case ProcessBuffer.PAUSED -> "stopped";
                    default -> "held";
                };
                return Component.translatable(WireMillBlock.KEY+"spool."+status);
            }
            if(spindle.course(level.getGameTime(),0)>=.5f)
                return Component.translatable(WireMillBlock.KEY+"spool.release");
        }
        int bit = 1 << state.getValue(FACING).getOpposite().ordinal();
        boolean active = unit != null && unit.mode() == ProcessBuffer.RUNNING && (WireRun.active(unit.recipe()) & bit) != 0;
        return Component.translatable(WireMillBlock.KEY + (active ? "turning" : "mounted"));
    }
}
