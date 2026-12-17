package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

public final class SalvageBenchBlock extends MineralMillBlock {
    public static final int WORK_J = 6000, CYCLE = 60;
    private static final VoxelShape BED = Block.box(0, 0, 0, 16, 15.75, 16);

    /// A conservative strip list, not a recipe inversion. Components retained
    /// by every permitted assembly bill are the only things worth saving.
    /// The press's iron plates are recovered as iron, never free processed stock.
    public enum Job {
        MECHANICAL_PRESS(8, ContentRegistry.MECHANICAL_PRESS_ITEM, () -> Items.IRON_INGOT, 2, ContentRegistry.SHAFT_ITEM, 1),
        ORE_CRUSHER(16, ContentRegistry.ORE_CRUSHER_ITEM, ContentRegistry.SHAFT_ITEM, 1, ContentRegistry.COPPER_STRIP, 1),
        ROLL_STAND(24, ContentRegistry.ROLL_STAND_ITEM, ContentRegistry.ELECTRIC_MOTOR_ITEM, 1, ContentRegistry.STEEL_PLATE, 1),
        STEAM_GENERATOR(32, ContentRegistry.STEAM_GENERATOR_ITEM, ContentRegistry.STEEL_PLATE, 1, ContentRegistry.MOON_STEEL, 1),
        ALLOY_FURNACE(40, ContentRegistry.ALLOY_FURNACE_ITEM, () -> Items.FURNACE, 1, ContentRegistry.MOON_STEEL, 1),
        POWERED_MINE(48, ContentRegistry.POWERED_MINE_ITEM, ContentRegistry.MOON_STEEL, 1, ContentRegistry.SHAFT_ITEM, 1),
        ELECTROLYSIS_CELL(56, ContentRegistry.ELECTROLYSIS_CELL_ITEM, ContentRegistry.STEEL_PLATE, 2, ContentRegistry.MOON_STEEL, 1),
        BLAST_FOUNDRY(64, ContentRegistry.BLAST_FOUNDRY_ITEM, ContentRegistry.ELECTRIC_MOTOR_ITEM, 2, ContentRegistry.STEEL_PLATE, 2),
        GEAR_LATHE(72, ContentRegistry.GEAR_LATHE_ITEM, ContentRegistry.ELECTRIC_MOTOR_ITEM, 1, ContentRegistry.PRECISION_BEARING, 2),
        HYDRO_HOIST(80, ContentRegistry.HYDRO_HOIST_ITEM, ContentRegistry.ELECTRIC_MOTOR_ITEM, 1, ContentRegistry.MACHINE_CASING, 1),
        JIG_TABLE(88, ContentRegistry.JIG_TABLE_ITEM, ContentRegistry.TRANSFER_TRAY_ITEM, 1, ContentRegistry.POWER_CABLE_ITEM, 1),
        ELECTRIC_MOTOR(96, ContentRegistry.ELECTRIC_MOTOR_ITEM, ContentRegistry.SHAFT_ITEM, 1, ContentRegistry.POWER_CABLE_ITEM, 1);

        public static final List<Job> ALL = List.of(values());
        private final int program;
        private final Supplier<? extends Item> machine, main, spare;
        public final int mainCount, spareCount;

        Job(int program, Supplier<? extends Item> machine, Supplier<? extends Item> main, int mainCount,
            Supplier<? extends Item> spare, int spareCount) {
            this.program = program;
            this.machine = machine;
            this.main = main;
            this.mainCount = mainCount;
            this.spare = spare;
            this.spareCount = spareCount;
        }

        public Item machine() { return machine.get(); }
        public Item main() { return main.get(); }
        public Item spare() { return spare.get(); }
        public String page() { return "recover_" + name().toLowerCase(Locale.ROOT); }
        public int program() { return program; }

        public static @Nullable Job read(int recipe) {
            int code = recipe & 255 & ~PAID;
            for (var job : ALL) if (job.program == code) return job;
            return null;
        }
    }

    private static final class Index {
        private static final IdentityHashMap<Item, Job> ENTRIES = new IdentityHashMap<>();
        static {
            for (var job : Job.ALL) ENTRIES.put(job.machine(), job);
        }
    }

    public SalvageBenchBlock(BlockBehaviour.Properties properties) {
        super(properties, WORK_J, CYCLE, 0);
    }

    @Override public int tankCapacity() { return 0; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return BED;
    }

    @Override boolean accepts(Item material) { return Index.ENTRIES.containsKey(material); }

    @Override Cuts cuts(BlockState state, Item material) {
        var job = Index.ENTRIES.get(material);
        return new Cuts(job.program(), job.main(), job.mainCount, job.spare(), job.spareCount);
    }

    /// Piggyback the actual start of this powered step on the progress update.
    /// The low byte remains the recipe number used by menus and diagnostics.
    @Override int runningProgram(int recipe, int beforeJ) {
        return recipe | (100 * Math.clamp(beforeJ, 0, WORK_J) / WORK_J) << 8;
    }

    @Override void delivered(ServerLevel level, int program) {}

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer actor) MachinePortsMenu.open(actor, pos);
        return InteractionResult.SUCCESS;
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var drive = ProcessBuffer.get(level, pos, false);
        var job = drive == null ? null : Job.read(drive.recipe());
        if (job == null) return Component.translatable("status.veilmatics.salvage_bench.empty");
        return Component.translatable("status.veilmatics.salvage_bench.read", job.machine().getDefaultInstance().getHoverName(),
                job.main().getDefaultInstance().getHoverName(), job.mainCount,
                job.spare().getDefaultInstance().getHoverName(), job.spareCount, progress(drive));
    }
}
