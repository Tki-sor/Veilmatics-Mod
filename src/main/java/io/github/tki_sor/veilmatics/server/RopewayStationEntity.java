package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.RopeSpan;
import java.lang.ref.WeakReference;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// A cable is a relationship, not an inventory. Each end holds *its own*
/// outgoing basket until the instant the opposite landing actually accepts it.
/// Cutting the cable can therefore never be a free delivery to the other end.
public final class RopewayStationEntity extends BlockEntity {
    public enum State { OPEN, READY, EMPTY, NO_BAY, BLOCKED, ASLEEP, BROKEN, BRAKED, POWER, MOVING, FULL, ARRIVED, MAST }
    private static final String KEY = "status.veilmatics.ropeway.";
    private record Survey(WeakReference<RopewayStationEntity> post, long until) {}
    private static final Map<Player, Survey> FIRST = new WeakHashMap<>();
    private @Nullable RopeSpan span;
    private long joint;
    private boolean drive;
    private boolean otherLane;
    private ItemStack basket = ItemStack.EMPTY;
    private @Nullable RopeDispatch note;
    private DispatchSlip clip = DispatchSlip.NONE;
    private long dockedAt = -1;
    private int trayCount;
    private int relayLane;
    // A fast belt can refill the first slot between every two journeys. Retain
    // the next pickup berth so slower machine output isn't stranded behind it.
    private int pickupSlot;
    private boolean holdingBay;

    public DispatchSlip clip() { return clip; }
    public long dockedAt() { return dockedAt; }
    public int trayCount() { return trayCount; }
    public int relayLane() { return relayLane; }
    private State state = State.OPEN;
    private int stroke;
    private int wallet;
    private int bill;
    private int rated;
    private long movedAt = -1;

    public RopewayStationEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.ROPEWAY_STATION_ENTITY.get(), pos, state);
    }

    public Direction face() { return getBlockState().getValue(RopewayStationBlock.FACING); }
    boolean unriggedForRemoval() {
        return span == null && joint == 0 && stroke == 0 && wallet == 0 && bill == 0 && basket.isEmpty();
    }

    public @Nullable RopeSpan span() { return span; }
    public boolean drive() { return drive; }
    public boolean otherLane() { return otherLane; }
    public State state() { return state; }
    public ItemStack cargo() { return basket.copy(); }
    public int basketSize() { return basket.getCount(); }

    /// The sling displays individual layers even when the load is a full stack.
    public @Nullable Item plainLayer() {
        return !basket.isEmpty() && basket.isComponentsPatchEmpty() ? basket.getItem() : null;
    }
    /// Read only the same stroke already synchronized to the suspension.
    public boolean transmitting(long now) {
        return state == State.MOVING && stroke != 0 && movedAt >= 0 && now >= movedAt && now - movedAt < RopeSpan.PERIOD;
    }
    /// Physical receiving end of a refused *departure*. Both ends report
    /// FULL, but only the bay which actually declined the load holds a stop.
    public boolean holdingBay() { return state == State.FULL && holdingBay; }

    public boolean awaitingLanding() {
        return state == State.FULL && !basket.isEmpty() && span != null && stroke == span.strokes();
    }
    public double location(long time, float partial) {
        if (stroke == 0) return 0;
        if (movedAt < 0 || state != State.MOVING) return stroke;
        return stroke - 1 + Math.clamp(((time - movedAt) + partial) / RopeSpan.PERIOD, 0, 1);
    }

    public int signal() {
        if (span == null || bill == 0) return 0;
        return 1 + 14 * stroke / span.strokes();
    }

    public Component readout() {
        var action = Component.translatable(KEY + state.name().toLowerCase(Locale.ROOT));
        if (span == null) return action;
        return Component.translatable(KEY + (drive ? "drive" : "idler"), span.run(), span.rise(),
                stroke, span.strokes(), bill, action);
    }

    public double swing(long now, float partial) {
        if (span == null || movedAt < 0 || stroke == 0) return 0;
        double elapsed = now - movedAt + partial;
        // A power cut freezes the paid grip, not a suspended car's angle.
        double quiet = Math.clamp((elapsed - RopeSpan.PERIOD) / 7, 0, 1);
        return span.rockDegrees(location(now, partial)) * (1 - quiet * quiet * (3 - 2 * quiet));
    }

    public boolean pairedWith(RopewayStationEntity end) {
        if (joint == 0 || joint != end.joint || drive == end.drive || span == null || !span.reverses(end.span))
            return false;
        var dir = face();
        return dir == end.face().getOpposite()
                && end.worldPosition.getX() == worldPosition.getX() + dir.getStepX() * span.run()
                && end.worldPosition.getY() == worldPosition.getY() + span.baseRise()
                && end.worldPosition.getZ() == worldPosition.getZ() + dir.getStepZ() * span.run();
    }

    private boolean live(ServerLevel server) {
        return !isRemoved() && level == server && TransportBlockEntity.present(server, worldPosition) == this;
    }

    public BlockPos target() {
        if (span == null) return worldPosition;
        var dir = face();
        return worldPosition.offset(dir.getStepX() * span.run(), span.baseRise(), dir.getStepZ() * span.run());
    }

    @Nullable RopewayStationEntity mate(ServerLevel server) {
        var pos = target();
        if (joint == 0 || !TransportBlockEntity.available(server, pos)) return null;
        if (TransportBlockEntity.present(server, pos) instanceof RopewayStationEntity post
                && !post.isRemoved() && pairedWith(post)) return post;
        return null;
    }

    /// The sending post owns the stack until delivery. Only its fully paid,
    /// physically landed basket can be collected here. A refused departure,
    /// cut cable, mid-span power outage or load in the other lane is not one.
    private @Nullable RopewayStationEntity stranded(ServerLevel server) {
        if (state != State.FULL || span == null || stroke != span.strokes() || bill <= 0) return null;
        var sender = mate(server);
        return sender != null && sender.awaitingLanding() && sender.bill == bill
                && sender.otherLane == otherLane ? sender : null;
    }

    Component atBay(ServerLevel server, Player player, boolean setting) {
        var sender = stranded(server);
        if (sender == null) return setting ? rig(server, player) : readout();
        if (!setting) return Component.translatable(KEY + "unload");
        finish(player);
        if (!player.getMainHandItem().isEmpty() || !TransportBlock.canUseTransport(server, worldPosition, player, true)
                || !server.mayInteract(player, sender.worldPosition)) return label(State.BRAKED);
        var saved = sender.basket;
        sender.basket = ItemStack.EMPTY;
        sender.cancelOrder(server);
        player.setItemInHand(InteractionHand.MAIN_HAND, saved);
        // Do not reset the stroke, waive the trip, undo the return load or
        // award an automated delivery. The normal exchange resumes next tick.
        sender.publish(server);
        return Component.translatable(KEY + "recovered", saved.getHoverName(), saved.getCount());
    }

    /// Both endpoints must be clicked in reach. A proposed span cannot survive
    /// replacing the first post, changing dimension, signing off or timing out.
    Component rig(ServerLevel server, Player player) {
        if (span != null || !basket.isEmpty()) {
            finish(player);
            if (!TransportBlockEntity.available(server, target())) return label(State.ASLEEP);
            var remote = mate(server);
            if (remote != null) {
                if (!server.mayInteract(player, remote.worldPosition)) return label(State.BRAKED);
                if (bill > 0 || remote.bill > 0 || !basket.isEmpty() || !remote.basket.isEmpty())
                    return Component.translatable(KEY + "busy");
                remote.release(server);
            }
            release(server);
            return label(State.OPEN);
        }
        var survey = FIRST.get(player);
        var first = survey == null ? null : survey.post.get();
        if (first == null || server.getGameTime() > survey.until || !first.live(server)
                || first.span != null || !first.basket.isEmpty()) {
            FIRST.put(player, new Survey(new WeakReference<>(this), server.getGameTime() + RopeSurvey.LIFETIME));
            RopeSurvey.send(player, worldPosition, true);
            return Component.translatable(KEY + "start");
        }
        if (first == this) {
            finish(player);
            return label(State.OPEN);
        }
        if (!server.mayInteract(player, first.worldPosition)) return label(State.BRAKED);
        var result = first.link(server, this);
        if (result == State.READY) finish(player);
        return result == State.READY ? first.readout() : label(result);
    }

    private static void finish(Player player) {
        if (FIRST.remove(player) != null) RopeSurvey.send(player, BlockPos.ZERO, false);
    }

    private static Component label(State state) {
        return Component.translatable(KEY + state.name().toLowerCase(Locale.ROOT));
    }

    State link(ServerLevel server, RopewayStationEntity remote) {
        if (!live(server) || !remote.live(server) || span != null || remote.span != null
                || !basket.isEmpty() || !remote.basket.isEmpty()) return State.BROKEN;
        BlockPos delta = remote.worldPosition.subtract(worldPosition);
        int dx = delta.getX(), dz = delta.getZ(), dy = delta.getY(), run = Math.abs(dx) + Math.abs(dz);
        int start = RopeMastBlock.height(server, worldPosition);
        int finish = RopeMastBlock.height(server, remote.worldPosition);
        int grade = dy + finish - start;
        if ((dx != 0 && dz != 0) || !RopeSpan.fits(run, grade)) return State.OPEN;
        var direction = dx > 0 ? Direction.EAST : dx < 0 ? Direction.WEST : dz > 0 ? Direction.SOUTH : Direction.NORTH;
        var path = new RopeSpan(run, grade, start, finish);
        var obstruction = clear(server, direction, path);
        if (obstruction != null) return obstruction;
        if (!FreightBay.online(server, worldPosition) || !FreightBay.online(server, remote.worldPosition))
            return State.ASLEEP;
        turn(server, direction);
        remote.turn(server, direction.getOpposite());
        if (!live(server) || !remote.live(server) || face() != direction || remote.face() != direction.getOpposite())
            return State.BROKEN;
        long token = server.getRandom().nextLong() | 1L;
        couple(path, token, true);
        remote.couple(path.reverse(), token, false);
        report(server, remote, State.READY, true);
        schedule(server);
        return State.READY;
    }

    private void turn(ServerLevel server, Direction direction) {
        server.setBlock(worldPosition, getBlockState().setValue(RopewayStationBlock.FACING, direction), Block.UPDATE_ALL);
    }

    private void couple(@Nullable RopeSpan path, long token, boolean powered) {
        joint = token;
        drive = powered;
        span = path;
        holdingBay = false;
        stroke = wallet = bill = rated = 0;
        movedAt = -1;
        otherLane = false;
    }

    private void cancelOrder(ServerLevel server) {
        if (note != null) note.suspend(server);
        note = null;
    }

    private void release(ServerLevel server) {
        var saved = basket;
        basket = ItemStack.EMPTY;
        cancelOrder(server);
        couple(null, 0, false);
        state = State.OPEN;
        publish(server);
        if (!saved.isEmpty()) Block.popResource(server, worldPosition, saved);
    }

    private @Nullable State clear(ServerLevel server, Direction direction, RopeSpan path) {
        for (int i = 1; i < path.run(); i++) {
            var col = worldPosition.relative(direction, i);
            int high = path.ceiling(i);
            for (int y = path.floor(i); y <= high; y++) {
                var pos = col.above(y);
                if (!TransportBlockEntity.available(server, pos)) return State.ASLEEP;
                if (!server.getBlockState(pos).isAir()) return State.BLOCKED;
            }
        }
        return null;
    }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) {
            if (note != null) note.resume(server, worldPosition);
            schedule(server);
        }
    }

    @Override public void setRemoved() {
        if (level instanceof ServerLevel server) {
            if (note != null) note.suspend(server);
        }
        super.setRemoved();
    }

    private void schedule(ServerLevel server) {
        if (drive && span != null && live(server)
                && !server.getBlockTicks().hasScheduledTick(worldPosition, getBlockState().getBlock()))
            server.scheduleTick(worldPosition, getBlockState().getBlock(), RopeSpan.PERIOD);
    }

    /// Only the drive is scheduled. Both posts receive the same progress but
    /// independent baskets, with no ticking entities between the supports.
    void advance(ServerLevel server) {
        if (span == null || !drive || !live(server)) return;
        var remote = mate(server);
        if (remote == null) {
            State missing = TransportBlockEntity.available(server, target()) ? State.BROKEN : State.ASLEEP;
            if (missing != state) {
                state = missing;
                publish(server);
            }
            schedule(server);
            return;
        }

        int before = signal();
        boolean localStop = holdingBay, remoteStop = remote.holdingBay;
        State next = driveLine(server, remote);
        if (live(server) && mate(server) == remote) {
            if (next != State.FULL || bill != 0) holdingBay = remote.holdingBay = false;
            boolean changedEnd = localStop != holdingBay || remoteStop != remote.holdingBay;
            report(server, remote, next, next == State.MOVING || before != signal() || changedEnd);
        }
        schedule(server);
    }

    private State driveLine(ServerLevel server, RopewayStationEntity remote) {
        if (span == null || remote.stroke != stroke || remote.bill != bill || remote.otherLane != otherLane)
            return State.BROKEN;
        if (!FreightBay.online(server, worldPosition) || !FreightBay.online(server, remote.worldPosition))
            return State.ASLEEP;
        if (RopeMastBlock.height(server, worldPosition) != span.near()
                || RopeMastBlock.height(server, remote.worldPosition) != span.far()) return State.MAST;
        if (server.hasNeighborSignal(worldPosition) || server.hasNeighborSignal(remote.worldPosition))
            return State.BRAKED;
        State obstruction = clear(server, face(), span);
        if (obstruction != null) return obstruction;

        if (bill == 0) {
            if (!basket.isEmpty() || !remote.basket.isEmpty()) return State.BROKEN;
            State a = load(server, remote);
            if (!live(server) || mate(server) != remote) return State.BROKEN;
            State b = remote.load(server, this);
            if (!live(server) || mate(server) != remote) return State.BROKEN;
            if (basket.isEmpty() && remote.basket.isEmpty()) {
                if (a == State.FULL || b == State.FULL) {
                    holdingBay = b == State.FULL;
                    remote.holdingBay = a == State.FULL;
                    return State.FULL;
                }
                return a == State.EMPTY || b == State.EMPTY ? State.EMPTY : State.NO_BAY;
            }
            bill = remote.bill = span.energyJ(units(), remote.units());
            stroke = remote.stroke = wallet = 0;
            rated = remote.rated = Math.max(1, Math.ceilDiv(bill, span.strokes()));
        }

        if (stroke == span.strokes()) {
            boolean out = land(server, remote);
            if (!live(server) || mate(server) != remote) return State.BROKEN;
            boolean back = remote.land(server, this);
            if (!out || !back) return State.FULL;
            exchange();
            remote.exchange();
            return State.ARRIVED;
        }
        int due = span.nextCost(bill, stroke);
        if (wallet < due) {
            int paid = PowerCableBlock.transfer(server, worldPosition, null, due - wallet, rated, true);
            if (paid > 0) {
                wallet += paid;
                server.blockEntityChanged(worldPosition);
            }
            if (wallet < due) return State.POWER;
        }
        wallet -= due;
        movedAt = remote.movedAt = server.getGameTime();
        stroke++;
        remote.stroke = stroke;
        return State.MOVING;
    }

    private void exchange() {
        otherLane = !otherLane;
        stroke = wallet = bill = rated = 0;
        movedAt = -1;
    }

    private int units() {
        return basket.isEmpty() ? 0 : CraneManifest.units(basket);
    }

    private static @Nullable RopePortEntity port(ServerLevel level, BlockPos pos) {
        return TransportBlockEntity.present(level, pos) instanceof RopePortEntity port && !port.isRemoved() ? port : null;
    }

    private State load(ServerLevel server, RopewayStationEntity remote) {
        // A pair of transshipment tables substitutes for the two rear
        // chests. Never draw from a building behind an incomplete pair.
        boolean transfer = server.getBlockState(worldPosition.below()).getBlock() instanceof RopeTurnBlock;
        var local = transfer ? RopeTurnEntity.at(server, worldPosition.below()) : null;
        var rear = worldPosition.relative(face().getOpposite());
        if (!transfer && TransportBlockEntity.present(server, rear) instanceof FreightDispatcherEntity desk)
            return dispatch(server, remote, desk);
        RopePortEntity sender = transfer ? (local == null ? null : local.paired(server)) : RopeLoaderEntity.at(server, rear);
        var source = transfer || sender != null ? null : FreightBay.find(server, rear);
        if (sender == null && source == null) return State.NO_BAY;
        var below = remote.worldPosition.below();
        var receiver = port(server, below);
        var destination = receiver == null ? FreightBay.find(server, below) : null;
        if (receiver == null ? destination == null : !receiver.connected(server)) return State.NO_BAY;
        if (sender instanceof RopeTurnEntity tray && tray.note() != null)
            return relay(server, tray, receiver);
        State result = State.EMPTY;
        int slots = sender != null ? 1 : source.getContainerSize();
        for (int offset = 0; offset < slots; offset++) {
            int i = (pickupSlot + offset) % slots;
            var stack = sender != null ? sender.ready(server) : source.getItem(i);
            if (CraneManifest.direct(stack) == null) continue;
            var offer = receiver instanceof FreightHubEntity hub ? hub.offer(server, stack) : null;
            int room = offer != null ? offer.room()
                    : receiver != null ? receiver.room(server, stack) : FreightBay.capacity(destination, stack);
            int amount = Math.min(RopeSpan.BATCH, Math.min(stack.getCount(), room));
            if (amount <= 0) {
                result = State.FULL;
                continue;
            }
            // Publish ownership before a stock change can fire a comparator.
            basket = stack.copyWithCount(amount);
            if (offer != null) note = RopeDispatch.regular(server, offer.lab(), basket);
            if (sender == null) pickupSlot = (i + 1) % slots;
            dockedAt = sender == null ? -1 : server.getGameTime();
            relayLane = sender instanceof RopeTurnEntity tray
                    ? RopePortEntity.relativeLane(face(), tray.face().getCounterClockWise()) : 0;
            trayCount = sender instanceof RopeLoaderEntity ? stack.getCount() : 0;
            server.blockEntityChanged(worldPosition);
            if (sender != null) sender.release(server, amount);
            else {
                source.setItem(i, stack.copyWithCount(stack.getCount() - amount));
                source.setChanged();
            }
            return State.READY;
        }
        return result;
    }

    /// The second line can lift only the exact shipment slid to its side.
    /// A crate substituted for the hub, a split stack or a blocked final
    /// branch leaves the order on the table, not in an unrelated warehouse.
    private State relay(ServerLevel server, RopeTurnEntity tray, @Nullable RopePortEntity receiver) {
        var stamp = tray.note();
        if (stamp == null || !(receiver instanceof FreightHubEntity hub) || !stamp.via(hub)) return State.NO_BAY;
        var stack = tray.ready(server);
        if (stack.isEmpty()) return State.EMPTY;
        var offer = stamp.offer(server, hub, stack);
        if (offer == null || offer.room() < stack.getCount()) return State.FULL;
        basket = stack;
        note = stamp;
        dockedAt = server.getGameTime();
        relayLane = RopePortEntity.relativeLane(face(), tray.face().getCounterClockWise());
        trayCount = 0;
        server.blockEntityChanged(worldPosition);
        tray.lift(server);
        return State.READY;
    }

    private State dispatch(ServerLevel server, RopewayStationEntity remote, FreightDispatcherEntity desk) {
        if (desk.face() != face()) return State.NO_BAY;
        var end = port(server, remote.worldPosition.below());
        // A full tray cannot take a second batch. No search past a
        // junction that has already applied back pressure.
        if (end instanceof RopeTurnEntity tray && !tray.receiving(server)) return State.FULL;
        var terminal = end instanceof FreightHubEntity hub ? hub
                : end instanceof RopeTurnEntity tray ? tray.terminal(server) : null;
        var order = desk.request(server, terminal, pickupSlot);
        if (order == null) return switch (desk.phase()) {
            case HUB, CRATE -> State.NO_BAY;
            case WAIT -> State.FULL;
            default -> State.EMPTY;
        };
        var source = order.bin();
        var stack = order.stack();
        if (terminal == null || !live(server) || mate(server) != remote
                || port(server, remote.worldPosition.below()) != end
                || end instanceof RopeTurnEntity tray && tray.terminal(server) != terminal
                || !basket.isEmpty() || desk.isRemoved() || source.getItem(order.slot()) != stack
                || stack.getCount() < order.amount() || order.amount() < 1) return State.EMPTY;

        basket = stack.copyWithCount(order.amount());
        note = RopeDispatch.call(server, worldPosition, basket, order, terminal, end instanceof RopeTurnEntity);
        if (note == null) {
            basket = ItemStack.EMPTY;
            return State.FULL;
        }
        // Own the parcel and its address before the first possible
        // comparator callback. The dispatcher never stores a second copy.
        pickupSlot = (order.slot() + 1) % source.getContainerSize();
        dockedAt = server.getGameTime();
        trayCount = basket.getCount();
        relayLane = 0;
        server.blockEntityChanged(worldPosition);
        source.setItem(order.slot(), stack.copyWithCount(stack.getCount() - order.amount()));
        source.setChanged();
        desk.shipped(server, order);
        return State.READY;
    }

    private boolean land(ServerLevel server, RopewayStationEntity remote) {
        if (basket.isEmpty()) return true;
        var below = remote.worldPosition.below();
        var receiver = port(server, below);
        if (note != null && note.requested() && !(receiver instanceof FreightHubEntity)) {
            if (!(receiver instanceof RopeTurnEntity tray) || !tray.receiving(server)
                    || !note.via(tray.terminal(server)) || tray.room(server, basket) < basket.getCount()) return false;
            var cargo = basket;
            var stamp = note;
            basket = ItemStack.EMPTY;
            note = null;
            server.blockEntityChanged(worldPosition);
            tray.land(server, cargo, stamp);
            publish(server);
            return true;
        }
        if (receiver != null) {
            if (!receiver.connected(server)) return false;
            var offer = receiver instanceof FreightHubEntity hub
                    ? note == null ? hub.offer(server, basket) : note.offer(server, hub, basket) : null;
            if (receiver instanceof FreightHubEntity && offer == null) return false;
            if ((offer != null ? offer.room() : receiver.room(server, basket)) < basket.getCount()) return false;
            var cargo = basket;
            basket = ItemStack.EMPTY;
            server.blockEntityChanged(worldPosition);
            var order = note == null ? null : note.deliver(server);
            note = null;
            if (offer != null && receiver instanceof FreightHubEntity hub) hub.land(server, cargo, offer, order);
            else receiver.land(server, cargo);
            PlantMilestone.FREIGHT.earn(server);
            publish(server);
            return true;
        }
        var destination = FreightBay.find(server, below);
        if (destination == null) return false;
        int slot = FreightBay.landing(destination, basket);
        if (slot < 0) return false;
        var merged = basket.copyWithCount(basket.getCount() + destination.getItem(slot).getCount());
        basket = ItemStack.EMPTY;
        cancelOrder(server);
        // Another landing may remain blocked. This release must be visible
        // immediately and never be offered again on a later attempt.
        publish(server);
        destination.setItem(slot, merged);
        destination.setChanged();
        PlantMilestone.FREIGHT.earn(server);
        return true;
    }

    private void report(ServerLevel server, RopewayStationEntity remote, State next, boolean force) {
        if (!force && state == next && remote.state == next) return;
        state = remote.state = next;
        publish(server);
        remote.publish(server);
    }

    private int lastSignal = -1;
    private void publish(ServerLevel server) {
        if (!live(server)) return;
        server.blockEntityChanged(worldPosition);
        var block = getBlockState();
        server.sendBlockUpdated(worldPosition, block, block, Block.UPDATE_CLIENTS);
        if (lastSignal != signal()) {
            lastSignal = signal();
            ComparatorOutput.updateTransport(server, worldPosition, block.getBlock());
        }
    }

    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level instanceof ServerLevel server) {
            var remote = mate(server);
            if (remote != null) remote.release(server);
            var saved = basket;
            basket = ItemStack.EMPTY;
            cancelOrder(server);
            if (!saved.isEmpty()) Block.popResource(server, pos, saved);
        }
        super.preRemoveSideEffects(pos, state);
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (span != null) {
            output.putInt("run", span.run());
            if (pickupSlot != 0) output.putInt("pickup_slot", pickupSlot);
            output.putInt("rise", span.rise());
            output.putInt("nearMast", span.near());
            output.putInt("farMast", span.far());
            output.putBoolean("lowTension", span.legacy());
            output.putLong("joint", joint);
            output.putBoolean("drive", drive);
            output.putBoolean("lane", otherLane);
            output.putInt("stroke", stroke);
            output.putLong("moved", movedAt);
            output.putInt("bill", bill);
            output.putInt("paid", wallet);
            output.putString("state", state.name());
        }
        output.store("basket", ItemStack.OPTIONAL_CODEC, basket);
        if (note != null) note.save(output, basket);
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        pickupSlot = Math.clamp(input.getIntOr("pickup_slot", 0), 0, 65535);
        dockedAt = input.getLongOr("tray_pickup", -1);
        trayCount = input.getIntOr("tray_size", 0);
        relayLane = Math.clamp(input.getIntOr("relay_lane", 0), 0, 4);
        basket = input.read("basket", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
        note = RopeDispatch.read(input, worldPosition, basket);
        clip = DispatchSlip.read(input);
        int run = input.getIntOr("run", 0);
        int rise = input.getIntOr("rise", 0);
        couple(null, 0, false);
        state = State.OPEN;
        if (!RopeSpan.fits(run, rise)) return;
        int near = input.getIntOr("nearMast", 0);
        int far = input.getIntOr("farMast", 0);
        if (!RopeSpan.mast(near) || !RopeSpan.mast(far)) return;
        var path = new RopeSpan(run, rise, near, far, near == 0 && far == 0 && input.getBooleanOr("lowTension", true));
        couple(path, input.getLongOr("joint", 0), input.getBooleanOr("drive", false));
        otherLane = input.getBooleanOr("lane", false);
        movedAt = input.getLongOr("moved", -1);
        holdingBay = input.getBooleanOr("bay_hold", false);
        bill = Math.clamp(input.getIntOr("bill", 0), 0, 16384);
        rated = Math.ceilDiv(bill, path.strokes());
        stroke = Math.clamp(input.getIntOr("stroke", 0), 0, path.strokes());
        wallet = Math.clamp(input.getIntOr("paid", 0), 0, rated);
        try {
            state = State.valueOf(input.getStringOr("state", "READY"));
        } catch (IllegalArgumentException unknown) {
            state = State.BROKEN;
        }
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = saveCustomOnly(registries);
        RopeDispatch.conceal(tag);
        if (note != null) note.stamp(tag, basket);
        // These are render cues, not another inventory or a saved order.
        if (holdingBay()) tag.putBoolean("bay_hold", true);
        if (!basket.isEmpty() && dockedAt >= 0 && level != null
                && level.getGameTime() - dockedAt < RopeLoaderEntity.STROKE) {
            tag.putLong("tray_pickup", dockedAt);
            if (relayLane > 0) tag.putInt("relay_lane", relayLane);
            else tag.putInt("tray_size", trayCount);
        }
        return tag;
    }
}
