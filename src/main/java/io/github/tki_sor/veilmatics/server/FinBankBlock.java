package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.CondensingJacket;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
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
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A straight, sealed thermosiphon. Neither a liquid store nor a fluid network.
/// Each transverse air path must have two clear ends. DRAFT is visual only:
/// the jacket always evaluates the actual blocks, never a stale copied state.
public final class FinBankBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    public static final IntegerProperty DRAFT = IntegerProperty.create("draft", 0, 2);
    private static final Map<Direction, VoxelShape> SHAPES = Shapes.rotateAll(Shapes.or(
            box(2, 2, 1.5, 14, 14, 14.5), box(3, 4, 0, 13, 12, 16)));
    private static final Direction[] AXES = { Direction.EAST, Direction.UP, Direction.SOUTH };
    private static final String KEY = "status.veilmatics.fin_bank.";

    public FinBankBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.DOWN).setValue(DRAFT, 0));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, DRAFT);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getClickedFace().getOpposite());
    }
    @Override protected BlockState rotate(BlockState state, Rotation turn) {
        return state.setValue(FACING, turn.rotate(state.getValue(FACING)));
    }
    @Override protected BlockState mirror(BlockState state, Mirror turn) {
        return state.setValue(FACING, turn.mirror(state.getValue(FACING)));
    }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    static boolean seated(@Nullable BlockState state, Direction inward) {
        return state != null && state.getBlock() instanceof FinBankBlock && state.getValue(FACING) == inward;
    }

    private static boolean open(ServerLevel level, BlockPos pos) {
        var state = PowerCableBlock.loaded(level, pos);
        return state != null && state.isAir();
    }

    static int ducts(ServerLevel level, BlockPos pos, Direction inward) {
        return ducts(pos, inward, p -> open(level, p));
    }

    static int ducts(BlockPos pos, Direction inward, java.util.function.Predicate<BlockPos> clear) {
        int open = 0;
        for (var d : AXES) {
            if (d.getAxis() != inward.getAxis() && clear.test(pos.relative(d))
                    && clear.test(pos.relative(d.getOpposite()))) open++;
        }
        return open;
    }

    /// Walk away from the jacket. No flood-fill, no edge loading and no
    /// arbitrary elbow: the two copper rods must line up end to end.
    static int draft(ServerLevel level, BlockPos at, Direction outward, BlockState part, boolean hot) {
        int total = 0;
        var inward = outward.getOpposite();
        for (int i = 1; ; i++) {
            int n = ducts(level, at, inward);
            total += n;
            if (part.getValue(DRAFT) != (hot ? n : 0)) queue(level, at, part);
            if (i == CondensingJacket.MAX_FINS) break;
            at = at.relative(outward);
            var next = PowerCableBlock.loaded(level, at);
            if (!seated(next, inward)) break;
            part = next;
        }
        return total;
    }

    private static @Nullable CondensingJacket contact(ServerLevel level, BlockPos at, Direction inward) {
        for (int i = 0; i < CondensingJacket.MAX_FINS; i++) {
            at = at.relative(inward);
            var next = PowerCableBlock.loaded(level, at);
            if (!seated(next, inward)) {
                return next != null && next.getBlock() instanceof SurgeTankBlock ? ProcessBuffer.cooling(level, at) : null;
            }
        }
        return null;
    }

    static void warm(ServerLevel level, BlockPos pos) {
        var part = PowerCableBlock.loaded(level, pos);
        if (part != null && part.getBlock() instanceof FinBankBlock && part.getValue(DRAFT) == 0) queue(level, pos, part);
    }

    private static void queue(ServerLevel level, BlockPos at, BlockState state) {
        if (!level.getBlockTicks().hasScheduledTick(at, state.getBlock()))
            level.scheduleTick(at, state.getBlock(), 1);
    }

    /// Settle yesterday's heat at yesterday's rate, then install the new rate
    /// at this tick. A severed far end must also lose its hot copper stripe.
    private static void changed(ServerLevel level, BlockPos pos, Direction inward) {
        contact(level, pos, inward);
        for (int i = 0; i < CondensingJacket.MAX_FINS; i++) {
            pos = pos.relative(inward.getOpposite());
            var next = PowerCableBlock.loaded(level, pos);
            if (!seated(next, inward)) break;
            if (next.getValue(DRAFT) != 0) queue(level, pos, next);
        }
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState previous, boolean moved) {
        if (level instanceof ServerLevel server && !seated(previous, state.getValue(FACING))) {
            if (previous.is(this)) changed(server, pos, previous.getValue(FACING));
            changed(server, pos, state.getValue(FACING));
            queue(server, pos, state);
        }
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        super.affectNeighborsAfterRemoval(state, level, pos, moved);
        changed(level, pos, state.getValue(FACING));
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block source,
                                             @Nullable Orientation from, boolean moved) {
        if (level instanceof ServerLevel server) {
            Direction inward = state.getValue(FACING);
            if (contact(server, pos, inward) == null && (source instanceof SurgeTankBlock || state.getValue(DRAFT) != 0)) {
                queue(server, pos, state);
                changed(server, pos, inward);
            }
        }
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        Direction inward = state.getValue(FACING);
        var jacket = contact(level, pos, inward);
        int active = jacket != null && jacket.heatJ() > 0 ? ducts(level, pos, inward) : 0;
        if (jacket == null) {
            var bank = ExhaustBank.fromFin(level, pos, inward);
            if (bank == null && BoilerReturn.cooling(level, pos, inward)) {
                active = ducts(level, pos, inward);
                if (active != 0) level.scheduleTick(pos, this, 15);
            } else if (bank != null && bank.hub != null && bank.gainJ() != 0) {
                var drive = ProcessBuffer.get(level, bank.hub, false);
                if (drive != null && drive.mode() == ProcessBuffer.RUNNING) {
                    active = ducts(level, pos, inward);
                    if (active != 0) level.scheduleTick(pos, this, 13);
                }
            }
        }
        if (state.getValue(DRAFT) != active)
            level.setBlock(pos, state.setValue(DRAFT, active), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                          BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server)
            actor.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var inward = state.getValue(FACING);
        var jacket = contact(level, pos, inward);
        if (jacket == null) {
            var bank = ExhaustBank.fromFin(level, pos, inward);
            if (bank != null) return bank.reading(level);
            var boiler = BoilerReturn.status(level, pos, inward);
            if (boiler != null) return boiler;
        }
        if (jacket == null) return Component.translatable(KEY + "detached", CondensingJacket.MAX_FINS);
        int n = ducts(level, pos, inward);
        if (n == 0) return Component.translatable(KEY + "closed");
        return Component.translatable(KEY + "reading", n, EngineeringUnits.power(n * CondensingJacket.DUCT_W),
                EngineeringUnits.power(jacket.rejectionW()), EngineeringUnits.energy(jacket.heatJ()));
    }
}
