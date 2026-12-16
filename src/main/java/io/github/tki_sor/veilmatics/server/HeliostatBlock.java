package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.SolarArc;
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
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// Free-standing mirror gimbal. Its only saved choice is the eight-way
/// azimuth on the mounting foot. No per-panel tick, queue or output buffer.
public final class HeliostatBlock extends Block implements EntityBlock, PowerProbeItem.LocalReadout {
    public static final IntegerProperty AIM = IntegerProperty.create("aim", 0, 7);
    private static final VoxelShape SHAPE = Shapes.or(
            box(2,0,2,14,3,14), box(4,3,4,12,7,12), box(1,7,1,15,13,15));

    public HeliostatBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(AIM, 0));
    }

    @Override public Mount newBlockEntity(BlockPos pos, BlockState state) { return new Mount(pos, state); }

    public static final class Mount extends BlockEntity {
        public Mount(BlockPos pos, BlockState state) {
            super(ContentRegistry.SUN_GIMBAL.get(), pos, state);
        }
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(AIM);
    }

    /// Prefer the closest in-range receiver, then a planned dry base,
    /// then the player's facing. Ties are resolved clockwise from that face.
    public static BlockState align(Level level, BlockPos pos, BlockState state, Direction front) {
        int initial = Math.round((180 + front.toYRot()) / 45) & 7;
        int aim = initial, score = Integer.MAX_VALUE;
        for (int i = 0; i < SolarArc.RAYS; i++) {
            int ray = (initial + i) & 7;
            for (int d = 1; d <= SolarArc.reach(SolarArc.HEIGHT, ray); d++) {
                var foot = pos.offset(d * SolarArc.east(ray), 0, d * SolarArc.south(ray));
                var target = PowerCableBlock.loaded(level, foot);
                if (target == null) break;
                if (!(target.getBlock() instanceof SunwellBlock)) continue;
                int height = SolarField.roof(level, foot);
                if (SolarArc.inFocus(height == 0 ? SolarArc.HEIGHT : height, ray, d)) {
                    int rank = (height == 0 ? 128 : 0) + d * d * (1 + (ray & 1));
                    if (rank < score) {
                        score = rank;
                        aim = ray;
                    }
                }
                break;
            }
        }
        return state.setValue(AIM, aim);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return align(context.getLevel(), context.getClickedPos(), defaultBlockState(), context.getHorizontalDirection());
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(AIM, rotation.rotate(state.getValue(AIM), SolarArc.RAYS));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        int ray = state.getValue(AIM);
        return state.setValue(AIM, switch (mirror) {
            case NONE -> ray;
            case FRONT_BACK -> -ray & 7;
            case LEFT_RIGHT -> (4 - ray) & 7;
        });
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer viewer)) return InteractionResult.SUCCESS;
        if (!MachinePorts.permitted(viewer, server, pos) || !level.isAreaLoaded(pos, 2)) return InteractionResult.FAIL;
        var next = state.setValue(AIM, (state.getValue(AIM) + (player.isSecondaryUseActive() ? 7 : 1)) & 7);
        level.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
        viewer.sendOverlayMessage(readStatus(server, pos, next));
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        int ray = state.getValue(AIM);
        int target = SolarField.aim(level, pos, ray);
        int d = target & 15, h = target >>> 4;
        var base = pos.offset(d * SolarArc.east(ray), 0, d * SolarArc.south(ray));
        String status = target == 0 ? "miss" : switch (SolarField.condition(level, pos)) {
            case SolarArc.OFFLINE -> "offline";
            case SolarArc.PARKED -> "parked";
            case SolarArc.SHADED -> "shaded";
            default -> SolarField.clear(level, base, h, SolarArc.opposite(ray), d) ? "focus" : "blocked";
        };
        int light = target == 0 ? 0 : SolarField.irradiance(level, base);
        return Component.translatable(SunwellBlock.STATUS + "mirror", Component.translatable(SunwellBlock.STATUS + "ray." + ray),
                Component.translatable(SunwellBlock.STATUS + status, EngineeringUnits.power(light * SolarArc.J_PER_MB)));
    }
}
