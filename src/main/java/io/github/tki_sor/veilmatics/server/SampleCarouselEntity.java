package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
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
        bank = new SampleBank(pos);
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

    private final SampleBank bank;
    private final Carriage[] rides = new Carriage[4];
    private long heldAt = -1;

    /// Up to 16 cells plus the last socket. Only the path and departure
    /// time cross the network; intermediate poses use the client clock.
    public record Carriage(long path, long started) {
        public static final int TICKS = 4;
        public int edges() { return (66 - Long.numberOfLeadingZeros(path)) / 3; }
        public Direction step(int i) { return Direction.from3DDataValue(((int) (path >>> (3 * i)) & 7) - 1); }
        boolean crosses(BlockPos start, BlockPos rail) {
            var here = start.mutable();
            for (int i = 0; i < edges() - 1; i++) if (here.move(step(i)).equals(rail)) return true;
            return false;
        }
        long due() { return started + (long) (edges() - 1) * TICKS; }

        static @Nullable Carriage read(ValueInput data, int i) {
            long code = data.getLongOr("route" + i, 0);
            if (code < 8 || code >>> (3 * (SampleTrackBlock.LIMIT + 1)) != 0) return null;
            for (long left = code; left != 0; left >>>= 3)
                if ((left & 7) == 0 || (left & 7) == 7) return null;
            return new Carriage(code, data.getLongOr("depart" + i, 0));
        }
    }

    public @Nullable Carriage ride(int slot) { return rides[slot]; }
    public long heldAt() { return heldAt; }
    public int moving() {
        int n = 0;
        for (var ride : rides) if (ride != null) n++;
        return n;
    }

    int stationCount(ServerLevel level) {
        int count = 0;
        for (var route : bank.routes(level, worldPosition)) if (route.bench(level) != null) count++;
        return count;
    }

    /// Identify the actual branch under the cursor. A loop may have a
    /// shorter live path elsewhere; do not count its stations twice.
    Component branchReport(ServerLevel server, BlockPos rail, int size) {
        String key = "status.veilmatics.sample_track.";
        int count = 0, flights = 0, power = 0;
        BlockPos trouble = null;
        String fault = "";
        for (var route : bank.routes(server, worldPosition)) {
            if (route.path() == 0 || !new Carriage(route.path(), 0).crosses(worldPosition, rail)) continue;
            count++;
            flights += coming(route.path());
            var lab = route.bench(server);
            if (lab != null) power += lab.inputAt(server.getGameTime());
            if (trouble != null) continue;
            if (lab == null || !server.isAreaLoaded(route.endpoint(), 2)
                    || lab.mode() == AnalyzerEntity.Mode.UNLOADED) fault = "dormant";
            else if (server.hasNeighborSignal(route.endpoint())) fault = "inhibited";
            else if (lab.mode() == AnalyzerEntity.Mode.OFFLINE) fault = "unpowered";
            else continue;
            trouble = route.endpoint();
        }
        if (count == 0) return Component.translatable(key + "spur");
        if (trouble != null) return Component.translatable(key + fault,
                trouble.getX(), trouble.getY(), trouble.getZ(), EngineeringUnits.power(power));
        return Component.translatable(key + "ready", size, SampleTrackBlock.LIMIT,
                count, EngineeringUnits.power(power), flights);
    }

    private int coming(long path) {
        int n = 0;
        if (path != 0) for (var ride : rides) if (ride != null && ride.path == path) n++;
        return n;
    }

    private int sent(Item part) {
        int n = 0;
        for (int i : SLOTS) if (rides[i] != null && tray[i].is(part)) n++;
        return n;
    }

    /// Every uncommitted carriage still occupies its one physical recess.
    /// A disconnected path or a newly full tray retracts the sample instead
    /// of counting it as received, spilling it, or writing to the old lab.
    private void settle(ServerLevel level, ResearchLedger ledger, long now) {
        boolean dirty = false;
        for (int i : SLOTS) {
            var ride = rides[i];
            if (ride == null) continue;
            if (heldAt >= 0) {
                rides[i] = ride = new Carriage(ride.path, ride.started + Math.max(0, now - heldAt));
                dirty = true;
            }
            var cargo = tray[i];
            if (!cargo.isEmpty() && ledger.requested(cargo.getItem()) > 0) {
                SampleBank.Route destination = null;
                for (var route : bank.routes(level, worldPosition)) {
                    if (route.path() == ride.path) {
                        destination = route;
                        break;
                    }
                }
                if (destination != null) {
                    ledger.dispatch.park(level, this, cargo);
                    if (ride.due() > now) continue;
                    var lab = destination.bench(level);
                    if (lab != null && serving(level, lab) && unfilled(level, ledger, cargo.getItem()) > 0
                            && lab.receiveFromBelt(level, cargo, true)) {
                        tray[i] = ItemStack.EMPTY;
                        entered[i] = -100;
                    }
                }
            }
            rides[i] = null;
            dirty = true;
        }
        heldAt = -1;
        if (dirty) {
            if (isEmpty()) mode = Mode.IDLE;
            changed(level);
        }
    }

    /// A remote station may border a sleeping chunk. Its sampled mode
    /// can also lag a newly placed redstone brake by one power window.
    private static boolean enabled(ServerLevel server, AnalyzerEntity lab) {
        var pos = lab.getBlockPos();
        return server.isAreaLoaded(pos, 2) && !server.hasNeighborSignal(pos);
    }

    private static boolean serving(ServerLevel server, AnalyzerEntity lab) {
        return switch (lab.mode()) {
            case OFFLINE, PAUSED, UNLOADED -> false;
            default -> enabled(server, lab);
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
        for (var route : bank.routes(server, worldPosition)) {
            var lab = route.bench(server);
            if (lab != null && enabled(server, lab)) return true;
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
        for (var route : bank.routes(server, worldPosition)) {
            var lab = route.bench(server);
            if (lab == null) continue;
            int paid = ledger.unclaimed(server, lab.getBlockPos(), part) - unclaimed;
            demand -= Math.max(0, lab.available(ledger, part) - paid);
            if (demand <= 0) return 0;
            if (!open && lab.room(server) > 0 && serving(server, lab)) open = true;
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
        if (heldAt < 0) for (var ride : rides) {
            if (ride != null) delay = Math.clamp(ride.due() - server.getGameTime(), 1, delay);
        }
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
    private int target(ServerLevel server, ItemStack piece, int outlet) {
        int chosen = -1, mostRoom = 0;
        var routes = bank.routes(server, worldPosition);
        for (int offset = 0; offset < routes.size(); offset++) {
            int index = (nextBench + offset) % routes.size();
            var route = routes.get(index);
            if (outlet >= 0 && route.port() != outlet) continue;
            var lab = route.bench(server);
            if (lab == null) continue;
            int room = lab.room(server) - coming(route.path());
            if (room > mostRoom && serving(server, lab) && lab.receiveFromBelt(server, piece, false)) {
                chosen = index;
                mostRoom = room;
            }
        }
        return chosen;
    }

    private @Nullable TransportBlockEntity outfeed(ServerLevel server, int port) {
        var side = OUTLETS[port];
        var target = worldPosition.relative(side);
        if (!(TransportBlockEntity.present(server, target) instanceof TransportBlockEntity belt)
                || !BeltSeam.levelTrack(belt.getBlockState(), side)) return null;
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
        if (unfilled(server, ledger, cargo.getItem()) <= sent(cargo.getItem())) return false;
        int index = target(server, cargo, port);
        if (index < 0) return false;
        var routes = bank.routes(server, worldPosition);
        var route = routes.get(index);
        nextBench = (index + 1) % routes.size();
        if (route.path() != 0) {
            rides[active] = new Carriage(route.path(), server.getGameTime());
            return false;
        }
        var lab = route.bench(server);
        return lab != null && lab.receiveFromBelt(server, cargo, true);
    }

    void step(ServerLevel server) {
        if (isRemoved() || isEmpty()) return;
        var ledger = ResearchLedger.get(server);
        if (stopped(server)) {
            if (heldAt < 0 && moving() > 0) heldAt = server.getGameTime();
            if (ledger.paused()) hold(server, ledger);
            waitAt(server, !server.isAreaLoaded(worldPosition, 2) ? Mode.UNLOADED : Mode.PAUSED);
            return;
        }
        long now = server.getGameTime();
        settle(server, ledger, now);
        if (isEmpty()) return;
        boolean turned = active >= 0;
        if (turned) {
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
            if (piece.isEmpty() || rides[slot] != null) continue;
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
            if (unfilled(server, ledger, piece.getItem()) <= sent(piece.getItem())) continue;
            ledger.dispatch.park(server, this, piece);
            if (destination < 0) {
                int selected = target(server, piece, -1);
                if (selected >= 0) {
                    destination = bank.routes(server, worldPosition).get(selected).port();
                    active = slot;
                }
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
            if (moving() > 0) {
                // Finishing a stroke and leaving a carrier on its rail is
                // still TURNING. Publish the changed recesses just once.
                if (turned && mode == Mode.TURNING) changed(server);
                waitAt(server, Mode.TURNING);
                return;
            }
            if (!requested) {
                waitAt(server, blockedReturn ? Mode.RETURN_BLOCKED : surplus >= 0 ? Mode.SURPLUS : Mode.QUEUED);
                return;
            }
            boolean attached = stationCount(server) > 0;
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
        rides[slot] = null;
        if (moving() == 0) heldAt = -1;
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
            if (tray[i].isEmpty() || rides[i] != null) continue;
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
        if (heldAt >= 0) output.putLong("heldAt", heldAt);
        for (int i : SLOTS) if (!tray[i].isEmpty()) {
            output.store("piece" + i, ItemStack.CODEC, tray[i]);
            if (rides[i] != null) {
                output.putLong("route" + i, rides[i].path);
                output.putLong("depart" + i, rides[i].started);
            }
        }
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        phase = input.getIntOr("phase", 0) & 3;
        heldAt = input.getLongOr("heldAt", -1);
        for (int i : SLOTS) rides[i] = Carriage.read(input, i);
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
        nextBench = Math.clamp(input.getIntOr("cursor", 0), 0, SampleTrackBlock.LIMIT * 4 + 3);
        nextSlot = input.getIntOr("slot", 0) & 3;
        for (int i : SLOTS) {
            tray[i] = input.read("piece" + i, ItemStack.CODEC).orElse(ItemStack.EMPTY);
            if (tray[i].isEmpty()) rides[i] = null;
        }
        if (moving() == 0) heldAt = -1;
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var data = new CompoundTag();
        data.putBoolean("display", true);
        if (heldAt >= 0) data.putLong("heldAt", heldAt);
        data.putInt("phase", phase);
        data.putInt("mode", mode.ordinal());
        if (active >= 0) {
            data.putInt("active", active);
            data.putInt("turn", turn);
            data.putLong("started", started);
        }
        for (int i : SLOTS) if (!tray[i].isEmpty()) {
            data.putString("piece" + i, BuiltInRegistries.ITEM.getKey(tray[i].getItem()).toString());
            if (rides[i] != null) {
                data.putLong("route" + i, rides[i].path);
                data.putLong("depart" + i, rides[i].started);
            }
            if (level != null && level.getGameTime() - entered[i] <= 3) {
                if (receiving == i) data.putInt("receiving", i);
                data.putInt("edge" + i, incoming[i].get3DDataValue());
                data.putLong("entry" + i, entered[i]);
            }
        }
        return data;
    }
}
