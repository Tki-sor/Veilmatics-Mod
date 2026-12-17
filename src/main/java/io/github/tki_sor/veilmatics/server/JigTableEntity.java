package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.simulation.AssemblyClock;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.MachineOutput;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.model.data.ModelData;
import org.jspecify.annotations.Nullable;

/// One physical tray plus a one-batch output slide. Only a finished stroke
/// consumes the parts. Output blocked after that instant stays here on disk.
public final class JigTableEntity extends AssemblyBed {
    public enum Phase { BLANK, PARTS, EXTRA, UNSAFE, STOP, BLOCKED, WORK, POWER, SENT, FILLED, DEFERRED }
    public static final int STEP = AssemblyClock.STEP_TICKS, STEP_J = AssemblyClock.STEP_J,
            WORK_J = AssemblyClock.BATCH_J;
    private static final String KEY = "status.veilmatics.jig.";
    private Item product = Items.AIR;
    private Item @Nullable [] imprint;
    private final Item[] stencil = new Item[SLOTS];
    private @Nullable JigPattern die;
    private ItemStack batch = ItemStack.EMPTY;
    private Phase phase = Phase.BLANK;
    private int issue = -1, charge, slide;
    private int quota, stocked, shipped;
    private @Nullable MachineOutput receipts;
    private long retry, stamp = -100;
    private int lastDraw;
    private long paidAt = -100;
    private long transferred = -100, dispatchedAt = -100;
    private boolean refused;
    private Direction origin = Direction.SOUTH, heading = Direction.SOUTH;
    private @Nullable Direction outfeed;
    private boolean paired;
    private boolean busy;
    private long token;
    private String project = "";
    private @Nullable Direction replenishing;
    private @Nullable BlockPos consigned;
    private boolean stockTool, dryPickup;
    // A standard drawing selected in the catalogue keeps its ingredient
    // tags, but is no more replaceable than a hand-laid industrial die.
    private boolean standardOnly;
    private StudyFeed supply = StudyFeed.OPEN;

    public JigTableEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.JIG_SHUTTLE.get(), pos, state);
        Arrays.fill(stencil, Items.AIR);
    }

    boolean stowed(long now) {
        return !booked() && batch.isEmpty() && AssemblyRecovery.still(now, stamp, STEP)
                && AssemblyRecovery.still(now, transferred, STEP);
    }

    public Phase phase() { return phase; }
    public Item print(int slot) { return stencil[slot]; }
    public Item product() { return product; }
    public long stamp() { return stamp; }

    /// A batch may leave in several strokes, or a new set can arrive on the
    /// very tick one leaves. Neither the die phase nor its charge identifies
    /// a hand-off. The receiving belt uses this receipt to own the one item.
    public long dispatchedAt() { return dispatchedAt; }
    public boolean outletBlocked() { return refused && phase == Phase.BLOCKED; }

    void resetOutlet() {
        refused = false;
        dispatchedAt = -100;
    }
    public int charge() { return charge; }
    public int issue() { return issue; }
    public int slide() { return slide; }
    /// Only the exit and public recipe type reach the client, never the
    /// finished stack's components. A sealed or old table has no marker.
    public @Nullable Direction outfeed() { return outfeed; }
    public boolean paired() { return paired; }
    public long transferred() { return transferred; }
    public Direction origin() { return origin; }
    public Direction heading() { return heading; }

    /// Power received in the current half-second window. Losing a packet,
    /// unloading the chunk or leaving the machine idle must not latch a kW.
    public int receivedJ(long now) {
        long age = now - paidAt;
        boolean live = phase == Phase.WORK && level != null && level.isClientSide();
        return AssemblyClock.indicated(age, live) ? lastDraw : 0;
    }
    public float carriage(long now, float partial) {
        long age = now - stamp;
        if (age >= 0 && age < STEP && charge == 0) {
            float stampPhase = (age + partial) / STEP;
            return stampPhase < .4F ? .75F + .625F * stampPhase : (1 - stampPhase) / .6F;
        }
        float lag = Math.clamp(1 - (now - paidAt + partial) / STEP, 0F, 1F);
        return Math.clamp((charge - lastDraw * lag) / WORK_J, 0F, 1F);
    }
    boolean blank() { return product == Items.AIR; }
    public StudyFeed supply() { return supply; }
    public boolean studyOrder() { return !project.isEmpty(); }
    public int dialGoal() { return quota; }
    public int dialFilled() { return stocked + shipped; }
    int dialOpening() { return isLocked() ? -1 : stocked; }
    private int left() { return quota - dialFilled(); }
    private boolean idle() {
        return phase == Phase.DEFERRED || quota > 0 && (left() == 0 || supply == StudyFeed.SETTLED);
    }
    private int releaseLimit() { return quota == 0 ? batch.getCount() : Math.min(left(), batch.getCount()); }
    private void dispatched(int pieces) { if (quota > 0) shipped += Math.min(left(), pieces); }
    /// Record what reached an automated outlet, not parts in the locator, a
    /// previewed batch, a hand retrieval or a full slide that may still jam.
    @Nullable MachineOutput receipts() { return receipts; }

    private void observe(ServerLevel server, int pieces) {
        if (blank() || pieces > Byte.MAX_VALUE) return;
        if (receipts == null) receipts = new MachineOutput();
        receipts.observe(server.getGameTime(), Item.getId(product), pieces, true);
        if (pieces > 0) recordBatch(server, worldPosition, product, pieces);
    }

    static void recordBatch(ServerLevel server, BlockPos table, Item product, int pieces) {
        ModuleChronometer.receipt(server, table, product, pieces);
        if (product == ContentRegistry.BELT_ITEM.get()) PlantMilestone.BELTS.earn(server);
        else if (product == ContentRegistry.POWER_CABLE_ITEM.get()) PlantMilestone.CABLE.earn(server);
        else if (product == ContentRegistry.FLUID_PIPE_ITEM.get()) PlantMilestone.PIPE.earn(server);
        else if (product == ContentRegistry.PRECISION_BEARING.get()) PlantMilestone.BEARING.earn(server);
        else if (product == ContentRegistry.CONTROL_CIRCUIT.get()) PlantMilestone.CIRCUIT.earn(server);
        else if (product == ContentRegistry.MACHINE_CASING.get()) PlantMilestone.CASING.earn(server);
        else if (product == ContentRegistry.MECHANICAL_PRESS_ITEM.get()
                || product == ContentRegistry.ELECTRIC_MOTOR_ITEM.get()
                || product == ContentRegistry.PICKER_ARM_ITEM.get()
                || product == ContentRegistry.LOCATOR_TABLE_ITEM.get()
                || product == ContentRegistry.JIG_TABLE_ITEM.get()
                || product == ContentRegistry.ROLL_STAND_ITEM.get()
                || product == ContentRegistry.ASSEMBLY_GANTRY_ITEM.get()
                || product == ContentRegistry.ELECTROLYSIS_CELL_ITEM.get()
                || product == ContentRegistry.ARCANE_ASSEMBLER_ITEM.get())
            PlantMilestone.MACHINERY.earn(server);
    }

    private void continuous() {
        quota = stocked = shipped = 0;
        token = 0;
        project = "";
        replenishing = null;
        consigned = null;
        standardOnly = stockTool = dryPickup = false;
        supply = StudyFeed.OPEN;
    }
    int signal() {
        if (isLocked() || phase == Phase.DEFERRED) return 0;
        return !batch.isEmpty() || idle() || phase == Phase.SENT ? 15 : charge * 12 / WORK_J;
    }

    private void resolve(ServerLevel server) {
        die = blank() ? null : JigPattern.find(server, product, imprint);
        for (int i = 0; i < SLOTS; i++) stencil[i] = die == null ? Items.AIR : die.icon(i);
    }

    @Override public boolean canPlaceItem(int index, ItemStack stack) {
        if (index < 0 || index >= SLOTS || isLocked()) return false;
        if (blank()) return true;
        if (!(level instanceof ServerLevel)) return stencil[index] != Items.AIR;
        return die != null && die.fits(index, stack);
    }

    /// The output slide is already paid for; only count uncut cycles.
    private int uncut() {
        if (phase == Phase.DEFERRED) return 0;
        // The lab can fill between strokes, even from another dimension.
        // Do not pull a second ingredient kit while the first is moving.
        if (!project.isEmpty()) return supply == StudyFeed.OPEN && !idle() && batch.isEmpty()
                && phase != Phase.SENT && phase != Phase.STOP && phase != Phase.BLOCKED ? 1 : 0;
        return quota == 0 ? Integer.MAX_VALUE : Math.ceilDiv(Math.max(0, left() - batch.getCount()), die.amount());
    }

    /// Count complete and partial sets already on the finishing bed. A
    /// scheduled quantity is a cap on both surfaces together. Continuous
    /// lines leave one fixture in work and one further set in the queue.
    private int occupiedSets() {
        int n = 0;
        for (int i = 0; i < SLOTS; i++) n = Math.max(n, getItem(i).getCount());
        return n;
    }

    @Nullable Feed waiting(ServerLevel server) {
        if (die == null || !die.current(server) || blank()) return null;
        int free = quota == 0 ? LocatorTableEntity.DEPTH : Math.max(0, uncut() - occupiedSets());
        return new Feed(die, Math.min(LocatorTableEntity.DEPTH, free));
    }

    @Override @Nullable Feed intake(ServerLevel server) {
        if (busy || die == null || !die.current(server)) return null;
        var next = LocatorTableEntity.aheadOf(server, this);
        int cycles = uncut();
        if (next != null) cycles = Math.min(cycles, occupiedSets());
        return new Feed(die, cycles);
    }

    boolean stalled(ServerLevel server) {
        if (phase == Phase.BLOCKED) return true;
        // A power transfer can update a neighbouring stock control or move
        // the outlet. Recheck before the head takes actual ingredients.
        if (replenishing != null) {
            var stock = StockSchedule.at(server, this, replenishing);
            return stock == null || stock.stored(product) >= quota
                    || FreightBay.capacity(stock.bay(), new ItemStack(product)) <= 0;
        }
        if (!batch.isEmpty() || !isEmpty() || phase == Phase.SENT || blank()) return false;
        var out = MachinePorts.resolve(server, worldPosition, getBlockState()).side(Role.PRODUCT);
        return !route(server, out, new ItemStack(product));
    }

    /// Called in the controller's tick, after the downstream stroke.
    /// The locator still owns every piece until this point. The slide
    /// moves its prepaid work and ALL ingredients in one callback-free
    /// transaction. There is no hidden second chest or free second cycle.
    boolean dock(ServerLevel server, LocatorTableEntity bed, JigPattern program) {
        if (!busy || !active(server) || die != program || !isEmpty() || !batch.isEmpty()
                || idle() || uncut() == 0 || !program.current(server)
                || server.hasNeighborSignal(worldPosition) || server.hasNeighborSignal(bed.getBlockPos())
                || !bed.active(server) || bed.charge() < LocatorTableEntity.WORK_J
                || LocatorTableEntity.aheadOf(server, this) != bed || program.proof(server, bed).isEmpty())
            return false;
        for (int i = 0; i < SLOTS; i++) {
            var part = bed.getItem(i);
            if (!part.isEmpty()) getItems().set(i, part.split(1));
        }
        // A player may have taken parts off a partly powered finishing die.
        // Leave any excess spring energy on the first mechanism.
        charge += bed.releaseWork(WORK_J - charge);
        transferred = server.getGameTime();
        origin = MachinePorts.resolve(server, worldPosition, getBlockState()).side(Role.FEED);
        heading = bed.getBlockState().getValue(TransferTrayBlock.FACE);
        issue = -1;
        phase = Phase.WORK;
        return true;
    }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) {
            if (retry > server.getGameTime() + STEP) retry = server.getGameTime() + STEP;
            resolve(server);
            wake(server, 1);
        }
    }

    void wake(ServerLevel server, int ticks) {
        if (!busy && !isRemoved()) server.scheduleTick(worldPosition, getBlockState().getBlock(), ticks);
    }

    private void show(ServerLevel server) {
        BlockState state = getBlockState();
        server.blockEntityChanged(worldPosition);
        server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
    }

    private Component program(ServerLevel server, Item target, Item @Nullable [] grid) {
        return program(server, target, grid, this, 0, false);
    }

    private Component program(ServerLevel server, Item target, Item @Nullable [] grid, Container candidate,
                              long previousTicket, boolean selected) {
        if (busy || !batch.isEmpty()) return read();
        var tech = Manufacturing.missing(server, target);
        if (tech != null && !signed(previousTicket)) return Manufacturing.requires(tech);
        var pattern = target == Items.AIR ? null : JigPattern.find(server, target, grid);
        if (pattern == null || grid != null && pattern.proof(server, candidate).isEmpty())
            return Component.translatable(KEY + "unsupported");
        continuous();
        resetOutlet();
        receipts = null;
        product = target;
        imprint = grid;
        standardOnly = selected;
        resolve(server);
        issue = pattern.notReady(this);
        phase = issue < 0 ? Phase.POWER : getItem(issue).isEmpty() ? Phase.PARTS : Phase.EXTRA;
        show(server);
        wake(server, 1);
        return Component.translatable(KEY + "set", pattern.amount(), target.getDefaultInstance().getHoverName());
    }

    /// A one-shot call-off. Count only ordinary goods already at this
    /// outlet when accepting the paper. A downstream crane taking a part
    /// later does not reopen the job indefinitely.
    private Component order(ServerLevel server, KitDocketItem.Bill bill, long serial, String topic,
                            @Nullable Direction warehouse, boolean extra) {
        if (busy || isLocked()) return read();
        if (blank() && bill.rows().size() == 1) {
            var set = program(server, bill.rows().getFirst().item(), null);
            if (blank()) return set;
        }
        int target = 0;
        for (var line : bill.rows()) if (line.item() == product) target = line.target();
        if (target == 0) return Component.translatable(KEY + "select");
        if (quota > 0 && !idle()) return read();
        var side = MachinePorts.resolve(server, worldPosition, getBlockState()).side(Role.PRODUCT);
        // An additional delivery may ship existing slide stock, but never
        // bills the recipient for goods already sitting in their warehouse.
        // From this point the ordinary signed receipt tracks every new piece.
        var bay = topic.isEmpty() && !extra ? FreightBay.find(server, worldPosition.relative(side)) : null;
        var adjacent = PowerCableBlock.loaded(server,worldPosition.relative(side));
        var address = warehouse==null && topic.isEmpty() && adjacent!=null && adjacent.isAir()
                ? AssemblyOutfeedEntity.address(server,this,product) : null;
        consigned = address==null ? null : address.head();
        int before = 0;
        if (address!=null && !extra) {
            bay=address.rack();
            before=Math.min(target,address.committed());
        }
        if (bay != null) for (int i = 0; i < bay.getContainerSize(); i++) {
            var stack = bay.getItem(i);
            if (stack.is(product) && stack.getComponentsPatch().isEmpty()) before = Math.min(target, before + stack.getCount());
        }
        dryPickup = false;
        if (phase == Phase.DEFERRED) phase = Phase.PARTS;
        token = serial;
        replenishing = warehouse;
        if (warehouse == null) stockTool = false;
        project = topic;
        supply = topic.isEmpty() ? StudyFeed.OPEN : StudyFeed.quote(server, worldPosition, side, topic, product).status();
        quota = target;
        stocked = before;
        shipped = 0;
        if (idle()) phase = Phase.FILLED;
        else if (!batch.isEmpty()) phase = Phase.BLOCKED;
        else if (phase == Phase.FILLED) phase = Phase.POWER;
        show(server);
        ComparatorOutput.updateTransport(server, worldPosition, getBlockState().getBlock());
        wake(server, 1);
        if (extra) return Component.translatable(KEY + "additional", product.getDefaultInstance().getHoverName(), quota);
        return Component.translatable(KEY + "accepted", product.getDefaultInstance().getHoverName(), quota, stocked, left());
    }

    /// The controller carries only a request. A positive handoff transfers
    /// no item: the actual pattern, stock and shipment remain here. A new
    /// player job invalidates the previous owner's serial, even for the same
    /// product, so a reloaded drum cannot claim someone else's deliveries.
    boolean signed(long serial) {
        return serial != 0 && serial == token && quota > 0;
    }

    /// Stock selection is a quote, not a reservation. Another bench can
    /// take the last part before the gantry closes. Only the signing drum
    /// may release a still-empty, entirely unpaid job after a failed pick.
    /// Keep the old serial through reload so it cannot claim another job.
    void missedPickup() {
        if (busy && replenishing != null) dryPickup = true;
    }

    boolean defer(ServerLevel level, long owner) {
        if (phase == Phase.DEFERRED) return signed(owner);
        if (!dryPickup || busy || phase != Phase.PARTS || !signed(owner) || replenishing == null || charge != 0
                || !batch.isEmpty() || !isEmpty() || !active(level) || level.hasNeighborSignal(worldPosition))
            return false;
        var bed = LocatorTableEntity.aheadOf(level, this);
        if (bed == null || !bed.releasable(level, product)) return false;
        issue = -1;
        phase = Phase.DEFERRED;
        dryPickup = false;
        show(level);
        return true;
    }

    boolean booked() {
        return busy || charge > 0 || quota > 0 && !idle();
    }

    boolean holds(JigPattern pattern) { return pattern.sameAs(die); }

    @Nullable JigPattern drawing(ServerLevel level, Item item) {
        if (product != item) return JigPattern.find(level, item, null);
        return die != null && die.current(level) ? die : JigPattern.find(level, item, imprint);
    }

    /// A hand-laid imprint, including a mirrored or off-centre one, is
    /// deliberate. Swap it back to the ordinary drawing only if this drum
    /// cut the imprint itself. Do not disturb preloaded or powered fixtures.
    List<JigPattern> alternatives(ServerLevel server, Item item) {
        if (!isEmpty() || charge != 0 || isLocked()) return List.of();
        if (item == product && standardOnly) return List.of();
        if (item != product || imprint == null) return JigPattern.alternatives(server, item);
        if (!stockTool) return List.of();
        var options = new java.util.ArrayList<JigPattern>();
        var standard = JigPattern.find(server, item, null);
        if (standard != null) options.add(standard);
        for (var other : JigPattern.alternatives(server, item))
            if (!other.sameAs(die)) options.add(other);
        return options;
    }

    boolean index(ServerLevel server, KitOrder next, long serial, long previousTicket, String topic,
                  @Nullable Direction warehouse, @Nullable JigPattern change, boolean extra) {
        if (serial == 0 || !active(server) || booked()) return false;
        if (next.tool() != 0) {
            // A signed row is independent of the station's last die. No
            // fallback to a cheaper recipe, not even in a stock loop.
            var request = DieMark.resolve(server, next);
            if (request == null || change != null) return false;
            if (!holds(request)) {
                industrial(server, new ItemStack(next.item()), request.key());
                if (!active(server) || !holds(request)) return false;
            }
            stockTool = false;
        } else if (change != null) {
            if (warehouse == null || !batch.isEmpty() || !change.current(server)
                    || alternatives(server, next.item()).stream().noneMatch(change::sameAs)) return false;
            if (change.imprinted()) industrial(server, new ItemStack(next.item()), change.key());
            else program(server, next.item(), null);
            if (!active(server) || !change.sameAs(die)) return false;
            stockTool = change.imprinted();
        } else if (next.item() != product) {
            if (!batch.isEmpty() || !isEmpty()) return false;
            program(server, next.item(), null, this, previousTicket, false);
            if (next.item() != product || !active(server)) return false;
        }
        order(server, new KitDocketItem.Bill(java.util.List.of(next)), serial, topic, warehouse, extra);
        return signed(serial);
    }

    /// Releasing the slide during a change of die is not another delivery
    /// on the original docket. The rear bin has to take the complete lot.
    /// A partially shipped lot can stay on the slide until the next
    /// drawing has its parts. Test the return shelf without moving it.
    boolean canReturnOffcut(ServerLevel server, BlockPos shelf) {
        if (batch.isEmpty()) return true;
        var target = FreightBay.find(server, shelf);
        return target != null && offcutSlot(server, target) >= 0;
    }

    private int offcutSlot(ServerLevel server, Container target) {
        return busy || !idle() || !active(server) ? -1 : FreightBay.landing(target, batch);
    }

    boolean returnOffcut(ServerLevel server, BlockPos shelf) {
        if (batch.isEmpty()) return true;
        var target = FreightBay.find(server, shelf);
        if (target == null) return false;
        int slot = offcutSlot(server, target);
        if (slot < 0) return false;
        busy = true;
        try {
            ItemStack cargo = batch;
            batch = ItemStack.EMPTY;
            slide = 0;
            target.setItem(slot, cargo.copyWithCount(cargo.getCount() + target.getItem(slot).getCount()));
            target.setChanged();
            if (active(server)) show(server);
            return true;
        } finally {
            busy = false;
        }
    }

    Component setSample(ServerLevel server, ItemStack sample) {
        return setSample(server, sample, false);
    }

    Component setSample(ServerLevel server, ItemStack sample, boolean extra) {
        if (sample.is(ContentRegistry.SITE_DOCKET.get())) {
            if (sample.has(ContentRegistry.PRINT_RUN.get())) return Component.translatable("screen.veilmatics.kit.run.load");
            var bill = sample.get(ContentRegistry.EQUIPMENT_BILL.get());
            if (bill == null) return Component.translatable(KEY + "select");
            for (var row : bill.rows()) {
                if (row.tool() == 0 || (blank() ? bill.rows().size() != 1 : row.item() != product)) continue;
                if (booked() || isLocked()) return read();
                var request = DieMark.resolve(server, row);
                if (request == null) return Component.translatable(KEY + "unsupported");
                if (!holds(request)) {
                    var result = industrial(server, new ItemStack(row.item()), request.key());
                    if (!active(server) || !holds(request)) return result;
                }
            }
            return order(server, bill, 0, "", null, extra || sample.has(ContentRegistry.RUN_PAGE.get()));
        }
        if (quota > 0 && !idle()) return read();
        return program(server, sample.getComponentsPatch().isEmpty() ? sample.getItem() : Items.AIR, null);
    }

    Component industrial(ServerLevel server, ItemStack sample) {
        return industrial(server, sample, null);
    }

    Component industrial(ServerLevel server, ItemStack sample, @Nullable Identifier requested) {
        if (busy || booked() || !isEmpty() || !batch.isEmpty())
            return Component.translatable("status.veilmatics.assembly_gantry.clear");
        if (!sample.isComponentsPatchEmpty()) return Component.translatable(KEY + "unsupported");
        var target = BuiltInRegistries.ITEM.getKey(sample.getItem());
        var key = requested == null ? JigPattern.preferred(target) : requested;
        if (key.equals(target)) {
            if (requested == null || JigPattern.preferred(target).equals(target)) return setSample(server, sample);
            return program(server, sample.getItem(), null, this, 0, true);
        }
        var grid = JigPattern.industrial(server, sample.getItem(), key);
        if (grid == null) return requested == null ? setSample(server, sample) : Component.translatable(KEY + "unsupported");
        if (!JigPattern.matches(server, grid, key)) return Component.translatable(KEY + "unsupported");
        return capture(server, grid, sample.getItem());
    }

    Component capture(ServerLevel server) {
        return capture(server, this, JigPattern.survey(server, this));
    }

    private Component capture(ServerLevel server, Container sample, Item target) {
        Item[] grid = new Item[SLOTS];
        for (int i = 0; i < SLOTS; i++) grid[i] = sample.getItem(i).getItem();
        return program(server, target, grid, sample, 0, false);
    }

    Component release(ServerLevel server, ServerPlayer player) {
        if (busy) return read();
        resetOutlet();
        if (!batch.isEmpty()) {
            var output = batch.split(idle() ? batch.getCount() : releaseLimit());
            slide = batch.getCount();
            dispatched(output.getCount());
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, output);
            player.getInventory().setChanged();
            phase = idle() ? Phase.FILLED : Phase.SENT;
            show(server);
            wake(server, STEP);
            return Component.translatable(KEY + "retrieved", output.getCount(), output.getHoverName());
        }
        continuous();
        receipts = null;
        product = Items.AIR;
        imprint = null;
        resolve(server);
        phase = Phase.BLANK;
        issue = -1;
        show(server);
        ComparatorOutput.updateTransport(server, worldPosition, getBlockState().getBlock());
        return read();
    }

    /// Each refill stroke is bound to the original outlet. Co-workers can
    /// fill the bin between setup and delivery: never send those units again.
    /// A real kit already paid for remains clamped until a slot is free.
    private boolean reserve(ServerLevel server) {
        var stock = StockSchedule.at(server, this, replenishing);
        if (stock == null) {
            phase = Phase.BLOCKED;
            return false;
        }
        int live = stock.stored(product);
        int room = FreightBay.capacity(stock.bay(), new ItemStack(product));
        if (live >= quota) {
            var bed = LocatorTableEntity.aheadOf(server, this);
            if (isEmpty() && charge == 0 && (bed == null || bed.isEmpty() && bed.charge() == 0)) {
                stocked = quota - shipped;
                phase = Phase.FILLED;
            } else phase = Phase.BLOCKED;
            return false;
        }
        if (room == 0) {
            phase = Phase.BLOCKED;
            return false;
        }
        stocked = Math.max(stocked, live - shipped);
        quota = Math.min(quota, dialFilled() + room);
        return true;
    }

    private boolean route(ServerLevel server, Direction out, ItemStack stack) {
        return (consigned==null && localRoute(server, out, stack)) || shipping(server, out, stack) != null;
    }

    // A reserved research or replenishment order must reach its nominated
    // endpoint. Ordinary work can leave by rail when the local exit is open.
    private AssemblyOutfeedEntity.@Nullable Quote shipping(ServerLevel server, Direction out, ItemStack stack) {
        if (replenishing!=null || !project.isEmpty()) return null;
        if (consigned!=null) return AssemblyOutfeedEntity.find(server,this,stack,consigned);
        var adjacent = PowerCableBlock.loaded(server, worldPosition.relative(out));
        return adjacent != null && adjacent.isAir() ? AssemblyOutfeedEntity.find(server, this, stack) : null;
    }

    private boolean localRoute(ServerLevel server, Direction out, ItemStack stack) {
        if (!server.hasChunkAt(worldPosition.relative(out))) return false;
        if (TransportBlockEntity.present(server, worldPosition.relative(out)) instanceof TwinOutfeedEntity tray)
            return tray.admits(server, out.getOpposite());
        return PickerRoute.offer(server, worldPosition, out, -1, stack.copyWithCount(1), false) != null;
    }

    /// Withdraw from the slide before invoking a target's inventory callbacks.
    /// Belts take one unit; an adjacent store can receive the whole batch.
    private void discharge(ServerLevel server, Direction out, @Nullable SampleIntake lab) {
        phase = Phase.BLOCKED;
        int count = releaseLimit();
        if (consigned!=null) {
            dispatchRail(server,out,count);
            return;
        }
        if (TransportBlockEntity.present(server, worldPosition.relative(out)) instanceof TwinOutfeedEntity tray) {
            if (count < 1 || !tray.admits(server, out.getOpposite())) return;
            count = Math.min(2, count);
            var goods = batch.split(count);
            dispatched(count);
            phase = Phase.SENT;
            tray.catchLot(server, goods);
            observe(server, count);
            return;
        }
        var end = FreightBay.find(server, worldPosition.relative(out));
        int slot = end == null ? -1 : FreightBay.landing(end, batch.copyWithCount(count));
        if (slot >= 0) {
            ItemStack cargo = batch.split(count);
            dispatched(count);
            phase = Phase.SENT;
            end.setItem(slot, cargo.copyWithCount(cargo.getCount() + end.getItem(slot).getCount()));
            end.setChanged();
            observe(server, count);
        } else if (replenishing == null && localRoute(server, out, batch)) {
            ItemStack one = batch.split(1);
            var delivered = PickerRoute.offer(server, worldPosition, out, -1, one, true);
            if (delivered != null) {
                // Register the actual item accepted by the first carrier, not
                // a proposed output or a copy of the remaining batch.
                if (lab != null && TransportBlockEntity.present(server, worldPosition.relative(out))
                        instanceof TransportBlockEntity belt) belt.sampleSent(server, lab);
                dispatched(1);
                observe(server, 1);
                phase = Phase.SENT;
            } else if (!active(server)) Block.popResource(server, worldPosition, one);
            else if (batch.isEmpty()) batch = one;
            else batch.grow(1);
        } else dispatchRail(server,out,count);
    }

    private void dispatchRail(ServerLevel server, Direction out, int count) {
        if (count < 1) return;
        var shipment = shipping(server,out,batch);
        if (shipment == null) return;
        count = Math.min(count, shipment.capacity());
        var real = batch.split(count);
        dispatched(count);
        phase = Phase.SENT;
        shipment.head().launch(server, shipment.route(), real, consigned!=null, shipment.belt());
        observe(server, count);
    }

    private void turn(ServerLevel server, boolean mayDraw) {
        issue = -1;
        dryPickup = false;
        if (phase == Phase.DEFERRED) return;
        if (idle()) {
            phase = Phase.FILLED;
            return;
        }
        supply = StudyFeed.OPEN;
        if (server.hasNeighborSignal(worldPosition)) {
            phase = Phase.STOP;
            return;
        }
        var ports = MachinePorts.resolve(server, worldPosition, getBlockState());
        Direction out = ports.side(Role.PRODUCT);
        if (replenishing != null && !reserve(server)) return;
        SampleIntake lab = null;
        if (!project.isEmpty()) {
            var quote = StudyFeed.quote(server, worldPosition, out, project, product);
            supply = quote.status();
            if (supply != StudyFeed.OPEN) {
                phase = switch (supply) {
                    case SETTLED -> Phase.FILLED;
                    case LINE, FULL -> Phase.BLOCKED;
                    default -> Phase.STOP;
                };
                return;
            }
            lab = quote.endpoint();
        }
        if (!batch.isEmpty()) {
            discharge(server, out, lab);
            return;
        }
        if (blank()) {
            phase = Phase.BLANK;
            return;
        }
        if (die == null || !die.current(server)) resolve(server);
        phase = Phase.UNSAFE;
        if (die == null) return;
        issue = die.notReady(this);
        if (issue >= 0) {
            phase = getItem(issue).isEmpty() ? Phase.PARTS : Phase.EXTRA;
            return;
        }
        var result = die.proof(server, this);
        if (result.isEmpty()) return;
        if (!route(server, out, result)) {
            phase = Phase.BLOCKED;
            return;
        }
        if (charge < WORK_J) {
            phase = Phase.POWER;
            if (!mayDraw) return;
            int due = Math.min(WORK_J - charge, STEP_J);
            int paid = PowerCableBlock.transfer(server, worldPosition, ports.side(Role.POWER), due, STEP_J, true);
            charge += paid;
            if (paid > 0) {
                phase = Phase.WORK;
                paidAt = server.getGameTime();
                lastDraw = paid;
            }
            if (charge >= WORK_J && active(server)) turn(server, false);
            return;
        }
        // No callbacks between the last recipe check, taking the contents
        // and filling the slide. A neighbour may change on the notification.
        for (int i = 0; i < SLOTS; i++) {
            var part = getItem(i);
            if (!part.isEmpty()) part.shrink(1);
        }
        batch = result;
        charge -= WORK_J;
        stamp = server.getGameTime();
        setChanged();
        if (active(server)) {
            server.playSound(null, worldPosition, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, .32F, 1.28F);
            discharge(server, out, lab);
        }
    }

    void step(ServerLevel server) {
        if (busy) return;
        publish(server);
        if (!active(server)) return;
        var bed = LocatorTableEntity.aheadOf(server, this);
        if (paired != (bed != null)) {
            paired = bed != null;
            if (receipts != null) receipts.interrupt();
            show(server);
        }
        if (blank() && batch.isEmpty()) {
            if (bed != null) bed.idle(server);
            return;
        }
        long now = server.getGameTime();
        if (now < retry) {
            wake(server, Math.clamp(retry - now, 1, STEP));
            return;
        }
        long oldStamp = stamp;
        int old = signal(), stored = charge, before = batch.getCount(), priorIssue = issue;
        int counted = stocked, goal = quota;
        Phase prior = phase;
        var previous = supply;
        busy = true;
        retry = now + STEP;
        try {
            turn(server, true);
            if (!active(server)) return;
            boolean priorStop = refused;
            refused = phase == Phase.BLOCKED;
            if (phase == Phase.SENT) dispatchedAt = now;
            // A receipt on this tick takes precedence over the heartbeat.
            if (receipts != null || paidAt == now) observe(server, 0);
            slide = batch.getCount();
            if (phase != Phase.DEFERRED && idle()) phase = Phase.FILLED;
            if (bed != null) bed.advance(server, this);
            if (transferred == now) {
                // Complete both state mutations before notifying either neighbour.
                setChanged();
                if (!active(server)) return;
            }
            if (oldStamp != stamp || transferred == now) publish(server);
            if (oldStamp != stamp || transferred == now || counted != stocked || goal != quota
                    || prior != phase || stored != charge
                    || before != slide || priorIssue != issue || priorStop != refused || previous != supply)
                show(server);
            if (old != signal()) ComparatorOutput.updateTransport(server, worldPosition, getBlockState().getBlock());
        } finally {
            busy = false;
        }
        if (idle()) return;
        wake(server, bed == null && (phase == Phase.PARTS || phase == Phase.EXTRA || phase == Phase.STOP)
                ? STEP * 3 : STEP);
    }

    Component read() {
        if (isLocked()) return Component.translatable("status.veilmatics.power_probe.unloaded");
        if (level instanceof ServerLevel server && (blank() || phase == Phase.DEFERRED
                || phase == Phase.FILLED || phase == Phase.PARTS)) {
            var status = AssemblyTrace.status(server, this);
            if (status != null) return status;
        }
        if (blank()) return Component.translatable(KEY + "blank");
        var message = Component.translatable(KEY + "product", product.getDefaultInstance().getHoverName());
        if (phase == Phase.PARTS && issue >= 0) {
            message.append(Component.translatable(KEY + "parts", issue + 1, stencil[issue].getDefaultInstance().getHoverName()));
        } else if (phase == Phase.EXTRA && issue >= 0) {
            message.append(Component.translatable(KEY + "extra", issue + 1));
        } else if (supply != StudyFeed.OPEN) message.append(" ").append(supply.label());
        else message.append(Component.translatable(KEY + phase.name().toLowerCase(Locale.ROOT)));
        if (studyOrder()) message.append("  ").append(Component.translatable(KEY + "limit", dialFilled(), quota));
        else if (quota > 0) message.append("  " + dialFilled() + "/" + quota);
        if (!batch.isEmpty()) message.append(Component.translatable(KEY + "slide", batch.getCount()));
        if (charge > 0) message.append(" · " + EngineeringUnits.energy(charge) + " / " + EngineeringUnits.energy(WORK_J));
        return message;
    }

    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (!batch.isEmpty() && level instanceof ServerLevel server) {
            var cargo = batch;
            batch = ItemStack.EMPTY;
            Block.popResource(server, pos, cargo);
        }
        super.preRemoveSideEffects(pos, state);
    }

    private static Item item(ValueInput in, String name) {
        return in.read(name, Identifier.CODEC).flatMap(BuiltInRegistries.ITEM::getOptional).orElse(Items.AIR);
    }

    /// Die identity is the operator's setting; individual workpieces,
    /// call-off receipts and work already paid for belong to the old table.
    ModuleRule.Note blueprint(ModuleRule.Source source, boolean paired) {
        if (blank() || isLocked() || !project.isEmpty() || replenishing != null) return ModuleRule.Note.EMPTY;
        var server = source.level();
        if (token != 0) for (var side : Direction.values()) {
            var neighbour = worldPosition.relative(side);
            // A drum restarts at its first row, not whichever line happened
            // to be active in the old plant. Wait for its fresh ticket.
            if (source.inside(neighbour) && server.hasChunkAt(neighbour)
                    && server.getBlockEntity(neighbour) instanceof DieDrumEntity drum && drum.controls(this))
                return ModuleRule.Note.EMPTY;
        }
        var ids = new java.util.ArrayList<Identifier>();
        ids.add(BuiltInRegistries.ITEM.getKey(product));
        if (imprint != null) for (var item : imprint) ids.add(BuiltInRegistries.ITEM.getKey(item));
        var plan = JigPattern.find(server, product, imprint);
        int amount = plan == null ? 0 : plan.amount();
        return new ModuleRule.Note(standardOnly ? List.of(amount, paired ? 1 : 0, quota, 1)
                : List.of(amount, paired ? 1 : 0, quota), ids);
    }

    /// Prove an exact die with temporary one-piece samples. They go only
    /// into the crafting book; no real slot is touched and no recipe runs.
    boolean installDie(ServerLevel server, ModuleRule.Note note) {
        if (!blank() || !isEmpty() || !batch.isEmpty() || isLocked()) return false;
        if (note.ids().isEmpty()) return note.numbers().isEmpty();
        boolean standard = note.numbers().size() == 4 && note.number(3) == 1 && note.ids().size() == 1;
        if (note.numbers().size() != 3 && !standard || note.number(2) < 0 || note.number(2) > KitOrder.AMOUNT) return false;
        var target = AssemblyModules.item(note, 0);
        if (target == Items.AIR || Manufacturing.missing(server, target) != null) return false;
        Item[] exact = null;
        var grid = new net.minecraft.world.SimpleContainer(SLOTS);
        if (note.ids().size() > 1) {
            if (note.ids().size() != SLOTS + 1) return false;
            exact = new Item[SLOTS];
            for (int i = 0; i < SLOTS; i++) {
                exact[i] = AssemblyModules.item(note, i + 1);
                if (exact[i] != Items.AIR) grid.setItem(i, new ItemStack(exact[i]));
            }
        }
        var pattern = JigPattern.find(server, target, exact);
        if (pattern == null || pattern.amount() != note.number(0)
                || exact != null && pattern.proof(server, grid).isEmpty()) return false;
        product = target;
        imprint = exact;
        standardOnly = standard;
        quota = note.number(2);
        resolve(server);
        issue = pattern.notReady(this);
        phase = Phase.PARTS;
        return true;
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putInt("motor", charge);
        // The two tables share one paid deadline. Chunk activation or a
        // second neighbour notification must not advance a second step.
        if (retry > 0) output.putLong("next", retry);
        if (stamp >= 0) output.putLong("stroke", stamp);
        if (transferred >= 0) {
            output.putLong("transfer", transferred);
            output.putInt("transfer_side", origin.ordinal());
            output.putInt("transfer_face", heading.ordinal());
        }
        if (paidAt >= 0) {
            output.putLong("paid", paidAt);
            output.putInt("draw", lastDraw);
        }
        if (quota > 0) {
            output.putInt("goal", quota);
            if (consigned!=null) output.store("gantry_recipient",BlockPos.CODEC,consigned);
            if (token != 0) output.putLong("claim", token);
            if (replenishing != null) {
                output.store("tidy", Direction.CODEC, replenishing);
                if (stockTool) output.putBoolean("stock_tool", true);
                if (phase == Phase.DEFERRED) output.putBoolean("deferred", true);
            }
            if (!project.isEmpty()) {
                output.putString("study", project);
                if (supply == StudyFeed.SETTLED) output.putBoolean("settled", true);
            }
            output.putInt("booked", stocked);
            output.putInt("sent", shipped);
        }
        output.store("slide", ItemStack.OPTIONAL_CODEC, batch);
        if (!blank()) output.putString("product", BuiltInRegistries.ITEM.getKey(product).toString());
        if (standardOnly) output.putBoolean("standard_only", true);
        if (imprint != null) {
            output.putBoolean("custom", true);
            for (int i = 0; i < SLOTS; i++) if (imprint[i] != Items.AIR)
                output.putString("exact" + i, BuiltInRegistries.ITEM.getKey(imprint[i]).toString());
        }
    }

    @Override public ModelData getModelData() {
        return BeltFeed.of(outfeed, null);
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        receipts = null;
        charge = Math.clamp(input.getIntOr("motor", 0), 0, WORK_J);
        product = item(input, "product");
        quota = blank() ? 0 : Math.clamp(input.getIntOr("goal", 0), 0, (1 << 20) - 1);
        token = quota > 0 ? input.getLongOr("claim", 0) : 0;
        project = quota > 0 ? input.getStringOr("study", "") : "";
        replenishing = token != 0 && project.isEmpty() ? input.read("tidy", Direction.CODEC).orElse(null) : null;
        consigned = quota>0 && replenishing==null && project.isEmpty()
                ? input.read("gantry_recipient",BlockPos.CODEC).orElse(null) : null;
        stockTool = replenishing != null && input.getBooleanOr("stock_tool", false);
        supply = !project.isEmpty() && input.getBooleanOr("settled", false)
                ? StudyFeed.SETTLED : StudyFeed.read(input.getIntOr("supply", 0));
        stocked = Math.clamp(input.getIntOr("booked", 0), 0, quota);
        shipped = Math.clamp(input.getIntOr("sent", 0), 0, quota - stocked);
        stamp = input.getLongOr("stroke", -100);
        dispatchedAt = input.getLongOr("dispatch", -100);
        refused = input.getBooleanOr("refused", false);
        transferred = input.getLongOr("transfer", -100);
        origin = Direction.from3DDataValue(input.getIntOr("transfer_side", Direction.SOUTH.ordinal()));
        heading = Direction.from3DDataValue(input.getIntOr("transfer_face", Direction.SOUTH.ordinal()));
        paidAt = input.getLongOr("paid", -100);
        lastDraw = Math.clamp(input.getIntOr("draw", 0), 0, STEP_J);
        if (input.getIntOr("display", -1) >= 0) {
            for (int i = 0; i < SLOTS; i++) stencil[i] = item(input, "icon" + i);
            issue = Math.clamp(input.getIntOr("issue", -1), -1, SLOTS - 1);
            slide = Math.clamp(input.getIntOr("pending", 0), 0, 99);
            int exit = input.getByteOr("outfeed", (byte) -1);
            var before = getModelData();
            outfeed = exit >= 0 && exit < 6 ? Direction.from3DDataValue(exit) : null;
            BeltFeed.refresh(this, before);
            paired = input.getBooleanOr("paired", false);
            phase = Phase.values()[Math.clamp(input.getIntOr("phase", 0), 0, Phase.values().length - 1)];
            return;
        }
        retry = input.getLongOr("next", 0);
        batch = input.read("slide", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
        slide = batch.getCount();
        dryPickup = false;
        phase = replenishing != null && batch.isEmpty() && charge == 0 && input.getBooleanOr("deferred", false)
                ? Phase.DEFERRED : Phase.BLANK;
        imprint = null;
        standardOnly = !blank() && input.getBooleanOr("standard_only", false);
        if (input.getBooleanOr("custom", false)) {
            standardOnly = false;
            imprint = new Item[SLOTS];
            for (int i = 0; i < SLOTS; i++) imprint[i] = item(input, "exact" + i);
        }
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = super.getUpdateTag(registries);
        if (isLocked()) return tag;
        if (!blank()) tag.putString("product", BuiltInRegistries.ITEM.getKey(product).toString());
        for (int i = 0; i < SLOTS; i++) if (stencil[i] != Items.AIR)
            tag.putString("icon" + i, BuiltInRegistries.ITEM.getKey(stencil[i]).toString());
        tag.putInt("motor", charge);
        tag.putInt("phase", phase.ordinal());
        tag.putInt("issue", issue);
        if (quota > 0) {
            tag.putInt("goal", quota);
            if (studyOrder()) tag.putString("study", project);
            if (supply != StudyFeed.OPEN) tag.putInt("supply", supply.ordinal());
            tag.putInt("booked", stocked);
            tag.putInt("sent", shipped);
        }
        tag.putInt("pending", batch.getCount());
        if (outletBlocked()) tag.putBoolean("refused", true);
        if (dispatchedAt >= 0 && level != null && level.getGameTime() - dispatchedAt < STEP)
            tag.putLong("dispatch", dispatchedAt);
        if (level instanceof ServerLevel server && (!blank() || !batch.isEmpty())) {
            var side = MachinePorts.resolve(server, worldPosition, getBlockState()).side(Role.PRODUCT);
            tag.putByte("outfeed", (byte) side.ordinal());
        }
        tag.putLong("stroke", stamp);
        if (paired) tag.putBoolean("paired", true);
        if (transferred >= 0) {
            tag.putLong("transfer", transferred);
            tag.putInt("transfer_side", origin.ordinal());
            tag.putInt("transfer_face", heading.ordinal());
        }
        tag.putLong("paid", paidAt);
        tag.putInt("draw", lastDraw);
        return tag;
    }
}
