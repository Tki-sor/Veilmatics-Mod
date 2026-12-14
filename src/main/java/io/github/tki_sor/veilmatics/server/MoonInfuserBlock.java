package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

/** 月光灌注机。朝向即出口，进度值是机内唯一库存，随区块保存。 */
public final class MoonInfuserBlock extends Block {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final int READY = 4;
    public static final IntegerProperty PROGRESS =
            IntegerProperty.create("progress", 0, READY);

    public static final IntegerProperty CHARGE = IntegerProperty.create("charge", 0, 8);
    private static final int INTERVAL = 10;
    private static final String STATUS = "status.veilmatics.moon.";

    public MoonInfuserBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState()
                .setValue(FACING, Direction.NORTH).setValue(PROGRESS, 0).setValue(CHARGE, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PROGRESS, CHARGE);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && old.getBlock() != this) {
            server.scheduleTick(pos, this, INTERVAL);
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        level.scheduleTick(pos, this, INTERVAL);
        Direction front = state.getValue(FACING);
        int progress = state.getValue(PROGRESS);
        int charge = state.getValue(CHARGE);
        if (charge < 8 && moonlight(level, pos)) {
            charge++;
        }

        MechanicalPressBlock.SlotChange transfer = null;
        if (progress == READY) {
            transfer = MechanicalPressBlock.findOutput(level, pos.relative(front),
                    ContentRegistry.MOON_STEEL.get().getDefaultInstance());
            if (transfer != null) progress = 0;
        } else if (progress != 0) {
            progress++;
        } else if (charge > 0) {
            transfer = MechanicalPressBlock.findInput(level, pos.relative(front.getOpposite()),
                    ContentRegistry.IRON_PLATE.get().getDefaultInstance());
            if (transfer != null) {
                progress = 1;
                charge--;
            }
        }

        BlockState next = state.setValue(CHARGE, charge).setValue(PROGRESS, progress);
        if (state != next && level.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE) && transfer != null) {
            transfer.apply();
            if (progress == 0) FrontierOrders.steel(level);
        }
    }

    private static boolean moonlight(ServerLevel level, BlockPos pos) {
        long time = Math.floorMod(level.getOverworldClockTime(), 24000L);
        return level.dimension() == Level.OVERWORLD && time >= 13000 && time < 23000 && level.canSeeSky(pos.above());
    }

    @Override
    protected InteractionResult useItemOn(net.minecraft.world.item.ItemStack stack, BlockState state, Level level,
            BlockPos pos, Player player, net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
        return stack.getItem() instanceof net.minecraft.world.item.BlockItem
                ? InteractionResult.PASS : InteractionResult.TRY_WITH_EMPTY_HAND;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel server) {
            int progress = state.getValue(PROGRESS);
            int charge = state.getValue(CHARGE);
            Direction front = state.getValue(FACING);
            String phase;
            if (progress == READY) {
                BlockPos outlet = pos.relative(front);
                if (MechanicalPressBlock.inventory(server, outlet) == null) phase = "outlet";
                else phase = MechanicalPressBlock.findOutput(server, outlet, ContentRegistry.MOON_STEEL.get()
                        .getDefaultInstance()) == null ? "full" : "ready";
            } else if (progress != 0) {
                phase = "working";
            } else if (charge == 0) {
                if (server.dimension() != Level.OVERWORLD) phase = "world";
                else if (!server.canSeeSky(pos.above())) phase = "roof";
                else phase = moonlight(server, pos) ? "charging" : "wait";
            } else {
                phase = MechanicalPressBlock.findInput(server, pos.relative(front.getOpposite()),
                        ContentRegistry.IRON_PLATE.get().getDefaultInstance()) == null ? "missing" : "queued";
            }
            player.sendOverlayMessage(Component.translatable(STATUS + "status", charge, progress,
                    Component.translatable(STATUS + phase)));
        }
        return InteractionResult.SUCCESS;
    }
}
