package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.CableFeed;
import io.github.tki_sor.veilmatics.simulation.RopeSpan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// One moving tray per incoming station. There is deliberately no Container
/// or hopper port: the neighbouring station sees this exact stack only when
/// the tray reaches its stop. Two trains of baskets can cross independently.
public final class RopeTurnEntity extends RopePortEntity {
    public static final int TICKS = 20;
    private static final String LABEL = "status.veilmatics.rope_turn.";
    private ItemStack stock = ItemStack.EMPTY;
    private @Nullable RopeDispatch note;
    private DispatchSlip slip = DispatchSlip.NONE;
    private long landed;
    private int displayed;
    private int lane;
    private long returned;
    private float returnFrom;
    private Item silhouette = Items.AIR;

    public RopeTurnEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.ROPE_TURN_ENTITY.get(), pos, state);
    }

    public boolean empty() { return stock.isEmpty(); }
    public int pieces() { return stock.getCount(); }
    public Direction face() { return getBlockState().getValue(RopeTurnBlock.FACING); }
    public Item article() { return silhouette; }
    public int displayed() { return displayed; }
    public int lane() { return lane; }
    public DispatchSlip slip() { return slip; }
    @Nullable RopeDispatch note() { return note; }

    public float lowering(long now, float partial) {
        return lane == 0 || displayed == 0 ? 1 : CableFeed.slide(now - landed, partial);
    }

    static @Nullable RopeTurnEntity at(ServerLevel level, BlockPos pos) {
        return TransportBlockEntity.present(level, pos) instanceof RopeTurnEntity tray && !tray.isRemoved()
                && tray.getBlockState().getBlock() instanceof RopeTurnBlock ? tray : null;
    }

    public static boolean opposite(Level level, BlockPos pos, Direction face) {
        var mate = PowerCableBlock.loaded(level, pos.relative(face));
        return mate != null && mate.getBlock() instanceof RopeTurnBlock
                && mate.getValue(RopeTurnBlock.FACING) == face.getOpposite();
    }

    /// The two casings must face one another. Nominal table height is one
    /// tile below both cable eyes; raised masts need no special treatment.
    @Nullable RopeTurnEntity mate(ServerLevel level) {
        var pos = worldPosition.relative(face());
        if (!FreightBay.online(level, worldPosition) || !FreightBay.online(level, pos)
                || !opposite(level, worldPosition, face())) return null;
        return at(level, pos);
    }

    private boolean rigged(ServerLevel level) {
        return TransportBlockEntity.present(level, worldPosition.above()) instanceof RopewayStationEntity station
                && station.span() != null && !station.isRemoved();
    }

    @Nullable RopeTurnEntity paired(ServerLevel level) {
        var other = mate(level);
        return other != null && rigged(level) && other.rigged(level) ? other : null;
    }

    @Override boolean connected(ServerLevel level) { return paired(level) != null; }

    /// At most one bend. Both rope pairs must still agree on their own
    /// geometry. Never follow a second junction or load a distant chunk.
    @Nullable FreightHubEntity terminal(ServerLevel level) {
        var next = paired(level);
        if (next == null || !(TransportBlockEntity.present(level, next.worldPosition.above())
                instanceof RopewayStationEntity send) || send.isRemoved()) return null;
        var end = send.mate(level);
        if (end == null || !FreightBay.online(level, send.getBlockPos())
                || !FreightBay.online(level, end.getBlockPos())) return null;
        return FreightHubEntity.at(level, end.getBlockPos().below());
    }

    boolean receiving(ServerLevel level) {
        return empty() && !level.hasNeighborSignal(worldPosition);
    }

    /// The redstone clutch holds this direction only. A received parcel
    /// always completes its gravity stroke before the departure clutch.
    @Override int room(ServerLevel level, ItemStack incoming) {
        return receiving(level) && CraneManifest.direct(incoming) != null
                ? Math.min(RopeSpan.BATCH, incoming.getMaxStackSize()) : 0;
    }

    @Override ItemStack ready(ServerLevel level) {
        return signal(level.getGameTime()) == 15 && !level.hasNeighborSignal(worldPosition)
                ? stock : ItemStack.EMPTY;
    }

    /// Called only after the carrier has vacated its basket. Nothing below
    /// this point can observe the stack in two places via a comparator.
    @Override void land(ServerLevel level, ItemStack cargo) {
        land(level, cargo, null);
    }

    void land(ServerLevel level, ItemStack cargo, @Nullable RopeDispatch stamp) {
        stock = cargo;
        note = stamp;
        lane = arrivalLane(level, face());
        landed = level.getGameTime();
        level.scheduleTick(worldPosition, getBlockState().getBlock(), TICKS);
        publish(level);
    }

    /// A booked stack moves whole. The next post has already accepted
    /// the same stack and the same address before this comparator fires.
    void lift(ServerLevel level) {
        note = null;
        stock = ItemStack.EMPTY;
        publish(level);
    }

    /// Partial acceptance leaves the remainder at the same stop.
    @Override void release(ServerLevel level, int count) {
        stock = stock.copyWithCount(stock.getCount() - count);
        publish(level);
    }

    void takeBack(ServerLevel level, Player player) {
        if (stock.isEmpty() || !player.getMainHandItem().isEmpty()) return;
        var saved = stock;
        stock = ItemStack.EMPTY;
        if (note != null) note.suspend(level);
        note = null;
        player.setItemInHand(InteractionHand.MAIN_HAND, saved);
        publish(level);
    }

    int signal(long now) {
        return stock.isEmpty() ? 0 : now - landed < TICKS ? 1 : 15;
    }

    void arrival(ServerLevel level) {
        if (stock.isEmpty()) return;
        long remaining = landed + TICKS - level.getGameTime();
        if (remaining > 0) {
            // Hand-unloading can leave a pending tick from an earlier run.
            level.scheduleTick(worldPosition, getBlockState().getBlock(), (int) Math.min(remaining, TICKS));
        } else ComparatorOutput.updateTransport(level, worldPosition, getBlockState().getBlock());
    }

    public float stroke(long now, float partial) {
        if (displayed == 0) {
            float wait = returnFrom >= 1 ? CableFeed.FEED_TICKS : 0;
            float r = Math.clamp((now - returned + partial - wait) / 5F, 0, 1);
            return returnFrom * (1 - r*r*(3 - 2*r));
        }
        float t = Math.clamp((now - landed + partial - CableFeed.FEED_TICKS)
                / (TICKS - CableFeed.FEED_TICKS), 0, 1);
        return t * t * (3 - 2 * t);
    }

    public Component readout(ServerLevel level) {
        var other = mate(level);
        String key = other == null ? "align" : !rigged(level) || !other.rigged(level) ? "cable"
                : level.hasNeighborSignal(worldPosition) ? "held"
                : empty() ? "empty" : signal(level.getGameTime()) == 15 ? "ready" : "rolling";
        var action = Component.translatable(LABEL + key);
        return empty() ? action : Component.translatable(LABEL + "cargo", action, stock.getCount(), stock.getHoverName());
    }

    private void publish(ServerLevel level) {
        level.blockEntityChanged(worldPosition);
        var state = getBlockState();
        level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        ComparatorOutput.updateTransport(level, worldPosition, state.getBlock());
    }

    @Override public void onLoad() {
        super.onLoad();
        if (note != null && level instanceof ServerLevel server) note.resume(server, worldPosition);
    }

    @Override public void setRemoved() {
        if (note != null && level instanceof ServerLevel server) note.suspend(server);
        super.setRemoved();
    }

    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level instanceof ServerLevel server && !stock.isEmpty()) {
            var saved = stock;
            stock = ItemStack.EMPTY;
            if (note != null) note.suspend(server);
            note = null;
            Block.popResource(server, pos, saved);
        }
        super.preRemoveSideEffects(pos, state);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        tag.putInt("on_deck", stock.getCount());
        if (!stock.isEmpty()) {
            if (note != null) note.stamp(tag, stock);
            tag.putLong("landed", landed);
            if (level != null && level.getGameTime() - landed < CableFeed.FEED_TICKS)
                tag.putInt("drop_lane", lane);
            tag.putString("article", BuiltInRegistries.ITEM.getKey(stock.getItem()).toString());
        }
        return tag;
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.store("stock", ItemStack.OPTIONAL_CODEC, stock);
        if (!stock.isEmpty()) output.putLong("landed", landed);
        if (note != null) note.save(output, stock);
    }

    @Override protected void loadAdditional(ValueInput input) {
        long entered = input.getLongOr("landed", 0);
        int view = input.getIntOr("on_deck", -1);
        if (view >= 0) {
            if (view == 0 && displayed > 0 && level != null) {
                returned = level.getGameTime();
                returnFrom = stroke(returned, 0);
            }
            landed = entered;
            lane = Math.clamp(input.getIntOr("drop_lane", 0), 0, 4);
            displayed = Math.min(view, RopeSpan.BATCH);
            slip = DispatchSlip.read(input);
            silhouette = view == 0 ? Items.AIR : input.read("article", Identifier.CODEC)
                    .flatMap(BuiltInRegistries.ITEM::getOptional).orElse(Items.AIR);
            return;
        }
        super.loadAdditional(input);
        landed = entered;
        stock = input.read("stock", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
        note = RopeDispatch.read(input, worldPosition, stock);
    }
}
