package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.press.RollPass;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A transverse stand hung over a live belt. Credit belongs to the drive,
/// never to a duplicate stack or to the identity of a workpiece.
public final class RollStandBlock extends Block implements EnergyBuffer.Host, PowerInlet, PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty FINISH = BooleanProperty.create("finish");
    private static final String KEY = "status.veilmatics.roll_stand.";
    private static final int INDEX = 1, BITE = 2;
    private static final VoxelShape NS = Block.box(0, 0, 2, 16, 15, 14);
    private static final VoxelShape EW = Block.box(2, 0, 0, 14, 15, 16);

    public RollStandBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(FINISH, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, FINISH);
    }

    @Override public Spindle newBlockEntity(BlockPos pos, BlockState state) {
        return new Spindle(pos, state);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(FACING).getAxis() == Direction.Axis.Z ? NS : EW;
    }

    static boolean fits(BlockState head, @Nullable BlockState bed) {
        return BeltCrown.goodBed(bed) && head.getValue(FACING) == TransportBlock.output(bed);
    }

    /// Preview and placement choose B only immediately downstream of a
    /// forward-facing A. Later changes never silently change the die.
    public static @Nullable BlockState align(Level level, BlockPos pos, BlockState state) {
        var bed = PowerCableBlock.loaded(level, pos.below());
        if (!BeltCrown.goodBed(bed) || BeltLayout.inHoistWay(level, pos)) return null;
        var exit = TransportBlock.output(bed);
        var previous = PowerCableBlock.loaded(level, pos.relative(exit.getOpposite()));
        boolean finish = previous != null && previous.getBlock() instanceof RollStandBlock
                && previous.getValue(FACING) == exit && !previous.getValue(FINISH);
        return state.setValue(FACING, exit).setValue(FINISH, finish);
    }

    @Override public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        return align(context.getLevel(), context.getClickedPos(), defaultBlockState());
    }

    @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return fits(state, level.getBlockState(pos.below()));
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
            BlockPos pos, Direction side, BlockPos neighborPos, BlockState neighbor, RandomSource random) {
        if (side != Direction.DOWN) return state;
        return BeltCrown.goodBed(neighbor)
                ? state.setValue(FACING, TransportBlock.output(neighbor)) : Blocks.AIR.defaultBlockState();
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override protected boolean shouldRedstoneWireConnectTo(BlockState state, BlockGetter level, BlockPos pos,
                                                            @Nullable Direction direction) {
        return direction != null;
    }

    @Override public boolean acceptsPower(BlockState state, Direction face) {
        return face == Direction.UP || face.getAxis().isHorizontal() && face.getAxis() != state.getValue(FACING).getAxis();
    }

    /// An annotated or stacked workpiece is not an ingredient. It can
    /// continue downstream unchanged, exactly like a non-ferrous parcel.
    static @Nullable Item product(BlockState head, ItemStack stack) {
        if (!(head.getBlock() instanceof RollStandBlock) || stack.getCount() != 1) return null;
        var formed = product(head, stack.getItem());
        return formed != null && ItemStack.isSameItemSameComponents(stack, stack.getItem().getDefaultInstance())
                ? formed : null;
    }

    /// Identity-only quote for the same plain item sitting on a stock line.
    static @Nullable Item product(BlockState head, Item item) {
        if (head.getValue(FINISH))
            return item == ContentRegistry.IRON_BLANK.get() ? ContentRegistry.IRON_PLATE.get() : null;
        if (item == Items.IRON_INGOT) return ContentRegistry.IRON_BLANK.get();
        if (item == Items.COPPER_INGOT) return ContentRegistry.COPPER_STRIP.get();
        return null;
    }

    static @Nullable Spindle index(ServerLevel level, BlockPos pos, BlockState head, BlockState bed) {
        if (!fits(head, bed) || !level.isAreaLoaded(pos, 1) || level.hasNeighborSignal(pos)
                || !(TransportBlockEntity.present(level, pos) instanceof Spindle spindle) || spindle.isRemoved()
                || spindle.getBlockState() != head) return null;
        int paid = Math.clamp(spindle.joules(), 0, RollPass.WORK_J);
        int ask = RollPass.request(paid);
        if (ask > 0) {
            boolean fast = bed.getValue(TransportBlock.UPGRADED);
            int received = PowerCableBlock.transfer(level, pos, null, ask, RollPass.windowJ(fast), true);
            if (received <= 0 || spindle.isRemoved()) return null;
            paid += received;
            spindle.store(paid);
            // Block events carry one byte; the ledger keeps exact joules.
            int stroke = Math.ceilDiv(received * 127, RollPass.INDEX_J);
            // Close on stock during the first paid index. At the second index
            // the belt can already have handed off the finished sheet.
            boolean bite = paid >= RollPass.INDEX_J && paid - received < RollPass.INDEX_J;
            level.blockEvent(pos, head.getBlock(), bite ? BITE : INDEX, stroke | (fast ? 128 : 0));
        }
        return paid == RollPass.WORK_J && spindle.getBlockState() == head ? spindle : null;
    }

    public static final class Spindle extends EnergyBuffer {
        private long started = Long.MIN_VALUE;
        private float from, to;
        private int duration = 1;
        private boolean biting;
        private long sampled = Long.MIN_VALUE;
        private Throat throat = Throat.EMPTY;
        private @Nullable Item stock;

        public enum Throat { EMPTY, STOCK, HELD, UNAVAILABLE }

        private Spindle(BlockPos pos, BlockState state) {
            super(pos, state);
        }

        void worked(ServerLevel level, Item result) {
            store(0);
            WorkshopMeter.observe(this, level.getGameTime(), result, 1, true);
        }

        private void index(long now, int data, boolean bite) {
            biting = bite;
            sampled = Long.MIN_VALUE;
            from = turns(now, 0) % 1F;
            to = from + .25F * (data & 127) / 127F;
            duration = RollPass.ticks((data & 128) != 0) / 2;
            started = now;
        }

        public float turns(long now, float partial) {
            if (started == Long.MIN_VALUE) return 0;
            float t = Math.clamp((now - started + partial) / duration, 0F, 1F);
            return from + (to - from) * t;
        }

        /// One read of the real bed per visible tick. An unpaid billet and a
        /// finished sheet at a stopped outlet occupy exactly the same spot.
        public Throat throat(long now) {
            if (sampled != now) {
                sampled = now;
                throat = sample(now);
            }
            return throat;
        }

        private Throat sample(long now) {
            var world = getLevel();
            var head = getBlockState();
            if (world == null || !(world.getBlockEntity(worldPosition.below()) instanceof TransportBlockEntity bed)
                    || !fits(head, bed.getBlockState())) return Throat.UNAVAILABLE;
            if (!bed.waitingForOutput(now)) return Throat.EMPTY;
            stock = bed.rollingStock(head);
            if (stock != null) return Throat.STOCK;
            if (!bed.waitingForOutput(now - bed.travelTicks())) return Throat.EMPTY;
            var exit = worldPosition.relative(head.getValue(FACING));
            return world.getChunkSource().hasChunk(exit.getX() >> 4, exit.getZ() >> 4)
                    ? Throat.HELD : Throat.UNAVAILABLE;
        }

        public @Nullable Item stock(long now) {
            return throat(now) == Throat.STOCK ? stock : null;
        }

        public float bite(long now, float partial) {
            return biting && moving(now) && throat(now) == Throat.STOCK ? (now - started + partial) / duration : 0;
        }

        public float contactAge(long now, float partial) {
            if (!biting || now < started || now - started >= duration + 5 || throat(now) != Throat.STOCK) return -1;
            return now - started + partial - duration * .34F;
        }

        public boolean moving(long now) {
            return started != Long.MIN_VALUE && now >= started && now - started < duration;
        }
    }

    @Override protected boolean triggerEvent(BlockState state, Level level, BlockPos pos, int type, int data) {
        if (type != INDEX && type != BITE) return super.triggerEvent(state, level, pos, type, data);
        if (level.isClientSide() && level.getBlockEntity(pos) instanceof Spindle spindle)
            spindle.index(level.getGameTime(), data, type == BITE);
        return true;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty() || !player.getOffhandItem().isEmpty() && player.isSecondaryUseActive())
            return InteractionResult.PASS;
        if (player.level() != level || !player.mayBuild() || player.isSpectator()
                || !player.isWithinBlockInteractionRange(pos, 0) || !level.mayInteract(player, pos))
            return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (!(TransportBlockEntity.present(server, pos) instanceof Spindle spindle)
                    || spindle.getBlockState() != state || !fits(state, PowerCableBlock.loaded(server, pos.below())))
                return InteractionResult.FAIL;
            var next = state.cycle(FINISH);
            if (!server.setBlockAndUpdate(pos, next)) return InteractionResult.FAIL;
            spindle.output = null;
            server.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, .36F,
                    next.getValue(FINISH) ? 1.12F : .78F);
            player.sendOverlayMessage(readStatus(server, pos, next));
        }
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var profile = Component.translatable(KEY + (state.getValue(FINISH) ? "finish" : "rough"));
        var bed = PowerCableBlock.loaded(level, pos.below());
        if (!fits(state, bed)) return Component.translatable(KEY + "bed", profile);
        boolean fast = bed.getValue(TransportBlock.UPGRADED);
        int credit = Math.clamp(EnergyBuffer.storedJ(level, pos, state), 0, RollPass.WORK_J);
        boolean held = level.isAreaLoaded(pos, 1) && level.hasNeighborSignal(pos);
        return Component.translatable(KEY + (held ? "brake" : "work"), profile,
                EngineeringUnits.energy(credit), EngineeringUnits.energy(RollPass.WORK_J),
                EngineeringUnits.power(RollPass.ratedW(fast)));
    }
}
