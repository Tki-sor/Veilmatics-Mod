package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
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

/// Four physical pockets around one indexing head. Only the chosen analyzer
/// receives the real part; the rotating plate never credits work or energy.
public final class SampleCarouselEntity extends BlockEntity implements WorldlyContainer, SampleIntake {
    public enum Mode { IDLE, TURNING, PAUSED, NO_BENCH, BLOCKED, SURPLUS, UNLOADED, RETURNING, QUEUED, RETURN_BLOCKED }
    private static final int[] SLOTS = {0, 1, 2, 3};
    private static final Direction[] OUTLETS = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    private static final String KEY = "status.veilmatics.sample_carousel.";
    private final ItemStack[] tray = {ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY};
    private Mode mode = Mode.IDLE;
    private int phase, nextBench, nextSlot;
    private int lastFill;
    private int active = -1, turn;
    private long started;
    private int receiving = -1;
    private final Direction[] incoming = {Direction.UP, Direction.UP, Direction.UP, Direction.UP};
    private final long[] entered = {-100, -100, -100, -100};

    /// Rotation in clockwise quarter turns; the escapement dwells before
    /// the output shuttle pushes the part over the rim.
    public static float rotation(int turn, float elapsed) {
        float t = Math.clamp((elapsed - 1) / (travelTicks(turn) - 4), 0F, 1F);
        return turn * t * t * (3 - 2 * t);
    }

    public int receiving() { return receiving; }
    public Direction receivedFrom() { return receiving < 0 ? Direction.UP : incoming[receiving]; }
    public long receivedAt() { return receiving < 0 ? -100 : entered[receiving]; }
    public Direction receivedFrom(int slot) { return incoming[slot]; }
    public long receivedAt(int slot) { return entered[slot]; }

    /// Quote the nearest empty recess at the entry edge. Allow for
    /// one more tick of travel as the incoming piece reaches the plate.
    public int receiveSlot(Direction from) {
        if (!from.getAxis().isHorizontal()) return vacant();
        float position = phase;
        if (active >= 0 && level != null) position += rotation(turn, level.getGameTime() - started + 1);
        int desired = switch (from) {
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> 0;
        };
        int choice = -1;
        float best = Float.POSITIVE_INFINITY;
        for (int i : SLOTS) {
            if (!tray[i].isEmpty()) continue;
            float d = Math.abs(position + i - desired);
            float distance = Math.abs(d - Math.round(d / 4) * 4);
            if (distance < best) {
                best = distance;
                choice = i;
            }
        }
        return choice;
    }

    public SampleCarouselEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.CAROUSEL.get(), pos, state);
    }

    public static int turns(int from, int to) { return ((to - from + 1) & 3) - 1; }
    public static int travelTicks(int quarterTurns) { return 6 + 2 * Math.abs(quarterTurns); }
    public int phase() { return phase; }
    public int activeSlot() { return active; }
    public int quarterTurns() { return turn; }
    public long startedAt() { return started; }
    public Mode mode() { return mode; }
    public int occupied() {
        int used = 0;
        for (var item : tray) if (!item.isEmpty()) used++;
        return used;
    }
    public boolean clearForRemoval() { return isEmpty(); }

    private @Nullable AnalyzerEntity neighbor(ServerLevel server, int side) {
        var pos = worldPosition.relative(OUTLETS[side]);
        if (!(TransportBlockEntity.present(server, pos) instanceof AnalyzerEntity lab)
                || !PowerCableBlock.activePosition(server, pos)) return null;
        return lab;
    }

    private static boolean serving(AnalyzerEntity lab) {
        return switch (lab.mode()) {
            case OFFLINE, PAUSED, UNLOADED -> false;
            default -> true;
        };
    }

    private boolean stopped(ServerLevel server) {
        return !server.isAreaLoaded(worldPosition, 2) || server.hasNeighborSignal(worldPosition)
                || ResearchLedger.get(server).paused();
    }

    @Override public int room(ServerLevel server) {
        return server == level && !isRemoved() && !stopped(server) ? tray.length - occupied() : 0;
    }

    @Override public boolean canPark(ServerLevel server) {
        return server == level && !isRemoved() && vacant() >= 0;
    }

    /// Samples for a paused or queued project still belong to a real
    /// supply line. Don't order them twice when that project starts.
    /// An isolated or redstone-disabled disk stops renewing after 30t.
    private boolean connected(ServerLevel server) {
        if (!server.isAreaLoaded(worldPosition, 2) || server.hasNeighborSignal(worldPosition)) return false;
        for (int port : SLOTS) {
            var lab = neighbor(server, port);
            if (lab != null && !server.hasNeighborSignal(lab.getBlockPos())) return true;
        }
        return false;
    }

    private void hold(ServerLevel server, ResearchLedger ledger) {
        if (!connected(server)) return;
        for (var piece : tray) {
            if (!piece.isEmpty() && ledger.reserved(piece.getItem())) ledger.dispatch.park(server, this, piece);
        }
    }

    /// An energized specimen is already excluded from the global balance.
    /// Subtract only its unclaimed neighbors and the loose pieces on this disk.
    private int unfilled(ServerLevel server, ResearchLedger ledger, Item part) {
        if (ledger.request(part) == null) return 0;
        int unclaimed = ledger.unclaimed(part);
        if (unclaimed == 0) return 0;
        int demand = unclaimed;
        boolean open = false;
        for (int i : SLOTS) {
            var lab = neighbor(server, i);
            if (lab == null) continue;
            int paid = ledger.unclaimed(server, lab.getBlockPos(), part) - unclaimed;
            demand -= Math.max(0, lab.available(ledger, part) - paid);
            if (demand <= 0) return 0;
            if (serving(lab) && lab.room(server) > 0) open = true;
        }
        return open ? demand : 0;
    }

    @Override public int deficit(ServerLevel server, Item part) {
        if (room(server) == 0) return 0;
        int demand = unfilled(server, ResearchLedger.get(server), part);
        for (var piece : tray) if (piece.is(part)) demand--;
        return Math.max(0, demand);
    }

    @Override public boolean receive(ServerLevel server, ItemStack one, boolean commit) {
        if (one.isEmpty() || !one.isComponentsPatchEmpty() || deficit(server, one.getItem()) == 0) return false;
        if (commit) insert(vacant(), one, server);
        return true;
    }

    @Override public boolean receiveFromBelt(ServerLevel server, ItemStack one, boolean commit) {
        return receiveFromBelt(server, one, commit, Direction.UP);
    }

    @Override public boolean receiveFromBelt(ServerLevel server, ItemStack one, boolean commit, Direction from) {
        if (server != level || isRemoved() || one.getCount() != 1 || !one.isComponentsPatchEmpty()
                || vacant() < 0) return false;
        var dispatch = ResearchLedger.get(server).dispatch;
        if (deficit(server, one.getItem()) == 0 && !dispatch.boundFor(server, this, one)) return false;
        if (commit) {
            int slot = receiveSlot(from);
            if (slot < 0) return false;
            dispatch.landed(one);
            receiving = slot;
            incoming[slot] = from;
            entered[slot] = server.getGameTime();
            insert(slot, one, server);
        }
        return true;
    }

    private int vacant() {
        for (int slot : SLOTS) if (tray[slot].isEmpty()) return slot;
        return -1;
    }

    private void insert(int slot, ItemStack one, ServerLevel server) {
        tray[slot] = one.copyWithCount(1);
        var ledger = ResearchLedger.get(server);
        if (ledger.reserved(one.getItem()) && connected(server))
            ledger.dispatch.park(server, this, tray[slot]);
        changed(server);
        if (active < 0) schedule(server, 1);
    }

    private void changed(ServerLevel server) {
        server.blockEntityChanged(worldPosition);
        var state = getBlockState();
        int fill = occupied();
        if (fill != lastFill) {
            lastFill = fill;
            ComparatorOutput.updateTransport(server, worldPosition, state.getBlock());
        }
        server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
    }

    private void schedule(ServerLevel server, int delay) {
        server.scheduleTick(worldPosition, getBlockState().getBlock(), delay);
    }

    @Override public void onLoad() {
        super.onLoad();
        lastFill = occupied();
        if (level instanceof ServerLevel server && lastFill > 0) {
            hold(server, ResearchLedger.get(server));
            schedule(server, 1);
        }
    }

    /// Prefer a shorter queue. A tie visits the next bench clockwise,
    /// including after a reload, so a sparse feed keeps every station in play.
    private int target(ServerLevel server, ItemStack piece) {
        int chosen = -1, mostRoom = 0;
        for (int offset : SLOTS) {
            int port = (nextBench + offset) & 3;
            var lab = neighbor(server, port);
            if (lab == null || !serving(lab)) continue;
            int room = lab.room(server);
            if (room > mostRoom && lab.receiveFromBelt(server, piece, false)) {
                chosen = port;
                mostRoom = room;
            }
        }
        return chosen;
    }

    private @Nullable TransportBlockEntity outfeed(ServerLevel server, int port) {
        var side = OUTLETS[port];
        var target = worldPosition.relative(side);
        if (!(TransportBlockEntity.present(server, target) instanceof TransportBlockEntity belt)
                || !BeltSeam.returnTrack(belt.getBlockState(), side)) return null;
        return belt;
    }

    /// Recheck at the lip. While the disk was turning, another player
    /// could have resumed this order, reversed the belt or filled its slot.
    private boolean deliver(ServerLevel server, ResearchLedger ledger, int port, ItemStack cargo) {
        if (cargo.isEmpty()) return false;
        if (mode == Mode.RETURNING) {
            if (ledger.reserved(cargo.getItem())) return false;
            var belt = outfeed(server, port);
            if (belt == null || !belt.receivePick(server, worldPosition, OUTLETS[port], cargo, true)) return false;
            ledger.dispatch.landed(cargo);
            return true;
        }
        var lab = neighbor(server, port);
        return lab != null && serving(lab) && unfilled(server, ledger, cargo.getItem()) > 0
                && lab.receiveFromBelt(server, cargo, true);
    }

    void step(ServerLevel server) {
        if (isRemoved() || isEmpty()) return;
        var ledger = ResearchLedger.get(server);
        if (stopped(server)) {
            if (ledger.paused()) hold(server, ledger);
            waitAt(server, !server.isAreaLoaded(worldPosition, 2) ? Mode.UNLOADED : Mode.PAUSED);
            return;
        }
        long now = server.getGameTime();
        if (active >= 0) {
            long remaining = started + travelTicks(turn) - now;
            if (remaining > 0) {
                schedule(server, (int) remaining);
                return;
            }
            phase = (phase + turn) & 3;
            int port = (phase + active) & 3;
            if (deliver(server, ledger, port, tray[active])) {
                tray[active] = ItemStack.EMPTY;
                entered[active] = -100;
            }
            if (mode != Mode.RETURNING) nextBench = (port + 1) & 3;
            nextSlot = (active + 1) & 3;
            active = -1;
            turn = 0;
            if (isEmpty()) {
                mode = Mode.IDLE;
                changed(server);
                return;
            }
        }

        boolean requested = false, blockedReturn = false;
        int destination = -1, surplus = -1;
        for (int offset : SLOTS) {
            int slot = (nextSlot + offset) & 3;
            var piece = tray[slot];
            if (piece.isEmpty()) continue;
            if (ledger.requested(piece.getItem()) == 0) {
                if (ledger.reserved(piece.getItem())) {
                    if (connected(server)) ledger.dispatch.park(server, this, piece);
                } else {
                    ledger.dispatch.landed(piece);
                    if (surplus < 0) surplus = slot;
                }
                continue;
            }
            requested = true;
            if (unfilled(server, ledger, piece.getItem()) == 0) continue;
            ledger.dispatch.park(server, this, piece);
            if (destination < 0) {
                destination = target(server, piece);
                if (destination >= 0) active = slot;
            }
        }
        // Give the benches priority, but make room on a full tray even
        // if a continuous stream of fresh samples is crossing the disk.
        if (surplus >= 0 && (destination < 0 || vacant() < 0)) {
            for (int offset : SLOTS) {
                int port = (surplus + phase + offset) & 3;
                var belt = outfeed(server, port);
                if (belt == null) continue;
                if (!belt.receivePick(server, worldPosition, OUTLETS[port], tray[surplus], false)) {
                    blockedReturn = true;
                    continue;
                }
                active = surplus;
                destination = port;
                break;
            }
        }
        if (destination < 0) {
            if (!requested) {
                waitAt(server, blockedReturn ? Mode.RETURN_BLOCKED : surplus >= 0 ? Mode.SURPLUS : Mode.QUEUED);
                return;
            }
            boolean attached = false;
            for (int i : SLOTS) if (neighbor(server, i) != null) { attached = true; break; }
            waitAt(server, attached ? Mode.BLOCKED : Mode.NO_BENCH);
            return;
        }
        turn = turns(active + phase, destination);
        started = now;
        mode = active == surplus ? Mode.RETURNING : Mode.TURNING;
        changed(server);
        schedule(server, travelTicks(turn));
    }

    private void waitAt(ServerLevel server, Mode next) {
        if (mode != next || active >= 0) {
            active = -1;
            turn = 0;
            mode = next;
            changed(server);
        }
        schedule(server, 10);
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
        if (canPlaceItem(i, stack)) insert(i, stack, (ServerLevel) level);
    }
    @Override public boolean isEmpty() { for (var item : tray) if (!item.isEmpty()) return false; return true; }
    @Override public void clearContent() {
        for (int slot : SLOTS) removeItemNoUpdate(slot);
        if (level instanceof ServerLevel server) changed(server);
    }

    @Override public ItemStack removeItemNoUpdate(int slot) {
        var part = tray[slot];
        if (part.isEmpty()) return part;
        if (level instanceof ServerLevel server) ResearchLedger.get(server).dispatch.landed(part);
        tray[slot] = ItemStack.EMPTY;
        entered[slot] = -100;
        if (active == slot || isEmpty()) {
            active = -1;
            turn = 0;
            mode = Mode.IDLE;
        }
        return part;
    }

    @Override public ItemStack removeItem(int slot, int count) {
        if (count <= 0) return ItemStack.EMPTY;
        var result = removeItemNoUpdate(slot);
        if (!result.isEmpty() && level instanceof ServerLevel server) changed(server);
        return result;
    }

    @Override public void setRemoved() {
        if (level instanceof ServerLevel server && !isEmpty()) {
            var dispatch = ResearchLedger.get(server).dispatch;
            for (var item : tray) if (!item.isEmpty()) dispatch.landed(item);
        }
        super.setRemoved();
    }

    private int returnSlot(ResearchLedger ledger) {
        int fallback = -1;
        for (int i : SLOTS) {
            if (tray[i].isEmpty()) continue;
            if (!ledger.reserved(tray[i].getItem())) return i;
            if (fallback < 0 || i != active) fallback = i;
        }
        return fallback;
    }

    public Component status() {
        return Component.translatable(KEY + mode.name().toLowerCase(java.util.Locale.ROOT), occupied());
    }

    InteractionResult use(ServerLevel level, ServerPlayer player, ItemStack item) {
        if (!item.isEmpty()) {
            if (!receive(level, item, true)) {
                if (ResearchLedger.get(level).requested(item.getItem()) == 0) return InteractionResult.PASS;
                player.sendOverlayMessage(Component.translatable("status.veilmatics.industrial_analyzer." + (!item.isComponentsPatchEmpty() ? "custom"
                        : vacant() < 0 ? "full" : "enough")));
                return InteractionResult.SUCCESS;
            }
            var name = item.getHoverName();
            item.consume(1, player);
            player.sendOverlayMessage(Component.translatable("status.veilmatics.industrial_analyzer." + "accepted", name));
            return InteractionResult.SUCCESS;
        } else if (player.isSecondaryUseActive()) {
            int slot = returnSlot(ResearchLedger.get(level));
            if (slot >= 0) {
                var sample = removeItem(slot, 1);
                if (!sample.isEmpty()) {
                    var name = sample.getHoverName();
                    player.getInventory().placeItemBackInInventory(sample, Prediction.SERVER_ONLY);
                    player.sendOverlayMessage(Component.translatable("status.veilmatics.industrial_analyzer." + "returned", name));
                    return InteractionResult.SUCCESS;
                }
            }
        }
        if (!player.isSecondaryUseActive()) ResearchNetwork.open(player, ResearchLedger.get(level));
        else player.sendOverlayMessage(status());
        return InteractionResult.SUCCESS;
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putInt("phase", phase);
        output.putInt("cursor", nextBench);
        output.putInt("slot", nextSlot);
        for (int i : SLOTS) if (!tray[i].isEmpty()) output.store("piece" + i, ItemStack.CODEC, tray[i]);
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        phase = input.getIntOr("phase", 0) & 3;
        if (input.getBooleanOr("display", false)) {
            mode = Mode.values()[Math.clamp(input.getIntOr("mode", 0), 0, Mode.values().length - 1)];
            active = Math.clamp(input.getIntOr("active", -1), -1, 3);
            turn = Math.clamp(input.getIntOr("turn", 0), -1, 2);
            started = input.getLongOr("started", 0);
            receiving = Math.clamp(input.getIntOr("receiving", -1), -1, 3);
            for (int i : SLOTS) {
                entered[i] = input.getLongOr("entry" + i, -100);
                incoming[i] = Direction.from3DDataValue(input.getIntOr("edge" + i, Direction.UP.get3DDataValue()));
                tray[i] = input.read("piece" + i, Identifier.CODEC).flatMap(BuiltInRegistries.ITEM::getOptional)
                        .map(Item::getDefaultInstance).orElse(ItemStack.EMPTY);
            }
            return;
        }
        // A delivery is atomic. Re-quote the target on load; it may now
        // belong to a different project, but the physical sample is still here.
        active = -1;
        turn = 0;
        mode = Mode.IDLE;
        nextBench = input.getIntOr("cursor", 0) & 3;
        nextSlot = input.getIntOr("slot", 0) & 3;
        for (int i : SLOTS) tray[i] = input.read("piece" + i, ItemStack.CODEC).orElse(ItemStack.EMPTY);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var data = new CompoundTag();
        data.putBoolean("display", true);
        data.putInt("phase", phase);
        data.putInt("mode", mode.ordinal());
        if (active >= 0) {
            data.putInt("active", active);
            data.putInt("turn", turn);
            data.putLong("started", started);
        }
        for (int i : SLOTS) if (!tray[i].isEmpty()) {
            data.putString("piece" + i, BuiltInRegistries.ITEM.getKey(tray[i].getItem()).toString());
            if (level != null && level.getGameTime() - entered[i] <= 3) {
                if (receiving == i) data.putInt("receiving", i);
                data.putInt("edge" + i, incoming[i].get3DDataValue());
                data.putLong("entry" + i, entered[i]);
            }
        }
        return data;
    }
}
