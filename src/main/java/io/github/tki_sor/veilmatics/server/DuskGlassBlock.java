package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.SolarArc;
import io.github.tki_sor.veilmatics.simulation.ThermalSand;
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
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A thermal attachment, not an electrical battery. The bronze neck points
/// toward its one owner. The short upper rim clears even a first-tier ray.
public final class DuskGlassBlock extends Block implements EntityBlock, PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> SOCKET = BlockStateProperties.HORIZONTAL_FACING;
    private static final String KEY = "status.veilmatics.dusk_glass.";
    private static final VoxelShape FRAME = Shapes.or(box(1,0,1,15,3,15), box(1,3,2,15,13.5,14));

    public DuskGlassBlock(BlockBehaviour.Properties settings) {
        super(settings);
        registerDefaultState(defaultBlockState().setValue(SOCKET, Direction.NORTH));
    }

    @Override public SandReservoir newBlockEntity(BlockPos pos, BlockState state) {
        return new SandReservoir(pos, state);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return FRAME;
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(SOCKET);
    }

    public static BlockState align(Level level, BlockPos pos, BlockState state, Direction facing) {
        Direction side = facing;
        for (int i = 0; i < 4; i++, side = side.getClockWise()) {
            var machine = PowerCableBlock.loaded(level, pos.relative(side));
            if (machine != null && machine.getBlock() instanceof SunwellBlock) return state.setValue(SOCKET, side);
        }
        return state.setValue(SOCKET, facing);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return align(context.getLevel(), context.getClickedPos(), defaultBlockState(), context.getHorizontalDirection());
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(SOCKET, rotation.rotate(state.getValue(SOCKET)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(SOCKET)));
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return level instanceof ServerLevel server && TransportBlockEntity.present(server, pos) instanceof SandReservoir glass
                ? glass.signal() : 0;
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        ComparatorOutput.update(level, pos, this);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (!(player instanceof ServerPlayer viewer) || !(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (!MachinePorts.permitted(viewer, server, pos) || !level.isAreaLoaded(pos, 2)
                || !(level.getBlockEntity(pos) instanceof SandReservoir glass)) return InteractionResult.FAIL;
        if (player.isSecondaryUseActive()) {
            var next = state.setValue(SOCKET, state.getValue(SOCKET).getClockWise());
            level.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
            state = next;
        } else glass.toggle(server);
        viewer.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        if (!(TransportBlockEntity.present(level, pos) instanceof SandReservoir glass)) return Component.translatable(KEY+"unlinked");
        var machine = PowerCableBlock.loaded(level, pos.relative(state.getValue(SOCKET)));
        String step = machine == null || !(machine.getBlock() instanceof SunwellBlock) ? "unlinked"
                : level.isAreaLoaded(pos, 1) && level.hasNeighborSignal(pos) ? "hold"
                : glass.follow() ? "boost" : "dusk";
        return Component.translatable(KEY+"summary", Component.translatable(KEY+step),
                EngineeringUnits.energy(glass.usableJ()),
                EngineeringUnits.duration((double) glass.usableJ() / (SolarArc.J_PER_MB * ThermalSand.RELEASE)));
    }

    static @Nullable SandReservoir at(ServerLevel level, BlockPos base, Direction side) {
        var pos = base.relative(side);
        var state = PowerCableBlock.loaded(level, pos);
        if (state == null || !(state.getBlock() instanceof DuskGlassBlock)
                || state.getValue(SOCKET) != side.getOpposite() || !PowerCableBlock.activePosition(level, pos)
                || !level.isAreaLoaded(pos, 1)) return null;
        return TransportBlockEntity.present(level, pos) instanceof SandReservoir sand && !sand.isRemoved() ? sand : null;
    }
}
