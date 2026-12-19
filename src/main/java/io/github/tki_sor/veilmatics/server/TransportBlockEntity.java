package io.github.tki_sor.veilmatics.server;

import com.mojang.serialization.Codec;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.FuelPriority;
import io.github.tki_sor.veilmatics.simulation.LandingDispatch;
import io.github.tki_sor.veilmatics.server.MachinePortsMenu.OutletWait;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock.Drive;
import io.github.tki_sor.veilmatics.simulation.DeliveryPulse;
import io.github.tki_sor.veilmatics.simulation.LotTicket;
import io.github.tki_sor.veilmatics.simulation.PairIndex;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import io.github.tki_sor.veilmatics.simulation.thermal.AlloyFurnaceRule;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoubleBlockCombiner;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import net.minecraft.world.level.block.entity.CrafterBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import org.jspecify.annotations.Nullable;

/** 单件缓冲。只有上游能推入，下游不会从相邻输送块抽取。 */
public final class TransportBlockEntity extends BlockEntity implements ConduitHost {
    private @Nullable LoomContents chase;
    private BeltLoom.@Nullable Clearance clearance;

    @Override public LoomContents conduits() {
        if (chase == null) chase = new LoomContents(this);
        return chase;
    }

    @Override public boolean triggerEvent(int type, int data) {
        return (chase != null && chase.event(type, data)) || super.triggerEvent(type, data);
    }

    VoxelShape underDeckShape() {
        if (chase == null) return BeltLoom.BRIDGE;
        if (clearance == null) clearance = new BeltLoom.Clearance();
        return clearance.outline(chase.shape());
    }

    @Override public void conduitsChanged() {
        if (chase == null || isRemoved() || !(level instanceof ServerLevel server)) return;
        var state = getBlockState();
        if (!BeltLoom.supports(state)) return;
        boolean fitted = !chase.parts().isEmpty();
        if (state.getValue(TransportBlock.UNDER) != fitted && server.getBlockEntity(worldPosition) == this)
            server.setBlock(worldPosition, state.setValue(TransportBlock.UNDER, fitted), Block.UPDATE_ALL);
        if (!fitted) clearance = null;
    }

    private static final String STATUS = "status.veilmatics.transport.";
    private static final int CHECK_CHUTE_FIRST = -1;
    private ItemStack cargo = ItemStack.EMPTY;
    // Presentation follows the very stack handed to the next carrier. No timer
    // can hand off a sheet, and an equivalent item from a chest has no history.
    private @Nullable ItemStack millParcel;
    private boolean leftMill;
    public boolean millProduct(){return millParcel!=null && millParcel==cargo;}
    public boolean millOutlet(){return millProduct() && !leftMill;}
    private SampleDispatch.@Nullable Trip sampleTrip;
    private @Nullable AssemblyTransit stockOrder;
    private DispatchSlip slip = DispatchSlip.NONE;

    private long readyAt;
    /// 改装时，已上带的货物仍按入带速度走完这一格。
    private int travelTicks = TransportBlock.INTERVAL;
    /// Splitter outlet or packed turntable index. Keep ordinary belts at their existing footprint.
    private int selector;
    /// 仅跳过主动取货轮次。上游仍可随时推入，重载后从正常轮次开始。
    private int idlePulls;
    private @Nullable Identifier filter;
    private int filterBand;
    /// 只记分流器从后方大箱取出的组别。首次取料仍按原版槽序。
    private @Nullable Boolean lastWarehouseMatch;
    private Direction entrySide = Direction.UP;
    private boolean inletWaiting;
    private byte liftRefusals;
    private @Nullable DeliveryWindow observation;
    private @Nullable DeliveryPulse telemetry;

    DeliveryPulse inspectPulse(long now) {
        if (telemetry == null) telemetry = new DeliveryPulse(now);
        else telemetry.observe(now);
        return telemetry;
    }

    /// 只在玩家主动测量的输送段保留最近两次交货时刻，不写入存档。
    private static final class DeliveryWindow {
        static final int DURATION = 1200;
        final long started;
        long previous = -1;
        long latest = -1;

        DeliveryWindow(long now) {
            started = now;
        }

        boolean active(long now) {
            return now >= started && now >= latest && now - started < DURATION;
        }
    }

    Component observeDeliveries(ServerLevel server) {
        long now = server.getGameTime();
        var sample = observation;
        if (sample == null || !sample.active(now)) {
            observation = new DeliveryWindow(now);
            return Component.translatable(STATUS + "sample.start", DeliveryWindow.DURATION);
        }
        if (sample.previous < 0)
            return Component.translatable(STATUS + "sample.wait", sample.latest < 0 ? 0 : 1,
                    DeliveryWindow.DURATION - (now - sample.started));
        observation = null;
        return Component.translatable(STATUS + "sample.result", sample.latest - sample.previous, now - sample.latest);
    }

    // -1: discover once, 0: no attached counter. Never persisted; meters reconnect on load.
    private byte tallyMask = -1;

    void noticeCounter() { tallyMask = -1; }

    private void recordDelivery(ServerLevel server, Item item) {
        if (getBlockState().getBlock() instanceof LotGateBlock) selector = ticket().delivered().packed();
        if (tallyMask != 0) tallyMask = TallyCounterEntity.delivered(server, worldPosition, tallyMask, item);
        if (telemetry != null && !telemetry.delivered(server.getGameTime())) telemetry = null;
        var sample = observation;
        if (sample == null) return;
        long now = server.getGameTime();
        if (!sample.active(now)) {
            observation = null;
            return;
        }
        sample.previous = sample.latest;
        sample.latest = now;
    }

    public Direction entrySide() {
        return entrySide;
    }

    public long receivedAt() {
        return readyAt - travelTicks;
    }

    public int travelTicks() {
        return travelTicks;
    }

    public TransportBlockEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.TRANSPORT.get(), pos, state);
    }

    boolean hasCargo() { return !cargo.isEmpty(); }

    /// Keep the identity check inside the carrier; order calculations only
    /// see copies of the cargo and cannot mutate an in-flight specimen.
    boolean sampleFor(ServerLevel level, SampleIntake recipient) {
        return ResearchLedger.get(level).dispatch.boundFor(level, recipient, cargo);
    }

    @Nullable BlockPos assemblyTarget() {
        return stockOrder == null ? null : stockOrder.destination(cargo);
    }

    void assemblySent(ServerLevel server, BlockPos target, boolean last) {
        if (isRemoved() || sampleTrip != null || stockOrder != null) return;
        stockOrder = AssemblyTransit.send(server, worldPosition, cargo, target, last);
        if (stockOrder != null) server.blockEntityChanged(worldPosition);
    }

    void machiningSent(ServerLevel level,BlockPos mouth){
        if(isRemoved() || sealedCargo())return;
        stockOrder=AssemblyTransit.send(level,worldPosition,cargo,mouth,false,true);
        if(stockOrder!=null)level.blockEntityChanged(worldPosition);
    }

    private boolean addressedToShop(BlockPos mouth){return stockOrder!=null && stockOrder.forShop(cargo,mouth);}

    @Nullable BlockPos sampleTarget(ServerLevel server) {
        return sampleTrip != null && sampleTrip.cargo() == cargo ? sampleTrip.destination(server) : null;
    }

    public DispatchSlip slip() { return slip; }
    public ItemStack cargo() {
        return cargo.copy();
    }

    /// A single catalogue item can share a silhouette without exposing or
    /// copying the live stack. Anything carrying data still needs a snapshot.
    public @Nullable Item plainCargo() {
        return cargo.getCount() == 1 && cargo.isComponentsPatchEmpty() ? cargo.getItem() : null;
    }

    boolean sameSplitTag(ItemStack sample) {
        var band = ParcelItem.manifest(sample);
        if (band == null) return filterBand == 0 && filterItem() == (sample.isEmpty() ? null : sample.getItem());
        return filterItem() == band.material().value() && filterBand == band.count();
    }

    boolean splitMatch(ItemStack stack, Item sample) {
        return filterBand == 0 ? ParcelItem.carries(stack, sample) : ParcelItem.exact(stack, sample, filterBand);
    }

    public enum SplitGuide { ANY, FRONT, SIDES, CLOSED, LEFT, RIGHT }

    /// A filter constrains which way this load can leave. An unguided hub
    /// commits to a particular receiver only after the receiver accepts it.
    public SplitGuide splitGuide() {
        if (cargo.isEmpty()) return SplitGuide.CLOSED;
        if (indexMask() != 0) return switch (SplitIndex.due(selector)) {
            case 1 -> SplitGuide.LEFT;
            case 2 -> SplitGuide.RIGHT;
            default -> SplitGuide.FRONT;
        };
        var sample = filterItem();
        if (sample == null) return SplitGuide.ANY;
        if (sample == Items.AIR) return SplitGuide.CLOSED;
        return splitMatch(cargo, sample) ? SplitGuide.FRONT : SplitGuide.SIDES;
    }

    Component splitLabel(Item sample) {
        return ParcelItem.description(sample, filterBand);
    }

    void setFilter(ItemStack sample) {
        var band = getBlockState().getBlock() instanceof TransportBlock.Splitter ? ParcelItem.manifest(sample) : null;
        Item kind = band != null ? band.material().value() : sample.getItem();
        var selected = sample.isEmpty() ? null : BuiltInRegistries.ITEM.getKey(kind);
        int pieces = band == null ? 0 : band.count();
        if (!Objects.equals(selected, filter) || filterBand != pieces) lastWarehouseMatch = null;
        if (indexMask() != 0 && selected != null) selector = 0;
        filter = selected;
        filterBand = pieces;
        wakeInput();
        if (level instanceof ServerLevel server) server.blockEntityChanged(worldPosition);
    }

    void wakeInput() {
        idlePulls = 0;
    }

    /// 失效样品保留锁定，避免重载后把货投到另一条线。
    /// The enamel tag shows only the public catalogue item chosen on this gate.
    /// It is never a copy of a parcel, of the player's hand or of a remote inventory.
    public @Nullable Item landingSample() {
        var state = getBlockState();
        if (!(state.getBlock() instanceof LandingHeadBlock) || !state.getValue(LandingHeadBlock.KEYED)) return null;
        Item sample = filterItem();
        return sample == Items.AIR ? null : sample;
    }

    /// The duplication tool needs the catalogue key, not a sample stack.
    /// An unresolved key stays closed, rather than becoming an open intake.
    @Nullable Identifier filterKey() { return filter; }

    int parcelSize() { return filterBand; }

    boolean restoreFilter(@Nullable Identifier key, int pieces) {
        var state = getBlockState();
        if (!(level instanceof ServerLevel server) || isRemoved() || !cargo.isEmpty()
                || present(server, worldPosition) != this || state.getValue(TransportBlock.OCCUPIED)) return false;
        boolean splitter = state.getBlock() instanceof TransportBlock.Splitter;
        if (!splitter && !flatBelt() && !(state.getBlock() instanceof LandingHeadBlock)
                && !(state.getBlock() instanceof LotGateBlock) && !state.is(ContentRegistry.CHUTE.get())) return false;
        if (pieces != 0 && (!splitter || key == null || pieces < 2 || pieces > 64)) return false;
        if (indexMask() != 0) selector = 0;
        filter = key;
        filterBand = pieces;
        lastWarehouseMatch = null;
        wakeInput();
        server.blockEntityChanged(worldPosition);
        server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        return true;
    }

    @Nullable Item filterItem() {
        if (filter == null) return null;
        Item item = BuiltInRegistries.ITEM.getOptional(filter).orElse(Items.AIR);
        return getBlockState().is(ContentRegistry.CHUTE.get()) && !chuteMaterial(item) ? Items.AIR : item;
    }

    private static boolean ore(Item item) {
        return item == Items.RAW_IRON || item == Items.RAW_COPPER
                || item == Blocks.RAW_IRON_BLOCK.asItem() || item == Blocks.RAW_COPPER_BLOCK.asItem();
    }

    static boolean oreSample(ItemStack stack) {
        return !stack.isEmpty() && stack.getComponentsPatch().isEmpty() && ore(stack.getItem());
    }

    private static boolean chuteMaterial(Item item) {
        return item == Items.BUCKET || item == Items.WATER_BUCKET || ore(item)
                || item == Items.COAL || item == Items.CHARCOAL || item == Items.LAVA_BUCKET
                || item == Items.COPPER_INGOT || item == ContentRegistry.SHAFT_ITEM.get()
                || item == ContentRegistry.COPPER_STRIP.get() || item == ContentRegistry.COPPER_WIRE.get()
                || item == ContentRegistry.MOTOR_COIL.get() || item == ContentRegistry.STEEL_GEAR.get()
                || item == Items.SAND || item == Items.REDSTONE || item == Items.CALCITE
                || item == Items.AMETHYST_SHARD || item == Items.QUARTZ || item == ContentRegistry.IRON_PLATE.get()
                || item == ContentRegistry.ETCHED_CRYSTAL.get() || item == ContentRegistry.ARCANE_CHIP.get()
                || item == Items.IRON_NUGGET || item == Items.COPPER_NUGGET
                || item == ContentRegistry.MOON_CELL.get() || item == ContentRegistry.CHARGED_MOON_CELL.get()
                || item == ContentRegistry.STEEL_PLATE.get() || item == ContentRegistry.MOON_STEEL.get()
                || item.builtInRegistryHolder().is(ItemTags.LOGS_THAT_BURN);
    }

    /// A stencil is a catalogue key on the first belt, not an item
    /// in the store. It screens the belt's own pickup only: side feeds,
    /// items already in motion and the other outlets of a store stay free.
    static boolean stencilSample(ItemStack stack) {
        return !stack.isEmpty() && stack.getComponentsPatch().isEmpty()
                && !stack.is(Items.SHEARS) && !stack.is(ContentRegistry.PARCEL.get())
                && stack.getMaxStackSize() > 1;
    }

    public @Nullable Item intakeMark() {
        if (filter == null || !flatBelt()) return null;
        var item = filterItem();
        return item == Items.AIR ? null : item;
    }

    static boolean storeMouth(BlockState source) {
        return WorksCrateBlock.accepts(source) || source.is(Blocks.CHEST);
    }

    private boolean drawingFromStore(ServerLevel server, Direction exit) {
        var state = PowerCableBlock.loaded(server, worldPosition.relative(exit.getOpposite()));
        return state != null && storeMouth(state);
    }

    Component toggleIntakeMark(ServerLevel server, ItemStack sample) {
        if (!flatBelt() || !stencilSample(sample)) return Component.translatable(STATUS + "stencil.store");
        boolean clear = filterItem() == sample.getItem() || filterItem() == Items.AIR;
        if (!clear && !drawingFromStore(server, TransportBlock.output(getBlockState())))
            return Component.translatable(STATUS + "stencil.store");
        // Permitting a change while loaded would make the label disagree
        // with a unit which has already left the warehouse.
        if (!cargo.isEmpty() || getBlockState().getValue(TransportBlock.OCCUPIED))
            return Component.translatable(STATUS + "stencil.busy");
        setFilter(clear ? ItemStack.EMPTY : sample);
        server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        return clear ? Component.translatable(STATUS + "stencil.free")
                : Component.translatable(STATUS + "stencil.set", sample.getHoverName());
    }

    static boolean chuteSample(ItemStack stack) {
        return !stack.isEmpty() && stack.getComponentsPatch().isEmpty() && chuteMaterial(stack.getItem());
    }

    /// 筛样标明回送口，滑道仍按自己的节拍和红石信号取货。
    static boolean lockedChute(ServerLevel level, BlockPos pos, Item sample) {
        if (!available(level, pos)) return false;
        var state = PowerCableBlock.loaded(level, pos);
        return state != null && state.is(ContentRegistry.CHUTE.get())
                && present(level, pos) instanceof TransportBlockEntity chute
                && chute.getType() == ContentRegistry.TRANSPORT.get() && chute.getLevel() == level
                && chute.getBlockPos().equals(pos) && chute.getBlockState() == state
                && chute.filterItem() == sample;
    }

    Component toggleChuteFilter(ServerLevel server, ItemStack sample) {
        if (!cargo.isEmpty()) return Component.translatable(STATUS + "chute_busy");
        boolean clear = filterItem() == sample.getItem();
        setFilter(clear ? ItemStack.EMPTY : sample);
        server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        return clear ? Component.translatable(STATUS + "chute_clear") : readOutlet(server, Direction.DOWN);
    }

    public @Nullable Item chuteMark() {
        return getBlockState().is(ContentRegistry.CHUTE.get()) ? filterItem() : null;
    }

    /// Test the actual load, including its components, without copying it for a display.
    public boolean matchesChuteMark(Item sample) {
        return matchesChuteFilter(sample, cargo);
    }

    private static boolean matchesChuteFilter(@Nullable Item sample, ItemStack stack) {
        return sample == null || sample != Items.AIR && !stack.isEmpty()
                && stack.is(sample) && stack.getComponentsPatch().isEmpty();
    }

    private TransportBlock.Slope slope() {
        return getBlockState().getOptionalValue(TransportBlock.SLOPE).orElse(TransportBlock.Slope.FLAT);
    }

    private boolean clear(ServerLevel server) {
        return slope() == TransportBlock.Slope.FLAT || server.isEmptyBlock(worldPosition.above());
    }

    private enum ChuteHold {
        INVALID_FILTER("chute_invalid"), UNLOADED("chute_unknown"), REDSTONE("chute_hold");

        final String key;

        ChuteHold(String key) { this.key = key; }
    }

    /// 邻区未就绪时不能把未知的锁料信号当作断开。
    private @Nullable ChuteHold chuteHold(ServerLevel server) {
        if (!getBlockState().is(ContentRegistry.CHUTE.get())) return null;
        if (filter != null && !cargo.isEmpty() && !matchesChuteFilter(filterItem(), cargo)) return ChuteHold.INVALID_FILTER;
        if (!server.isAreaLoaded(worldPosition, 2)) return ChuteHold.UNLOADED;
        return SignalLanes.held(server,worldPosition) ? ChuteHold.REDSTONE : null;
    }

    /// Local quote only. Never buy a motor stroke to inspect a shaft.
    /// A chute pulling independently from an overhead bin isn't a
    /// dedicated line: that other cargo could win the next opening.
    boolean verticalIntake(ServerLevel server) {
        if (loadStatus(server) != Handoff.ACCEPTED) return false;
        if (!getBlockState().is(ContentRegistry.CHUTE.get())) return true;
        if (filter != null) return false;
        var above = present(server, worldPosition.above());
        return !(above instanceof Container || above instanceof StockGateEntity
                || above instanceof StackerEntity || above instanceof BandingEntity || above instanceof ProcessBuffer);
    }

    private Handoff loadStatus(ServerLevel server) {
        if (getBlockState().getBlock() instanceof LotGateBlock)
            return Handoff.of(ticket().open() && filterItem() != Items.AIR);
        if (getBlockState().getBlock() instanceof TransportBlock.Lift) {
            /// 前优先分流不能把提升机暂时读不到的动力当作溢流。
            return switch (TransportBlock.Lift.inletDrive(server, worldPosition)) {
                case UNLOADED -> Handoff.DEFERRED;
                case RUNNING, MOTOR_READY, MOTOR_STANDBY, CRANK_READY, CRANK_STANDBY -> Handoff.ACCEPTED;
                case null, default -> Handoff.REJECTED;
            };
        }
        var hold = chuteHold(server);
        return hold == ChuteHold.UNLOADED ? Handoff.DEFERRED : Handoff.of(hold == null);
    }

    public boolean waitingForOutput(long now) {
        return !cargo.isEmpty() && now >= readyAt;
    }

    /// 上游可在两次轮询间推货。在途按余程预约，到口后仍按原间隔重试。
    int nextDelay(long now, int period) {
        long remaining = readyAt - now;
        return !cargo.isEmpty() && remaining > 0 && remaining < period ? (int) remaining : period;
    }

    /// 只取本段已到出口的那一件，保留原物品组件和原有输送节拍。
    void takeWaitingItem(ServerLevel server, Player player) {
        takeWaitingItem(server, player, InteractionHand.MAIN_HAND);
    }

    boolean takeWaitingItem(ServerLevel server, Player player, InteractionHand hand) {
        if (!player.getItemInHand(hand).isEmpty()) return false;
        if (!waitingForOutput(server.getGameTime())) {
            player.sendOverlayMessage(Component.translatable(STATUS + (cargo.isEmpty() ? "empty" : "moving")));
            return false;
        }
        player.setItemInHand(hand, cargo.split(1));
        publish(server);
        return true;
    }

    static boolean available(ServerLevel server, BlockPos pos) {
        return server.isInWorldBounds(pos) && server.getWorldBorder().isWithinBounds(pos)
                && MechanicalPressBlock.active(server, pos);
    }

    static @Nullable BlockEntity present(ServerLevel server, BlockPos pos) {
        var chunk = server.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()),
                SectionPos.blockToSectionCoord(pos.getZ()));
        var entity = chunk == null ? null : chunk.getBlockEntities().get(pos);
        return entity == null || entity.isRemoved() ? null : entity;
    }

    static boolean paired(BlockState state) {
        return state.is(Blocks.CHEST) && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE;
    }

    /// 先确认大箱两半都已就绪，再按原版顺序访问槽位。
    static @Nullable Container storage(ServerLevel server, @Nullable BlockEntity endpoint) {
        // The jig's nine exposed positions are assembly inputs, not a
        // general stockpile for the first belt on the output socket.
        if (endpoint instanceof AssemblyBed) return null;
        if (endpoint instanceof TransferTrayEntity tray) return tray.active(server) ? tray : null;
        if (endpoint instanceof WeighPanEntity pan) return pan.active(server) ? pan : null;
        if (!(endpoint instanceof RandomizableContainerBlockEntity box) || box.getLootTable() != null) return null;
        var state = box.getBlockState();
        if (WorksCrateBlock.accepts(state)) return box.getType() == BlockEntityTypes.BARREL ? box : null;
        if (!state.is(Blocks.CHEST) || box.getType() != BlockEntityTypes.CHEST) return null;
        if (!paired(state)) return box;
        var pos = box.getBlockPos();
        var other = ChestBlock.getConnectedBlockPos(pos, state);
        if (!available(server, other)) return null;
        var joined = server.getBlockState(other);
        if (!paired(joined) || joined.getValue(ChestBlock.FACING) != state.getValue(ChestBlock.FACING)
                || !ChestBlock.getConnectedBlockPos(other, joined).equals(pos)) return null;
        if (!(present(server, other) instanceof RandomizableContainerBlockEntity pair)
                || pair.getType() != BlockEntityTypes.CHEST || pair.getBlockState() != joined
                || pair.getLootTable() != null) return null;
        return ChestBlock.getBlockType(state) == DoubleBlockCombiner.BlockType.FIRST
                ? new CompoundContainer(box, pair) : new CompoundContainer(pair, box);
    }

    Component readOutlet(ServerLevel server, Direction output) {
        if (filter != null && flatBelt()) {
            var sample = filterItem();
            boolean connected = drawingFromStore(server, output);
            if (sample == Items.AIR) return Component.translatable(STATUS + "stencil.invalid");
            return Component.translatable(STATUS + (connected ? "stencil.read" : "stencil.loose"),
                    sample.getDefaultInstance().getHoverName(), readPort(server, output, connected ? sample : null));
        }
        Item sample = output == Direction.DOWN ? filterItem() : null;
        var reading = readPort(server, output, sample);
        if (sample == null || sample == Items.AIR) return reading;
        return Component.translatable(STATUS + "chute_filter", sample.getDefaultInstance().getHoverName(), reading);
    }

    Component readSideOutlets(ServerLevel server, Direction front) {
        String left = outletPhase(server, front.getCounterClockWise(), false);
        String right = outletPhase(server, front.getClockWise(), false);
        var reason = Component.translatable(STATUS + left);
        return withCargo(left.equals(right) ? Component.translatable(STATUS + "splitter_both", reason)
                : Component.translatable(STATUS + "splitter_sides", reason, Component.translatable(STATUS + right)));
    }

    private Component readPort(ServerLevel server, Direction output, @Nullable Item sample) {
        if (sample == Items.AIR) return withCargo(Component.translatable(STATUS + ChuteHold.INVALID_FILTER.key));
        var hold = chuteHold(server);
        if (hold != null) {
            var reason = Component.translatable(STATUS + hold.key);
            if (hold == ChuteHold.REDSTONE)
                StockSensorBlock.appendDirectSignal(server, worldPosition, Direction.DOWN, reason);
            return withCargo(reason);
        }
        boolean clear = clear(server);
        if (cargo.isEmpty()) return clear ? readIntake(server, output.getOpposite(), sample)
                : Component.translatable(STATUS + "overhead");
        String phase = !clear ? "overhead" : waitingForOutput(server.getGameTime()) ? outletPhase(server, output, false) : "moving";
        return withCargo(Component.translatable(STATUS + phase));
    }

    private BlockPos inlet(Direction entry) {
        return ConveyorGeometry.inlet(getBlockState(), worldPosition, entry);
    }

    /// Use the real input check for the first-batch diagnosis. In particular
    /// an empty chute is not an open route if it is locked or filtered.
    OutletWait intake(ServerLevel level, BlockPos source, Item item) {
        if (isRemoved()) return OutletWait.UNLOADED;
        Direction entry = TransportBlock.output(getBlockState()).getOpposite();
        if (!attached(source, entry)) return OutletWait.REVERSED;
        if (!clear(level)) return OutletWait.COVERED;
        if (!cargo.isEmpty()) return OutletWait.BELT;
        var sample = filterItem();
        if (getBlockState().getBlock() instanceof LotGateBlock) {
            if (!ticket().open()) return OutletWait.LOT_STOP;
            if (!matchesChuteFilter(sample, item.getDefaultInstance())) return OutletWait.LOT_FILTER;
        }
        if (sample == Items.AIR) return entry == Direction.UP ? OutletWait.BAD_SAMPLE : OutletWait.BAD_SPLITTER;
        if (entry == Direction.UP && sample != null && !matchesChuteFilter(sample, item.getDefaultInstance()))
            return OutletWait.FILTER;
        return switch (loadStatus(level)) {
            case ACCEPTED -> OutletWait.QUEUED;
            case DEFERRED -> OutletWait.UNLOADED;
            case REJECTED -> entry == Direction.UP ? OutletWait.LOCKED : OutletWait.DRIVE;
        };
    }

    private boolean attached(BlockPos source, Direction rear) {
        return ConveyorGeometry.takesFromMachine(getBlockState(), worldPosition, source, rear);
    }

    /// A junction stores no entitlement or cargo reference. Only a real
    /// failed dispatch can ask for the other side's next turn.
    void waitingSide(Direction output) {
        if (!cargo.isEmpty() && entrySide == output && flatBelt() && output.getAxis().isHorizontal()
                && output.getAxis() != getBlockState().getValue(TransportBlock.FACING).getAxis()) inletWaiting = true;
    }

    /// A flush-mounted corner takes the actual first item from the sending tray.
    /// The rear inlet is still pulled by the belt and never injected a second time.
    void sideLoad(ServerLevel level, Direction output, WorkshopHatch.Tray tray) {
        if (!flatBelt() || !output.getAxis().isHorizontal()
                || output.getAxis() == getBlockState().getValue(TransportBlock.FACING).getAxis()
                || isRemoved() || tray.isEmpty()) return;
        if (!cargo.isEmpty()) {
            waitingSide(output);
            return;
        }
        if (yieldsToOpposite(level, output, true)) return;
        cargo = tray.removeItem(0, 1);
        entrySide = output.getOpposite();
        publish(level);
    }

    private boolean yieldsToOpposite(ServerLevel level, Direction output, boolean checkBelt) {
        if (entrySide == output.getOpposite()) {
            var peer = worldPosition.relative(output);
            if (available(level, peer)) {
                var source = present(level, peer);
                if (source instanceof ProcessBuffer tank && WorkshopHatch.source(level, tank, entrySide, null) != null)
                    return true;
                if (source == null && MechanicalPressBlock.waitingPlate(level, peer, entrySide)) return true;
                if (checkBelt && source instanceof TransportBlockEntity other && other.flatBelt()
                        && other.getBlockState().getValue(TransportBlock.FACING) == entrySide
                        && other.waitingForOutput(level.getGameTime())) return true;
            }
        }
        return false;
    }

    /// Unlike an ingot on an open belt, a solid batch at the mould is
    /// backed by its furnace's persisted tray. Never drop a piece on a
    /// blocked ribbon, or let an unrelated tap drain a neighbouring furnace.
    OutletWait takeCast(ServerLevel level, BlockPos valve, Direction output, WorkshopHatch.Tray tray) {
        if (!(getBlockState().getBlock() instanceof TransportBlock.Belt)) return OutletWait.INCOMPATIBLE;
        var status = intake(level, valve, tray.getItem(0).getItem());
        if (status != OutletWait.QUEUED) return status;
        if (!ComparatorOutput.canNotify(level, worldPosition) || getLevel() != level
                || level.getBlockState(worldPosition) != getBlockState()) return OutletWait.UNLOADED;
        if (getBlockState().getValue(TransportBlock.FACING) != output && yieldsToOpposite(level, output, true))
            return OutletWait.BELT;
        cargo = tray.removeItem(0, 1);
        entrySide = output.getOpposite();
        publish(level);
        return OutletWait.QUEUED;
    }

    /// 压机的成品只存放在 READY 状态，不增设中间箱或按刻轮询的方块实体。
    /// 和常规送料一样从实际入口出发，侧接弯道沿用同一套对侧让行规则。
    boolean receivePlate(ServerLevel level, BlockPos press, Direction output, boolean commit) {
        if (!(getBlockState().getBlock() instanceof TransportBlock.Belt)
                || getLevel() != level || level.getBlockState(worldPosition) != getBlockState()
                || intake(level, press, ContentRegistry.IRON_PLATE.get()) != OutletWait.QUEUED
                || !ComparatorOutput.canNotify(level, worldPosition)) return false;
        if (getBlockState().getValue(TransportBlock.FACING) != output && yieldsToOpposite(level, output, true)) return false;
        if (commit) {
            cargo = ContentRegistry.IRON_PLATE.get().getDefaultInstance();
            entrySide = output.getOpposite();
            publish(level);
        }
        return true;
    }

    /// 首冲前只看带端。运动中的件不能提前进机，名字、组件和多件异常货物不折成铁板。
    enum Billet {
        WAITING("moving"), READY("ready"), CUSTOM("port_tag"), MISMATCH("port_recipe"),
        MISALIGNED("rejected"), UNLOADED("unloaded"), COVERED("overhead"), EMPTY("empty");

        final String phase;
        Billet(String phase) { this.phase = phase; }
    }

    private boolean reservedByTool(ServerLevel level) {
        if (!flatBelt()) return false;
        var head = level.getBlockState(worldPosition.above());
        return rollingStock(head) != null || matchingDie(level, head) != null;
    }

    /// Do not rework freight already promised to another bay. A plain piece
    /// may change form only while it still belongs to this belt.
    boolean sealedCargo() { return sampleTrip != null || stockOrder != null; }

    private @Nullable CasingDie matchingDie(ServerLevel level, BlockState head) {
        return head.getBlock() instanceof CasingPressBlock && !sealedCargo()
                && present(level, worldPosition.above()) instanceof CasingDie die
                && die.source() != Items.AIR && plainCargo() == die.source() ? die : null;
    }

    @Nullable Item rollingStock(BlockState head) {
        return RollStandBlock.product(head, cargo) == null ? null : cargo.getItem();
    }

    Billet intakeReason(ServerLevel server, BlockPos press) {
        if (!(getBlockState().getBlock() instanceof TransportBlock.Belt) || !available(server, worldPosition)
                || getLevel() != server || isRemoved() || present(server, worldPosition) != this
                || server.getBlockState(worldPosition) != getBlockState()) return Billet.UNLOADED;
        if (!outlet(TransportBlock.output(getBlockState())).equals(press)) return Billet.MISALIGNED;
        if (!clear(server)) return Billet.COVERED;
        if (cargo.isEmpty()) return Billet.EMPTY;
        if (!cargo.is(Items.IRON_INGOT)) return Billet.MISMATCH;
        if (cargo.getCount() != 1 || !ItemStack.isSameItemSameComponents(cargo, Items.IRON_INGOT.getDefaultInstance()))
            return Billet.CUSTOM;
        if (reservedByTool(server)) return Billet.WAITING;
        if (!ComparatorOutput.canNotify(server, worldPosition)) return Billet.UNLOADED;
        return waitingForOutput(server.getGameTime()) ? Billet.READY : Billet.WAITING;
    }

    /// The arm is a consumer at the head of the belt, never a second
    /// extractor alongside a moving belt or a bypass around a raised stop.
    ItemStack pickAtMouth(ServerLevel level, BlockPos arm, @Nullable ItemStack required) {
        if (!(getBlockState().getBlock() instanceof TransportBlock.Belt)
                || !available(level, worldPosition) || present(level, worldPosition) != this
                || getLevel() != level || level.getBlockState(worldPosition) != getBlockState()
                || !outlet(TransportBlock.output(getBlockState())).equals(arm)
                || !clear(level) || !waitingForOutput(level.getGameTime()) || cargo.getCount() != 1
                || !ComparatorOutput.canNotify(level, worldPosition)) return ItemStack.EMPTY;
        if (reservedByTool(level)) return ItemStack.EMPTY;
        if (required == null) return cargo.copy();
        if (!ItemStack.isSameItemSameComponents(required, cargo)) return ItemStack.EMPTY;
        ItemStack taken = cargo;
        cargo = ItemStack.EMPTY;
        recordDelivery(level, taken.getItem());
        publish(level);
        return taken;
    }

    /// A drop head feeds the center of a horizontal belt, never a ramp, lift,
    /// or side of an unrelated machine. Publish the one real part only after
    /// its carrier has withdrawn it; use the same arriving pose as a chute.
    boolean fromDropHead(ServerLevel l, BlockPos head, ItemStack part, boolean insert) {
        if (part.isEmpty() || (insert && part.getCount()!=1) || !flatBelt() || !cargo.isEmpty()
                || !worldPosition.above().equals(head) || !available(l,worldPosition)
                || l!=getLevel() || isRemoved() || present(l,worldPosition)!=this
                || !(l.getBlockState(head).getBlock() instanceof AssemblyOutfeedBlock)
                || !ComparatorOutput.canNotify(l,worldPosition)) return false;
        if (insert) {
            cargo=part;
            entrySide=Direction.UP;
            publish(l);
        }
        return true;
    }

    /// Every parcel must come out of the mouth of this formed plant, never
    /// from an internal face or a neighbouring appearance-only frame.
    boolean receiveLunarCell(ServerLevel level,BlockPos port,Direction output,ItemStack one,boolean commit){
        if(!port.relative(output).equals(worldPosition)||one.getCount()!=1
                || !one.is(ContentRegistry.CHARGED_MOON_CELL.get())
                || !LunariumPart.Socket.outletTo(level,port,output))return false;
        if(output.getAxis().isHorizontal())return receivePick(level,port,output,one,commit);
        if(output!=Direction.DOWN || !flatBelt() || !cargo.isEmpty() || getLevel()!=level
                || !available(level,worldPosition)||present(level,worldPosition)!=this
                || loadStatus(level)!=Handoff.ACCEPTED || !ComparatorOutput.canNotify(level,worldPosition))return false;
        if(commit){cargo=one;entrySide=Direction.UP;publish(level);}
        return true;
    }

    boolean receiveMelt(ServerLevel level,BlockPos tap,Direction output,ItemStack one,boolean commit){
        if(!tap.relative(output).equals(worldPosition) || one.getCount()!=1
                || InductionHearth.Mouth.exposed(level,tap,output,false)==null)return false;
        if(output.getAxis().isHorizontal())return receivePick(level,tap,output,one,commit);
        if(output!=Direction.DOWN || !flatBelt() || !cargo.isEmpty() || getLevel()!=level
                || !available(level,worldPosition)||present(level,worldPosition)!=this
                || loadStatus(level)!=Handoff.ACCEPTED || !ComparatorOutput.canNotify(level,worldPosition))return false;
        if(commit){
            cargo=one;
            entrySide=Direction.UP;
            publish(level);
        }
        return true;
    }

    boolean receiveFired(ServerLevel l,BlockPos bed,Direction exit,ItemStack one,boolean commit){
        if(one.getCount()!=1||!bed.relative(exit).equals(worldPosition)||!FiringTower.exposed(l,bed,exit,FiringTower.DRAW))return false;
        var state=PowerCableBlock.loaded(l,bed);
        if(state==null||!(state.getBlock() instanceof FiringTower.Port))return false;
        if(exit==state.getValue(FiringTower.FACE))return receivePick(l,bed,exit,one,commit);
        if(exit!=Direction.DOWN||!flatBelt()||!cargo.isEmpty()||l!=getLevel()||isRemoved()
                ||!available(l,worldPosition)||present(l,worldPosition)!=this||loadStatus(l)!=Handoff.ACCEPTED
                ||!ComparatorOutput.canNotify(l,worldPosition))return false;
        if(commit){cargo=one;entrySide=Direction.UP;publish(l);}return true;
    }

    boolean receiveWashCut(ServerLevel l,BlockPos bed,Direction exit,ItemStack one,boolean commit){
        if(one.getCount()!=1||!bed.relative(exit).equals(worldPosition))return false;
        var part=WashLanding.part(l,bed);
        if(part==null||!part.exposed(exit))return false;
        if(exit==part.state().getValue(GravityWash.Deck.FACING))return receivePick(l,bed,exit,one,commit);
        if(exit!=Direction.DOWN||!flatBelt()||!cargo.isEmpty()||l!=getLevel()||isRemoved()
                ||!available(l,worldPosition)||present(l,worldPosition)!=this||loadStatus(l)!=Handoff.ACCEPTED
                ||!ComparatorOutput.canNotify(l,worldPosition))return false;
        if(commit){cargo=one;entrySide=Direction.UP;publish(l);}
        return true;
    }

    boolean receiveWarehouse(ServerLevel level,WarehouseGate gate,Direction output,ItemStack one,boolean commit){
        var mouth=gate.getBlockPos();
        if(one.getCount()!=1 || !mouth.relative(output).equals(worldPosition)
                || WarehouseDispatch.mouth(level,gate,output,true)==null)return false;
        if(output.getAxis().isHorizontal())return receivePick(level,mouth,output,one,commit);
        if(output!=Direction.DOWN || !flatBelt() || !cargo.isEmpty() || getLevel()!=level
                || !available(level,worldPosition)||present(level,worldPosition)!=this
                || loadStatus(level)!=Handoff.ACCEPTED || !ComparatorOutput.canNotify(level,worldPosition))return false;
        if(commit){cargo=one;entrySide=Direction.UP;publish(level);}
        return true;
    }

    /// The high tipper feeds a same-height horizontal belt through its
    /// actual formed mouth. This is the commit point for one raw ore unit.
    /// A bucket tips a single real parcel into the opening of its adjacent chute.
    boolean bucketMouth(ServerLevel level,BlockPos head,Direction outward,ItemStack piece,boolean commit){
        if(!head.relative(outward).equals(worldPosition)||!available(level,worldPosition)
          ||present(level,worldPosition)!=this||isRemoved()||getLevel()!=level||!getBlockState().is(ContentRegistry.CHUTE.get())
          ||piece.getCount()!=1||!piece.is(BucketFlight.BULK)||!cargo.isEmpty()||chuteHold(level)!=null
          ||!matchesChuteFilter(filterItem(),piece)||!ComparatorOutput.canNotify(level,worldPosition))return false;
        if(commit){cargo=piece;entrySide=outward.getOpposite();publish(level);}
        return true;
    }

    boolean receivePitOre(ServerLevel level,BlockPos mouth,Direction out,ItemStack piece,boolean commit){
        if(!flatBelt()||!mouth.relative(out).equals(worldPosition)
                ||!(piece.is(Items.RAW_COPPER)||piece.is(Items.RAW_IRON))
                ||!PitWorks.openTip(level,mouth,out))return false;
        return receivePick(level,mouth,out,piece,commit);
    }

    boolean receivePick(ServerLevel level, BlockPos arm, Direction output, ItemStack one, boolean commit) {
        if (!(getBlockState().getBlock() instanceof TransportBlock.Belt) || !output.getAxis().isHorizontal()
                || !available(level, worldPosition) || present(level, worldPosition) != this
                || getLevel() != level || level.getBlockState(worldPosition) != getBlockState()
                || !arm.relative(output).equals(worldPosition) || one.getCount() != 1
                || intake(level, arm, one.getItem()) != OutletWait.QUEUED
                || !ComparatorOutput.canNotify(level, worldPosition)) return false;
        if (getBlockState().getValue(TransportBlock.FACING) != output && yieldsToOpposite(level, output, true)) return false;
        if (commit) {
            cargo = one;
            entrySide = output.getOpposite();
            publish(level);
        }
        return true;
    }

    // Exact provenance for the native press handoff picture. This is not
    // inventory, persisted state, another tick, or a source filter.
    private @Nullable ItemStack pressRollerParcel;
    public boolean pressRollerArrival(){return pressRollerParcel!=null&&pressRollerParcel==cargo;}
    private record PortParcel(ItemStack item, Direction entry,@Nullable ItemStack pressParcel) {}
    private @Nullable SnapshotJournal<PortParcel> portJournal;

    /// Ordinary flat transport. Lift/merge gates and slopes retain their
    /// existing ownership and cannot be exposed by a transactional socket.
    boolean transactionalBelt(ServerLevel level) {
        return !isRemoved() && getLevel()==level && flatBelt() && available(level,worldPosition)
                && present(level,worldPosition)==this && level.getBlockState(worldPosition)==getBlockState()
                && ComparatorOutput.canNotify(level,worldPosition);
    }

    ItemResource portParcel(ServerLevel level, BlockPos socket) {
        if (!transactionalBelt(level) || !available(level,socket) || !clear(level)
                || !outlet(TransportBlock.output(getBlockState())).equals(socket)
                || !waitingForOutput(level.getGameTime()) || cargo.getCount()!=1
                || sealedCargo() || reservedByTool(level)) return ItemResource.EMPTY;
        return ItemResource.of(cargo);
    }

    private SnapshotJournal<PortParcel> portJournal() {
        if (portJournal==null) portJournal=new SnapshotJournal<>() {
            @Override protected PortParcel createSnapshot() { return new PortParcel(cargo,entrySide,pressRollerParcel); }
            @Override protected void revertToSnapshot(PortParcel saved) {
                cargo=saved.item();
                entrySide=saved.entry();
                pressRollerParcel=saved.pressParcel();
            }
            @Override protected void onRootCommit(PortParcel before) {
                if (getLevel() instanceof ServerLevel server && transactionalBelt(server)
                        && (before.item()!=cargo || before.entry()!=entrySide)) {
                    if (!before.item().isEmpty() && before.item()!=cargo) recordDelivery(server,before.item().getItem());
                    publish(server);
                }
            }
        };
        return portJournal;
    }

    boolean portInsert(ServerLevel level,BlockPos socket,Direction out,ItemResource resource,TransactionContext tx) {
        if (resource.isEmpty() || !transactionalBelt(level) || !available(level,socket)) return false;
        var one=resource.toStack(1);
        if (!receivePick(level,socket,out,one,false)) return false;
        portJournal().updateSnapshots(tx);
        cargo=one;
        entrySide=out.getOpposite();
        var source=level.getBlockState(socket);
        pressRollerParcel=one.is(ContentRegistry.IRON_PLATE.get())&&one.isComponentsPatchEmpty()
                &&source.getBlock() instanceof PressBedTransferBlock
                &&source.getValue(PressBedTransferBlock.FITTED)
                &&source.getValue(PressBedTransferBlock.FACING)==out
                &&!source.is(ContentRegistry.HALL_PRESS_INTAKE.get())
                &&!source.getValueOrElse(PressBedTransferBlock.INBOUND,false)
                &&!VoxelPlantBlock.joined(source,out)?one:null;
        return true;
    }

    boolean portExtract(ServerLevel level,BlockPos socket,ItemResource resource,TransactionContext tx) {
        if (resource.isEmpty() || !resource.equals(portParcel(level,socket))) return false;
        portJournal().updateSnapshots(tx);
        cargo=ItemStack.EMPTY;
        return true;
    }

    /// Retain the identity of the piece that actually reached this belt,
    /// not a preview copy, a proposed withdrawal or a part still in the claw.
    void sampleSent(ServerLevel server, SampleIntake lab) {
        if (!isRemoved() && !cargo.isEmpty()) {
            sampleTrip = ResearchLedger.get(server).dispatch.sent(server, lab, cargo);
            if (sampleTrip != null) server.blockEntityChanged(worldPosition);
        }
    }

    boolean takeBillet(ServerLevel server, BlockPos press) {
        if (intakeReason(server, press) != Billet.READY) return false;
        cargo = ItemStack.EMPTY;
        recordDelivery(server, Items.IRON_INGOT);
        publish(server);
        return true;
    }

    private Component readIntake(ServerLevel server, Direction entry, @Nullable Item sample) {
        var source = inlet(entry);
        String location = entry == Direction.UP ? "above" : source.getY() > worldPosition.getY() ? "raised" : "rear";
        String prefix = STATUS + "intake.";
        String phase = intakePhase(server, source, entry, sample);
        return Component.translatable(prefix + location, Component.translatable(prefix + phase));
    }

    /// 只看主动取料口，转弯或侧向来货由上游推入。
    private static String intakePhase(ServerLevel server, BlockPos source, Direction entry, @Nullable Item sample) {
        if (!available(server, source)) return "unavailable";
        var endpoint = present(server, source);
        if (endpoint == null) return server.getBlockState(source).hasBlockEntity() ? "unavailable" : "push";
        if (sample != null && endpoint.getBlockState() != server.getBlockState(source)) return "unavailable";
        if (entry == Direction.UP && endpoint instanceof AbstractFurnaceBlockEntity furnace && furnacePort(furnace)) {
            if (furnaceReturnSlot(furnace, sample) >= 0) return "stock";
            return sample == null ? "furnace" : "filtered";
        }
        if (endpoint instanceof StockGateEntity gate) return gate.intake(server, entry.getOpposite(), sample);
        if (endpoint instanceof BandingEntity press) return press.outlet(server, sample);
        if (endpoint instanceof StackerEntity crane) return crane.outlet(server, sample);
        var box = endpoint instanceof ProcessBuffer buffer
                ? WorkshopHatch.source(server, buffer, entry.getOpposite(), sample) : storage(server, endpoint);
        if (box != null && sample != null) {
            for (int slot = 0; slot < box.getContainerSize(); slot++) {
                if (matchesChuteFilter(sample, box.getItem(slot))) return "stock";
            }
            return "filtered";
        }
        if (box != null) return box.isEmpty() ? "empty" : "stock";
        var state = endpoint.getBlockState();
        if (endpoint instanceof ProcessBuffer tank && (state.getBlock() instanceof WireMillBlock
                || state.getBlock() instanceof SwageBlock
                || state.getBlock() instanceof AnnealingRollBlock
                || state.getBlock() instanceof MineralMillBlock || state.getBlock() instanceof HydroHoistBlock
                || state.getBlock() instanceof CrystalPanBlock
                || state.getBlock() instanceof CoppiceMillBlock
                || state.getBlock() instanceof CharcoalKilnBlock
                || state.getBlock() instanceof BlastFoundryBlock
                || state.getBlock() instanceof ElectricWorkshopBlock
                || state.getBlock() instanceof CrystalRetortBlock
                || state.getBlock() instanceof MoonInfuserBlock)) {
            var faces = MachinePorts.resolve(server, source, state);
            if (faces.side(MachinePorts.Role.PRODUCT) != entry.getOpposite()
                    && (state.getBlock() instanceof HydroHoistBlock || state.getBlock() instanceof CrystalPanBlock
                        || state.getBlock() instanceof CoppiceMillBlock
                        || faces.side(MachinePorts.Role.BYPRODUCT) != entry.getOpposite())) return "port";
            return sample != null && WorkshopHatch.source(server, tank, entry.getOpposite(), null) != null
                    ? "filtered" : "machine";
        }
        return WorksCrateBlock.dock(state) || state.is(Blocks.CHEST) ? "unavailable" : "push";
    }

    Component withCargo(Component message) {
        return cargo.isEmpty() ? message : Component.translatable(STATUS + "summary", cargo.getHoverName(), message);
    }

    /// 上方能接货才需查看传动，不让断电掩盖了堵料。
    @Nullable Component liftStop(ServerLevel server, boolean atLimit) {
        if (cargo.isEmpty()) return null;
        boolean arrived = waitingForOutput(server.getGameTime());
        if (arrived) {
            int landing = landingRoute(server);
            if (landing == LandingDispatch.WAIT || landing == BUSY_LANDING)
                return withCargo(Component.translatable("status.veilmatics.landing.held"));
            if (landing >= 0) return null;
        }
        String phase = arrived ? outletPhase(server, Direction.UP, atLimit) : "moving";
        if (phase.equals("ready")) return null;
        if (phase.equals("missing") || phase.equals("rejected")) phase = atLimit ? "lift_ceiling" : "lift_outlet";
        return withCargo(Component.translatable(STATUS + phase));
    }

    /// 只看交接面，不沿提升机找传动轴，也不打开未生成战利品的箱子。
    private String outletPhase(ServerLevel server, Direction output, boolean atLimit) {
        BlockPos target = outlet(output);
        if (!available(server, target)) return "unloaded";
        var targetState = server.getBlockState(target);
        if (targetState.getBlock() instanceof MechanicalPressBlock press) {
            if (MechanicalPressBlock.intake(server, target, targetState.getValue(MechanicalPressBlock.FACING))
                    != output.getOpposite()) return "port_face";
            var billet = intakeReason(server, target);
            if (billet != Billet.READY) return billet.phase;
            return press.billetStatus(server, target, targetState);
        }
        boolean descending = output.getAxis().isHorizontal() && server.isEmptyBlock(target);
        if (descending) {
            target = target.below();
            if (!server.isInWorldBounds(target)) return "missing";
        }
        var endpoint = present(server, target);
        if (endpoint == null) return "missing";
        if (endpoint instanceof TransportBlockEntity next) {
            var receiver = next.getBlockState();
            boolean lift = receiver.getBlock() instanceof TransportBlock.Lift;
            if (lift && atLimit) return "lift_ceiling";
            if (descending && target.getY() < worldPosition.getY()
                    && (next.slope() != TransportBlock.Slope.DOWN || TransportBlock.output(receiver) != output))
                return "descent";
            if (!next.cargo.isEmpty()) return "occupied";
            if (receiver.getBlock() instanceof LotGateBlock && ConveyorGeometry.admits(receiver, output, descending, false)) {
                if (!next.ticket().open()) return "lot_stop";
                if (!matchesChuteFilter(next.filterItem(), cargo)) return "lot_filter";
            }
            if (!next.fits(server, this, output, descending)) {
                if (!descending && output != Direction.UP && receiver.is(ContentRegistry.CHUTE.get())) {
                    var sample = next.filterItem();
                    if (sample != null && !matchesChuteFilter(sample, cargo)) {
                        if (sample == Items.AIR || !cargo.is(sample)) return "chute_rejected";
                        /// 分流器只比物品种类，同种货到了筛料滑道还须是普通件。
                        var hold = next.chuteHold(server);
                        return hold == null ? "chute_plain" : hold.key;
                    }
                }
                if (!descending && receiver.is(ContentRegistry.SPLITTER.get()) && next.splitterInlet(this, output)
                        && next.filterItem() == Items.AIR) return "invalid_splitter";
                return "rejected";
            }
            if (lift && output != Direction.UP) return "lift";
            var hold = next.chuteHold(server);
            return hold == null ? "ready" : hold.key;
        }
        if (descending) return "missing";
        if (endpoint instanceof FreightHubEntity hub)
            return flatBelt() && hub.incoming(server, worldPosition, cargo, sampleTarget(server), assemblyTarget()).room() > 0 ? "ready" : "full";
        if (endpoint instanceof RopeLoaderEntity loader)
            return flatBelt() && !descending && loader.accepts(server, worldPosition, cargo) ? "ready" : "full";
        if (endpoint instanceof CellDockEntity dock)
            return flatBelt() && dock.receive(server, cargo, output.getOpposite(), false) ? "ready" : "full";
        if (endpoint instanceof SampleIntake lab)
            return cargo.getCount() == 1 && lab.receiveFromBelt(server, cargo, false, output.getOpposite()) ? "ready" : "full";
        if (endpoint instanceof AssemblyBed jig) return jig.receive(server, output.getOpposite(), -1, cargo, false) >= 0 ? "ready" : "full";
        if (endpoint instanceof BandingEntity press) return press.inlet(server, cargo);
        if (endpoint instanceof StackerEntity crane) return crane.inlet(server, cargo);
        if(endpoint instanceof BarFeedTray rack){
            if(sealedCargo()&&!addressedToShop(rack.getBlockPos()))return "port_tag";
            if(!flatBelt()||!BarRackCall.port(rack,output))return "port_face";
            if(cargo.getCount()!=1||BarFeedCradle.shape(cargo)==0||!cargo.isComponentsPatchEmpty())return "port_recipe";
            return BarRackCall.accept(rack,output,cargo,false)?"ready":"full";
        }
        if(endpoint instanceof ProcessBuffer aperture && aperture.getBlockState().getBlock() instanceof MachiningPortBlock && sealedCargo() && !addressedToShop(aperture.getBlockPos()))return "port_recipe";
        if (endpoint instanceof ProcessBuffer tank && (tank.getBlockState().getBlock() instanceof MachiningPortBlock
                || tank.getBlockState().getBlock() instanceof WireMillBlock
                || tank.getBlockState().getBlock() instanceof SwageBlock
                || tank.getBlockState().getBlock() instanceof GlassworksBlock.Mouth
                || tank.getBlockState().getBlock() instanceof MineralMillBlock
                || tank.getBlockState().getBlock() instanceof CharcoalKilnBlock
                || tank.getBlockState().getBlock() instanceof BlastFoundryBlock
                || tank.getBlockState().getBlock() instanceof InductionHearth.Mouth
                || tank.getBlockState().getBlock() instanceof GravityWash.Deck
                || tank.getBlockState().getBlock() instanceof FoundryRegenerator || tank.getBlockState().getBlock() instanceof FiringTower || tank.getBlockState().getBlock() instanceof FiringTower.Port
                || tank.getBlockState().getBlock() instanceof LunariumPart.Socket
                || tank.getBlockState().getBlock() instanceof MoonInfuserBlock
                || tank.getBlockState().getBlock() instanceof ElectricWorkshopBlock
                || tank.getBlockState().getBlock() instanceof CrystalRetortBlock
                || tank.getBlockState().getBlock() instanceof SteamGeneratorBlock))
            return (tank.getBlockState().getBlock() instanceof InductionHearth.Mouth || tank.getBlockState().getBlock() instanceof GravityWash.Deck || tank.getBlockState().getBlock() instanceof FoundryRegenerator || tank.getBlockState().getBlock() instanceof FiringTower || tank.getBlockState().getBlock() instanceof FiringTower.Port) && sealedCargo()
                    ? WorkshopHatch.Admission.CUSTOM.phase
                    : WorkshopHatch.admission(server, tank, output.getOpposite(), cargo, false).phase;
        if(endpoint instanceof DressingTable bed)return sealedCargo()?"port_tag":bed.admit(server,output.getOpposite(),cargo,false)?"ready":"full";
        if(endpoint instanceof WarehouseGate gate)
            return sealedCargo()?"port_tag":WarehouseDispatch.mouth(server,gate,output.getOpposite(),false)==null?"port_face"
                    :!gate.allows(cargo)?"port_recipe":gate.empty()?"ready":"full";
        if (output != Direction.UP && endpoint instanceof AbstractFurnaceBlockEntity furnace && furnacePort(furnace))
            return handoffToFurnace(server, furnace, output.getOpposite(), false).readout("furnace");
        if (endpoint instanceof CrafterBlockEntity crafter && crafterPort(crafter, output))
            return crafterSlot(crafter) < 0 ? "crafter" : "crafter_ready";
        if (endpoint instanceof HopperBlockEntity hopper && hopperTurn(hopper, output))
            return handoffToHopper(server, hopper, output.getOpposite(), false).readout("hopper_turn");
        var box = storage(server, endpoint);
        if (box == null) return paired(endpoint.getBlockState()) ? "double_chest" : "missing";
        return handoffToBox(server, target, box, false).readout("full");
    }

    /// Store the fixed outlets in unused high bits of the existing cursor,
    /// without an extra array, per-tick neighbour scan or field on every belt.
    int indexMask() {
        return getBlockState().getBlock() instanceof TransportBlock.Splitter ? selector >>> 2 : 0;
    }

    int duePort() { return SplitIndex.due(selector); }

    boolean indexOutlets(ServerLevel server, int mask) {
        if ((mask != 0 && !SplitIndex.valid(mask)) || filter != null || isRemoved() || level != server
                || !(getBlockState().getBlock() instanceof TransportBlock.Splitter)
                || present(server, worldPosition) != this) return false;
        if (mask == indexMask()) return true;
        selector = mask << 2;
        wakeInput();
        server.blockEntityChanged(worldPosition);
        var state = getBlockState();
        server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        return true;
    }

    enum SplitMode { ROUND_ROBIN, FRONT_FIRST, WAITING, INDEXED }

    private enum Handoff {
        ACCEPTED, REJECTED, DEFERRED;

        static Handoff of(boolean accepted) {
            return accepted ? ACCEPTED : REJECTED;
        }

        String readout(String refusal) {
            return switch (this) {
                case ACCEPTED -> "ready";
                case REJECTED -> refusal;
                case DEFERRED -> "deferred";
            };
        }
    }

    /// 邻区未激活时不能把未知的信号或主路容量当作溢流。
    SplitMode splitMode(ServerLevel server) {
        if (!server.isAreaLoaded(worldPosition, 2)) return SplitMode.WAITING;
        if (indexMask() != 0) return SplitMode.INDEXED;
        if (!server.hasNeighborSignal(worldPosition)) return SplitMode.ROUND_ROBIN;
        var front = worldPosition.relative(TransportBlock.output(getBlockState()));
        if (!available(server, front)) return SplitMode.WAITING;
        var state = server.getBlockState(front);
        if (paired(state) && storage(server, present(server, front)) == null) return SplitMode.WAITING;
        return SplitMode.FRONT_FIRST;
    }

    void advance(ServerLevel server, Direction output) {
        if (isRemoved() || (!cargo.isEmpty() && server.getGameTime() < readyAt)) return;
        if (cargo.isEmpty() && getBlockState().getBlock() instanceof LandingHeadBlock) return;
        if (getBlockState().getBlock() instanceof LotGateBlock && !ticket().open()) return;
        boolean drum = getBlockState().getBlock() instanceof PairingDrumBlock;
        if (drum && (cargo.isEmpty() || !server.isAreaLoaded(worldPosition, 1)
                || server.hasNeighborSignal(worldPosition))) return;
        if (cargo.isEmpty() && idlePulls > 0) {
            idlePulls--;
            return;
        }
        Item sample = filterItem();
        if (sample == Items.AIR || !available(server, worldPosition) || !clear(server)) return;
        if (getBlockState().getBlock() instanceof LotGateBlock && !cargo.isEmpty()
                && !matchesChuteFilter(sample, cargo)) return;
        if (cargo.isEmpty()) {
            /// 上次有货可取却被红石锁住。解锁的这一拍直接重选槽，不沿用旧库存。
            if (idlePulls == CHECK_CHUTE_FIRST) {
                if (chuteHold(server) != null) return;
                wakeInput();
            }
            Direction entry = output.getOpposite();
            pull(server, inlet(entry), entry, sample);
            return;
        }
        if (output == Direction.DOWN && chuteHold(server) != null) return;
        // All retrofits share this single upper-cell query. The belt remains
        // the sole owner throughout. A formed product no longer matches the
        // die, even if it spends many ticks waiting for a free exit.
        var crown = flatBelt() ? server.getBlockState(worldPosition.above()) : null;
        var formed = crown == null ? null : RollStandBlock.product(crown, cargo);
        if (formed != null) {
            var before = cargo;
            var bed = getBlockState();
            var spindle = RollStandBlock.index(server, worldPosition.above(), crown, bed);
            if (spindle == null || cargo != before || isRemoved() || getBlockState() != bed
                    || RollStandBlock.product(crown, cargo) != formed) return;
            cargo = formed.getDefaultInstance();
            millParcel=cargo;leftMill=false;
            server.blockEntityChanged(worldPosition);
            spindle.worked(server, formed);
        } else if (crown != null && crown.getBlock() instanceof CasingPressBlock) {
            var die = matchingDie(server, crown);
            if (die != null) {
                var before = cargo;
                var bed = getBlockState();
                formed = die.result();
                if (!die.index(server, bed, crown) || isRemoved() || getBlockState() != bed
                        || cargo != before || die != matchingDie(server, crown) || die.result() != formed) return;
                cargo = formed.getDefaultInstance();
                server.blockEntityChanged(worldPosition);
                die.worked(server);
            }
        }
        Item dispatched = cargo.getItem();
        boolean moved;
        if (getBlockState().getBlock() instanceof TransportBlock.Splitter) moved = split(server, output, sample);
        else if (crown != null && crown.getBlock() instanceof SpurArmBlock)
            moved = withFork(server, output);
        else moved = output == Direction.UP ? raise(server) : push(server, output);
        if (moved) {
            if (drum) selector = indexPlate().delivered(entrySide == output.getCounterClockWise()).packed();
            recordDelivery(server, dispatched);
            publish(server);
        } else if (formed != null && !isRemoved()) {
            // Do not restart the already completed hand-off timer.
            var bed = getBlockState();
            server.sendBlockUpdated(worldPosition, bed, bed, Block.UPDATE_CLIENTS);
        }
    }

    /// A retrofit does not own the cell's cargo. Only the normal delivery
    /// path can remove it. A deferred transaction must not get a second try.
    private boolean withFork(ServerLevel level, Direction through) {
        var top = worldPosition.above();
        if (!(present(level, top) instanceof SpurArmEntity arm)
                || !SpurArmBlock.fits(arm.getBlockState(), getBlockState())) return push(level, through);
        var side = arm.getBlockState().getValue(SpurArmBlock.FACING);
        if (SpurArmBlock.bypass(level, top) || !SpurArmBlock.connected(level, top, side)) {
            arm.denied(level, 0);
            return push(level, through);
        }
        if (SpurArmBlock.sampling(arm.getBlockState())) return sampleBranch(level, arm, through, side);
        boolean branch = arm.branchDue();
        var result = offer(level, branch ? side : through);
        boolean retry = result == Handoff.REJECTED && arm.permitsOverflow();
        if (retry) {
            branch = !branch;
            result = offer(level, branch ? side : through);
        }
        if (result != Handoff.ACCEPTED) {
            int mask = retry ? SpurArmEntity.MAIN_STOP | SpurArmEntity.SIDE_STOP
                    : branch ? SpurArmEntity.SIDE_STOP : SpurArmEntity.MAIN_STOP;
            arm.denied(level, result == Handoff.REJECTED ? mask : 0);
            return false;
        }
        if (!arm.isRemoved()) arm.delivered(level, branch);
        return true;
    }

    /// Only the piece under the reader can leave the bus. A covered bill,
    /// a reserved specimen or a blocked spur all keep their original route.
    private boolean sampleBranch(ServerLevel level, SpurArmEntity arm, Direction through, Direction side) {
        var part = plainCargo();
        int stops = SpurArmEntity.MAIN_STOP;
        if (sampleTrip == null && stockOrder == null && part != null) {
            if (present(level, worldPosition.relative(side)) instanceof TransportBlockEntity next && !next.hasCargo()) {
                var line = SupplyLine.follow(level, worldPosition, side);
                var project = line.suppliesSamples() ? ResearchLedger.get(level).tech() : null;
                var lab = project != null && StudyFeed.demand(level, project.id(), part) == StudyFeed.OPEN
                        ? StudyFeed.intake(level, line, part).endpoint() : null;
                // A live analysis request gets first refusal. An explicit
                // shelf can take a different piece (or the spare) even while
                // the factory has no research project selected.
                var bay = lab == null ? RestockCall.passing(level, line, part).callTarget() : null;
                if (lab != null || bay != null) {
                    ItemStack held = cargo;
                    var handoff = offer(level, side);
                    if (handoff == Handoff.ACCEPTED) {
                        if (next.cargo == held) {
                            if (lab != null) next.sampleSent(level, lab);
                            else if (bay != null) next.assemblySent(level, bay, !(line.endpoint() instanceof FreightHubEntity));
                        }
                        if (!arm.isRemoved()) arm.delivered(level, true);
                        return true;
                    }
                    if (handoff != Handoff.REJECTED) return false;
                    stops |= SpurArmEntity.SIDE_STOP;
                }
            }
        }
        var handoff = offer(level, through);
        if (handoff != Handoff.ACCEPTED) {
            arm.denied(level, handoff == Handoff.REJECTED ? stops : 0);
            return false;
        }
        if (!arm.isRemoved()) arm.delivered(level, false);
        return true;
    }

    private boolean split(ServerLevel server, Direction front, @Nullable Item sample) {
        if (sample != null) return splitMatch(cargo, sample) ? push(server, front) : rotate(server, front, true);
        return switch (splitMode(server)) {
            case ROUND_ROBIN -> FurnaceFuelPort.ordinary(cargo)
                    && server.getBlockState(worldPosition.above()).is(ContentRegistry.FUEL_BALANCER.get())
                    ? stoke(server, front) : rotate(server, front, false);
            case INDEXED -> {
                int before = selector, due = duePort();
                boolean accepted = push(server, SplitIndex.side(front, due));
                if (accepted && selector == before) selector = (before & ~3) | ((due + 1) % 3);
                yield accepted;
            }
            case FRONT_FIRST -> switch (offer(server, front)) {
                case ACCEPTED -> true;
                case REJECTED -> rotate(server, front, true);
                case DEFERRED -> false;
            };
            case WAITING -> false;
        };
    }

    private FuelBalancerBlock.@Nullable Stroke fuelStroke;

    public FuelBalancerBlock.@Nullable Stroke fuelStroke() { return fuelStroke; }

    /// Only the real accepting branch gets an indicator stroke. A rejected
    /// handoff can try another open branch, a deferred handoff must wait.
    private boolean stoke(ServerLevel server, Direction front) {
        long now = server.getGameTime();
        if (fuelStroke != null && fuelStroke.side() == null && now < fuelStroke.at()) return false;
        int[] reserve = new int[3];
        for (int i = 0; i < 3; ++i)
            reserve[i] = FuelBalancerBlock.reserve(server, worldPosition, SplitIndex.side(front, i), cargo);
        for (int attempt = 0; attempt < 3; ++attempt) {
            int port = FuelPriority.choose(reserve, selector);
            if (port < 0) break;
            Direction exit = SplitIndex.side(front, port);
            switch (offer(server, exit)) {
                case ACCEPTED -> {
                    if (indexMask() == 0) selector = (port + 1) % 3;
                    fuelStroke = new FuelBalancerBlock.Stroke(exit, now);
                    return true;
                }
                case DEFERRED -> { return false; }
                case REJECTED -> reserve[port] = FuelPriority.CLOSED;
            }
        }
        // An idle fork does not re-walk up to three lanes every tick.
        fuelStroke = new FuelBalancerBlock.Stroke(null, now + 4);
        return false;
    }

    /// 只有轮转送货成功才移动游标，优先直行不打断两侧交替。
    private boolean rotate(ServerLevel server, Direction front, boolean sidesOnly) {
        for (int i = 0; i < 3; i++) {
            int port = (selector + i) % 3;
            if (sidesOnly && port == 0) continue;
            Direction side = SplitIndex.side(front, port);
            if (push(server, side)) {
                selector = (port + 1) % 3;
                return true;
            }
        }
        return false;
    }

    /// An exact keyed stop wins over a catch-all. Saturation blocks upstream;
    /// a redstone bypass explicitly frees the parcel for the next floor.
    private int landingRoute(ServerLevel server) {
        int mask = getBlockState().getValue(TransportBlock.Lift.LANDINGS);
        if (mask == 0) return LandingDispatch.RISE;
        int selected = 0, plain = 0, ready = 0;
        for (int i = 0; i < 4; i++) {
            int bit = 1 << i;
            if ((mask & bit) == 0) continue;
            Direction side = TransportBlock.Lift.direction(i);
            BlockPos other = worldPosition.relative(side);
            if (!available(server, other) || !server.isAreaLoaded(other, 2)) return LandingDispatch.WAIT;
            var state = server.getBlockState(other);
            if (!(state.getBlock() instanceof LandingHeadBlock) || state.getValue(TransportBlock.FACING) != side)
                continue;
            if (SignalLanes.held(server,other)) continue;
            if (!(present(server, other) instanceof TransportBlockEntity head)
                    || head.getBlockState() != state || head.isRemoved()) return LandingDispatch.WAIT;
            var key = head.filterItem();
            if (key == Items.AIR || (key == null && state.getValue(LandingHeadBlock.KEYED)))
                return LandingDispatch.WAIT;
            if (key == null) plain |= bit;
            else if (matchesChuteFilter(key, cargo)) selected |= bit;
            if (head.cargo.isEmpty() && !state.getValue(TransportBlock.OCCUPIED)) ready |= bit;
        }
        int route = LandingDispatch.route(selected, plain, ready, selector);
        return route == LandingDispatch.WAIT ? BUSY_LANDING : route;
    }

    private boolean unloadAtFloor(ServerLevel server, int bay) {
        Direction side = TransportBlock.Lift.direction(bay);
        var target = worldPosition.relative(side);
        if (!(present(server, target) instanceof TransportBlockEntity receiver)
                || receiver.acceptance(server, this, side, false) != Handoff.ACCEPTED) return false;
        var drive = TransportBlock.Lift.draw(server, worldPosition, false);
        if (drive == null || !drive.running() || isRemoved() || cargo.isEmpty()
                || present(server, target) != receiver || !(receiver.getBlockState().getBlock() instanceof LandingHeadBlock))
            return false;
        if (deliver(server, side, false, receiver) != Handoff.ACCEPTED) return false;
        selector = (bay + 1) & 3;
        return true;
    }

    /// A missing chunk or an unreadable key also makes dispatch wait. Only a
    /// known, occupied landing is a mechanical refusal.
    private static final int BUSY_LANDING = -3;
    private enum LiftStep { SENT, REST, REFUSED }

    public boolean liftBlocked() {
        return liftRefusals == 2;
    }

    /// Observe the real attempt, never query a second container or motor.
    /// Publish just the two edges. A normal handoff clears the stop for free.
    private boolean raise(ServerLevel server) {
        var step = liftStep(server);
        if (step == LiftStep.SENT) return true;
        if (isRemoved() || cargo.isEmpty()) return false;
        boolean blocked = liftBlocked();
        liftRefusals = step == LiftStep.REFUSED ? (byte) Math.min(2, liftRefusals + 1) : 0;
        if (blocked != liftBlocked())
            server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        return false;
    }

    /// 提升和侧卸都只在接货端就绪时取力。电机取电可能改写箱桶。
    private LiftStep liftStep(ServerLevel server) {
        int landing = landingRoute(server);
        if (landing == BUSY_LANDING) return LiftStep.REFUSED;
        if (landing != LandingDispatch.RISE)
            return landing >= 0 && unloadAtFloor(server, landing) ? LiftStep.SENT : LiftStep.REST;
        var target = worldPosition.above();
        if (!available(server, target)) return LiftStep.REST;
        var endpoint = present(server, target);
        if (endpoint == null) return LiftStep.REST;
        boolean intoLift = false;
        Container destination = null;
        int slot = -1;
        if (endpoint instanceof TransportBlockEntity next) {
            var result = next.acceptance(server, this, Direction.UP, false);
            intoLift = next.getBlockState().getBlock() instanceof TransportBlock.Lift;
            if (result != Handoff.ACCEPTED)
                return intoLift || result == Handoff.DEFERRED ? LiftStep.REST : LiftStep.REFUSED;
        } else if (endpoint instanceof SampleIntake lab) {
            if (cargo.getCount() != 1 || !lab.receiveFromBelt(server, cargo, false, Direction.DOWN))
                return LiftStep.REFUSED;
        } else if (endpoint instanceof ProcessBuffer tank) {
            if (!WorkshopHatch.accepts(server, tank, Direction.DOWN, cargo, false)) return LiftStep.REFUSED;
        } else if (endpoint instanceof HopperBlockEntity hopper) {
            if (!hopperTurn(hopper, Direction.UP)) return LiftStep.REST;
            var result = handoffToHopper(server, hopper, Direction.DOWN, false);
            if (result != Handoff.ACCEPTED)
                return result == Handoff.REJECTED ? LiftStep.REFUSED : LiftStep.REST;
        } else {
            destination = storage(server, endpoint);
            if (destination == null) return LiftStep.REST;
            slot = findSlot(destination);
            if (slot < 0) return LiftStep.REFUSED;
            if (!ComparatorOutput.canSetItem(server, target, destination, slot)) return LiftStep.REST;
        }
        var drive = TransportBlock.Lift.draw(server, worldPosition, intoLift);
        if (drive == null || !drive.running()) return LiftStep.REST;
        if (isRemoved() || cargo.isEmpty() || present(server, target) != endpoint) return LiftStep.REST;
        boolean moved = drive == Drive.RUNNING && destination != null ? placeOne(destination, slot)
                : deliver(server, Direction.UP, false, endpoint) == Handoff.ACCEPTED;
        return moved ? LiftStep.SENT : LiftStep.REST;
    }

    private void pull(ServerLevel server, BlockPos pos, Direction entry, @Nullable Item sample) {
        if (!available(server, pos)) return;
        var endpoint = present(server, pos);
        if (endpoint instanceof TransportBlockEntity) {
            /// 同区块、面相邻的输送段仅主动推货；换掉它时会有邻块通知。
            idlePulls = worldPosition.distManhattan(pos) == 1 && ChunkPos.pack(pos) == ChunkPos.pack(worldPosition) ? 3 : 1;
            return;
        }
        if (endpoint == null) {
            if (!server.getBlockState(pos).hasBlockEntity()) idlePulls = 1;
            return;
        }
        boolean stamped = sample != null && flatBelt() && storeMouth(endpoint.getBlockState());
        Item chuteSample = entry == Direction.UP || stamped || getBlockState().getBlock() instanceof LotGateBlock
                ? sample : null;
        if ((chuteSample != null || sample != null && paired(endpoint.getBlockState()))
                && endpoint.getBlockState() != server.getBlockState(pos)) return;
        if (entry == Direction.UP && endpoint instanceof AbstractFurnaceBlockEntity furnace) {
            if (furnacePort(furnace)) pullFromFurnace(server, furnace, chuteSample);
            return;
        }
        if (endpoint instanceof StockGateEntity || endpoint instanceof StackerEntity || endpoint instanceof BandingEntity) {
            if (!pickupOpen(server, entry) || yieldToChute(server, entry)) return;
            var unit = endpoint instanceof StockGateEntity gate ? gate.take(server, entry.getOpposite(), chuteSample)
                    : endpoint instanceof BandingEntity press ? press.collect(server, chuteSample, entry.getOpposite())
                    : ((StackerEntity) endpoint).collect(server, chuteSample);
            if (unit.isEmpty()) {
                idlePulls = 1;
                return;
            }
            cargo = unit;
            entrySide = entry;
            publish(server);
            return;
        }
        var source = endpoint instanceof ProcessBuffer buffer
                ? WorkshopHatch.source(server, buffer, entry.getOpposite(), chuteSample) : storage(server, endpoint);
        if (source == null) return;
        boolean alternate = sample != null && source instanceof CompoundContainer
                && getBlockState().is(ContentRegistry.SPLITTER.get());
        int slot = -1;
        ItemStack selected = ItemStack.EMPTY;
        for (int i = 0; i < source.getContainerSize(); i++) {
            ItemStack stack = source.getItem(i);
            if (stack.isEmpty() || !matchesChuteFilter(chuteSample, stack)) continue;
            boolean preferred = !alternate || lastWarehouseMatch == null || splitMatch(stack, sample) != lastWarehouseMatch;
            if (slot < 0 || preferred) {
                slot = i;
                selected = stack;
            }
            if (preferred) break;
        }
        if (slot < 0) {
            idlePulls = 1;
            return;
        }
        if (!pickupOpen(server, entry)) return;
        // Only a store feeding the actual next machine through this one
        // segment can choose a different source slot. In-flight cargo never
        // changes, and there is no search along the rest of the route.
        if (chuteSample == null && (flatBelt() || entry == Direction.UP && getBlockState().is(ContentRegistry.CHUTE.get()))
                && !(endpoint instanceof ProcessBuffer)
                && present(server, worldPosition.relative(entry.getOpposite())) instanceof ProcessBuffer machine) {
            int chosen = WorkshopHatch.mixedSupply(server, machine, entry, source, slot);
            if (chosen < 0) return;
            slot = chosen;
            selected = source.getItem(slot);
        }
        if (!ComparatorOutput.canSetItem(server, pos, source, slot)) return;
        if (yieldToChute(server, entry)) return;
        cargo = selected.copyWithCount(1);
        entrySide = entry;
        source.setItem(slot, selected.copyWithCount(selected.getCount() - 1));
        if (alternate) lastWarehouseMatch = splitMatch(cargo, sample);
        publish(server);
    }

    private boolean pickupOpen(ServerLevel server, Direction entry) {
        if (entry == Direction.UP) {
            var hold = chuteHold(server);
            if (hold == ChuteHold.REDSTONE) idlePulls = CHECK_CHUTE_FIRST;
            if (hold != null) return false;
        } else if (loadStatus(server) != Handoff.ACCEPTED) return false;
        return true;
    }

    private boolean yieldToChute(ServerLevel server, Direction entry) {
        if (inletWaiting && rearCompetesWithChute()) {
            inletWaiting = false;
            long now = server.getGameTime();
            if (entrySide == entry && inYieldWindow(now) && waitingChute(server, now)) return true;
        }
        return false;
    }

    static boolean furnacePort(AbstractFurnaceBlockEntity furnace) {
        var block = furnace.getBlockState().getBlock();
        return (block == Blocks.FURNACE && furnace.getType() == BlockEntityTypes.FURNACE)
                || (block == Blocks.BLAST_FURNACE && furnace.getType() == BlockEntityTypes.BLAST_FURNACE);
    }

    private static int furnaceReturnSlot(WorldlyContainer furnace, @Nullable Item sample) {
        for (int slot : furnace.getSlotsForFace(Direction.DOWN)) {
            var item = furnace.getItem(slot);
            if (!item.isEmpty() && matchesChuteFilter(sample, item)
                    && furnace.canTakeItemThroughFace(slot, item, Direction.DOWN)) return slot;
        }
        return -1;
    }

    /// 炉底滑道按原版面规则收取成品和可退回的桶，不碰仍在烧的燃料。
    private void pullFromFurnace(ServerLevel server, WorldlyContainer furnace, @Nullable Item sample) {
        int slot = furnaceReturnSlot(furnace, sample);
        if (slot < 0 || loadStatus(server) != Handoff.ACCEPTED) return;
        var item = furnace.getItem(slot);
        cargo = item.copyWithCount(1);
        entrySide = Direction.UP;
        furnace.setItem(slot, item.copyWithCount(item.getCount() - 1));
        furnace.setChanged();
        publish(server);
    }

    private Handoff acceptance(ServerLevel server, TransportBlockEntity sender, Direction output, boolean descending) {
        if (!fits(server, sender, output, descending)) return Handoff.REJECTED;
        /// 柱内移交已由下节统一查轴和列高；从侧面接货只需确认底节连接。
        return output == Direction.UP ? Handoff.ACCEPTED : loadStatus(server);
    }

    private boolean directlyAboveLift(TransportBlockEntity sender) {
        return sender.getBlockState().is(ContentRegistry.MECHANICAL_LIFT.get())
                && worldPosition.equals(sender.worldPosition.above());
    }

    /// 背面接带，顶部接滑道，底部只接紧贴的提升机。两侧仍只出货。
    private boolean splitterInlet(TransportBlockEntity sender, Direction output) {
        return ConveyorGeometry.splitterInlet(TransportBlock.output(getBlockState()), output,
                output == Direction.UP && directlyAboveLift(sender));
    }

    public boolean lotSampled() { return filter != null; }

    public LotTicket ticket() {
        return LotTicket.restore(selector);
    }

    void ticket(ServerLevel level, LotTicket next) {
        program(level, next, filter);
    }

    void program(ServerLevel level, LotTicket next, @Nullable Identifier item) {
        if (!(getBlockState().getBlock() instanceof LotGateBlock) || isRemoved() || getLevel() != level
                || present(level, worldPosition) != this) return;
        var was = ticket();
        if (loadedTray() && (was.goal() != next.goal() || was.shipped() != next.shipped()
                || !java.util.Objects.equals(item, filter))) return;
        if (next.equals(was) && java.util.Objects.equals(item, filter)) return;
        selector = next.packed();
        filter = item;
        wakeInput();
        level.blockEntityChanged(worldPosition);
        var state = getBlockState();
        level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        if (next.signal() != was.signal()) ComparatorOutput.updateTransport(level, worldPosition, state.getBlock());
    }

    public PairIndex indexPlate() {
        return selector == 0 ? PairIndex.AUTO : PairIndex.unpack(selector);
    }

    void indexPlate(ServerLevel level, PairIndex index) {
        if (!(getBlockState().getBlock() instanceof PairingDrumBlock) || loadedTray() || isRemoved()
                || getLevel() != level || selector == index.packed()) return;
        selector = index.packed();
        level.blockEntityChanged(worldPosition);
        var state = getBlockState();
        level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
    }

    boolean loadedTray() {
        return !cargo.isEmpty();
    }

    /// A directly docked machine is asked *before* accepting the next item.
    /// If its plate tray is full, an arriving cell can still pass. This is a
    /// check, not a reservation; the actual handoff repeats it after transit.
    private boolean drumAccepts(ServerLevel level, TransportBlockEntity sender, Direction flow) {
        var front = getBlockState().getValue(TransportBlock.FACING);
        if (!level.isAreaLoaded(worldPosition, 1) || level.hasNeighborSignal(worldPosition)
                || sender.cargo.getCount() != 1) return false;
        var target = worldPosition.relative(front);
        if (!available(level, target)) return false;
        var outlet = present(level, target);
        var machine = outlet instanceof ProcessBuffer tank ? tank : null;
        var inlet = front.getOpposite();
        var order = indexPlate();
        boolean preferred = (flow.getOpposite() == front.getCounterClockWise()) == order.brassNext();
        if (!preferred && !order.automatic()) return false;
        if (machine != null && !WorkshopHatch.accepts(level, machine, inlet, sender.cargo, false)) return false;
        if (preferred) return true;

        // Wait only for a genuine, already-resting load from the other belt.
        // Splitters and other branching carriers may still choose another exit.
        var side = worldPosition.relative(flow);
        if (!available(level, side)) return true;
        if (level.getBlockState(side).isAir()) {
            side = side.below();
            if (!available(level, side)) return true;
        }
        if (!(present(level, side) instanceof TransportBlockEntity peer)
                || !(peer.getBlockState().getBlock() instanceof TransportBlock.Belt)
                || !peer.waitingForOutput(level.getGameTime()) || peer.cargo.getCount() != 1
                || TransportBlock.output(peer.getBlockState()) != flow.getOpposite()
                || !peer.outlet(flow.getOpposite()).equals(worldPosition) || !peer.clear(level)) return true;
        return machine != null && !WorkshopHatch.accepts(level, machine, inlet, peer.cargo, false);
    }

    private boolean fits(ServerLevel server, TransportBlockEntity sender, Direction output, boolean descending) {
        if (isRemoved() || !cargo.isEmpty() || !clear(server)) return false;
        var state = getBlockState();
        if (state.getBlock() instanceof LandingHeadBlock)
            return !descending && sender.getBlockState().getBlock() instanceof TransportBlock.Lift
                    && output == TransportBlock.output(state) && sender.worldPosition.relative(output).equals(worldPosition)
                    && server.isAreaLoaded(worldPosition, 2) && !SignalLanes.held(server,worldPosition)
                    && !(state.getValue(LandingHeadBlock.KEYED) && filter == null)
                    && matchesChuteFilter(filterItem(), sender.cargo);
        if (!ConveyorGeometry.admits(state, output, descending, output == Direction.UP && directlyAboveLift(sender)))
            return false;
        // A rolled blank must leave the nip straight. Turn it on an actual
        // intermediate belt, not inside an occupied pair of work rolls.
        if (state.is(ContentRegistry.BELT.get()) && output.getAxis().isHorizontal()
                && output != TransportBlock.output(state)
                && server.getBlockState(worldPosition.above()).getBlock() instanceof RollStandBlock)
            return false;
        if (state.getBlock() instanceof LotGateBlock) return matchesChuteFilter(filterItem(), sender.cargo);
        if (state.getBlock() instanceof PairingDrumBlock) return drumAccepts(server, sender, output);
        if (state.getBlock() instanceof TransportBlock.Splitter) return filterItem() != Items.AIR;
        return TransportBlock.output(state) != Direction.DOWN || filter == null || matchesChuteFilter(filterItem(), sender.cargo);
    }

    private BlockPos outlet(Direction output) {
        return ConveyorGeometry.outlet(worldPosition, output, slope());
    }

    private boolean push(ServerLevel server, Direction output) {
        return offer(server, output) == Handoff.ACCEPTED;
    }

    private Handoff offer(ServerLevel server, Direction output) {
        BlockPos target = outlet(output);
        if (!available(server, target)) return Handoff.REJECTED;
        // 低一格只找同向下坡，不能隔空向箱子、滑道或平带投料。
        boolean descending = output.getAxis().isHorizontal() && server.isEmptyBlock(target);
        if (descending) {
            target = target.below();
            if (!server.isInWorldBounds(target)) return Handoff.REJECTED;
        }
        var endpoint = present(server, target);
        return endpoint == null ? Handoff.REJECTED : deliver(server, output, descending, endpoint);
    }

    private boolean flatBelt() {
        return getBlockState().is(ContentRegistry.BELT.get()) && slope() == TransportBlock.Slope.FLAT;
    }

    /// 改装平带能在滑道两次重试之间完成一趟，后仓不能趁此反复占满入口。
    private boolean rearCompetesWithChute() {
        return getBlockState().is(ContentRegistry.SPLITTER.get())
                || flatBelt() && getBlockState().getValue(TransportBlock.UPGRADED);
    }

    private boolean sideMerge(TransportBlockEntity sender, Direction output) {
        if (!output.getAxis().isHorizontal() || !sender.flatBelt()) return false;
        if (getBlockState().is(ContentRegistry.CHUTE.get())) return filter == null;
        return flatBelt() && output.getAxis() != getBlockState().getValue(TransportBlock.FACING).getAxis();
    }

    /// 让行含出货后首个周期的截止刻，避免同拍执行顺序让先到的一侧一直抢占入口。
    private boolean inYieldWindow(long now) {
        long window = readyAt - now;
        return window >= 0 && window <= TransportBlock.INTERVAL;
    }

    private boolean waitingChute(ServerLevel server, long now) {
        var above = worldPosition.above();
        return available(server, above) && present(server, above) instanceof TransportBlockEntity chute
                && chute.getBlockState().is(ContentRegistry.CHUTE.get())
                && chute.waitingForOutput(now) && chute.chuteHold(server) == null;
    }

    private static final int SIDE_SERVICE_TICKS = Math.max(TransportBlock.INTERVAL,
            Math.max(MechanicalPressBlock.RETRY_TICKS, Math.max(PowerWindow.TICKS, AlloyFurnaceRule.STEP_TICKS)));

    private boolean prefersOtherInlet(ServerLevel server, TransportBlockEntity sender, Direction output) {
        boolean splitter = getBlockState().getBlock() instanceof TransportBlock.Splitter;
        if ((!splitter && !inletWaiting) || output == Direction.UP || entrySide != output.getOpposite())
            return false;
        long now = server.getGameTime();
        if (!splitter) {
            if (!sideMerge(sender, output)) return false;
            // The second inlet can be a machine, not just another belt. A tray
            // gets one service period after discharge. Throttle only a repeat
            // winner and only if a part is still queued across the junction.
            long age = now - receivedAt();
            if (age < 0 || age > SIDE_SERVICE_TICKS) return false;
            return yieldsToOpposite(server, output, inYieldWindow(now));
        }

        if (!inYieldWindow(now)) return false;
        boolean above = entrySide == Direction.UP;
        if (!sender.getBlockState().is(above ? ContentRegistry.CHUTE.get() : ContentRegistry.BELT.get())
                || !sender.outlet(output).equals(worldPosition)) return false;
        if (!above) return waitingChute(server, now);
        Direction front = TransportBlock.output(getBlockState());
        var otherPos = worldPosition.relative(front.getOpposite());
        if (!available(server, otherPos)) return false;
        /// 上坡带的高端进入后口，方块本身在后下方。
        boolean rising = server.isEmptyBlock(otherPos);
        if (rising) {
            otherPos = otherPos.below();
            if (!available(server, otherPos)) return false;
        }
        if (!(present(server, otherPos) instanceof TransportBlockEntity other)
                || !other.waitingForOutput(now)) return false;
        var state = other.getBlockState();
        return state.is(ContentRegistry.BELT.get()) && state.getValue(TransportBlock.FACING) == front
                && other.outlet(front).equals(worldPosition) && (rising || other.clear(server));
    }

    private Handoff deliver(ServerLevel server, Direction output, boolean descending, BlockEntity endpoint) {
        if (endpoint instanceof TransportBlockEntity next) {
            var acceptance = next.acceptance(server, this, output, descending);
            if (acceptance != Handoff.ACCEPTED) {
                /// 后仓主动取料不经过带间交接，顶滑道撞满后才为它让一次。
                if (!descending && !next.inletWaiting && !next.cargo.isEmpty()) {
                    boolean top = output == Direction.DOWN && getBlockState().is(ContentRegistry.CHUTE.get())
                            && next.rearCompetesWithChute()
                            && next.entrySide == TransportBlock.output(next.getBlockState()).getOpposite()
                            && next.filterItem() != Items.AIR;
                    if (top || next.entrySide == output && next.sideMerge(this, output))
                        next.inletWaiting = true;
                }
                return acceptance;
            }
            var turn = next.flatBelt() && output.getAxis().isHorizontal()
                    && getBlockState().getBlock() instanceof TransportBlock.Belt
                    ? MergeGateBlock.turn(server, next.worldPosition, TransportBlock.output(next.getBlockState()),
                            output.getOpposite(), next.entrySide)
                    : MergeGateBlock.Turn.NORMAL;
            if (turn == MergeGateBlock.Turn.WAIT
                    || turn == MergeGateBlock.Turn.NORMAL && next.prefersOtherInlet(server, this, output))
                return Handoff.REJECTED;
            next.cargo = cargo;
            next.millParcel=millProduct()?cargo:null;
            next.leftMill=next.millParcel!=null;
            next.sampleTrip = sampleTrip != null && next.getBlockState().getBlock() instanceof TransportBlock.Lift
                    ? sampleTrip.intoLift(server) : sampleTrip;
            sampleTrip = null;
            next.stockOrder = stockOrder;
            stockOrder = null;
            next.entrySide = output.getOpposite();
            cargo = ItemStack.EMPTY;
            next.publish(server);
            if (turn == MergeGateBlock.Turn.FIRST) PlantMilestone.MERGE.earn(server);
            return Handoff.ACCEPTED;
        }
        if (endpoint instanceof FreightHubEntity hub) {
            if (!flatBelt() || descending) return Handoff.REJECTED;
            var quoted = hub.incoming(server, worldPosition, cargo, sampleTarget(server), assemblyTarget());
            if (quoted.room() <= 0) return Handoff.REJECTED;
            var delivery = cargo;
            cargo = ItemStack.EMPTY;
            var order = stockOrder;
            stockOrder = null;
            hub.collect(server, delivery, output.getOpposite(), quoted, order);
            return Handoff.ACCEPTED;
        }
        if (endpoint instanceof RopeLoaderEntity loader) {
            if (!flatBelt() || descending || !loader.accepts(server, worldPosition, cargo)) return Handoff.REJECTED;
            var delivery = cargo;
            cargo = ItemStack.EMPTY;
            loader.collect(server, delivery);
            return Handoff.ACCEPTED;
        }
        if (endpoint instanceof CellDockEntity dock) {
            if (!flatBelt() || descending || !dock.receive(server, cargo, output.getOpposite(), false)) return Handoff.REJECTED;
            var delivery = cargo;
            cargo = ItemStack.EMPTY;
            if (dock.receive(server, delivery, output.getOpposite(), true)) return Handoff.ACCEPTED;
            cargo = delivery;
            return Handoff.REJECTED;
        }
        if (endpoint instanceof SampleIntake lab) {
            if (descending || cargo.getCount() != 1 || !lab.receiveFromBelt(server, cargo, false, output.getOpposite())) return Handoff.REJECTED;
            var delivery = cargo;
            cargo = ItemStack.EMPTY;
            if (lab.receiveFromBelt(server, delivery, true, output.getOpposite())) return Handoff.ACCEPTED;
            cargo = delivery;
            return Handoff.REJECTED;
        }
        if (endpoint instanceof AssemblyBed jig) {
            if (descending || jig.receive(server, output.getOpposite(), -1, cargo, false) < 0) return Handoff.REJECTED;
            var delivery = cargo;
            cargo = ItemStack.EMPTY;
            if (jig.receive(server, output.getOpposite(), -1, delivery, true) >= 0) return Handoff.ACCEPTED;
            cargo = delivery;
            return Handoff.REJECTED;
        }
        if (endpoint instanceof BandingEntity press) {
            if (descending || !press.receive(server, cargo, flatBelt() ? output.getOpposite() : null))
                return Handoff.REJECTED;
            cargo = ItemStack.EMPTY;
            return Handoff.ACCEPTED;
        }
        if (endpoint instanceof StackerEntity crane) {
            if (descending || !crane.receive(server, cargo)) return Handoff.REJECTED;
            cargo = ItemStack.EMPTY;
            return Handoff.ACCEPTED;
        }
        if(endpoint instanceof DressingTable bed){
            if(descending||sealedCargo()||!bed.admit(server,output.getOpposite(),cargo,false))return Handoff.REJECTED;
            var stock=cargo;cargo=ItemStack.EMPTY;
            if(bed.admit(server,output.getOpposite(),stock,true))return Handoff.ACCEPTED;
            cargo=stock;return Handoff.REJECTED;
        }
        if(endpoint instanceof WarehouseGate gate){
            if(descending||sealedCargo()||!gate.admits(server,output.getOpposite(),cargo,false))return Handoff.REJECTED;
            var one=cargo;cargo=ItemStack.EMPTY;
            if(gate.admits(server,output.getOpposite(),one,true))return Handoff.ACCEPTED;
            cargo=one;return Handoff.REJECTED;
        }
        if(endpoint instanceof BarFeedTray rack){
            if(!flatBelt()||descending||sealedCargo()&&!addressedToShop(rack.getBlockPos())||!BarRackCall.accept(rack,output,cargo,false))return Handoff.REJECTED;
            var billet=cargo;cargo=ItemStack.EMPTY;
            if(BarRackCall.accept(rack,output,billet,true))return Handoff.ACCEPTED;
            cargo=billet;return Handoff.REJECTED;
        }
        if (endpoint instanceof ProcessBuffer buffer) {
            if (descending || cargo.getCount() != 1
                    || sealedCargo() && (buffer.getBlockState().getBlock() instanceof InductionHearth.Mouth
                            || buffer.getBlockState().getBlock() instanceof GravityWash.Deck
                            || buffer.getBlockState().getBlock() instanceof FoundryRegenerator || buffer.getBlockState().getBlock() instanceof FiringTower || buffer.getBlockState().getBlock() instanceof FiringTower.Port
                            || buffer.getBlockState().getBlock() instanceof MachiningPortBlock && !addressedToShop(buffer.getBlockPos())
                            || buffer.getBlockState().getBlock() instanceof LunariumPart.Socket)
                    || !WorkshopHatch.accepts(server, buffer, output.getOpposite(), cargo, true))
                return Handoff.REJECTED;
            cargo = ItemStack.EMPTY;
            return Handoff.ACCEPTED;
        }
        if (endpoint instanceof AbstractFurnaceBlockEntity furnace) {
            if (descending || output == Direction.UP || !furnacePort(furnace)) return Handoff.REJECTED;
            return handoffToFurnace(server, furnace, output.getOpposite(), true);
        }
        if (endpoint instanceof CrafterBlockEntity crafter)
            return Handoff.of(crafterPort(crafter, output) && placeOne(crafter, crafterSlot(crafter)));
        if (endpoint instanceof HopperBlockEntity hopper && hopperTurn(hopper, output))
            return handoffToHopper(server, hopper, output.getOpposite(), true);
        Container destination = descending ? null : storage(server, endpoint);
        if (destination == null) return Handoff.REJECTED;
        var result = handoffToBox(server, endpoint.getBlockPos(), destination, true);
        if (result == Handoff.ACCEPTED && destination instanceof WeighPanEntity pan && flatBelt())
            pan.fromBelt(output.getOpposite());
        return result;
    }

    private boolean placeOne(Container destination, int slot) {
        if (slot < 0) return false;
        ItemStack replacement = cargo.copyWithCount(destination.getItem(slot).getCount() + 1);
        cargo = ItemStack.EMPTY;
        destination.setItem(slot, replacement);
        return true;
    }

    private boolean crafterPort(CrafterBlockEntity crafter, Direction output) {
        return output == Direction.DOWN && getBlockState().is(ContentRegistry.CHUTE.get())
                && worldPosition.below().equals(crafter.getBlockPos())
                && crafter.getBlockState().is(Blocks.CRAFTER) && crafter.getType() == BlockEntityTypes.CRAFTER
                && crafter.getLootTable() == null;
    }

    /// 禁用格和均摊顺序由原版合成器决定。滑道只负责逐件投料。
    private int crafterSlot(CrafterBlockEntity crafter) {
        for (int slot = 0; slot < crafter.getContainerSize(); slot++) {
            if (crafter.canPlaceItem(slot, cargo) && roomForOne(crafter, slot)) return slot;
        }
        return -1;
    }

    /// 漏斗紧贴真实出口即可接一件，但不能把货送回正在交割的入口。
    private boolean hopperTurn(HopperBlockEntity hopper, Direction output) {
        if (cargo.getCount() != 1 || !outlet(output).equals(hopper.getBlockPos())) return false;
        var source = getBlockState();
        boolean portMatches = switch (output) {
            case UP -> source.is(ContentRegistry.MECHANICAL_LIFT.get());
            case DOWN -> source.is(ContentRegistry.CHUTE.get()) && filter != null
                    && matchesChuteFilter(filterItem(), cargo);
            default -> source.is(ContentRegistry.BELT.get())
                    && source.getValue(TransportBlock.SLOPE) == TransportBlock.Slope.UP
                    && source.getValue(TransportBlock.FACING) == output;
        };
        if (!portMatches) return false;
        var port = hopper.getBlockState();
        if (!port.is(Blocks.HOPPER)) return false;
        var facing = port.getValue(HopperBlock.FACING);
        return facing.getAxis().isHorizontal() && facing != output.getOpposite()
                && hopper.getClass() == HopperBlockEntity.class && hopper.getType() == BlockEntityTypes.HOPPER
                && hopper.getLootTable() == null && hopper.getContainerSize() == HopperBlockEntity.HOPPER_CONTAINER_SIZE;
    }

    private Handoff handoffToHopper(ServerLevel server, HopperBlockEntity hopper, Direction entry, boolean commit) {
        var target = hopper.getBlockPos();
        var port = hopper.getBlockState();
        if (!available(server, worldPosition) || getLevel() != server || present(server, worldPosition) != this
                || server.getBlockState(worldPosition) != getBlockState() || !getBlockState().getValue(TransportBlock.OCCUPIED)
                || hopper.getLevel() != server || server.getBlockState(target) != port) return Handoff.DEFERRED;
        if (!port.getValue(HopperBlock.ENABLED) || !hopper.isEmpty() || !hopper.canPlaceItem(0, cargo)
                || hopper.getMaxStackSize(cargo) < 1) return Handoff.REJECTED;
        if (!ComparatorOutput.canNotify(server, target)) return Handoff.DEFERRED;
        if (!commit) return Handoff.ACCEPTED;
        /// 原生入槽会通知邻居，先腾空本段，拒收才归还原件。
        var parcel = cargo;
        cargo = ItemStack.EMPTY;
        var remainder = HopperBlockEntity.addItem(null, hopper, parcel, entry);
        if (remainder.isEmpty()) return Handoff.ACCEPTED;
        cargo = remainder;
        return Handoff.REJECTED;
    }

    /// 滑道从顶面送料，皮带从侧面送燃料；拒收时货物仍留在原位。
    private Handoff handoffToFurnace(ServerLevel server, AbstractFurnaceBlockEntity furnace, Direction face,
                                     boolean commit) {
        int slot = furnaceSlot(furnace, face);
        if (slot < 0) return Handoff.REJECTED;
        if (face.getAxis().isHorizontal() && !ComparatorOutput.canNotify(server, furnace.getBlockPos()))
            return Handoff.DEFERRED;
        if (!commit) return Handoff.ACCEPTED;
        var combined = cargo.copyWithCount(furnace.getItem(slot).getCount() + 1);
        cargo = cargo.copyWithCount(cargo.getCount() - 1);
        furnace.setItem(slot, combined);
        furnace.setChanged();
        return Handoff.ACCEPTED;
    }

    private int furnaceSlot(WorldlyContainer furnace, Direction face) {
        for (int slot : furnace.getSlotsForFace(face)) {
            if (furnace.canPlaceItem(slot, cargo) && furnace.canPlaceItemThroughFace(slot, cargo, face)
                    && roomForOne(furnace, slot)) return slot;
        }
        return -1;
    }

    private boolean roomForOne(Container box, int slot) {
        var item = box.getItem(slot);
        return (item.isEmpty() || ItemStack.isSameItemSameComponents(item, cargo))
                && item.getCount() < box.getMaxStackSize(cargo);
    }

    /// 已选中槽却暂不能安全通知时，前优先分流不能把这件货当作溢出。
    private Handoff handoffToBox(ServerLevel server, BlockPos target, Container box, boolean commit) {
        int slot = findSlot(box);
        if (slot < 0) return Handoff.REJECTED;
        if (!ComparatorOutput.canSetItem(server, target, box, slot)) return Handoff.DEFERRED;
        return Handoff.of(!commit || placeOne(box, slot));
    }

    private int findSlot(Container box) {
        int empty = -1;
        for (int i = 0; i < box.getContainerSize(); i++) {
            ItemStack stack = box.getItem(i);
            if (stack.isEmpty()) {
                if (empty == -1) {
                    empty = i;
                }
            } else if (ItemStack.isSameItemSameComponents(stack, cargo)
                    && stack.getCount() < box.getMaxStackSize(stack)) {
                return i;
            }
        }
        return empty;
    }

    private void publish(ServerLevel server) {
        if (isRemoved()) return;
        if(millParcel!=cargo){millParcel=null;leftMill=false;}
        if(pressRollerParcel!=cargo)pressRollerParcel=null;
        if (stockOrder != null && !stockOrder.carries(cargo)) {
            stockOrder.release(server);
            stockOrder = null;
        }
        if (sampleTrip != null && sampleTrip.cargo() != cargo) {
            ResearchLedger.get(server).dispatch.release(sampleTrip);
            sampleTrip = null;
        }
        wakeInput();
        boolean occupied = !cargo.isEmpty();
        liftRefusals = 0;
        if (occupied) inletWaiting = false;
        var state = getBlockState();
        /// 分流器和已有侧带等候的改装平带腾空时，给普通带留足一次重试间隔。
        boolean yieldWindow = !occupied && state.getValue(TransportBlock.OCCUPIED)
                && (state.getBlock() instanceof TransportBlock.Splitter
                || inletWaiting && flatBelt() && state.getValue(TransportBlock.UPGRADED));
        travelTicks = yieldWindow ? TransportBlock.INTERVAL : TransportBlock.interval(state);
        readyAt = server.getGameTime() + travelTicks;
        /// 标脏与通知分开，比较器只在新的占用状态写入后更新。
        server.blockEntityChanged(worldPosition);
        var next = state.setValue(TransportBlock.OCCUPIED, occupied);
        if (occupied && state.getBlock() instanceof LandingHeadBlock)
            server.scheduleTick(worldPosition, state.getBlock(), travelTicks);
        if (next != state && server.setBlock(worldPosition, next, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE)) {
            ComparatorOutput.updateTransport(server, worldPosition, state.getBlock());
        }
    }

    @Override public void onLoad() {
        super.onLoad();
        if (chase != null) {
            if (chase.hasSignal() && level instanceof ServerLevel server) SignalLanes.around(server,worldPosition);
            chase.invalidate();
        }
        if (sampleTrip != null && level instanceof ServerLevel server)
            sampleTrip = ResearchLedger.get(server).dispatch.resume(server, worldPosition, sampleTrip);
        if (stockOrder != null && level instanceof ServerLevel server) stockOrder.resume(server);
    }

    @Override public void setRemoved() {
        if (sampleTrip != null && level instanceof ServerLevel server)
            ResearchLedger.get(server).dispatch.release(sampleTrip);
        if (stockOrder != null && level instanceof ServerLevel server) stockOrder.release(server);
        super.setRemoved();
        if (chase != null && chase.hasSignal() && level instanceof ServerLevel server) SignalLanes.around(server,worldPosition);
        if (chase != null) chase.invalidate();
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level instanceof ServerLevel server && !cargo.isEmpty()) {
            ItemStack drop = cargo;
            cargo = ItemStack.EMPTY;
            Block.popResource(server, pos, drop);
        }
        if (chase != null && level instanceof ServerLevel server) chase.drop(server);
        super.preRemoveSideEffects(pos, state);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        if (chase != null || getBlockState().getValueOrElse(TransportBlock.UNDER, false)) conduits().load(input);
        telemetry = null;
        observation = null;
        inletWaiting = false;
        wakeInput();
        cargo = input.read("cargo", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
        int millFlag=input.getIntOr("rolling_surface",0);
        millParcel=!cargo.isEmpty() && (millFlag==1||millFlag==2)?cargo:null;
        leftMill=millFlag==2;
        pressRollerParcel=!cargo.isEmpty()&&input.getBooleanOr("shown_press_roller_arrival",false)?cargo:null;
        slip = DispatchSlip.read(input);
        sampleTrip = SampleDispatch.Trip.read(input, cargo);
        stockOrder = sampleTrip == null ? AssemblyTransit.read(input, worldPosition, cargo) : null;
        selector = getBlockState().getBlock() instanceof LotGateBlock
                ? LotTicket.restore(input.getIntOr("lot_ticket", 0)).packed()
                : getBlockState().getBlock() instanceof PairingDrumBlock
                ? PairIndex.unpack(input.getIntOr("pair_index", 0)).packed()
                : Math.floorMod(input.getIntOr("next_port", 0),
                        getBlockState().getBlock() instanceof TransportBlock.Lift ? 4 : 3);
        filter = flatBelt() || getBlockState().getBlock() instanceof TransportBlock.Splitter
                || getBlockState().getBlock() instanceof LotGateBlock
                || getBlockState().getBlock() instanceof LandingHeadBlock || getBlockState().is(ContentRegistry.CHUTE.get())
                ? input.read("filter", Identifier.CODEC.orElse(Identifier.withDefaultNamespace("air"))).orElse(null)
                : null;
        filterBand = filter != null && getBlockState().getBlock() instanceof TransportBlock.Splitter
                ? input.getIntOr("filter_band", 0) : 0;
        if (filter == null && getBlockState().getBlock() instanceof TransportBlock.Splitter) {
            int mask = input.getIntOr("indexed_exits", 0);
            if (SplitIndex.valid(mask)) selector |= mask << 2;
        }
        lastWarehouseMatch = filter != null && getBlockState().is(ContentRegistry.SPLITTER.get())
                ? input.read("last_warehouse_match", Codec.BOOL).orElse(null) : null;
        liftRefusals = getBlockState().getBlock() instanceof TransportBlock.Lift
                && input.getBooleanOr("lift_blocked", false) ? (byte) 2 : 0;
        readyAt = input.getLongOr("ready_at", 0);
        travelTicks = Math.clamp(input.getIntOr("travel_ticks", TransportBlock.INTERVAL), 1, TransportBlock.Lift.TRAVEL_TICKS);
        entrySide = input.read("entry", Direction.CODEC).orElse(Direction.UP);
        fuelStroke = null;
        if (getBlockState().is(ContentRegistry.SPLITTER.get()) && level != null && level.isClientSide()) {
            int key = input.getIntOr("stoker_exit", -1);
            if (key >= 2 && key < 6) fuelStroke = new FuelBalancerBlock.Stroke(
                    Direction.from3DDataValue(key), input.getLongOr("stoker_tick", 0));
        }
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (chase != null && !chase.parts().isEmpty()) chase.save(output);
        output.store("cargo", ItemStack.OPTIONAL_CODEC, cargo);
        if(millProduct())output.putInt("rolling_surface",leftMill?2:1);
        if (sampleTrip != null && sampleTrip.cargo() == cargo) sampleTrip.save(output);
        if (stockOrder != null) stockOrder.save(output, cargo);
        if (getBlockState().getBlock() instanceof LotGateBlock) output.putInt("lot_ticket", ticket().packed());
        else if (getBlockState().getBlock() instanceof PairingDrumBlock) output.putInt("pair_index", selector);
        else if (indexMask() != 0) {
            output.putInt("next_port", selector & 3);
            output.putInt("indexed_exits", indexMask());
        } else output.putInt("next_port", selector);
        if (filter != null) output.store("filter", Identifier.CODEC, filter);
        if (filterBand != 0) output.putInt("filter_band", filterBand);
        if (lastWarehouseMatch != null) output.store("last_warehouse_match", Codec.BOOL, lastWarehouseMatch);
        output.putLong("ready_at", readyAt);
        if (travelTicks != TransportBlock.INTERVAL) output.putInt("travel_ticks", travelTicks);
        output.store("entry", Direction.CODEC, entrySide);
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = saveCustomOnly(registries);
        if (chase != null) chase.stamp(tag);
        if (sampleTrip != null) {
            tag.remove("sample_target");
            tag.remove("sample_departed");
        }
        if (stockOrder != null) {
            tag.remove(AssemblyTransit.KEY);
            tag.remove(AssemblyTransit.LAST);
        }
        DispatchSlip.stamp(tag, sampleTrip != null && sampleTrip.cargo() == cargo,
                stockOrder != null && stockOrder.carries(cargo));
        if (liftBlocked()) tag.putBoolean("lift_blocked", true);
        if(pressRollerArrival())tag.putBoolean("shown_press_roller_arrival",true);
        if (fuelStroke != null && fuelStroke.side() != null && level != null && level.getGameTime() - fuelStroke.at() < 8) {
            tag.putInt("stoker_exit", fuelStroke.side().get3DDataValue());
            tag.putLong("stoker_tick", fuelStroke.at());
        }
        return tag;
    }
}
