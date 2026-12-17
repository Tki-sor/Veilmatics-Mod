package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.ExhaustTurbineBlock;
import io.github.tki_sor.veilmatics.server.CisternValveBlock;
import io.github.tki_sor.veilmatics.server.FloatSwitchBlock;
import io.github.tki_sor.veilmatics.server.RefluxStillBlock;
import io.github.tki_sor.veilmatics.server.WashGalleryBlock;
import io.github.tki_sor.veilmatics.server.ImpulseTurbineBlock;
import io.github.tki_sor.veilmatics.server.FluidPipeBlock;
import io.github.tki_sor.veilmatics.server.PowerCableBlock;
import io.github.tki_sor.veilmatics.server.SteamDuctBlock;
import io.github.tki_sor.veilmatics.server.ReturnCasingBlock;
import java.util.List;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// Fit the actual pipe, cable or float on each recessed face in one neighbour pass at chunk bake.
@SuppressWarnings("deprecation")
final class IntakeShell implements BlockStateModel {
    private static final Direction[] SIDES = Direction.values();
    private static final BlockStateModelPart[] NONE = new BlockStateModelPart[SIDES.length];
    private final BlockStateModel source;
    private final @Nullable BlockStateModelPart[] seats, leads;
    private final int mask, flags;

    /// World-space faces indexed by Direction.ordinal(). A flush face can omit its seat.
    static BlockStateModel wrap(BlockStateModel original, @Nullable BlockStateModelPart[] parts) {
        return wrap(original, parts, NONE);
    }

    static BlockStateModel wrap(BlockStateModel original, @Nullable BlockStateModelPart[] parts,
                                @Nullable BlockStateModelPart[] leads) {
        if (parts.length != SIDES.length || leads.length != SIDES.length)
            throw new IllegalArgumentException("Expected six inlet faces");
        var shell = new IntakeShell(original, parts, leads);
        return shell.mask == 0 ? original : shell;
    }

    private IntakeShell(BlockStateModel original, @Nullable BlockStateModelPart[] parts,
                        @Nullable BlockStateModelPart[] leads) {
        source = original;
        this.seats = parts;
        this.leads = leads;
        int bits = 0, materials = 0;
        for (int i = 0; i < SIDES.length; i++) {
            if (parts[i] != null || leads[i] != null) bits |= 1 << i;
            if (parts[i] != null) materials |= parts[i].materialFlags();
            if (leads[i] != null) materials |= leads[i].materialFlags();
        }
        mask = bits;
        flags = materials;
    }

    @Override public void collectParts(BlockAndTintGetter world, BlockPos pos, BlockState state, RandomSource random,
                                       List<BlockStateModelPart> output) {
        if (world == null || pos == null) {
            source.collectParts(random, output);
            return;
        }
        source.collectParts(world, pos, state, random, output);
        var cursor = new BlockPos.MutableBlockPos();
        for (int bits = mask; bits != 0; bits &= bits - 1) {
            int index = Integer.numberOfTrailingZeros(bits);
            var side = SIDES[index];
            var neighbour = world.getBlockState(cursor.setWithOffset(pos, side));
            if (seats[index] != null && (FluidPipeBlock.coupled(neighbour, side.getOpposite())
                    || bolted(neighbour, side.getOpposite()) || coupledStage(state, neighbour, side)))
                output.add(seats[index]);
            else if (leads[index] != null && neighbour.getBlock() instanceof PowerCableBlock
                    && neighbour.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side.getOpposite())))
                output.add(leads[index]);
            else if (source instanceof TowerShell tank)
                tank.mount(side, neighbour, output);
            else if (meter(neighbour, side.getOpposite()) && FloatSwitchBlock.accepts(state)) {
                // A float needs a dry support, not a second inlet over the working bath.
                output.add(leads[index] != null ? leads[index] : seats[index]);
            }
        }
    }

    private static boolean coupledStage(BlockState stage, BlockState neighbour, Direction side) {
        if (neighbour.getBlock() instanceof WashGalleryBlock)
            return stage.getBlock() instanceof RefluxStillBlock || WashGalleryBlock.drains(stage, side);
        if (!(stage.getBlock() instanceof ImpulseTurbineBlock)) return false;
        if (neighbour.getBlock() instanceof ReturnCasingBlock)
            return ReturnCasingBlock.open(neighbour,side.getOpposite());
        return neighbour.getBlock() instanceof ExhaustTurbineBlock
                && side.getAxis().isHorizontal() && stage.getValue(ImpulseTurbineBlock.FACING).getAxis() != side.getAxis()
                && stage.getValue(ImpulseTurbineBlock.FACING) == neighbour.getValue(ExhaustTurbineBlock.FACING);
    }

    /// Closing a steam valve stops the flow, not the physical connection.
    static boolean bolted(BlockState state, Direction facing) {
        return state.getBlock() instanceof SteamDuctBlock && state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(facing));
    }

    static boolean meter(BlockState state, Direction facing) {
        return state.getBlock() instanceof FloatSwitchBlock && state.getValue(FloatSwitchBlock.FACING) == facing
                || state.getBlock() instanceof CisternValveBlock && state.getValue(CisternValveBlock.FACING) == facing.getOpposite();
    }

    @Override public void collectParts(RandomSource random, List<BlockStateModelPart> output) {
        source.collectParts(random, output);
    }

    @Override public Material.Baked particleMaterial() { return source.particleMaterial(); }
    @Override public int materialFlags() { return source.materialFlags() | flags; }

    @Override public Material.Baked particleMaterial(BlockAndTintGetter world, BlockPos pos, BlockState state) {
        return source.particleMaterial(world, pos, state);
    }

    @Override public int materialFlags(BlockAndTintGetter world, BlockPos pos, BlockState state) {
        return source.materialFlags(world, pos, state) | flags;
    }
}
