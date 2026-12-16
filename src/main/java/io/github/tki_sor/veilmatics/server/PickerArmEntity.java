package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.simulation.AssemblyClock;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.server.PickerRoute.Pickup;
import io.github.tki_sor.veilmatics.server.PickerRoute.Tip;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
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
import org.jspecify.annotations.Nullable;

/// Two paid half-strokes per delivery. The source loses the real item
/// before the jaws swing; the destination receives it only when they open.
/// Redstone, a changed port, a full rack or a brownout can hold it mid-cycle.
public final class PickerArmEntity extends BlockEntity {
    public enum Phase { WAIT, FEED, TAKEN, SENT, BLOCKED, NO_TRAY, CONFLICT, POWER, STOP, AIM }
    public static final int HALF = AssemblyClock.ARM_HALF_TICKS;
    public static final int STROKE_J = AssemblyClock.ARM_HALF_J;
    static final String KEY = "status.veilmatics.picker.";
    private Phase phase = Phase.WAIT;
    private ItemStack held = ItemStack.EMPTY;
    private Item sample = Items.AIR, silhouette = Items.AIR;
    private Tip from = Tip.HOME, to = Tip.HOME, launch = Tip.HOME;
    private boolean trimming;
    private int input = -1, output = -1, cursor, credit;
    private long moved = -100, retry;
    private boolean busy;

    public PickerArmEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.PICKER_SERVO.get(), pos, state);
    }

    boolean stowed(long now) {
        return !busy && held.isEmpty() && credit == 0 && AssemblyRecovery.still(now, moved, travelTicks());
    }

    public Phase phase() { return phase; }
    public Tip from() { return from; }
    public Tip to() { return to; }
    public Item carrying() { return silhouette; }
    public Item pattern() { return sample; }
    public long movedAt() { return moved; }
    public int travelTicks() { return trimming ? HALF / 2 : HALF; }
    public boolean trimming() { return trimming; }

    private Tip park() {
        var back = getBlockState().getValue(PickerArmBlock.FACING).getOpposite();
        return new Tip(5 * back.getStepX(), 11, 5 * back.getStepZ());
    }
    public int output() {
        if (phase == Phase.SENT) return 15;
        return (level instanceof ServerLevel ? !held.isEmpty() : silhouette != Items.AIR) ? 8 : 0;
    }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) wake(server, 1);
    }

    void wake(ServerLevel server, int ticks) {
        if (!busy && !isRemoved()) server.scheduleTick(worldPosition, getBlockState().getBlock(), ticks);
    }

    boolean active(ServerLevel server) {
        return level == server && !isRemoved() && TransportBlockEntity.available(server, worldPosition)
                && TransportBlockEntity.present(server, worldPosition) == this;
    }

    private void sync(ServerLevel server) {
        if (!active(server)) return;
        BlockState state = getBlockState();
        server.blockEntityChanged(worldPosition);
        server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
    }

    void teach(ServerLevel server, Role role, int index) {
        if (role == Role.FEED) input = index;
        else output = index;
        sync(server);
        wake(server, 1);
    }

    void tune(ServerLevel server, Item pattern) {
        sample = pattern;
        sync(server);
        wake(server, 1);
    }

    void reset(ServerLevel server) {
        input = output = -1;
        tune(server, Items.AIR);
    }

    /// Empty hand on the raised stop recovers the exact item, not its icon.
    boolean reclaim(ServerLevel server, net.minecraft.server.level.ServerPlayer player) {
        if (busy || held.isEmpty() || !player.getMainHandItem().isEmpty() || !active(server)
                || phase != Phase.BLOCKED && phase != Phase.NO_TRAY && phase != Phase.POWER
                    && phase != Phase.STOP && phase != Phase.CONFLICT) return false;
        ItemStack actual = held;
        held = ItemStack.EMPTY;
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, actual);
        player.getInventory().setChanged();
        phase = Phase.WAIT;
        from = to;
        to = park();
        trimming = false;
        moved = server.getGameTime();
        sync(server);
        ComparatorOutput.updateTransport(server, worldPosition, getBlockState().getBlock());
        wake(server, HALF);
        return true;
    }

    private @Nullable Pickup choose(ServerLevel server, Direction in, Direction out) {
        var source = worldPosition.relative(in);
        if (!FreightBay.online(server, source)) {
            phase = Phase.FEED;
            return null;
        }
        if (input < 0 && TransportBlockEntity.present(server, source) instanceof TransportBlockEntity belt) {
            ItemStack item = belt.pickAtMouth(server, worldPosition, null);
            if (!PickerRoute.matches(item, sample)) return null;
            var target = PickerRoute.offer(server, worldPosition, out, output, item, false);
            if (target != null) return new Pickup(item, -1, null, belt, PickerRoute.point(in, null, -1, true), target);
            phase = Phase.BLOCKED;
            return null;
        }
        var box = FreightBay.find(server, source);
        if (box == null || input >= 0 && !(box instanceof TransferTrayEntity)) {
            phase = input >= 0 ? Phase.NO_TRAY : Phase.FEED;
            return null;
        }

        // One pass, skipping stock the live recipient does not need. A
        // mismatched pile in the first cell must not starve the second.
        Item lastRejected = Items.AIR;
        int size = box.getContainerSize();
        for (int i = 0; i < (input >= 0 ? 1 : size); i++) {
            int slot = input >= 0 ? input : (cursor + i) % size;
            var stack = box.getItem(slot);
            if (stack.isEmpty() || stack.is(lastRejected) || !PickerRoute.matches(stack, sample)) continue;
            ItemStack one = stack.copyWithCount(1);
            Tip dest = PickerRoute.offer(server, worldPosition, out, output, one, false);
            if (dest != null) return new Pickup(one, slot, box, null, PickerRoute.point(in, box, slot, false), dest);
            phase = Phase.BLOCKED;
            lastRejected = one.getItem();
        }
        return null;
    }

    /// No reservations survive a callback. A partial payment remains in the
    /// local flywheel; a stopped or blocked arm draws nothing.
    private void motor(ServerLevel server, boolean allowDraw) {
        var ports = MachinePorts.resolve(server, worldPosition, getBlockState());
        var in = ports.side(Role.FEED);
        var out = ports.side(Role.PRODUCT);
        if (!server.isAreaLoaded(worldPosition, 1) || server.hasNeighborSignal(worldPosition)) {
            phase = Phase.STOP;
            return;
        }
        if (in == out) {
            phase = Phase.CONFLICT;
            return;
        }
        if (output >= 0 && !(TransportBlockEntity.present(server, worldPosition.relative(out)) instanceof TransferTrayEntity)) {
            phase = Phase.NO_TRAY;
            return;
        }
        phase = Phase.WAIT;
        Pickup next = held.isEmpty() ? choose(server, in, out) : null;
        if (held.isEmpty() && next == null) return;
        Tip landing = next != null ? next.from() : PickerRoute.offer(server, worldPosition, out, output, held, false);
        if (landing == null) {
            phase = Phase.BLOCKED;
            return;
        }
        if (credit < STROKE_J) {
            phase = Phase.POWER;
            if (!allowDraw) return;
            int paid = PowerCableBlock.transfer(server, worldPosition, ports.side(Role.POWER),
                    STROKE_J - credit, STROKE_J, true);
            credit += paid;
            if (credit >= STROKE_J && active(server)) motor(server, false);
            return;
        }
        // Another feeder may fill the quoted pocket while the arm is
        // crossing the table. Keep the real part in the closed jaws and
        // centre them on the new pocket *before* the actual handoff.
        // Likewise an empty return cannot teleport to a different pickup.
        // The flywheel is already paid. Realignment uses that same stroke.
        if (moved < 0 && held.isEmpty()) to = park();
        if (!to.equals(landing)) {
            trimming = true;
            from = to;
            to = landing;
            phase = Phase.AIM;
            moved = server.getGameTime();
            retry = moved + travelTicks();
            return;
        }
        if (next != null) {
            ItemStack cargo = next.lift(server, worldPosition);
            if (cargo.isEmpty()) return;
            if (!active(server)) {
                Block.popResource(server, worldPosition, cargo);
                return;
            }
            held = cargo;
            cursor = next.slot() + 1;
            phase = Phase.TAKEN;
            from = launch = next.from();
            to = next.to();
        } else {
            ItemStack cargo = held;
            held = ItemStack.EMPTY;
            Tip dest = PickerRoute.offer(server, worldPosition, out, output, cargo, true);
            if (dest == null) {
                if (active(server)) held = cargo;
                else Block.popResource(server, worldPosition, cargo);
                phase = Phase.BLOCKED;
                return;
            }
            phase = Phase.SENT;
            to = launch;
            from = dest;
        }
        moved = server.getGameTime();
        trimming = false;
        credit -= STROKE_J;
    }

    void step(ServerLevel server) {
        if (busy || !active(server)) return;
        long now = server.getGameTime();
        if (now < retry) {
            wake(server, Math.clamp(retry - now, 1, HALF));
            return;
        }
        busy = true;
        retry = now + HALF;
        int old = output(), energy = credit;
        Phase before = phase;
        try {
            motor(server, true);
            if (!active(server)) return;
            if (before != phase || moved == now || output() != old) {
                sync(server);
                if (old != output()) ComparatorOutput.updateTransport(server, worldPosition, getBlockState().getBlock());
            } else if (credit != energy) server.blockEntityChanged(worldPosition);
        } finally {
            busy = false;
        }
        wake(server, phase == Phase.AIM ? travelTicks() :
                phase == Phase.WAIT || phase == Phase.FEED || phase == Phase.STOP ? 20 : HALF);
    }

    Component read() {
        var state = Component.translatable(KEY + phase.name().toLowerCase(Locale.ROOT));
        if (!held.isEmpty()) state.append(Component.translatable(KEY + "held", held.getHoverName()));
        if (phase == Phase.POWER) state.append("  " + EngineeringUnits.energy(credit) + " / " + EngineeringUnits.energy(STROKE_J));
        return state;
    }

    Component setting() {
        Component name = sample == Items.AIR ? Component.translatable(KEY + "any") : sample.getDefaultInstance().getHoverName();
        return Component.translatable(KEY + "settings", name, input < 0 ? "·" : input + 1, output < 0 ? "·" : output + 1);
    }

    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level instanceof ServerLevel server && !held.isEmpty()) {
            ItemStack drop = held;
            held = ItemStack.EMPTY;
            Block.popResource(server, pos, drop);
        }
        super.preRemoveSideEffects(pos, state);
    }

    /// Positions are cells in the tray's own frame. The tray and arm
    /// rotate together, so the row and column must not rotate a second time.
    ModuleRule.Note blueprint(ModuleRule.Source s) {
        var ports = s.ports() != null ? s.ports() : MachinePorts.resolve(s.level(), s.pos(), s.live());
        return AssemblyModules.dial(sample, input, output,
                AssemblyModules.link(s, ports.side(Role.FEED), true, input),
                AssemblyModules.link(s, ports.side(Role.PRODUCT), false, output));
    }

    boolean installGrip(Item filter, int take, int put) {
        if (take < -1 || take > 8 || put < -1 || put > 8 || !held.isEmpty()) return false;
        input = take;
        output = put;
        sample = filter;
        return true;
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.store("jaws", ItemStack.OPTIONAL_CODEC, held);
        output.putInt("pickup", input);
        output.putInt("setdown", this.output);
        output.putInt("cursor", cursor);
        output.putInt("work", credit);
        output.putInt("from", from.packed());
        output.putInt("to", to.packed());
        output.putLong("next", retry);
        output.putLong("at", moved);
        output.putInt("phase", phase.ordinal());
        if (!held.isEmpty()) output.putInt("launch", launch.packed());
        if (trimming) output.putBoolean("trim", true);
        if (sample != Items.AIR) output.store("pattern", Identifier.CODEC, BuiltInRegistries.ITEM.getKey(sample));
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        from = Tip.unpack(input.getIntOr("from", Tip.HOME.packed()));
        to = Tip.unpack(input.getIntOr("to", Tip.HOME.packed()));
        sample = input.read("pattern", Identifier.CODEC).flatMap(BuiltInRegistries.ITEM::getOptional).orElse(Items.AIR);
        moved = input.getLongOr("at", -100);
        phase = Phase.values()[Math.clamp(input.getIntOr("phase", 0), 0, Phase.values().length - 1)];
        trimming = input.getBooleanOr("trim", false);
        if (input.getBooleanOr("public_view", false)) {
            silhouette = input.read("show", Identifier.CODEC).flatMap(BuiltInRegistries.ITEM::getOptional).orElse(Items.AIR);
            return;
        }
        held = input.read("jaws", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
        launch = Tip.unpack(input.getIntOr("launch", from.packed()));
        if (!held.isEmpty() && moved < 0) moved = 0;
        this.input = Math.clamp(input.getIntOr("pickup", -1), -1, 8);
        output = Math.clamp(input.getIntOr("setdown", -1), -1, 8);
        cursor = Math.clamp(input.getIntOr("cursor", 0), 0, 54);
        credit = Math.clamp(input.getIntOr("work", 0), 0, STROKE_J);
        retry = input.getLongOr("next", 0);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        tag.putBoolean("public_view", true);
        tag.putInt("phase", phase.ordinal());
        tag.putInt("from", from.packed());
        tag.putInt("to", to.packed());
        tag.putLong("at", moved);
        if (trimming) tag.putBoolean("trim", true);
        if (!held.isEmpty()) tag.putString("show", BuiltInRegistries.ITEM.getKey(held.getItem()).toString());
        if (sample != Items.AIR) tag.putString("pattern", BuiltInRegistries.ITEM.getKey(sample).toString());
        return tag;
    }
}
