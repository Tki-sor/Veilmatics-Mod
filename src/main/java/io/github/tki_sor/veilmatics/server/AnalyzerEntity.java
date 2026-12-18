package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.research.ResearchView;
import io.github.tki_sor.veilmatics.server.ResearchLedger.Sample;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// The turntable holds physical samples. A partly analyzed sample keeps its
/// subject and its paid work when the team changes research.
public final class AnalyzerEntity extends BlockEntity implements WorldlyContainer, SampleIntake {
    public enum Mode { IDLE, WAITING, OFFLINE, WORKING, PAUSED, UNLOADED }
    public static final int RATED_W = ResearchView.ANALYZER_W;
    private static final int STEP_J = RATED_W / 2;
    private static final String KEY = "status.veilmatics.industrial_analyzer.";
    private static final int[] SLOTS = {0,1,2,3,4,5,6,7};
    private final ItemStack[] tray = new ItemStack[SLOTS.length];
    private final Sample[] plans = new Sample[SLOTS.length];
    private final int[] paid = new int[SLOTS.length];
    private Mode mode = Mode.IDLE;
    private ItemStack specimen = ItemStack.EMPTY;
    private int progress, required, watts, phaseWatts, held;
    private @Nullable Item requested;
    private long measured;
    private boolean processing;

    public AnalyzerEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.ANALYZER.get(), pos, state);
        Arrays.fill(tray, ItemStack.EMPTY);
    }

    public ItemStack sample() { return specimen; }
    public Mode mode() { return mode; }
    public int progressJ() { return progress; }
    public int requiredJ() { return required; }
    public int watts() { return watts; }

    public int ratedWatts() {
        return level != null && level.getBlockState(worldPosition.above()).getBlock() instanceof PhaseLensBlock
                ? RATED_W + PhaseLensBlock.WATTS : RATED_W;
    }

    public int phaseAt(long tick) {
        return inputAt(tick) == 0 ? 0 : phaseWatts;
    }
    public long sampledAt() { return measured; }
    public int visibleCount() { return held; }
    public @Nullable Item nextSample() { return requested; }

    /// Interpolate only within the interval already bought from the grid.
    public int percentAt(long tick) {
        if (required <= 0) return 0;
        int elapsed = Math.clamp(tick - measured, 0, PowerWindow.TICKS);
        return Math.clamp(100L * (progress + watts * elapsed / Electrical.TICKS_PER_SECOND) / required, 0, 100);
    }

    public int inputAt(long tick) {
        return tick >= measured && tick - measured < PowerWindow.TICKS ? watts : 0;
    }
    /// A final half-step may ask for less than the nominal wattage. It is
    /// not a brownout if the supply met that smaller request in full.
    public boolean starvedAt(long tick) {
        int input = inputAt(tick);
        return input > 0 && input < Math.min(ratedWatts() / 2, required - progress) * 2;
    }

    public boolean clearForRemoval() { return !processing && isEmpty(); }

    private int vacant() {
        for (int slot : SLOTS) if (tray[slot].isEmpty()) return slot;
        return -1;
    }

    @Override public int room(ServerLevel server) {
        if (processing || server != level || isRemoved() || !installed(server)) return 0;
        int open = 0;
        for (int slot : SLOTS) if (tray[slot].isEmpty()) open++;
        return open;
    }

    @Override public int deficit(ServerLevel server, Item item) {
        if (server != level || isRemoved() || vacant() < 0 || !installed(server)) return 0;
        var ledger = ResearchLedger.get(server);
        if (ledger.request(item) == null) return 0;
        return Math.max(0, ledger.unclaimed(server, worldPosition, item) - available(ledger, item));
    }

    /// This tray alone: neither upstream belts nor work already pledged to
    /// another study may be advertised as a spare for the selected order.
    int available(ResearchLedger ledger, Item item) {
        var project = ledger.tech();
        if (project == null) return 0;
        int count = 0;
        for (int slot : SLOTS) {
            var plan = plans[slot];
            if (plan == null || !ledger.outstanding(plan)) {
                if (tray[slot].is(item)) count++;
            } else if (project.id().equals(plan.tech()) && plan.item() == item) count++;
        }
        return count;
    }

    public @Nullable Item missing(ServerLevel server) {
        if (level == server && !isRemoved() && vacant() >= 0)
            for (var item : ResearchLedger.get(server).requirements()) if (deficit(server, item) > 0) return item;
        return null;
    }

    @Override public boolean receive(ServerLevel server, ItemStack one, boolean commit) {
        if (processing || one.isEmpty() || !one.isComponentsPatchEmpty() || deficit(server, one.getItem()) == 0)
            return false;
        if (commit) insert(vacant(), one);
        return true;
    }

    @Override public boolean receiveFromBelt(ServerLevel server, ItemStack one, boolean commit) {
        if (processing || server != level || isRemoved() || vacant() < 0
                || one.getCount() != 1 || !one.isComponentsPatchEmpty()) return false;
        var transit = ResearchLedger.get(server).dispatch;
        if (deficit(server, one.getItem()) == 0 && !transit.boundFor(server, this, one)) return false;
        if (commit) {
            transit.landed(one);
            insert(vacant(), one);
        }
        return true;
    }

    private void stockChanged() {
        if (!processing && level instanceof ServerLevel server)
            ResearchLedger.get(server).inventoryChanged(server, this);
    }

    private void insert(int slot, ItemStack one) {
        tray[slot] = one.copyWithCount(1);
        stockChanged();
        setChanged();
    }

    @Override public int getContainerSize() { return tray.length; }
    @Override public int getMaxStackSize() { return 1; }
    @Override public int[] getSlotsForFace(Direction face) { return SLOTS; }
    @Override public ItemStack getItem(int i) { return tray[i]; }
    @Override public boolean canTakeItemThroughFace(int i, ItemStack stack, Direction side) { return false; }
    @Override public boolean canTakeItem(Container target, int i, ItemStack stack) { return false; }
    @Override public boolean stillValid(Player player) { return Container.stillValidBlockEntity(this, player); }
    @Override public boolean canPlaceItemThroughFace(int i, ItemStack stack, Direction side) { return canPlaceItem(i, stack); }
    @Override public boolean canPlaceItem(int i, ItemStack stack) {
        return tray[i].isEmpty() && level instanceof ServerLevel server && receive(server, stack, false);
    }
    @Override public void setItem(int i, ItemStack stack) {
        if (canPlaceItem(i, stack)) insert(i, stack);
    }
    @Override public boolean isEmpty() { for (var item : tray) if (!item.isEmpty()) return false; return true; }
    @Override public void clearContent() {
        Arrays.fill(tray, ItemStack.EMPTY);
        Arrays.fill(plans, null);
        Arrays.fill(paid, 0);
        stockChanged();
        setChanged();
    }
    @Override public ItemStack removeItemNoUpdate(int i) {
        var result = tray[i];
        tray[i] = ItemStack.EMPTY;
        plans[i] = null;
        paid[i] = 0;
        if (!result.isEmpty()) stockChanged();
        return result;
    }
    @Override public ItemStack removeItem(int i, int count) {
        if (count <= 0 || processing) return ItemStack.EMPTY;
        var result = removeItemNoUpdate(i);
        if (!result.isEmpty()) setChanged();
        return result;
    }

    InteractionResult use(ServerLevel level, ServerPlayer player, ItemStack item) {
        if (!item.isEmpty()) {
            if (!receive(level, item, true)) {
                if (ResearchLedger.get(level).requested(item.getItem()) == 0) return InteractionResult.PASS;
                player.sendOverlayMessage(Component.translatable(KEY + (!item.getComponentsPatch().isEmpty() ? "custom"
                        : vacant() < 0 ? "full" : "enough")));
                return InteractionResult.SUCCESS;
            }
            var name = item.getHoverName();
            item.consume(1, player);
            player.sendOverlayMessage(Component.translatable(KEY + "accepted", name));
            return InteractionResult.SUCCESS;
        } else if (player.isSecondaryUseActive()) {
            int slot = returnSlot(ResearchLedger.get(level));
            if (slot >= 0) {
                var sample = removeItem(slot, 1);
                if (!sample.isEmpty()) {
                    var name = sample.getHoverName();
                    player.getInventory().placeItemBackInInventory(sample, Prediction.SERVER_ONLY);
                    player.sendOverlayMessage(Component.translatable(KEY + "returned", name));
                    return InteractionResult.SUCCESS;
                }
            }
        }
        if (!player.isSecondaryUseActive()) ResearchNetwork.open(player, ResearchLedger.get(level));
        else player.sendOverlayMessage(status(level));
        return InteractionResult.SUCCESS;
    }

    /// Return surplus and unused stock before disturbing a paid specimen.
    private int returnSlot(ResearchLedger ledger) {
        int pick = -1, best = Integer.MAX_VALUE;
        for (int i = tray.length - 1; i >= 0; --i) if (!tray[i].isEmpty()) {
            if (plans[i] != null && !ledger.outstanding(plans[i])) return i;
            if (plans[i] == null && ledger.requested(tray[i].getItem()) == 0) return i;
            if (paid[i] < best) {
                pick = i;
                best = paid[i];
            }
        }
        return pick;
    }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) {
            int offset = Math.floorMod(worldPosition.hashCode(), PowerWindow.TICKS);
            server.scheduleTick(worldPosition, getBlockState().getBlock(), 1 + offset);
        }
    }

    void step(ServerLevel server) {
        if (processing || isRemoved()) return;
        processing = true;
        try {
            analyze(server, ResearchLedger.get(server));
        } finally {
            processing = false;
            if (!isRemoved()) server.scheduleTick(worldPosition, getBlockState().getBlock(), PowerWindow.TICKS);
        }
    }

    private boolean installed(ServerLevel server) {
        return !(getBlockState().getBlock() instanceof PavilionBlock.Bay)||PavilionRail.connected(server,worldPosition);
    }

    private void analyze(ServerLevel server, ResearchLedger ledger) {
        // Reading a conductor's indirect power can cross a second block.
        // Do not fetch an unloaded neighbor or run as though it had no signal.
        boolean missingArea = !ledger.paused() && !server.isAreaLoaded(worldPosition, 2);
        if (ledger.paused() || missingArea || SignalLanes.held(server, worldPosition) || !installed(server)) {
            int held = current(ledger, null);
            ledger.observePaused(server, this, held < 0 ? null : plans[held], held < 0 ? 0 : paid[held]);
            display(server, missingArea ? Mode.UNLOADED : Mode.PAUSED, held, 0);
            return;
        }
        int slot = current(ledger, server);
        if (slot >= 0 && paid[slot] >= plans[slot].joules()) {
            if (ledger.complete(server, plans[slot])) {
                removeItemNoUpdate(slot);
                setChanged();
            }
            if (isRemoved()) return;
            slot = current(ledger, server);
        }
        if (slot < 0) {
            // A hopper may have filled an earlier slot during this interval.
            // It must not push a half-finished slide off the microscope.
            for (int i : SLOTS) {
                if (tray[i].isEmpty()) continue;
                if (plans[i] != null) {
                    if (ledger.outstanding(plans[i])) continue;
                    // Another bench filled the quota. The material remains real;
                    // only its now-obsolete work credit expires.
                    plans[i] = null;
                    paid[i] = 0;
                    setChanged();
                }
                if (ledger.unclaimed(server, worldPosition, tray[i].getItem()) > 0) {
                    slot = i;
                    break;
                }
            }
        }
        if (slot >= 0) {
            var order = plans[slot] != null ? plans[slot] : ledger.request(tray[slot].getItem());
            if (order == null) return;
            int balance = order.joules() - paid[slot];
            int grid = PowerCableBlock.transfer(server, worldPosition, null,
                    Math.min(STEP_J, balance), STEP_J, true);
            if (isRemoved()) return;
            int optical = PhaseLensBlock.draw(server, worldPosition.above(), balance - grid);
            int amount = grid + optical;
            if (isRemoved()) return;
            if (amount > 0) {
                plans[slot] = order;
                paid[slot] += amount;
                setChanged();
            }
            display(server, amount > 0 ? Mode.WORKING : Mode.OFFLINE, slot, amount, optical);
            ledger.observe(server, this, order, paid[slot] - amount, amount * 2);
            return;
        }
        boolean waiting = ledger.awaitingSamples();
        display(server, waiting ? Mode.WAITING : Mode.IDLE, -1, 0);
        ledger.observe(server, this, null, 0, 0);
    }

    private int current(ResearchLedger ledger, @Nullable ServerLevel server) {
        var project = ledger.tech();
        if (project != null) for (int i : SLOTS) if (plans[i] != null
                && project.id().equals(plans[i].tech()) && ledger.outstanding(plans[i])
                && (server == null || ledger.unclaimed(server, worldPosition, plans[i].item()) > 0)) return i;
        return -1;
    }

    private void display(ServerLevel level, Mode next, int i, int amount) {
        display(level, next, i, amount, 0);
    }

    private void display(ServerLevel level, Mode next, int i, int amount, int optical) {
        var item = i < 0 ? ItemStack.EMPTY : tray[i];
        int prior = i < 0 ? 0 : paid[i] - amount;
        int count = 0;
        for (var sample : tray) if (!sample.isEmpty()) ++count;
        var request = next == Mode.WAITING && count < tray.length ? missing(level) : null;
        if (mode == next && amount == 0 && progress == prior && held == count
                && request == requested && specimen.getItem() == item.getItem()) return;
        requested = request;
        held = count;
        mode = next;
        specimen = item.copy();
        progress = prior;
        required = i < 0 ? 0 : plans[i] == null ? ResearchLedger.SAMPLE_J : plans[i].joules();
        watts = amount * 2;
        phaseWatts = optical * 2;
        measured = level.getGameTime();
        var state = getBlockState();
        level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
    }

    Component status(ServerLevel level) {
        if (mode == Mode.WORKING) return Component.translatable(KEY + "working", specimen.getHoverName(),
                EngineeringUnits.power(inputAt(level.getGameTime())), percentAt(level.getGameTime()));
        if (mode == Mode.OFFLINE) return Component.translatable(KEY + "offline");
        if (mode == Mode.PAUSED) return Component.translatable(KEY + "paused");
        if (mode == Mode.UNLOADED) return Component.translatable(KEY + "unloaded");
        if (mode == Mode.WAITING && vacant() < 0) return Component.translatable(KEY + "full");
        var item = missing(level);
        if (item != null) return Component.translatable(KEY + "waiting", item.getDefaultInstance().getHoverName());
        return Component.translatable(KEY + (isEmpty() ? "idle" : "loaded"));
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        for (int i : SLOTS) if (!tray[i].isEmpty()) {
            output.store("sample" + i, ItemStack.CODEC, tray[i]);
            if (plans[i] != null) {
                output.putString("subject" + i, plans[i].tech());
                output.putInt("cost" + i, plans[i].joules());
                output.putInt("work" + i, paid[i]);
            }
        }
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        if (input.getBooleanOr("display", false)) {
            mode = Mode.values()[Math.clamp(input.getIntOr("mode", 0), 0, Mode.values().length - 1)];
            specimen = input.read("sample", Identifier.CODEC).flatMap(BuiltInRegistries.ITEM::getOptional)
                    .map(Item::getDefaultInstance).orElse(ItemStack.EMPTY);
            progress = input.getIntOr("progress", 0);
            required = input.getIntOr("required", 0);
            watts = input.getIntOr("watts", 0);
            phaseWatts = input.getIntOr("phase_w", 0);
            measured = input.getLongOr("measured", 0);
            held = Math.clamp(input.getIntOr("held", 0), 0, tray.length);
            requested = input.read("request", Identifier.CODEC).flatMap(BuiltInRegistries.ITEM::getOptional).orElse(null);
            return;
        }
        for (int i : SLOTS) {
            tray[i] = input.read("sample" + i, ItemStack.CODEC).orElse(ItemStack.EMPTY);
            String tech = input.getStringOr("subject" + i, "");
            int cost = input.getIntOr("cost" + i, 0);
            paid[i] = tray[i].isEmpty() || tech.isEmpty() || cost <= 0 ? 0
                    : Math.clamp(input.getIntOr("work" + i, 0), 0, cost);
            plans[i] = paid[i] > 0 ? new Sample(tech, ResearchInheritance.subject(tech, tray[i].getItem()), cost) : null;
        }
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var data = new CompoundTag();
        data.putBoolean("display", true);
        data.putInt("mode", mode.ordinal());
        if (!specimen.isEmpty()) data.putString("sample", BuiltInRegistries.ITEM.getKey(specimen.getItem()).toString());
        data.putInt("progress", progress);
        data.putInt("required", required);
        data.putInt("watts", watts);
        if (phaseWatts > 0) data.putInt("phase_w", phaseWatts);
        data.putLong("measured", measured);
        data.putInt("held", held);
        if (requested != null) data.putString("request", BuiltInRegistries.ITEM.getKey(requested).toString());
        return data;
    }
}
