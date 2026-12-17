package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.JigTableEntity.STEP;
import static io.github.tki_sor.veilmatics.server.JigTableEntity.STEP_J;
import static io.github.tki_sor.veilmatics.server.JigTableEntity.WORK_J;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.Arrays;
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

/// The locator drives a single head instead of grabbing an incomplete kit.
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
        return phase == Phase.FULL || phase == Phase.POWER;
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

    /// Hold an amber stop or a dark power contact while the bridge keeps
    /// requesting the same part. An abandoned stop gets one release packet,
    /// not a permanent ticker or a stream of identical updates.
    void expire(ServerLevel level) {
        if (!latched()) return;
        long age = level.getGameTime() - last;
        if (age < 0 || age >= LEASE) mark(level, Phase.WAIT, Items.AIR, 0);
        else level.scheduleTick(worldPosition, getBlockState().getBlock(), LEASE - (int) age);
    }

    private static boolean reachable(BlockPos origin, BlockPos store, MachinePorts ports) {
        if (store.distManhattan(origin) > 1) return true;
        for (var side : KitTrussBlock.SIDES) if (origin.relative(side).equals(store))
            return LocatorTableEntity.input(ports, side);
        return false;
    }

    /// Same accessible faces as the pickup. If the closest tray is full,
    /// a later head with a free bin may take over; never run both at once.
    static boolean advance(ServerLevel level, LocatorTableEntity bed, JigTableEntity jig,
                           MachinePorts ports, KitReach rail, JigPattern finish, PickSheet.Ticket parent) {
        BlockPos origin = bed.getBlockPos();
        JigPattern cut = null;
        for (var pos : rail.tools()) {
            BlockPos store = pos.below();
            if (!reachable(origin, store, ports) || !KitReach.live(level, store) || !PickSheet.stockroom(level, store)
                    || !(level.getBlockEntity(pos) instanceof PreassemblyHeadEntity head)
                    || head.busy || head.isRemoved()) continue;
            if (cut == null) {
                var plan = new PreassemblyPlan(level, parent);
                cut = plan.next(finish);
                if (cut == null) {
                    if (plan.shortage() != Items.AIR) head.mark(level, Phase.SHORT, plan.shortage(), 0);
                    return false;
                }
            }
            Container end = FreightBay.find(level, store);
            if (end == null) continue;
            var product = new ItemStack(cut.product(), cut.amount());
            if (FreightBay.landing(end, product) < 0) {
                head.mark(level, Phase.FULL, cut.product(), 0);
                continue;
            }
            head.busy = true;
            try {
                head.stroke(level, bed, jig, ports, rail, finish, cut, end, product);
            } finally {
                head.busy = false;
            }
            return true;
        }
        return false;
    }

    private void stroke(ServerLevel level, LocatorTableEntity bed, JigTableEntity jig, MachinePorts ports,
                        KitReach rail, JigPattern finish, JigPattern cut, Container end, ItemStack product) {
        BlockPos origin = bed.getBlockPos();
        BlockPos bridge = origin.above();
        BlockPos store = worldPosition.below();
        if (jig.stalled(level) || level.hasNeighborSignal(jig.getBlockPos())) return;
        int due = Math.min(WORK_J - charge, STEP_J);
        int paid = due == 0 ? 0 : PowerCableBlock.transfer(level, origin, ports.side(Role.POWER), due, STEP_J, true);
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
        var confirm = new PreassemblyPlan(level, request).next(finish);
        if (confirm == null || confirm.product() != cut.product() || confirm.amount() != cut.amount()) return;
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
