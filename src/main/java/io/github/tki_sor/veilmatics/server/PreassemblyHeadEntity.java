package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.JigTableEntity.STEP;
import static io.github.tki_sor.veilmatics.server.JigTableEntity.STEP_J;
import static io.github.tki_sor.veilmatics.server.JigTableEntity.WORK_J;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/// The locator can drive several heads instead of grabbing an incomplete kit.
/// No extra ticker, stored recipe, item buffer or copy of the parent order.
/// A paid return stroke deposits a complete standard batch into the world.
public final class PreassemblyHeadEntity extends BlockEntity {
    private static final String KEY = "status.veilmatics.preassembly.";
    public enum Phase { WAIT, POWER, WORK, SENT, FULL, SHORT }

    private int charge, draw;
    private long last = -100;
    private Phase phase = Phase.WAIT;
    private Item part = Items.AIR;
    private boolean busy;

    public PreassemblyHeadEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.PREASSEMBLY_RAM.get(), pos, state);
    }

    boolean stowed(long now) {
        return !busy && charge == 0 && (phase != Phase.SENT || AssemblyRecovery.still(now, last, STEP));
    }

    private static final int LEASE = 2 * STEP + 1;

    private boolean latched() {
        return phase == Phase.FULL || phase == Phase.POWER || phase == Phase.SHORT;
    }

    public Phase phase(long now) {
        if (latched() && level != null && level.isClientSide()) return phase;
        return now >= last && now - last < LEASE ? phase : Phase.WAIT;
    }

    public Item part() { return part; }
    public long last() { return last; }
    public int charge() { return charge; }
    public int draw() { return draw; }

    Component read(ServerLevel level) {
        Phase note = phase(level.getGameTime());
        var text = note == Phase.WAIT ? Component.translatable(KEY + "wait")
                : Component.translatable(KEY + note.name().toLowerCase(Locale.ROOT), part.getDefaultInstance().getHoverName());
        if (charge > 0) text.append(" · " + EngineeringUnits.energy(charge) + " / " + EngineeringUnits.energy(WORK_J));
        return text;
    }

    private void mark(ServerLevel level, Phase next, Item item, int paid) {
        long now = level.getGameTime();
        boolean send = part != item || paid > 0 || phase != next || phase(now) != next || next == Phase.SENT;
        last = now;
        phase = next;
        part = item;
        draw = paid;
        if (send && !isRemoved()) {
            BlockState state = getBlockState();
            level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
            if (latched()) level.scheduleTick(worldPosition, state.getBlock(), LEASE);
        }
    }

    /// Hold a stock, output or power stop while the bridge keeps
    /// requesting the same part. An abandoned stop gets one release packet,
    /// not a permanent ticker or a stream of identical updates.
    void expire(ServerLevel level) {
        if (!latched()) return;
        long age = level.getGameTime() - last;
        if (age < 0 || age >= LEASE) mark(level, Phase.WAIT, Items.AIR, 0);
        else level.scheduleTick(worldPosition, getBlockState().getBlock(), LEASE - (int) age);
    }

    static boolean reachable(BlockPos origin, BlockPos store, MachinePorts ports) {
        if (store.distManhattan(origin) > 1) return true;
        for (var side : KitTrussBlock.SIDES) if (origin.relative(side).equals(store))
            return LocatorTableEntity.input(ports, side);
        return false;
    }

    // One electrical inlet, one ten-tick meter. An idle post has no load.
    private static final int LANES = Electrical.CABLE_W * STEP / Electrical.TICKS_PER_SECOND / STEP_J;
    private record Stroke(PreassemblyHeadEntity head, Container end, JigPattern die, int due) {}

    private static final Comparator<PreassemblyHeadEntity> PAID_FIRST =
            Comparator.comparingInt(PreassemblyHeadEntity::charge).reversed();

    /// If one of two dies just finished, the remaining cut belongs on
    /// the partly wound press, not back on the nearest empty spring.
    /// Stable sorting keeps the usual reach order for tied springs.
    private static List<PreassemblyHeadEntity> priority(ServerLevel level, KitReach rail) {
        var heads = new ArrayList<PreassemblyHeadEntity>(rail.tools().size());
        boolean sort = false;
        for (var pos : rail.tools()) {
            if (!(TransportBlockEntity.present(level, pos) instanceof PreassemblyHeadEntity head)
                    || head.busy || head.isRemoved()) continue;
            sort |= !heads.isEmpty() && heads.getLast().charge < head.charge;
            heads.add(head);
        }
        if (sort) heads.sort(PAID_FIRST);
        return heads;
    }

    /// Pick disjoint cuts, then draw their real combined load. Brownouts
    /// wind only the springs that the grid can pay for this stroke.
    static boolean advance(ServerLevel level, LocatorTableEntity bed, JigTableEntity jig,
                           MachinePorts ports, KitReach rail, JigPattern finish, PickSheet.Ticket parent) {
        BlockPos origin = bed.getBlockPos();
        int width = Math.min(LANES, rail.tools().size());
        List<JigPattern> cuts = null;
        var jobs = new ArrayList<Stroke>(width);
        int requested = 0;
        for (var head : priority(level, rail)) {
            var pos = head.worldPosition;
            BlockPos store = pos.below();
            if (!reachable(origin, store, ports) || !KitReach.live(level, store) || !PickSheet.stockroom(level, store))
                continue;
            if (cuts == null) {
                var plan = new PreassemblyPlan(level, parent);
                cuts = new ArrayList<>(plan.ready(finish, width));
                if (cuts.isEmpty()) {
                    if (plan.shortage() != Items.AIR) {
                        bed.engaged(pos);
                        head.mark(level, Phase.SHORT, plan.shortage(), 0);
                    }
                    return false;
                }
            }
            Container end = FreightBay.find(level, store);
            if (end == null) continue;
            int at = 0;
            while (at < cuts.size()) {
                var cut = cuts.get(at);
                if (FreightBay.landing(end, new ItemStack(cut.product(), cut.amount())) >= 0) break;
                ++at;
            }
            if (at == cuts.size()) {
                if (jobs.isEmpty()) bed.engaged(pos);
                head.mark(level, Phase.FULL, cuts.getFirst().product(), 0);
                continue;
            }
            int due = Math.min(WORK_J - head.charge, STEP_J);
            jobs.add(new Stroke(head, end, cuts.remove(at), due));
            requested += due;
            if (cuts.isEmpty()) break;
        }
        if (jobs.isEmpty() || jig.stalled(level) || level.hasNeighborSignal(jig.getBlockPos())) return false;
        bed.disengage();
        for (var job : jobs) {
            bed.engaged(job.head.worldPosition);
            job.head.busy = true;
        }
        try {
            int budget = requested == 0 ? 0 : PowerCableBlock.transfer(level, origin, ports.side(Role.POWER),
                    requested, jobs.size() * STEP_J, true);
            for (var job : jobs) {
                int paid = Math.min(budget, job.due);
                budget -= paid;
                job.head.stroke(level, bed, jig, ports, rail, finish, job.die, job.end, paid);
            }
        } finally {
            for (var job : jobs) job.head.busy = false;
        }
        return true;
    }

    private void stroke(ServerLevel level, LocatorTableEntity bed, JigTableEntity jig, MachinePorts ports,
                        KitReach rail, JigPattern finish, JigPattern cut, Container end, int paid) {
        BlockPos origin = bed.getBlockPos();
        BlockPos bridge = origin.above();
        BlockPos store = worldPosition.below();
        if (paid > 0) {
            charge += paid;
            setChanged();
        }
        if (charge < WORK_J) {
            mark(level, paid > 0 ? Phase.WORK : Phase.POWER, cut.product(), paid);
            return;
        }
        // A network transfer can update redstone, invalidate a port or
        // change stock. Replan the complete kit before the last stroke.
        var order = jig.waiting(level);
        if (isRemoved() || !bed.active(level) || !bed.isEmpty() || bed.mate(level) != jig
                || order == null || order.die() != finish || order.cycles() == 0
                || !ports.holds(level, origin, bed.getBlockState()) || level.hasNeighborSignal(origin)
                || level.hasNeighborSignal(bridge) || level.hasNeighborSignal(jig.getBlockPos())
                || !cut.current(level) || jig.stalled(level)
                || KitTrussBlock.SHAPE.read(level, bridge) != rail.view()
                || !KitReach.live(level, store) || FreightBay.find(level, store) != end) return;
        var request = finish.collect(level, origin, ports, rail);
        if (request.missing() == 0) return;
        // A preceding post may already have delivered or changed our bill.
        var ready = new PreassemblyPlan(level, request).ready(finish, Math.min(LANES, rail.tools().size()));
        JigPattern confirm = null;
        for (var candidate : ready) {
            if (candidate.key().equals(cut.key()) && candidate.amount() == cut.amount()) {
                confirm = candidate;
                break;
            }
        }
        if (confirm == null) return;
        var product = new ItemStack(cut.product(), cut.amount());
        int slot = FreightBay.landing(end, product);
        if (slot < 0) return;
        var bill = confirm.collect(level, origin, ports, rail);
        if (!bill.valid() || bill.missing() != 0) return;
        var blanks = new ItemStack[PickSheet.AREA];
        Arrays.fill(blanks, ItemStack.EMPTY);
        var sources = bill.take(level, blanks);
        if (sources == null) return;
        charge = 0;
        product.grow(end.getItem(slot).getCount());
        end.setItem(slot, product);
        sources.forEach(Container::setChanged);
        if (!sources.contains(end)) end.setChanged();
        setChanged();
        mark(level, Phase.SENT, cut.product(), paid);
        JigTableEntity.recordBatch(level, worldPosition, cut.product(), cut.amount());
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        if (charge != 0) out.putInt("spring", charge);
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        charge = Math.clamp(input.getIntOr("spring", 0), 0, WORK_J);
        last = input.getLongOr("contact", -100);
        draw = Math.clamp(input.getIntOr("draw", 0), 0, STEP_J);
        phase = Phase.values()[Math.clamp(input.getIntOr("step", 0), 0, Phase.values().length - 1)];
        part = Item.byId(input.getIntOr("die", 0));
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        tag.putInt("spring", charge);
        tag.putLong("contact", last);
        tag.putInt("draw", draw);
        tag.putInt("step", phase.ordinal());
        tag.putInt("die", Item.getId(part));
        return tag;
    }
}
