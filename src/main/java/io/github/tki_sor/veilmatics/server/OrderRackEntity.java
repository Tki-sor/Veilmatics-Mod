package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.Container;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// A compact FIFO before the changer and four independent pigeonholes
/// after it. No reservations, copies of items or extra production timers.
public final class OrderRackEntity extends BlockEntity implements WorldlyContainer {
    public static final int CAPACITY = 4;
    private static final int CLIP = CAPACITY, RETURN = CLIP + 1;
    private static final int[] SLOTS = {0, 1, 2, 3, 5, 6, 7, 8};
    private static final String KEY = "status.veilmatics.order_rack.";
    private final ItemStack[] sheets = new ItemStack[RETURN + CAPACITY];
    private long run;
    private long clippedAt = -100, returnedAt = -100;
    private int face;

    public OrderRackEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.ORDER_RACK_HEAD.get(), pos, state);
        java.util.Arrays.fill(sheets, ItemStack.EMPTY);
    }

    public long clippedAt() { return clippedAt; }
    public long returnedAt() { return returnedAt; }
    public int waiting() { return face & 7; }
    public int returned() { return (face >>> 3) & 7; }
    public boolean clipped() { return (face & 64) != 0; }

    int signal() { return returned() > 0 ? 15 : waiting() * 2 + (clipped() ? 1 : 0); }

    private void recount() {
        face = sheets[CLIP].isEmpty() ? 0 : 64;
        for (int i : SLOTS) if (!sheets[i].isEmpty()) face += i < CLIP ? 1 : 8;
    }

    private BlockPos target() { return worldPosition.relative(getBlockState().getValue(OrderRackBlock.FACING)); }

    boolean allowed(ServerLevel server, ServerPlayer player) {
        return player.mayBuild() && !player.isSpectator() && player.isWithinBlockInteractionRange(worldPosition, 0)
                && server.mayInteract(player, worldPosition) && server.mayInteract(player, target());
    }

    private void publish() {
        int old = face;
        recount();
        setChanged();
        if (level instanceof ServerLevel server && !isRemoved() && face != old) {
            var state = getBlockState();
            server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
            ComparatorOutput.updateTransport(server, worldPosition, state.getBlock());
            wake(server, 2);
        }
    }

    void wake(ServerLevel server, int delay) {
        if (!isRemoved() && (clipped() || waiting() > 0) && returned() < CAPACITY)
            server.scheduleTick(worldPosition, getBlockState().getBlock(), delay);
    }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) wake(server, 2);
    }

    void step(ServerLevel server) {
        if (level != server || isRemoved() || (!clipped() && waiting() == 0) || returned() >= CAPACITY) return;
        var key = target();
        if (!FreightBay.online(server, key)) {
            wake(server, 40);
            return;
        }
        var target = TransportBlockEntity.present(server, key);
        var die = target instanceof DieDrumEntity d ? d : null;
        var mill = target instanceof ProcessBuffer b && b.getBlockState().getBlock() instanceof MachiningControl ? b : null;
        if (clipped()) {
            if ((die != null && die.accepted(run)) || (mill != null && mill.machiningOrder != null && mill.machiningOrder.retains(run))) {
                wake(server, 12);
                return;
            }
            // A cancelled or removed drum also releases the original sheet;
            // it must never automatically replay an interrupted job.
            for (int i = RETURN; i < sheets.length; i++) {
                if (!sheets[i].isEmpty()) continue;
                sheets[i] = sheets[CLIP];
                sheets[CLIP] = ItemStack.EMPTY;
                run = 0;
                returnedAt = server.getGameTime();
                publish();
                return;
            }
        }
        if ((die == null && mill == null) || server.hasNeighborSignal(worldPosition)) return;
        var order = sheets[0].get(ContentRegistry.EQUIPMENT_BILL.get());
        if (order == null) return;
        long stamp = (worldPosition.asLong() ^ Long.rotateLeft(server.getGameTime(), 21)) | 1L;
        boolean accepted = die != null ? die.file(server, order, stamp, sheets[0].has(ContentRegistry.RUN_PAGE.get()))
                : MachiningOrder.fromRack(server, mill, order, stamp);
        if (!accepted) {
            wake(server, 20);
            return;
        }
        sheets[CLIP] = sheets[0];
        System.arraycopy(sheets, 1, sheets, 0, CLIP - 1);
        sheets[CLIP - 1] = ItemStack.EMPTY;
        run = stamp;
        clippedAt = server.getGameTime();
        publish();
    }

    Component offer(ItemStack held) {
        if (waiting() == CAPACITY) return Component.translatable(KEY + "full");
        var strip = held.get(ContentRegistry.PRINT_RUN.get());
        if (strip != null && waiting() + strip.pages().size() > CAPACITY)
            return Component.translatable(KEY + "space", strip.pages().size());
        if (!canPlaceItem(waiting(), held)) return Component.translatable(KEY + "blank");
        setItem(waiting(), held.split(1));
        return read();
    }

    Component take(ServerPlayer player) {
        int slot = -1;
        if (player.isSecondaryUseActive()) slot = waiting() - 1;
        else for (int i = RETURN; i < sheets.length; i++) {
            if (!sheets[i].isEmpty()) { slot = i; break; }
        }
        if (slot >= 0) player.getInventory().placeItemBackInInventory(removeItem(slot, 1), Prediction.SERVER_ONLY);
        return read();
    }

    Component read() {
        if (returned() == CAPACITY) return Component.translatable(KEY + "collect");
        if (level instanceof ServerLevel server) {
            var peer = TransportBlockEntity.present(server, target());
            if (!(peer instanceof DieDrumEntity) && !(peer instanceof ProcessBuffer b && b.getBlockState().getBlock() instanceof MachiningControl))
                return Component.translatable(KEY + "attach");
            if (server.hasNeighborSignal(worldPosition)) return Component.translatable(KEY + "paused", waiting());
            if (!clipped() && waiting() > 0 && peer instanceof ProcessBuffer) {
                var bill = sheets[0].get(ContentRegistry.EQUIPMENT_BILL.get());
                if (bill != null) for (var row : bill.rows())
                    if (!MachiningOrder.supported(row))
                        return Component.translatable("status.veilmatics.mill_order.other",row.item().getDefaultInstance().getHoverName());
            }
        }
        return Component.translatable(KEY + (clipped() ? "current" : "queue"), waiting(), returned());
    }

    @Override public int getContainerSize() { return sheets.length; }
    @Override public int getMaxStackSize() { return 1; }
    @Override public int[] getSlotsForFace(Direction face) { return SLOTS; }
    @Override public ItemStack getItem(int i) { return sheets[i]; }
    @Override public boolean stillValid(Player viewer) { return Container.stillValidBlockEntity(this, viewer); }
    @Override public boolean isEmpty() { return face == 0; }
    @Override public boolean canTakeItem(Container other, int i, ItemStack stack) { return i >= RETURN; }
    @Override public boolean canTakeItemThroughFace(int i, ItemStack stack, Direction side) { return i >= RETURN; }
    @Override public boolean canPlaceItemThroughFace(int i, ItemStack stack, Direction side) { return canPlaceItem(i, stack); }

    @Override public boolean canPlaceItem(int i, ItemStack stack) {
        if (i != waiting() || i >= CLIP || !sheets[i].isEmpty() || !stack.is(ContentRegistry.SITE_DOCKET.get()))
            return false;
        var strip = stack.get(ContentRegistry.PRINT_RUN.get());
        if (strip == null) return stack.has(ContentRegistry.EQUIPMENT_BILL.get());
        if (stack.has(ContentRegistry.EQUIPMENT_BILL.get()) || i + strip.pages().size() > CLIP) return false;
        for (int n = 1; n < strip.pages().size(); n++) if (!sheets[i + n].isEmpty()) return false;
        return true;
    }

    @Override public void setItem(int i, ItemStack stack) {
        // A hopper may restore an extracted sheet into its previous output
        // slot on a failed move. It is not a new job in the input tray.
        if (stack.isEmpty()) {
            removeItem(i, 1);
        } else if (stack.getCount() == 1 && (canPlaceItem(i, stack)
                || i >= RETURN && sheets[i].isEmpty() && stack.is(ContentRegistry.SITE_DOCKET.get()))) {
            var strip = stack.get(ContentRegistry.PRINT_RUN.get());
            if (i < CLIP && strip != null) {
                // The whole strip either fits or stays outside. In particular
                // a hopper cannot insert only the first dependency page.
                for (int n = 0; n < strip.pages().size(); ++n) sheets[i + n] = strip.open(n);
            } else sheets[i] = stack;
            publish();
        }
    }

    @Override public ItemStack removeItemNoUpdate(int i) {
        var result = pull(i);
        if (!result.isEmpty()) recount();
        return result;
    }

    private ItemStack pull(int i) {
        var old = sheets[i];
        if (old.isEmpty()) return old;
        if (i < CLIP) {
            System.arraycopy(sheets, i + 1, sheets, i, CLIP - i - 1);
            sheets[CLIP - 1] = ItemStack.EMPTY;
        } else {
            sheets[i] = ItemStack.EMPTY;
            if (i == CLIP) run = 0;
        }
        return old;
    }

    @Override public ItemStack removeItem(int i, int count) {
        if (count < 1) return ItemStack.EMPTY;
        var result = pull(i);
        if (!result.isEmpty()) publish();
        return result;
    }

    @Override public void clearContent() {
        java.util.Arrays.fill(sheets, ItemStack.EMPTY);
        run = 0;
        publish();
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        for (int i = 0; i < sheets.length; i++)
            if (!sheets[i].isEmpty()) out.store("paper" + i, ItemStack.CODEC, sheets[i]);
        if (run != 0) out.putLong("run", run);
    }

    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        if (in.getBooleanOr("display", false)) {
            face = in.getIntOr("face", 0);
            clippedAt = in.getLongOr("clipped_at", -100);
            returnedAt = in.getLongOr("returned_at", -100);
            return;
        }
        for (int i = 0; i < sheets.length; i++)
            sheets[i] = in.read("paper" + i, ItemStack.CODEC).orElse(ItemStack.EMPTY);
        run = in.getLongOr("run", 0);
        recount();
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        tag.putBoolean("display", true);
        tag.putInt("face", face);
        if (clipped()) tag.putLong("clipped_at", clippedAt);
        if (returned() > 0) tag.putLong("returned_at", returnedAt);
        return tag;
    }
}
