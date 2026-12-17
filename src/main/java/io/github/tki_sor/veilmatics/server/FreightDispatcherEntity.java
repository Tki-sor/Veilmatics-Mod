package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.DemandFeederEntity.Pull;
import io.github.tki_sor.veilmatics.simulation.CableFeed;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import org.jspecify.annotations.Nullable;

/// The order is read at the empty departure basket, not on a second
/// timer. Until takeoff the parts stay in their own crate. No transfer
/// inventory, virtual stock or remote chunk ticket lives in this table.
public final class FreightDispatcherEntity extends BlockEntity {
    private static final String TEXT = "status.veilmatics.freight_dispatcher.";
    private static final Direction[] FACES = Direction.values();
    private static final int REST = 12;
    public enum Phase { IDLE, CRATE, HUB, WAIT, DRY, SAMPLE, KIT, STOP }

    /// A short-lived quote. No inventory or laboratory is kept after load.
    record Order(Container bin, Direction side, int slot, ItemStack stack, int amount,
                 @Nullable SampleIntake lab, @Nullable BlockPos bay) {}

    private int nextSide;
    private boolean labLast;
    private long retry;
    private Phase phase = Phase.IDLE;
    private Direction side = Direction.NORTH;
    private Item part = Items.AIR;
    private int units;
    private long issued = -100;

    public FreightDispatcherEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.FREIGHT_DISPATCHER_ENTITY.get(), pos, state);
    }

    public Direction face() { return getBlockState().getValue(FreightDispatcherBlock.FACING); }
    public int limit() { return CableFeed.batch(getBlockState().getValue(FreightDispatcherBlock.LOT)); }
    public Phase phase() { return phase; }
    public Direction side() { return side; }
    public long issued() { return issued; }
    public int units() { return units; }

    void revise(ServerLevel level) {
        retry = 0;
        note(level, Phase.IDLE, Items.AIR, 0);
    }

    @Nullable Order request(ServerLevel level, @Nullable FreightHubEntity hub, int cursor) {
        long now = level.getGameTime();
        if (isRemoved() || now < retry || !FreightBay.online(level, worldPosition)) return null;
        retry = now + REST;
        if (level.hasNeighborSignal(worldPosition)) return note(level, Phase.STOP, Items.AIR, 0);
        if (hub == null || !hub.connected(level) || !FreightBay.online(level, hub.getBlockPos()))
            return note(level, Phase.HUB, Items.AIR, 0);

        // At most one shelf is quoted per departure attempt. Always
        // advance past a dry shelf: an absent part must not starve its peers.
        for (int i = 0; i < FACES.length; i++) {
            int index = (nextSide + i) % FACES.length;
            var from = FACES[index];
            if (from == face()) continue;
            var bin = FreightBay.find(level, worldPosition.relative(from));
            if (bin == null) continue;
            nextSide = (index + 1) % FACES.length;
            var pull = select(level, hub, bin, cursor);
            if (pull.slot() < 0) {
                var status = switch (pull.phase()) {
                    case SHORT -> Phase.DRY;
                    case DOCK, CLOSED, HOLD, BUSY -> Phase.WAIT;
                    default -> Phase.IDLE;
                };
                return note(level, status, pull.sample(), 0);
            }
            var stack = bin.getItem(pull.slot());
            if (stack.isEmpty() || !stack.is(pull.sample()) || !stack.isComponentsPatchEmpty()
                    || CraneManifest.direct(stack) == null || (pull.callTarget() == null) == (pull.recipient() == null))
                return note(level, Phase.WAIT, Items.AIR, 0);
            var lab = pull.recipient();
            var quote = hub.offer(level, pull.sample().getDefaultInstance(), lab != null,
                    lab == null ? null : lab.getBlockPos(), pull.callTarget());
            int quantity = Math.min(Math.min(limit(), stack.getCount()), Math.min(quote.room(), pull.batch()));
            if (quantity <= 0) return note(level, Phase.WAIT, Items.AIR, 0);
            return new Order(bin, from, pull.slot(), stack, quantity, lab, pull.callTarget());
        }
        return note(level, Phase.CRATE, Items.AIR, 0);
    }

    private Pull select(ServerLevel server, FreightHubEntity hub, Container bin, int cursor) {
        var line = new SupplyLine(hub, Direction.UP, 0, List.of());
        var sample = labLast ? null : DemandFeederEntity.samples(server, line, List.of(), 1, bin, cursor);
        if (sample != null && sample.recipient() != null) return sample;
        var kit = hub.storeRequest(server, List.of(), 1, bin, cursor);
        if (kit != null && kit.callTarget() != null) return kit;
        if (sample == null) sample = DemandFeederEntity.samples(server, line, List.of(), 1, bin, cursor);
        if (sample.recipient() != null || sample.phase() == DemandFeederEntity.Phase.SHORT) return sample;
        return kit == null || kit == Pull.IDLE ? sample : kit;
    }

    void shipped(ServerLevel level, Order order) {
        if (isRemoved()) return;
        labLast = order.lab() != null;
        side = order.side();
        issued = level.getGameTime();
        note(level, labLast ? Phase.SAMPLE : Phase.KIT, order.stack().getItem(), order.amount());
    }

    private @Nullable Order note(ServerLevel level, Phase next, Item item, int count) {
        if (next != phase || part != item || count > 0 || units != 0) {
            phase = next;
            part = item;
            units = count;
            level.blockEntityChanged(worldPosition);
            var state = getBlockState();
            level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
        return null;
    }

    public Component readout(ServerLevel server) {
        var front = worldPosition.relative(face());
        if (!(TransportBlockEntity.present(server, front) instanceof RopewayStationEntity post)
                || post.face() != face() || post.span() == null) return Component.translatable(TEXT + "station");
        var mode = server.hasNeighborSignal(worldPosition) ? Phase.STOP : phase;
        var key = TEXT + mode.name().toLowerCase(Locale.ROOT);
        var article = part.getDefaultInstance().getHoverName();
        return switch (mode) {
            case SAMPLE, KIT -> Component.translatable(key, limit(), units, article);
            case DRY -> Component.translatable(key, limit(), article);
            default -> Component.translatable(key, limit());
        };
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        tag.putInt("dial", phase.ordinal());
        if (units > 0) {
            tag.putInt("side", side.get3DDataValue());
            tag.putInt("units", units);
            tag.putLong("issued", issued);
        }
        return tag;
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putInt("next_side", nextSide);
        out.putBoolean("lab_last", labLast);
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        nextSide = Math.clamp(input.getIntOr("next_side", 0), 0, FACES.length - 1);
        labLast = input.getBooleanOr("lab_last", false);
        phase = Phase.values()[Math.clamp(input.getIntOr("dial", 0), 0, Phase.values().length - 1)];
        units = Math.clamp(input.getIntOr("units", 0), 0, 16);
        side = Direction.from3DDataValue(input.getIntOr("side", 0));
        issued = input.getLongOr("issued", -100);
    }
}
