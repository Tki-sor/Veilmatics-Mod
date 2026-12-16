package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.MachineOutput;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// Persistent work and fractional storage. Machines keep their own existing work cadence.
public class EnergyBuffer extends BlockEntity {
    private int joules = -1;
    private int mechanicalTicks;
    @Nullable MachineOutput output;

    public interface Host extends EntityBlock {
        @Override
        default EnergyBuffer newBlockEntity(BlockPos pos, BlockState state) {
            return new EnergyBuffer(pos, state);
        }
    }

    /// The same factory is used at placement and when reading an existing chunk.
    public static EnergyBuffer mount(BlockPos pos, BlockState state) {
        return state.getBlock() instanceof Host host ? host.newBlockEntity(pos, state) : new EnergyBuffer(pos, state);
    }

    public EnergyBuffer(BlockPos pos, BlockState state) {
        this(ContentRegistry.ENERGY_BUFFER.get(), pos, state);
    }

    protected EnergyBuffer(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public int joules() {
        var state = getBlockState();
        if (isGenerator(state)) return legacy(state) + Math.clamp(joules, 0, Electrical.STORAGE_STEP_J - 1);
        return joules < 0 ? legacy(state) : joules;
    }

    private static boolean isGenerator(BlockState state) {
        return state.getBlock() instanceof SteamGeneratorBlock || state.getBlock() instanceof MoonCellGeneratorBlock;
    }

    static boolean storeRemainder(ServerLevel level, BlockPos pos, BlockState state, int remainderJ) {
        return isGenerator(state) && remainderJ >= 0 && remainderJ < Electrical.STORAGE_STEP_J
                && storeJ(level, pos, state, legacy(state) + remainderJ);
    }

    protected void store(int amountJ) {
        if (isGenerator(getBlockState())) amountJ -= legacy(getBlockState());
        if (joules == amountJ) return;
        joules = amountJ;
        setChanged();
    }

    private static int legacy(BlockState state) {
        if (state.getBlock() instanceof SteamGeneratorBlock)
            return state.getValue(SteamGeneratorBlock.CHARGE) * Electrical.STORAGE_STEP_J;
        if (state.getBlock() instanceof MoonCellGeneratorBlock)
            return state.getValue(MoonCellGeneratorBlock.CHARGE) * Electrical.STORAGE_STEP_J;
        if (state.getBlock() instanceof PowerAccumulatorBlock)
            return state.getValue(PowerAccumulatorBlock.CHARGE) * Electrical.STORAGE_STEP_J;
        return 0;
    }

    /// No entity creation on a display, preview or failed power reservation.
    public static int storedJ(ServerLevel level, BlockPos pos, BlockState state) {
        var entity = TransportBlockEntity.present(level, pos);
        return entity instanceof EnergyBuffer buffer ? buffer.joules() : legacy(state);
    }

    /// Old saves materialise their missing block entity on the first successful transfer.
    public static boolean storeJ(ServerLevel level, BlockPos pos, BlockState state, int amountJ) {
        if (amountJ < 0 || amountJ > Electrical.STEAM_BATCH_J || !PowerCableBlock.activePosition(level, pos)
                || level.getBlockState(pos) != state) return false;
        if (!(level.getBlockEntity(pos) instanceof EnergyBuffer buffer) || buffer.isRemoved()) return false;
        buffer.store(amountJ);
        return true;
    }

    /// Non-electric drives keep their original cadence even when the grid is sampled more often.
    boolean paced(int ticks, int cycleTicks) {
        mechanicalTicks += ticks;
        boolean ready = mechanicalTicks >= cycleTicks;
        if (ready) mechanicalTicks = 0;
        setChanged();
        return ready;
    }

    /// A mechanical drive retains its own partial turn when normally powered work is suspended.
    final int mechanicalTicks() { return mechanicalTicks; }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        mechanicalTicks = Math.clamp(input.getIntOr("mechanical_ticks", 0), 0, Electrical.WORKSHOP_TICKS - 1);
        joules = Math.clamp(input.getIntOr("joules", -1), -1, Electrical.STEAM_BATCH_J);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (mechanicalTicks > 0) output.putInt("mechanical_ticks", mechanicalTicks);
        if (joules >= 0) output.putInt("joules", joules);
    }
}
