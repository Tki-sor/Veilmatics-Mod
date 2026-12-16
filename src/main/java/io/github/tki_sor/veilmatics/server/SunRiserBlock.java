package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.SolarArc;
import io.github.tki_sor.veilmatics.simulation.SolarOptics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// The aperture follows accepted solar heat, not the sunlight forecast or
/// subsequent delivery from the steam drum. Risers store no fluid.
public class SunRiserBlock extends Block {
    private static final VoxelShape POST = Shapes.or(
            box(2,0,2,14,1,14), box(3,1,3,13,15,13), box(2,15,2,14,16,14));
    private static final VoxelShape HOOD = Shapes.or(
            box(2,0,2,14,3,14), box(1,3,1,15,13,15), box(0,13,0,16,15,16));

    public SunRiserBlock(BlockBehaviour.Properties properties) { super(properties); }

    boolean crown() { return this instanceof Crown; }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return crown() ? HOOD : POST;
    }

    static void glow(ServerLevel level, BlockPos pos, int watts) {
        var state = PowerCableBlock.loaded(level, pos);
        if (state == null || !(state.getBlock() instanceof Crown head)) return;
        int grade = SolarOptics.glow(watts);
        var next = state.setValue(Crown.LIT, grade != 0).setValue(Crown.GAIN, Math.max(0, grade - 1));
        if (state == next) return;
        level.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
        if (grade != 0) level.scheduleTick(pos, head, SolarArc.STEP + 1);
    }

    public static final class Crown extends SunRiserBlock {
        public static final BooleanProperty LIT = BlockStateProperties.LIT;

        public static final IntegerProperty GAIN = IntegerProperty.create("gain", 0, SolarOptics.STEPS - 1);

        public static int brightness(BlockState state) {
            return state.getValue(LIT) ? 5 + 3 * state.getValue(GAIN) : 0;
        }

        public Crown(BlockBehaviour.Properties properties) {
            super(properties);
            registerDefaultState(defaultBlockState().setValue(LIT, false).setValue(GAIN, 0));
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(LIT, GAIN);
        }

        /// Only a lit crown needs a watchdog: an operator can remove a
        /// cassette or the base without touching the uppermost block.
        @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
            if (!state.getValue(LIT)) return;
            for (int i = 1; i <= SolarArc.HEIGHT; i++) {
                var next = PowerCableBlock.loaded(level, pos.below(i));
                if (next == null) break;
                if (next.getBlock() instanceof SunwellBlock) {
                    level.scheduleTick(pos, this, SolarArc.STEP + 1);
                    return;
                }
                if (!(next.getBlock() instanceof SunRiserBlock post) || post.crown()) break;
            }
            glow(level, pos, 0);
        }
    }
}
