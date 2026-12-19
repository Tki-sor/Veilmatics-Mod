package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.press.RollPass;
import io.github.tki_sor.veilmatics.simulation.MillTooling;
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
    public static final BooleanProperty LIFTED = BooleanProperty.create("lifted");
    public static final BooleanProperty FITTED=BooleanProperty.create("fitted"), DRIVE_LEFT=BooleanProperty.create("drive_left");
    private static final String KEY = "status.veilmatics.roll_stand.";
    private static final int INDEX = 1, BITE = 2, CLEAR = 3;

    public RollStandBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(FINISH, false).setValue(LIFTED, false).setValue(FITTED,false).setValue(DRIVE_LEFT,false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, FINISH, LIFTED, FITTED, DRIVE_LEFT);
    }

    @Override public Spindle newBlockEntity(BlockPos pos, BlockState state) {
        return new Spindle(pos, state);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if(state.getValue(FITTED))return RollCastingShapes.get(0,state.getValue(FACING),state.getValue(LIFTED),state.getValue(DRIVE_LEFT),state.getValue(FINISH));
        return (state.getValue(LIFTED)?MillToolingShapes.LIFTED:MillToolingShapes.MILL).get(state.getValue(FACING));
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
        var aligned=state.setValue(FACING,exit).setValue(FINISH,finish);
        return RollCastingBlock.obstruction(level,pos,aligned)==null?aligned.setValue(FITTED,true):null;
    }

    @Override public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        var result=align(context.getLevel(),context.getClickedPos(),defaultBlockState());
        if(result==null&&context.getPlayer()!=null&&!context.getLevel().isClientSide()){
            var bed=PowerCableBlock.loaded(context.getLevel(),context.getClickedPos().below());
            if(BeltCrown.goodBed(bed)){
                var hit=RollCastingBlock.obstruction(context.getLevel(),context.getClickedPos(),defaultBlockState().setValue(FACING,TransportBlock.output(bed)));
                if(hit!=null)context.getPlayer().sendOverlayMessage(Component.translatable(KEY+"cast_space",hit.toShortString()));
            }
        }
        return result;
    }

    @Override protected void onPlace(BlockState s,Level w,BlockPos p,BlockState old,boolean moved){
        if(w instanceof ServerLevel server&&!old.is(this)){
            if(s.getValue(FITTED))RollCastingBlock.form(server,p,s);
            else server.scheduleTick(p,this,1);
        }
    }
    @Override protected void affectNeighborsAfterRemoval(BlockState s,ServerLevel w,BlockPos p,boolean moved){
        RollCastingBlock.strip(w,p,s);
    }
    @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return BeltCrown.goodBed(level.getBlockState(pos.below()));
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
            BlockPos pos, Direction side, BlockPos neighborPos, BlockState neighbor, RandomSource random) {
        if (side != Direction.DOWN) return state;
        // The billet path can be changed without rotating a bolted-down roll stand.
        return BeltCrown.goodBed(neighbor) ? state : Blocks.AIR.defaultBlockState();
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return mirror==Mirror.NONE?state:state.setValue(FACING,mirror.mirror(state.getValue(FACING))).cycle(DRIVE_LEFT);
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
        if (!head.getValue(FITTED) || !fits(head, bed) || !MillTooling.fitsRolls(head.getValue(LIFTED),head.getValue(FINISH)) || !level.isAreaLoaded(pos, 1) || level.hasNeighborSignal(pos)
                || !(TransportBlockEntity.present(level, pos) instanceof Spindle spindle) || spindle.isRemoved()
                || spindle.getBlockState() != head) return null;
        int paid = Math.clamp(spindle.joules(), 0, RollPass.WORK_J);
        int ask = RollPass.request(paid);
        if (ask > 0) {
            boolean fast = bed.getValue(TransportBlock.UPGRADED);
            int received = RollCastingBlock.draw(level, pos, head, ask, RollPass.windowJ(fast));
            if (received <= 0 || spindle.isRemoved()) return null;
            paid += received;
            spindle.store(paid);
            // Publish an absolute paid fraction, never a local animation timer.
            int fraction = paid == RollPass.WORK_J ? 127 : Math.min(126, Math.round(paid * 127F / RollPass.WORK_J));
            boolean bite = paid >= RollPass.INDEX_J && paid - received < RollPass.INDEX_J;
            level.blockEvent(pos, head.getBlock(), bite ? BITE : INDEX, fraction | (fast ? 128 : 0));
            if (paid == RollPass.WORK_J) {
                int tail = tailTicks(fast);
                spindle.releaseAt = level.getGameTime() + tail;
                spindle.setChanged();
                level.scheduleTick(pos, head.getBlock(), tail);
            }
        }
        return paid == RollPass.WORK_J && level.getGameTime() >= spindle.releaseAt
                && spindle.getBlockState() == head ? spindle : null;
    }

    private static int tailTicks(boolean fast) { return Math.max(2, RollPass.ticks(fast) / 4); }

    /// Only the last paid fraction has to leave the bite. Do not advance
    /// an unrelated parcel or take a second item if an adjacent belt beat us.
    @Override protected void tick(BlockState head, ServerLevel level, BlockPos pos, RandomSource random) {
        var bed = pos.below();
        if(!head.getValue(FITTED)){
            if(BeltCrown.goodBed(PowerCableBlock.loaded(level,bed)))RollCastingBlock.form(level,pos,head);
            return;
        }
        if (level.getBlockEntity(pos) instanceof Spindle spindle && spindle.joules() == RollPass.WORK_J
                && level.getGameTime() >= spindle.releaseAt && level.getBlockEntity(bed) instanceof TransportBlockEntity line
                && fits(head, line.getBlockState()) && line.rollingStock(head) != null
                && line.waitingForOutput(level.getGameTime()))
            line.advance(level, TransportBlock.output(line.getBlockState()));
    }

    public static final class Spindle extends EnergyBuffer {
        private long started = Long.MIN_VALUE;
        private float from, to, entered, delivered;
        private long releaseAt;
        private int duration = 1;
        private boolean biting;
        private long sampled = Long.MIN_VALUE;
        private Throat throat = Throat.EMPTY;
        private @Nullable Item stock;
        private @Nullable Item visiblePiece;
        private long travelStart;
        private int travelLength=1;
        private boolean approaching, atExit;

        public enum Throat { EMPTY, STOCK, HELD, UNAVAILABLE }

        private Spindle(BlockPos pos, BlockState state) {
            super(pos, state);
        }

        void worked(ServerLevel level, Item result) {
            releaseAt = 0;
            store(0);
            level.blockEvent(getBlockPos(), getBlockState().getBlock(), CLEAR, 0);
            WorkshopMeter.observe(this, level.getGameTime(), result, 1, true);
        }

        private void index(long now, int data, boolean bite) {
            biting = bite;
            sampled = Long.MIN_VALUE;
            float next = (data & 127) / 127F;
            float before = next < delivered ? 0 : delivered;
            entered = before;
            delivered = next;
            from = turns(now, 0) % 5F;
            to = from + .5F * (next - before);
            boolean fast = (data & 128) != 0;
            duration = next >= 1 ? tailTicks(fast) : RollPass.ticks(fast) / 2;
            started = now;
        }

        /// The workpiece stays on its real belt throughout. With no new
        /// paid stroke, the displaced stock and rollers stop where they are.
        public float passProgress(long now, float partial) {
            if (getLevel() != null && !getLevel().isClientSide())
                return Math.clamp(joules(), 0, RollPass.WORK_J) / (float) RollPass.WORK_J;
            if (started == Long.MIN_VALUE) return delivered;
            float t = Math.clamp((now - started + partial) / duration, 0F, 1F);
            return entered + (delivered - entered) * t;
        }

        private void exit(long now) {
            entered = delivered = 0;
            from = to = turns(now, 0) % 5F;
            started = Long.MIN_VALUE;
            biting = false;
            sampled = Long.MIN_VALUE;
        }

        @Override protected void loadAdditional(net.minecraft.world.level.storage.ValueInput input) {
            super.loadAdditional(input);
            releaseAt = input.getLongOr("roll_tail_at", 0L);
            entered = delivered = Math.clamp(joules(), 0, RollPass.WORK_J) / (float) RollPass.WORK_J;
            started = sampled = Long.MIN_VALUE;
        }

        @Override protected void saveAdditional(net.minecraft.world.level.storage.ValueOutput out) {
            super.saveAdditional(out);
            if (releaseAt > 0) out.putLong("roll_tail_at", releaseAt);
        }

        @Override public net.minecraft.nbt.CompoundTag getUpdateTag(net.minecraft.core.HolderGetter.Provider registries) {
            return saveCustomOnly(registries);
        }

        public float turns(long now, float partial) {
            if (started == Long.MIN_VALUE) return from;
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
            visiblePiece=null;approaching=atExit=false;
            var world = getLevel();
            var head = getBlockState();
            if (!head.getValue(FITTED) || world == null || !(world.getBlockEntity(worldPosition.below()) instanceof TransportBlockEntity bed)
                    || !fits(head, bed.getBlockState())) return Throat.UNAVAILABLE;
            stock=bed.rollingStock(head);
            if(bed.millOutlet()){
                visiblePiece=bed.plainCargo();atExit=true;
            } else if(stock!=null && (bed.waitingForOutput(now)||bed.entrySide()==head.getValue(FACING).getOpposite())){
                visiblePiece=stock;
                travelStart=bed.receivedAt();travelLength=Math.max(1,bed.travelTicks());approaching=true;
            }
            if (!bed.waitingForOutput(now)) return Throat.EMPTY;
            if (stock != null) return Throat.STOCK;
            if (!bed.waitingForOutput(now - bed.travelTicks())) return Throat.EMPTY;
            var exit = worldPosition.relative(head.getValue(FACING));
            return world.getChunkSource().hasChunk(exit.getX() >> 4, exit.getZ() >> 4)
                    ? Throat.HELD : Throat.UNAVAILABLE;
        }

        public @Nullable Item shownPiece(long now){ throat(now);return visiblePiece; }
        public boolean onOutlet(long now){ throat(now);return atExit; }
        public float approach(long now,float partial){
            throat(now);return approaching?Math.clamp((now-travelStart+partial)/travelLength,0F,1F):1F;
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
        if (type == CLEAR) {
            if (level.isClientSide() && level.getBlockEntity(pos) instanceof Spindle spindle) spindle.exit(level.getGameTime());
            return true;
        }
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
            if (player.isSecondaryUseActive()) {
                var next = state.cycle(LIFTED);
                if (!server.setBlockAndUpdate(pos, next)) return InteractionResult.FAIL;
                if(next.getValue(FITTED))RollCastingBlock.sync(server,pos,next);
                server.playSound(null,pos,SoundEvents.LEVER_CLICK,SoundSource.BLOCKS,.35F,.72F);
                player.sendOverlayMessage(readStatus(server,pos,next));
                return InteractionResult.CONSUME;
            }
            if (spindle.joules() > 0) {
                player.sendOverlayMessage(Component.translatable(KEY + "engaged"));
                return InteractionResult.CONSUME;
            }
            var next = state.cycle(FINISH);
            if (!server.setBlockAndUpdate(pos, next)) return InteractionResult.FAIL;
                if(next.getValue(FITTED))RollCastingBlock.sync(server,pos,next);
            spindle.output = null;
            server.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, .36F,
                    next.getValue(FINISH) ? 1.12F : .78F);
            player.sendOverlayMessage(readStatus(server, pos, next));
        }
        return InteractionResult.SUCCESS;
    }

    public static Component nipDirection(Direction face) {
        return Component.translatable("status.veilmatics.voxel_probe.direction."+face.getName());
    }
    private static boolean sideFeedOnly(ServerLevel level,BlockPos belt,Direction axis) {
        var back=PowerCableBlock.loaded(level,belt.relative(axis.getOpposite()));
        if(back==null || !back.isAir()) return false;
        for(var side:new Direction[]{axis.getClockWise(),axis.getCounterClockWise()}) {
            var candidate=PowerCableBlock.loaded(level,belt.relative(side));
            if (BeltCrown.goodBed(candidate) && TransportBlock.output(candidate)==side.getOpposite()) return true;
        }
        return false;
    }
    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var profile = Component.translatable(KEY + (state.getValue(FINISH) ? "finish" : "rough"));
        if(!state.getValue(FITTED)){
            var hit=RollCastingBlock.obstruction(level,pos,state);
            if(hit!=null)return Component.translatable(KEY+"cast_space",hit.toShortString());
        }
        var bed = PowerCableBlock.loaded(level, pos.below());
        if (BeltCrown.goodBed(bed) && (!fits(state,bed) || sideFeedOnly(level,pos.below(),state.getValue(FACING)))) return Component.translatable(KEY+"align_nip",
                pos.below().toShortString(), nipDirection(state.getValue(FACING)));
        if (!fits(state, bed)) return Component.translatable(KEY + "bed", profile);
        if (!MillTooling.fitsRolls(state.getValue(LIFTED),state.getValue(FINISH)))
            return Component.translatable(KEY+"no_backup",pos.toShortString());
        boolean fast = bed.getValue(TransportBlock.UPGRADED);
        int credit = Math.clamp(EnergyBuffer.storedJ(level, pos, state), 0, RollPass.WORK_J);
        boolean held = level.isAreaLoaded(pos, 1) && level.hasNeighborSignal(pos);
        return Component.translatable(KEY + (held ? "brake" : "work"), profile,
                EngineeringUnits.energy(credit), EngineeringUnits.energy(RollPass.WORK_J),
                EngineeringUnits.power(RollPass.ratedW(fast)));
    }
}
