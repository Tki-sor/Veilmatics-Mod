package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.simulation.SteamCourse;
import java.util.function.UnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;

/// No ticking segments, stored fluid or shared capacity with the glass line.
/// A shut valve leaves its sleeves bolted down and only breaks the steam route.
public final class SteamDuctBlock extends PipeBlock implements PowerProbeItem.LocalReadout {
    public static final BooleanProperty CLOSED = BooleanProperty.create("closed");
    static final Direction[] SIDES = Direction.values();
    private static final String MESSAGE = "status.veilmatics.steam_duct.";

    public SteamDuctBlock(BlockBehaviour.Properties properties) {
        super(6f, properties);
        var base = defaultBlockState().setValue(CLOSED,false);
        for (var face : SIDES) base = base.setValue(PROPERTY_BY_DIRECTION.get(face),false);
        registerDefaultState(base);
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<net.minecraft.world.level.block.Block, BlockState> builder) {
        builder.add(NORTH, EAST, SOUTH, WEST, UP, DOWN, CLOSED);
    }

    static boolean socket(Level world, BlockPos pos, BlockState state, Direction face) {
        if (Conduits.is(state)) return LoomLinks.entry(Conduits.at(world, pos), LoomPart.Kind.STEAM, face) > 0;
        if (state.getBlock() instanceof SteamDuctBlock) return true;
        if (state.getBlock() instanceof GeothermalWell.Valve) return state.getValue(VoxelPlantBlock.FORMED) && state.getValue(GeothermalWell.OUT)==face && !VoxelPlantBlock.joined(state,face);
        if (state.getBlock() instanceof CoastalStillBlock.Core) return state.getValue(VoxelPlantBlock.FORMED) && !VoxelPlantBlock.joined(state,face);
        if (SteamTrainBlock.steamSocket(state,face)) return true;
        if (state.getBlock() instanceof EngineHouseBlock.Fitting f && f.job==EngineHouseBlock.Fitting.Job.ADMISSION) return state.getValue(EngineHouseBlock.Fitting.FACE)==face;
        if (state.getBlock() instanceof SteamReservoirBlock.Port)
            return state.getValue(SteamReservoirBlock.Port.FACING)==face;
        if (state.getBlock() instanceof SteamGeneratorBlock)
            return MachinePorts.resolved(world,pos,Role.POWER_OUT,state.getValue(SteamGeneratorBlock.FACING)) == face;
        if (state.getBlock() instanceof ImpulseTurbineBlock || state.getBlock() instanceof SteamDrumBlock
                || state.getBlock() instanceof SteamEngineBlock)
            return MachinePorts.resolved(world,pos,Role.HEAT_IN,state.getValue(ImpulseTurbineBlock.FACING).getOpposite()) == face;
        return false;
    }

    public static boolean fits(BlockState state, Direction face) {
        return state.getBlock() instanceof SteamDuctBlock && !state.getValue(CLOSED)
                && state.getValue(PROPERTY_BY_DIRECTION.get(face));
    }

    static void renew(ServerLevel world, BlockPos pos, BlockState machine) {
        if (!(machine.getBlock() instanceof SteamGeneratorBlock || machine.getBlock() instanceof ImpulseTurbineBlock
                || machine.getBlock() instanceof SteamDrumBlock || machine.getBlock() instanceof SteamEngineBlock || machine.getBlock() instanceof CoastalStillBlock.Core || machine.getBlock() instanceof GeothermalWell.Valve || machine.getBlock() instanceof SteamTrainBlock.Port)) return;
        if (machine.getBlock() instanceof SteamEngineBlock)
            world.sendBlockUpdated(pos, machine, machine, UPDATE_CLIENTS);
        for (var face : SIDES) {
            var adjacent = pos.relative(face);
            var part = PowerCableBlock.loaded(world,adjacent);
            if (part==null || !(part.getBlock() instanceof SteamDuctBlock)) continue;
            var adjusted = part.setValue(PROPERTY_BY_DIRECTION.get(face.getOpposite()), socket(world,pos,machine,face));
            if (part!=adjusted) world.setBlock(adjacent,adjusted,UPDATE_CLIENTS);
        }
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var world = context.getLevel();
        var state = defaultBlockState();
        for (var side : SIDES) {
            var next = context.getClickedPos().relative(side);
            var neighbor = PowerCableBlock.loaded(world,next);
            if (neighbor!=null && socket(world,next,neighbor,side.getOpposite()))
                state = state.setValue(PROPERTY_BY_DIRECTION.get(side),true);
        }
        return state;
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
                                               Direction face, BlockPos other, BlockState neighbor, RandomSource random) {
        if (!(level instanceof Level world)) return state;
        return state.setValue(PROPERTY_BY_DIRECTION.get(face), socket(world,other,neighbor,face.getOpposite()));
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return transform(state, rotation::rotate);
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return transform(state, mirror::mirror);
    }

    private static BlockState transform(BlockState state, UnaryOperator<Direction> move) {
        var next = state;
        for (var face : SIDES) next = next.setValue(PROPERTY_BY_DIRECTION.get(move.apply(face)),
                state.getValue(PROPERTY_BY_DIRECTION.get(face)));
        return next;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer actor)) return InteractionResult.SUCCESS;
        if (!MachinePorts.permitted(actor,server,pos)) return InteractionResult.FAIL;
        if (player.isSecondaryUseActive()) {
            if (!player.mayBuild() || !server.mayInteract(actor,pos)) return InteractionResult.FAIL;
            var next = state.cycle(CLOSED);
            if (!server.setBlock(pos,next,UPDATE_CLIENTS)) return InteractionResult.FAIL;
            actor.sendOverlayMessage(Component.translatable(MESSAGE+(next.getValue(CLOSED) ? "closed" : "opened")));
        } else actor.sendOverlayMessage(readStatus(server,pos,state));
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.getValue(CLOSED)) return Component.translatable(MESSAGE+"closed");
        var scan = SteamMain.inspect(level,pos);
        if (scan.sources()==0) return Component.translatable(MESSAGE+"dry",SteamCourse.REACH);
        return Component.translatable(MESSAGE+"line",scan.sources(),scan.ready(),scan.uses());
    }
}
