package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// The crown and substrate share one wet lap; no recipe switch. Material,
/// abrasive, coolant and the entire cut are settled together by the mill.
public final class OpticalPolisherBlock extends MineralMillBlock {
    public static final int WATER_MB = ProcessWater.BUCKET_MB / 2;
    public static final int WATTS = 2000, CYCLE = 4 * Electrical.TICKS_PER_SECOND;
    public static final int WORK_J = WATTS * CYCLE / Electrical.TICKS_PER_SECOND;
    public static final int CROWN = 1, QUARTZ = 2;
    private static final Reagent ABRASIVE = new Reagent(Items.AMETHYST_SHARD, 1);
    private static final Map<Direction, VoxelShape> SHAPES = Shapes.rotateHorizontal(Shapes.or(
            Block.box(0, 0, 0, 16, 3, 16), Block.box(1, 3, 1, 15, 8, 15),
            Block.box(2, 8, 1, 14, 9, 13), Block.box(2, 8, 11, 6, 14, 15),
            Block.box(3, 12, 5, 11, 14, 13), Block.box(6, 9, 4, 11, 12, 9)));

    public OpticalPolisherBlock(BlockBehaviour.Properties properties) {
        super(properties, WORK_J, CYCLE, WATER_MB);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    @Override void stroke(ServerLevel level,BlockPos pos,BlockState state,ProcessBuffer tank,MachinePorts ports) {
        if (!OpticalLine.run(this,level,pos,state,tank,ports)) super.stroke(level,pos,state,tank,ports);
    }

    @Override boolean accepts(Item material) {
        return material == ContentRegistry.SILICA_PLATE.get() || material == Items.GLASS;
    }

    public static int waterForBeds(int activeBeds) { return activeBeds<=0?0:OpticalLine.wash(activeBeds-1); }

    public static int blanks(int program) {
        return switch (program & (CROWN | QUARTZ)) {
            case CROWN -> 2;
            case QUARTZ -> 4;
            default -> 0;
        };
    }

    @Override Reagent reagent() { return ABRASIVE; }

    @Override Cuts cuts(BlockState state, Item material) {
        int recipe = material == Items.GLASS ? CROWN : QUARTZ;
        return new Cuts(recipe, ContentRegistry.LENS_BLANK.get(), blanks(recipe), null, 0);
    }

    /// The settling gauge already carries a percentage. Send the start of
    /// this travel span: the end is known exactly from the work buffer.
    @Override int strokeMark(int beforeJ, int endPercent) {
        return Math.clamp(beforeJ * 100 / WORK_J, 0, endPercent);
    }

    @Override void delivered(ServerLevel level, int program) { /* No separate milestones for intermediate parts. */ }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                     Player player, InteractionHand hand, BlockHitResult hit) {
        if (ProcessBuffer.bucket(stack))
            return ProcessBuffer.interact(stack, state, level, pos, player, hand, hit.getDirection());
        return stack.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                         BlockHitResult hit) {
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server
                && (player.isSecondaryUseActive() || !MachinePortsMenu.open(actor, pos)))
            actor.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var tank = ProcessBuffer.get(level, pos, false);
        if (tank!=null && tank.opticalSeats>1) {
            int energy=WORK_J*tank.opticalSeats;
            return Component.translatable("status.veilmatics.optical_polisher.train",tank.opticalSeats,
                    EngineeringUnits.volume(tank.waterMb()),EngineeringUnits.volume(OpticalLine.wash(tank.opticalSeats-1)),
                    EngineeringUnits.energy(Math.min(energy,tank.joules()),energy));
        }
        return Component.translatable("status.veilmatics.optical_polisher.read",
                EngineeringUnits.volume(tank == null ? 0 : tank.waterMb()), tank == null ? 0 : progress(tank));
    }
}
