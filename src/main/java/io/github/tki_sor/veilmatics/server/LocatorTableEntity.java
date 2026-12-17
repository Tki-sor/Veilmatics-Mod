package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.Arrays;
import java.util.Locale;
import io.github.tki_sor.veilmatics.simulation.AssemblyClock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// A two-stop infeed fixture for a jig table. The jig's work clock drives
/// both stages in delivery order, never two competing scheduled ticks.
/// There is only one die and it stays in the finishing table.
public final class LocatorTableEntity extends AssemblyBed {
    public static final int WORK_J = JigTableEntity.WORK_J / 2;
    static final int DEPTH = 2;
    private static final String KEY = "status.veilmatics.locator.";
    public enum Phase { APART, BACKWARDS, NO_DIE, PARTS, EXTRA, UNSAFE, PAUSE, POWER, CLAMP, HOLD, SLIDE, OUTLET, DONE }

    private final Item[] stencil = new Item[SLOTS];
    private Item product = Items.AIR;
    private int charge, lastDraw, issue = -1;
    private long paidAt = -100, handedAt = -100;
    private long pickedAt = -100;
    private @Nullable KitReach reach;
    // Bits address the truss's canonically sorted members. Only a
    // change of crew is synchronized, not another per-head motion clock.
    private int tools, truss;
    private long @Nullable [] paths;
    private long retryStock;
    private int shortSlot = -1;
    private Direction direction = Direction.NORTH;
    private Phase phase = Phase.APART;
    private boolean busy;

    public LocatorTableEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.LOCATOR_SLIDE.get(), pos, state);
        Arrays.fill(stencil, Items.AIR);
    }

    @Override public int getMaxStackSize() { return DEPTH; }
    boolean stowed(long now) {
        return !busy && charge == 0 && AssemblyRecovery.still(now, handedAt, JigTableEntity.STEP);
    }

    public int charge() { return charge; }
    public int issue() { return issue; }
    public Item product() { return product; }
    public Phase phase() { return phase; }
    public Item print(int slot) { return stencil[slot]; }
    public long handedAt() { return handedAt; }
    public long pickedAt() { return pickedAt; }
    public long path(int pocket) { return paths == null ? 0 : paths[pocket]; }
    public boolean crossing(long now) {
        // A transferred or edited block must not stop forever on a timestamp
        // from another world. Even the longest permitted rail takes four runs.
        return paths != null && now < pickedAt && pickedAt - now <= AssemblyClock.pickupTicks(20);
    }
    // The last leg delivers the parts to the comb. Let it clamp the
    // pieces on the next stroke, not on the same tick that they arrive.
    private boolean settlingKit(long now) {
        return crossing(now) || paths != null && now >= pickedAt && now - pickedAt < JigTableEntity.STEP;
    }

    public Direction direction() { return direction; }

    public int receivedJ(long now) {
        boolean live = phase == Phase.CLAMP && level != null && level.isClientSide();
        return AssemblyClock.indicated(now - paidAt, live) ? lastDraw : 0;
    }

    public float closure(long now, float partial) {
        float age = now - handedAt + partial;
        if (age >= 0 && age < 6) return 1F - age / 6;
        float lag = Math.clamp(1 - (now - paidAt + partial) / JigTableEntity.STEP, 0F, 1F);
        return Math.clamp((charge - lag * lastDraw) / WORK_J, 0F, 1F);
    }

    int signal() { return isLocked() ? 0 : phase == Phase.SLIDE ? 15 : charge * 12 / WORK_J; }

    private Direction output(ServerLevel server) {
        return MachinePorts.resolve(server, worldPosition, getBlockState()).side(Role.PRODUCT);
    }

    static @Nullable LocatorTableEntity aheadOf(ServerLevel server, JigTableEntity jig) {
        var in = MachinePorts.resolve(server, jig.getBlockPos(), jig.getBlockState()).side(Role.FEED);
        var pos = jig.getBlockPos().relative(in);
        return server.hasChunkAt(pos) && server.getBlockState(pos).getBlock() instanceof LocatorTableBlock
                && server.getBlockEntity(pos) instanceof LocatorTableEntity loc && loc.active(server)
                && loc.output(server) == in.getOpposite() ? loc : null;
    }

    @Nullable JigTableEntity mate(ServerLevel server) {
        var pos = worldPosition.relative(output(server));
        return server.hasChunkAt(pos) && server.getBlockEntity(pos) instanceof JigTableEntity jig && jig.active(server)
                && aheadOf(server, jig) == this ? jig : null;
    }

    static boolean input(MachinePorts ports, Direction face) {
        return ports.side(Role.FEED) == face || ports.side(Role.REAGENT) == face || ports.side(Role.MEDIUM) == face;
    }

    @Override boolean accepts(ServerLevel server, Direction face) {
        return input(MachinePorts.resolve(server, worldPosition, getBlockState()), face);
    }

    Component loadProgram(ServerLevel server, ServerPlayer viewer, ItemStack sample) {
        return loadProgram(server, viewer, sample, null);
    }

    Component loadProgram(ServerLevel server, ServerPlayer viewer, ItemStack sample, @Nullable Identifier drawing) {
        var jig = mate(server);
        if (jig == null) return Component.translatable("status.veilmatics.assembly_gantry.pair");
        if (!MachinePorts.permitted(viewer, server, jig.getBlockPos()))
            return Component.translatable("status.veilmatics.assembly_gantry.reach");
        if (busy || !isEmpty()) return Component.translatable("status.veilmatics.assembly_gantry.clear");
        return jig.industrial(server, sample, drawing);
    }

    @Override @Nullable Feed intake(ServerLevel server) {
        if (busy || server.hasNeighborSignal(worldPosition)) return null;
        var jig = mate(server);
        return jig == null ? null : jig.waiting(server);
    }

    @Override public boolean canPlaceItem(int slot, ItemStack item) {
        if (slot < 0 || slot >= SLOTS || isLocked()) return false;
        if (!(level instanceof ServerLevel server)) return stencil[slot] != Items.AIR;
        var feed = intake(server);
        return feed != null && getItem(slot).getCount() < feed.cycles() && feed.die().fits(slot, item);
    }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) server.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
    }

    private void show(ServerLevel server) {
        if (!active(server)) return;
        var state = getBlockState();
        server.blockEntityChanged(worldPosition);
        server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
    }

    private void clear(ServerLevel server, Phase next) {
        disengage();
        if (phase == next && product == Items.AIR && direction == output(server)) return;
        int before = signal();
        phase = next;
        issue = -1;
        product = Items.AIR;
        direction = output(server);
        Arrays.fill(stencil, Items.AIR);
        show(server);
        if (signal() != before) ComparatorOutput.updateTransport(server, worldPosition, getBlockState().getBlock());
    }

    void idle(ServerLevel server) { clear(server, Phase.NO_DIE); }

    void inspect(ServerLevel server) {
        publish(server);
        if (!active(server) || busy) return;
        var jig = mate(server);
        if (jig != null) {
            if (jig.blank()) idle(server);
            jig.wake(server, 1);
            return;
        }
        var pos = worldPosition.relative(output(server));
        clear(server, server.hasChunkAt(pos) && server.getBlockState(pos).getBlock() instanceof JigTableBlock
                ? Phase.BACKWARDS : Phase.APART);
        // Re-check a neighbour loaded across a chunk edge without asking
        // the server to load it. There is no free-running motor here.
        server.scheduleTick(worldPosition, getBlockState().getBlock(), 40);
    }

    int releaseWork(int room) {
        int moved = Math.min(room, charge);
        charge -= moved;
        return moved;
    }

    private boolean supply(ServerLevel server, Direction face, int goal) {
        int due = Math.min(goal - charge, JigTableEntity.STEP_J);
        if (due <= 0) return true;
        int paid = PowerCableBlock.transfer(server, worldPosition, face, due, JigTableEntity.STEP_J, true);
        if (paid == 0) return false;
        charge += paid;
        lastDraw = paid;
        paidAt = server.getGameTime();
        return true;
    }

    /// Share the truss trace between the carriage, the drum and arriving
    /// belts. Only rail geometry is cached; none of the stores are.
    @Nullable KitReach track(ServerLevel server, BlockState bridge) {
        reach = bridge.is(ContentRegistry.ASSEMBLY_GANTRY.get()) && AssemblyGantryBlock.linked(bridge)
                ? KitReach.read(server, worldPosition.above(), reach) : null;
        return reach;
    }

    /// Polling a restock roll must not start preassembly or claim inputs.
    /// Without a bridge, manually stocked and belt-fed beds still work.
    StockSchedule.@Nullable Probe available(ServerLevel server) {
        var head = worldPosition.above();
        var bridge = server.getBlockState(head);
        if (!bridge.is(ContentRegistry.ASSEMBLY_GANTRY.get())) return null;
        if (server.hasNeighborSignal(head) || server.hasNeighborSignal(worldPosition))
            return die -> new StockSchedule.Gap(DieDrumEntity.Phase.STOP);
        if (!isEmpty() || charge > 0)
            return die -> die.product() == product ? null : new StockSchedule.Gap(DieDrumEntity.Phase.CLEAR);
        var ports = MachinePorts.resolve(server, worldPosition, getBlockState());
        track(server, bridge);
        var survey = PickSheet.inspect(server, worldPosition, null, ports, reach, 1);
        return die -> shortage(server, die, ports, survey);
    }

    private StockSchedule.@Nullable Gap shortage(ServerLevel server, JigPattern die, MachinePorts ports,
                                                  PickSheet.Survey survey) {
        var ticket = die.quote(server, survey);
        if (ticket.missing() == 0) return ticket.valid() ? null : new StockSchedule.Gap(DieDrumEntity.Phase.UNSUPPORTED);
        if (reach == null || reach.tools().isEmpty()) return StockSchedule.Gap.first(die, ticket);
        var plan = new PreassemblyPlan(server, ticket);
        var cut = plan.next(die);
        if (cut == null) return StockSchedule.Gap.shortage(die, ticket, plan.shortage(), plan.missing());
        boolean hasStore = false;
        var lot = new ItemStack(cut.product(), cut.amount());
        for (var tool : reach.tools()) {
            var store = tool.below();
            if (!KitReach.live(server, store) || !PickSheet.stockroom(server, store)
                    || !PreassemblyHeadEntity.reachable(worldPosition, store, ports)) continue;
            var bay = FreightBay.find(server, store);
            if (bay != null && FreightBay.landing(bay, lot) >= 0) return null;
            hasStore |= bay != null;
        }
        return hasStore ? new StockSchedule.Gap(DieDrumEntity.Phase.SHELF)
                : StockSchedule.Gap.first(die, ticket);
    }

    boolean releasable(ServerLevel level, Item forProduct) {
        var head = worldPosition.above();
        return !busy && phase == Phase.PARTS && product == forProduct && charge == 0 && isEmpty()
                && active(level) && level.getBlockState(head).is(ContentRegistry.ASSEMBLY_GANTRY.get())
                && !level.hasNeighborSignal(head) && !level.hasNeighborSignal(worldPosition);
    }

    /// One paid half-stroke picks a complete kit. The second clamps and
    /// advances it. An incomplete kit stays in stock, not in a hidden buffer.
    private Phase collect(ServerLevel server, JigTableEntity jig, JigPattern die) {
        var head = worldPosition.above();
        var bridge = server.getBlockState(head);
        if (!bridge.is(ContentRegistry.ASSEMBLY_GANTRY.get())) {
            reach = null;
            return Phase.PARTS;
        }
        if (server.hasNeighborSignal(head)) return Phase.PAUSE;
        long now = server.getGameTime();
        if (shortSlot >= 0 && now < retryStock) {
            issue = shortSlot;
            return Phase.PARTS;
        }
        var ports = MachinePorts.resolve(server, worldPosition, getBlockState());
        disengage();
        track(server, bridge);
        var ticket = die.collect(server, worldPosition, ports, reach);
        if (ticket.missing() != 0) {
            issue = shortSlot = Integer.numberOfTrailingZeros(ticket.missing());
            boolean cutting = reach != null && !reach.tools().isEmpty()
                    && PreassemblyHeadEntity.advance(server, this, jig, ports, reach, die, ticket);
            if (!cutting) jig.missedPickup();
            retryStock = now + (cutting ? 1L : 2L) * JigTableEntity.STEP;
            return Phase.PARTS;
        }
        shortSlot = -1;
        issue = -1;
        if (!ticket.valid()) return Phase.UNSAFE;
        if (!supply(server, ports.side(Role.POWER), JigTableEntity.STEP_J)) return Phase.POWER;
        if (charge < JigTableEntity.STEP_J) return Phase.CLAMP;
        if (!active(server) || !isEmpty() || mate(server) != jig || !ports.holds(server, worldPosition, getBlockState())
                || server.getBlockState(head) != bridge
                || server.hasNeighborSignal(head) || server.hasNeighborSignal(worldPosition)
                || server.hasNeighborSignal(jig.getBlockPos()) || !die.current(server) || jig.stalled(server))
            return Phase.HOLD;
        var lanes = reach == null ? null : ticket.routes(worldPosition, reach);
        int distance = 0;
        if (lanes != null) {
            if (KitTrussBlock.SHAPE.read(server, head) != reach.view()) return Phase.HOLD;
            for (var entry : reach.paths().entrySet()) {
                for (long code : lanes) if (code == entry.getValue()) {
                    if (!KitReach.live(server, entry.getKey())) return Phase.HOLD;
                    distance = Math.max(distance, KitReach.length(code));
                    break;
                }
            }
        }
        var kit = new ItemStack[SLOTS];
        Arrays.fill(kit, ItemStack.EMPTY);
        var stores = ticket.take(server, kit);
        if (stores == null) return Phase.HOLD;
        for (int i = 0; i < SLOTS; i++) getItems().set(i, kit[i]);
        paths = lanes;
        pickedAt = now + AssemblyClock.pickupTicks(distance);
        setChanged();
        stores.forEach(Container::setChanged);
        if (active(server)) publish(server);
        return Phase.CLAMP;
    }

    private Phase align(ServerLevel server, JigTableEntity jig, Feed feed) {
        if (jig.phase() == JigTableEntity.Phase.STOP || server.hasNeighborSignal(worldPosition)) return Phase.PAUSE;
        if (jig.phase() == JigTableEntity.Phase.FILLED) return Phase.DONE;
        if (jig.phase() == JigTableEntity.Phase.DEFERRED) return Phase.HOLD;
        if (jig.stalled(server)) return Phase.OUTLET;
        if (feed.cycles() == 0) return Phase.HOLD;
        if (settlingKit(server.getGameTime())) return Phase.CLAMP;
        var die = feed.die();
        issue = die.notReady(this);
        if (issue >= 0 && isEmpty()) return collect(server, jig, die);
        if (issue >= 0) return getItem(issue).isEmpty() ? Phase.PARTS : Phase.EXTRA;
        if (die.proof(server, this).isEmpty()) return Phase.UNSAFE;
        if (charge < WORK_J) {
            var side = MachinePorts.resolve(server, worldPosition, getBlockState()).side(Role.POWER);
            if (!supply(server, side, WORK_J)) return Phase.POWER;
            if (charge < WORK_J) return Phase.CLAMP;
        }
        if (!jig.dock(server, this, die)) return Phase.HOLD;
        handedAt = server.getGameTime();
        return Phase.SLIDE;
    }

    void advance(ServerLevel server, JigTableEntity jig) {
        if (busy || !active(server) || mate(server) != jig) return;
        var feed = jig.waiting(server);
        if (feed == null) {
            clear(server, jig.blank() ? Phase.NO_DIE : Phase.UNSAFE);
            return;
        }
        int old = signal(), stored = charge, prior = issue, priorTools = tools, priorTruss = truss;
        Phase before = phase;
        busy = true;
        try {
            boolean changed = product != jig.product() || direction != output(server);
            product = jig.product();
            direction = output(server);
            for (int i = 0; i < SLOTS; i++) {
                changed |= stencil[i] != feed.die().icon(i);
                stencil[i] = feed.die().icon(i);
            }
            issue = -1;
            if (changed) {
                shortSlot = -1;
                disengage();
            }
            phase = align(server, jig, feed);
            if (phase != Phase.PARTS) disengage();
            if (!active(server)) return;
            if (phase == Phase.SLIDE) {
                setChanged();
                if (!active(server)) return;
                publish(server);
                changed = true;
            }
            if (changed || phase != before || issue != prior || stored != charge
                    || tools != priorTools || truss != priorTruss) show(server);
            if (old != signal()) ComparatorOutput.updateTransport(server, worldPosition, getBlockState().getBlock());
        } finally {
            busy = false;
        }
    }

    void disengage() { tools = truss = 0; }

    void engaged(BlockPos at) {
        if (reach == null) return;
        var members = reach.view().parts();
        int bit = members.indexOf(at);
        if (bit < 0) return;
        if (tools == 0) truss = members.hashCode();
        tools |= 1 << bit;
    }

    /// Never let an idle or blocked spare on a neighbouring rail stand
    /// in for the heads that are actually assigned to this order.
    public @Nullable ToolStroke stroke(long now) {
        if (level == null || tools == 0 || phase != Phase.PARTS) return null;
        if (level instanceof ServerLevel server && (!active(server) || !isEmpty())) return null;
        var bridge = worldPosition.above();
        var view = KitTrussBlock.SHAPE.read(level, bridge);
        if (!view.active() || !bridge.equals(view.owner()) || view.parts().hashCode() != truss
                || (level instanceof ServerLevel && (reach == null || reach.view() != view))) return null;
        return ToolStroke.read(level, now, view.parts(), tools);
    }

    Component read() {
        if (isLocked()) return Component.translatable("status.veilmatics.power_probe.unloaded");
        if (phase == Phase.PARTS && level instanceof ServerLevel server) {
            var cut = stroke(server.getGameTime());
            if (cut != null) return cut.status();
        }
        var text = phase == Phase.PARTS && issue >= 0
                ? Component.translatable(KEY + "parts", issue + 1, stencil[issue].getDefaultInstance().getHoverName())
                : Component.translatable(KEY + phase.name().toLowerCase(Locale.ROOT));
        if (charge > 0) text.append(" · " + EngineeringUnits.energy(charge) + " / " + EngineeringUnits.energy(WORK_J));
        return text;
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putInt("spring", charge);
        if (level != null && settlingKit(level.getGameTime())) {
            out.putLong("pickup", pickedAt);
            for (int i = 0; i < SLOTS; ++i) if (path(i) != 0) out.putLong("rail" + i, path(i));
        }
        if (handedAt >= 0) out.putLong("handoff", handedAt);
        if (paidAt >= 0) {
            out.putLong("paid", paidAt);
            out.putInt("draw", lastDraw);
        }
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        charge = Math.clamp(input.getIntOr("spring", 0), 0, WORK_J);
        paidAt = input.getLongOr("paid", -100);
        handedAt = input.getLongOr("handoff", -100);
        lastDraw = Math.clamp(input.getIntOr("draw", 0), 0, JigTableEntity.STEP_J);
        pickedAt = input.getLongOr("pickup", -100);
        paths = null;
        if (pickedAt >= 0) for (int i = 0; i < SLOTS; ++i) {
            long code = input.getLongOr("rail" + i, 0);
            if (code <= 0 || KitReach.length(code) > 20) continue;
            if (paths == null) paths = new long[SLOTS];
            paths[i] = code;
        }
        if (input.getIntOr("display", -1) < 0) return;
        product = input.read("workpiece", Identifier.CODEC).flatMap(BuiltInRegistries.ITEM::getOptional).orElse(Items.AIR);
        for (int i = 0; i < SLOTS; i++) stencil[i] = input.read("icon" + i, Identifier.CODEC)
                .flatMap(BuiltInRegistries.ITEM::getOptional).orElse(Items.AIR);
        phase = Phase.values()[Math.clamp(input.getIntOr("status", 0), 0, Phase.values().length - 1)];
        issue = Math.clamp(input.getIntOr("missing", -1), -1, SLOTS - 1);
        tools = input.getIntOr("heads", 0);
        truss = input.getIntOr("truss", 0);
        direction = Direction.from3DDataValue(input.getIntOr("ramp", Direction.NORTH.ordinal()));
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = super.getUpdateTag(registries);
        if (isLocked()) return tag;
        tag.putInt("spring", charge);
        tag.putInt("status", phase.ordinal());
        tag.putInt("missing", issue);
        if (tools != 0) {
            tag.putInt("heads", tools);
            tag.putInt("truss", truss);
        }
        tag.putLong("paid", paidAt);
        tag.putLong("handoff", handedAt);
        if (pickedAt >= 0) tag.putLong("pickup", pickedAt);
        if (level != null && crossing(level.getGameTime()))
            for (int i = 0; i < SLOTS; ++i) if (path(i) != 0) tag.putLong("rail" + i, path(i));
        tag.putInt("draw", lastDraw);
        tag.putInt("ramp", direction.ordinal());
        if (product != Items.AIR) tag.putString("workpiece", BuiltInRegistries.ITEM.getKey(product).toString());
        for (int i = 0; i < SLOTS; i++) if (stencil[i] != Items.AIR)
            tag.putString("icon" + i, BuiltInRegistries.ITEM.getKey(stencil[i]).toString());
        return tag;
    }
}
