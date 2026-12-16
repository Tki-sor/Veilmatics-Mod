package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.OutfeedTrial;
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
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.model.data.ModelData;

/// Each spring holds one article. Not a Container: hoppers and adjacent
/// storage cannot pull through a stopped clutch, nor refill a vacated wing.
public final class TwinOutfeedEntity extends BlockEntity {
    public static final int STROKE = OutfeedTrial.STROKE;
    private static final int BOTH = 3;
    private static final String KEY = "status.veilmatics.twin_outfeed.";
    private ItemStack cargo = ItemStack.EMPTY;
    private int mask;
    private boolean second, coupled, moving, blocked, crossing;
    private long caught;
    private int refused;

    // Client-only presentation, never inventory or recipe data.
    private int visible, elbows;
    private Item icon = Items.AIR;
    private long motion;
    private long handedAt;
    private int released;

    public TwinOutfeedEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.TWIN_WINGS.get(), pos, state);
    }

    public boolean coupled() { return coupled; }
    boolean stowed() { return !moving && cargo.isEmpty(); }
    int signal() { return cargo.isEmpty() ? 0 : cargo.getCount() == 1 ? 7 : 15; }

    boolean active(ServerLevel server) {
        return !isRemoved() && level == server && TransportBlockEntity.present(server, worldPosition) == this;
    }

    boolean admits(ServerLevel server, Direction incoming) {
        return active(server) && stowed() && !server.hasNeighborSignal(worldPosition)
                && MachinePorts.resolve(server, worldPosition, getBlockState()).side(FEED) == incoming;
    }

    /// Called immediately after withdrawing a paid pair from the die, with
    /// no intervening callbacks. Never merge a new pair into an older one.
    void catchLot(ServerLevel server, ItemStack goods) {
        cargo = goods;
        mask = goods.getCount() == 1 ? second ? 2 : 1 : BOTH;
        if (goods.getCount() == 1) second = !second;
        blocked = crossing = false;
        refused = 0;
        caught = server.getGameTime();
        server.scheduleTick(worldPosition, getBlockState().getBlock(), STROKE);
        publish(server);
    }

    private void publish(ServerLevel server) {
        setChanged();
        if (!active(server)) return;
        var state = getBlockState();
        server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        ComparatorOutput.updateTransport(server, worldPosition, state.getBlock());
    }

    boolean install(boolean pair) {
        if (!stowed()) return false;
        coupled = pair;
        setChanged();
        return true;
    }

    Component toggle(ServerLevel server) {
        if (!moving) {
            coupled = !coupled;
            publish(server);
            server.playSound(null, worldPosition, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, .3F, coupled ? .68F : .52F);
        }
        return read(server);
    }

    Component recover(ServerLevel server, ServerPlayer actor) {
        if (moving || cargo.isEmpty() || !actor.getMainHandItem().isEmpty()) return read(server);
        var lot = cargo;
        cargo = ItemStack.EMPTY;
        mask = 0;
        blocked = false;
        refused = 0;
        actor.setItemInHand(InteractionHand.MAIN_HAND, lot);
        publish(server);
        return Component.translatable(KEY + "retrieved", lot.getCount(), lot.getHoverName());
    }

    Component read(ServerLevel server) {
        var mode = Component.translatable(KEY + (coupled ? "paired" : "free"));
        if (server.hasNeighborSignal(worldPosition)) return Component.translatable(KEY + "stop", mode);
        if (cargo.isEmpty()) return Component.translatable(KEY + "empty", mode);
        return Component.translatable(KEY + (blocked ? "wait" : "split"), mode, cargo.getCount(), cargo.getHoverName());
    }

    private boolean room(ServerLevel server, Direction side, Direction input) {
        return side != input && PickerRoute.offer(server, worldPosition, side, -1, cargo.copyWithCount(1), false) != null;
    }

    private boolean send(ServerLevel server, int wing, Direction outlet) {
        if ((mask & wing) == 0 || cargo.isEmpty()) return false;
        // Remove first: a successful hand-off can notify another block which
        // removes this machine. Only the remaining article should drop then.
        var one = cargo.split(1);
        mask &= ~wing;
        if (PickerRoute.offer(server, worldPosition, outlet, -1, one, true) != null) return true;
        if (!active(server)) Block.popResource(server, worldPosition, one);
        else {
            if (cargo.isEmpty()) cargo = one;
            else cargo.grow(1);
            mask |= wing;
        }
        return false;
    }

    /// A delayed second piece crosses the apron rather than teleporting
    /// from one end to the other. The receiving lane is checked again.
    private void crossover(ServerLevel server) {
        mask ^= BOTH;
        crossing = true;
        caught = server.getGameTime();
    }

    /// Coupled operation waits until both lanes quote room. Once one
    /// commits, never undo it if the other lane changes in a callback.
    private void discharge(ServerLevel server) {
        var ports = MachinePorts.resolve(server, worldPosition, getBlockState());
        var left = ports.side(PRODUCT);
        var right = ports.side(BYPRODUCT);
        var intake = ports.side(FEED);
        boolean a = room(server, left, intake), b = room(server, right, intake);
        // Reuse the two actual offers. In paired mode an open wing waits for
        // its neighbour, but does not itself have a blocked discharge.
        refused = coupled && mask == BOTH && left == right ? BOTH : mask & ((a ? 0 : 1) | (b ? 0 : 2));
        if (mask == BOTH) {
            if (coupled && (!a || !b || left == right)) return;
            if (a) send(server, 1, left);
            if (!active(server) || server.hasNeighborSignal(worldPosition)
                    || !ports.holds(server, worldPosition, getBlockState())) return;
            if (b && left != right) send(server, 2, right);
            if (!coupled && active(server) && left != right && (mask == 1 && !a && b || mask == 2 && !b && a))
                crossover(server);
            return;
        }
        if (mask == 1 && a) send(server, 1, left);
        else if (mask == 2 && b) send(server, 2, right);
        else if (!coupled && (a || b)) crossover(server);
    }

    void stroke(ServerLevel server) {
        if (moving || cargo.isEmpty() || !active(server)) return;
        long elapsed = server.getGameTime() - caught;
        if (elapsed < STROKE) {
            server.scheduleTick(worldPosition, getBlockState().getBlock(), STROKE - (int)Math.max(0, elapsed));
            return;
        }
        moving = true;
        int previous = mask, priorRefusal = refused;
        try {
            boolean paused = server.hasNeighborSignal(worldPosition);
            if (!paused) discharge(server);
            if (!active(server)) return;
            boolean stuck = previous == mask;
            if (!stuck || paused) refused = 0;
            else if (refused == 0) refused = mask; // A quoted handoff failed at commit.
            if (!cargo.isEmpty()) server.scheduleTick(worldPosition, getBlockState().getBlock(), stuck ? OutfeedTrial.RETRY : STROKE);
            if (blocked != stuck || previous != mask) {
                blocked = stuck;
                publish(server);
            } else if (refused != priorRefusal) {
                var state = getBlockState();
                server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
            }
        } finally {
            moving = false;
        }
    }

    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level instanceof ServerLevel server && !cargo.isEmpty()) {
            var goods = cargo;
            cargo = ItemStack.EMPTY;
            mask = 0;
            Block.popResource(server, pos, goods);
        }
        super.preRemoveSideEffects(pos, state);
    }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server && !cargo.isEmpty())
            server.scheduleTick(worldPosition, getBlockState().getBlock(),
                    Math.clamp(caught + STROKE - server.getGameTime(), 1, STROKE));
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (coupled) output.putBoolean("coupled", true);
        if (second) output.putBoolean("second", true);
        if (!cargo.isEmpty()) {
            output.store("lot", ItemStack.OPTIONAL_CODEC, cargo);
            output.putInt("slots", mask);
            if (crossing) output.putBoolean("cross", true);
            output.putLong("catch", caught);
        }
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        tag.putInt("wings", mask);
        tag.putBoolean("coupled", coupled);
        if (level instanceof ServerLevel server) {
            var map = MachinePorts.resolve(server, worldPosition, getBlockState());
            tag.putInt("elbows", map.side(FEED).get3DDataValue() | map.side(PRODUCT).get3DDataValue() << 3
                    | map.side(BYPRODUCT).get3DDataValue() << 6);
            if (!cargo.isEmpty()) {
                tag.putString("sample", BuiltInRegistries.ITEM.getKey(cargo.getItem()).toString());
                tag.putLong("motion", caught);
                if (crossing) tag.putBoolean("cross", true);
                if (blocked) {
                    tag.putBoolean("stop", true);
                    tag.putByte("refused", (byte) refused);
                }
            }
        }
        return tag;
    }

    @Override public ModelData getModelData() {
        Direction input = guide(0), left = guide(1), right = guide(2);
        return BeltFeed.of(left == input ? null : left, right == input ? null : right);
    }

    @Override protected void loadAdditional(ValueInput input) {
        coupled = input.getBooleanOr("coupled", false);
        crossing = input.getBooleanOr("cross", false);
        int display = input.getIntOr("wings", -1);
        if (display >= 0) {
            int next = display & BOTH;
            if (next != visible) {
                released = 0;
                if (level != null && Integer.bitCount(next) < Integer.bitCount(visible)
                        && level.getGameTime() - motion >= STROKE - 1) {
                    released = visible & ~next;
                    handedAt = level.getGameTime();
                }
                visible = next;
            }
            blocked = input.getBooleanOr("stop", false);
            refused = blocked ? input.getByteOr("refused", (byte) visible) & visible : 0;
            icon = input.read("sample", Identifier.CODEC).flatMap(BuiltInRegistries.ITEM::getOptional).orElse(Items.AIR);
            var before = getModelData();
            elbows = input.getIntOr("elbows", 0);
            BeltFeed.refresh(this, before);
            motion = input.getLongOr("motion", 0);
            return;
        }
        super.loadAdditional(input);
        second = input.getBooleanOr("second", false);
        cargo = input.read("lot", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
        mask = cargo.isEmpty() ? 0 : cargo.getCount() == 1 ? input.getIntOr("slots", 1) == 2 ? 2 : 1 : BOTH;
        caught = input.getLongOr("catch", 0);
    }

    public Item icon() { return icon; }
    public int loadMask() { return visible; }
    public int releasedMask() { return released; }
    public long receivedAt() { return motion; }
    public boolean returning() { return crossing; }
    public boolean stalled() { return blocked; }
    public int refusedMask() { return refused; }
    public boolean braked() { return blocked && refused == 0; }

    /// Return only the empty shoe after a handoff. No article is retained.
    public float recoil(int wing, long now, float partial) {
        if ((released & wing) == 0 || now < handedAt) return 0;
        return Math.max(0, 1 - (now - handedAt + partial) / (STROKE / 2F));
    }

    public Direction guide(int slot) { return Direction.from3DDataValue((elbows >> (slot * 3)) & 7); }
    public float progress(long now, float partial) { return Math.clamp((now - motion + partial) / STROKE, 0F, 1F); }
}
