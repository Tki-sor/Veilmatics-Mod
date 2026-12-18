package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// Castings connect locally. They own no fluid, inventory, ticker, or saved
/// graph: the assembled silhouette and the pressure survey use the same joints.
public final class ReturnCasingBlock extends Block implements PowerProbeItem.LocalReadout {
    private static final Direction[] SIDES = Direction.values();
    private static final VoxelShape[] SHAPES = shapes();
    private static final java.util.Map<Direction,VoxelShape> FLUE_NECKS = Shapes.rotateAll(
            box(4.48,4.48,0,11.52,11.52,2.74));
    private static final java.util.Map<Direction,VoxelShape> COVERS = Shapes.rotateAll(
            box(4.55,4.55,1.08,11.45,11.45,2.5));
    private static final String CAP = "status.veilmatics.return_casing.";

    public ReturnCasingBlock(BlockBehaviour.Properties properties) {
        super(properties);
        var open = defaultBlockState();
        for (var face : SIDES) open = open.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(face),true);
        registerDefaultState(open);
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        for (var face : SIDES) builder.add(PipeBlock.PROPERTY_BY_DIRECTION.get(face));
    }

    @Override protected BlockState rotate(BlockState state, Rotation turn) {
        return ModuleRule.orient(state,turn::rotate);
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return ModuleRule.orient(state,mirror::mirror);
    }

    public static boolean open(BlockState state, Direction side) {
        return !(state.getBlock() instanceof ReturnCasingBlock)
                || state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side));
    }

    static boolean compatible(BlockState other, Direction side) {
        return ExhaustBank.body(other) || other.getBlock() instanceof ImpulseTurbineBlock || ExhaustBank.trainPort(other)&&other.getValue(SteamTrainBlock.Port.FACE)==side.getOpposite()
                || FinBankBlock.seated(other,side.getOpposite())
                || side == Direction.UP && other.getBlock() instanceof DraftStackBlock
                || other.getBlock() instanceof DraughtDuctBlock
                        && other.getValue(DraughtDuctBlock.IN) == side.getOpposite();
    }

    public static boolean fits(BlockState state, BlockState other, Direction side) {
        return open(state,side) && open(other,side.getOpposite()) && compatible(other,side);
    }

    static int external(ServerLevel level, BlockPos pos, BlockState state,
                        java.util.function.Predicate<BlockPos> included) {
        int result = 0;
        for (var face : SIDES) {
            if (!open(state,face)) continue;
            var at = pos.relative(face);
            if (included.test(at) || level.isOutsideBuildHeight(at)) continue;
            var neighbor = PowerCableBlock.loaded(level,at);
            if (neighbor == null || fits(state,neighbor,face)) result |= 1 << face.ordinal();
        }
        return result;
    }

    private static VoxelShape[] shapes() {
        var sleeve = Shapes.rotateAll(box(3,3,0,13,13,3));
        var shapes = new VoxelShape[64];
        shapes[0] = box(2.5,2.5,2.5,13.5,13.5,13.5);
        for (int mask = 1; mask < 64; mask++) {
            var side = SIDES[Integer.numberOfTrailingZeros(mask)];
            shapes[mask] = Shapes.or(shapes[mask & (mask - 1)], sleeve.get(side));
        }
        return shapes;
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        var cursor = new BlockPos.MutableBlockPos();
        int mask = 0, caps = 0, necks = 0;
        for (var side : SIDES) {
            int bit = 1 << side.ordinal();
            if (!open(state,side)) {
                caps |= bit;
                continue;
            }
            var other = level.getBlockState(cursor.setWithOffset(pos,side));
            if (!fits(state,other,side)) continue;
            if (other.getBlock() instanceof DraughtDuctBlock) necks |= bit;
            else mask |= bit;
        }
        var shape = SHAPES[mask];
        for (int flags = caps; flags != 0; flags &= flags-1)
            shape = Shapes.or(shape,COVERS.get(SIDES[Integer.numberOfTrailingZeros(flags)]));
        for (int flags = necks; flags != 0; flags &= flags-1)
            shape = Shapes.or(shape,FLUE_NECKS.get(SIDES[Integer.numberOfTrailingZeros(flags)]));
        return shape;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return ExhaustBank.inspect(level, pos).reading(level);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (level instanceof ServerLevel server && player instanceof ServerPlayer actor) {
            if (actor.isSecondaryUseActive()) {
                if (!actor.mayBuild() || !ModuleDrawing.accessible(actor,pos)
                        || !actor.isWithinBlockInteractionRange(pos,0)) return InteractionResult.PASS;
                var face = hit.getDirection();
                boolean open = !open(state,face);
                if (server.setBlock(pos,state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(face),open),UPDATE_ALL)) {
                    server.playSound(null,pos,net.minecraft.sounds.SoundEvents.IRON_TRAPDOOR_CLOSE,
                            net.minecraft.sounds.SoundSource.BLOCKS,.52f,open ? 1.25f : .88f);
                    actor.sendOverlayMessage(Component.translatable(CAP+(open ? "opened" : "closed"),
                            Component.translatable("machine_ports.veilmatics.world."+face.getSerializedName())));
                }
            } else {
                actor.sendOverlayMessage(readStatus(server, pos, state));
            }
        }
        return InteractionResult.SUCCESS;
    }
}
