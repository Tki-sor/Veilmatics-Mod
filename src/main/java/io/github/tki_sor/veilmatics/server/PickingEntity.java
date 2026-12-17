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
import net.minecraft.world.Container;
import java.util.Arrays;
import java.util.List;
import net.neoforged.neoforge.network.PacketDistributor;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// One sample is a work order. A powered rising edge stages raw stock on
/// the bench. Crafting itself is always a vanilla menu action by a player.
public final class PickingEntity extends BlockEntity {
    public enum State { BLANK, SHORT, PLANNED, POWER, READY, MISMATCH }

    private static final String KEY = "status.veilmatics.picking_bench.";
    private static final int STEP_J = 500;

    private final ItemStack[] held = new ItemStack[PickSheet.AREA];
    private final Item[] icons = new Item[PickSheet.AREA];
    private Item target = Items.AIR;
    private int requested;
    private int total;
    private int missing;
    private int credit;
    private boolean high;
    private boolean called;
    private boolean busy;
    private State phase = State.BLANK;
    private long edition;
    private long lastStroke = Long.MIN_VALUE;
    private @Nullable Direction waterSide;

    public PickingEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.PICKING_TRAY.get(), pos, state);
        Arrays.fill(held, ItemStack.EMPTY);
        Arrays.fill(icons, Items.AIR);
    }

    public Item target() { return target; }
    public State phase() { return phase; }
    public Item icon(int slot) { return icons[slot]; }
    public int missing() { return missing; }
    public int total() { return total; }
    public long lastStroke() { return lastStroke; }
    public @Nullable Direction waterSide() { return waterSide; }

    private boolean linked(ServerLevel server) {
        return level == server && !isRemoved() && server.hasChunkAt(worldPosition)
                && server.getBlockEntity(worldPosition) == this;
    }

    boolean stowed(long now) {
        return !busy && !called && !onTable() && credit == 0 && AssemblyRecovery.still(now, lastStroke, 10);
    }

    private boolean onTable() {
        for (var item : held) if (!item.isEmpty()) return true;
        return false;
    }

    private void sync(ServerLevel server) {
        if (!linked(server)) return;
        server.blockEntityChanged(worldPosition);
        server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) {
            high = server.hasNeighborSignal(worldPosition);
            if (called) server.scheduleTick(worldPosition, getBlockState().getBlock(), 10);
        }
    }

    void nearby(ServerLevel server) {
        boolean signal = server.hasNeighborSignal(worldPosition);
        boolean edge = signal && !high;
        high = signal;
        if (edge && target != Items.AIR && !called && !busy && !onTable()) {
            edition++;
            called = true;
            server.blockEntityChanged(worldPosition);
            server.scheduleTick(worldPosition, getBlockState().getBlock(), 10);
        }
    }

    void step(ServerLevel server) {
        if (!called || busy || !linked(server)) return;
        busy = true;
        try {
            if (target == Items.AIR || onTable()) {
                called = false;
                sync(server);
                return;
            }
            if (!order(server, null, true) && called && linked(server))
                server.scheduleTick(worldPosition, getBlockState().getBlock(), 10);
        } finally {
            busy = false;
        }
    }

    void sample(ServerLevel server, ServerPlayer worker, ItemStack stack) {
        if (busy || onTable()) return;
        called = false;
        edition++;
        target = stack.getItem();
        requested = stack.getCount();
        inspect(server, worker);
        sync(server);
    }

    void clear(ServerLevel server) {
        if (busy || onTable()) return;
        edition++;
        target = Items.AIR;
        requested = total = missing = 0;
        phase = State.BLANK;
        called = false;
        Arrays.fill(icons, Items.AIR);
        sync(server);
    }

    private PickSheet.@Nullable Ticket inspect(ServerLevel server, @Nullable Player player) {
        var sheet = PickSheet.find(server, target, requested);
        if (sheet == null) {
            Arrays.fill(icons, Items.AIR);
            total = missing = 0;
            phase = State.MISMATCH;
            return null;
        }
        total = sheet.result();
        var ticket = sheet.read(server, worldPosition, player);
        missing = ticket.missing();
        System.arraycopy(ticket.icons(), 0, icons, 0, icons.length);
        phase = !ticket.valid() ? State.MISMATCH : missing != 0 ? State.SHORT : State.PLANNED;
        return phase == State.PLANNED ? ticket : null;
    }

    /// Only an unpaid motor retries. A short list stops at the first
    /// failed stroke so a forgotten bench never polls all six containers.
    private boolean order(ServerLevel server, @Nullable Player worker, boolean motor) {
        State before = phase;
        var ticket = inspect(server, worker);
        if (ticket == null) {
            called = false;
            sync(server);
            return false;
        }
        var shaft = motor ? WaterShaft.find(server, worldPosition) : null;
        if (motor && shaft == null && !drawPower(server)) {
            phase = State.POWER;
            if (before != phase) sync(server);
            return false;
        }
        called = false;
        if (!linked(server)) return false;
        var sources = ticket.take(server, held);
        if (sources == null) {
            phase = State.MISMATCH;
            sync(server);
            return false;
        }
        if (motor && credit == STEP_J) credit = 0;
        phase = State.READY;
        waterSide = shaft;
        lastStroke = server.getGameTime();
        sync(server);
        sources.forEach(Container::setChanged);
        return true;
    }

    private boolean drawPower(ServerLevel server) {
        if (credit == STEP_J) return true;
        int paid = PowerCableBlock.transfer(server, worldPosition, null, STEP_J - credit, STEP_J, true);
        if (paid <= 0) return false;
        credit += paid;
        server.blockEntityChanged(worldPosition);
        return credit >= STEP_J;
    }

    boolean collect(ServerLevel server, ServerPlayer player) {
        if (busy || !linked(server)) return false;
        busy = true;
        try {
            if (target != Items.AIR && !onTable() && !called && !player.hasInfiniteMaterials()
                    && Manufacturing.missing(server, target) != null)
                return false;
            if (target != Items.AIR && !onTable() && !order(server, player, false)) return false;
            if (!linked(server)) return false;
            edition++;
            var provider = new SimpleMenuProvider((id, inv, user) -> new DeskGrid(id, inv, this, server),
                    getBlockState().getBlock().getName());
            if (player.openMenu(provider).isEmpty() || !(player.containerMenu instanceof DeskGrid grid)
                    || grid.bench != this || !grid.stillValid(player)) return false;
            if (!onTable()) return true;
            if (!grid.receive(server)) return false;
            if (linked(server)) delivered(server);
            return true;
        } finally {
            busy = false;
        }
    }

    private void delivered(ServerLevel server) {
        phase = State.BLANK;
        missing = 0;
        Arrays.fill(icons, Items.AIR);
        sync(server);
    }

    /// Signing a paper list is independent of the permanent physical sample.
    /// It cannot prepare a batch, alter any crate or act through a stale menu.
    /// A quote is a read-only lookup. It cannot prime the grid, take stock,
    /// acquire the issue lock, change the current edition, or delay printing.
    static boolean mayQuote(ServerPlayer worker, int id) {
        if (!(worker.containerMenu instanceof DeskGrid desk) || desk.containerId != id
                || !desk.stillValid(worker) || !desk.canEstimate(worker)) return false;
        desk.nextEstimate = worker.tickCount + 5;
        return true;
    }

    static void print(ServerPlayer worker, int id, KitDocketItem.Bill bill) {
        if (!(worker.containerMenu instanceof DeskGrid desk) || desk.containerId != id
                || !desk.stillValid(worker) || !desk.readyForPrint(worker)) return;
        if (!PaperCopy.issue(worker, KitDocketItem.issue(bill))) return;
        desk.nextPrint = worker.tickCount + 8;
        acknowledge(worker, desk);
    }

    static void printRun(ServerPlayer worker, DocketRun.Stamp request) {
        if (!(worker.containerMenu instanceof DeskGrid desk) || desk.containerId != request.menuId()
                || !desk.stillValid(worker) || !desk.readyForPrint(worker)) return;
        desk.nextPrint = worker.tickCount + 8;
        var run = request.run();
        // A stale preview must not buy a different run after a recipe reload.
        var price = KitQuote.price(worker.level(), request.menuId(), run.order());
        var computed = DocketRun.plan(price, null, -1, java.util.Set.copyOf(request.supplied()));
        if (!run.equals(computed.run()) || !PaperCopy.issueRun(worker, run)) {
            worker.sendOverlayMessage(Component.translatable("screen.veilmatics.kit.run.recheck"));
            return;
        }
        acknowledge(worker, desk);
    }

    private static void acknowledge(ServerPlayer worker, DeskGrid desk) {
        desk.broadcastChanges();
        var bench = desk.bench;
        bench.lastStroke = worker.level().getGameTime();
        bench.sync(worker.level());
        worker.level().playSound(null, bench.worldPosition, net.minecraft.sounds.SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT,
                net.minecraft.sounds.SoundSource.BLOCKS, 0.5F, 0.9F);
    }

    static void pickSamples(ServerPlayer worker, StudyIssue.Ask ask) {
        if (!(worker.containerMenu instanceof DeskGrid desk) || desk.containerId != ask.menuId()
                || !desk.stillValid(worker) || !desk.samples.accepts(ask, worker.tickCount)) return;
        var bench = desk.bench;
        if (bench.busy) return;
        boolean ready = desk.readyForPrint(worker);
        bench.busy = true;
        try {
            var reply = desk.samples.fill(worker, bench.worldPosition, ask, ready);
            if (reply.status() == StudyIssue.Status.TAKEN) {
                desk.edition = ++bench.edition;
                bench.lastStroke = worker.level().getGameTime();
                if (bench.linked(worker.level())) bench.sync(worker.level());
                desk.broadcastChanges();
            }
            if (worker.containerMenu == desk) PacketDistributor.sendToPlayer(worker, reply);
        } finally {
            bench.busy = false;
        }
    }

    /// Vanilla's result slot, permission checks, recipe book and close
    /// handling all remain in force. Item ownership moves, never copies.
    private static final class DeskGrid extends CraftingMenu {
        final PickingEntity bench;
        private long edition;
        private int nextPrint;
        private int nextEstimate;
        private final StudyIssue.Counter samples = new StudyIssue.Counter();

        private boolean canEstimate(ServerPlayer worker) {
            return worker == owner() && worker.tickCount >= nextEstimate
                    && craftSlots.isEmpty() && getCarried().isEmpty();
        }

        private boolean readyForPrint(ServerPlayer worker) {
            return worker == owner() && worker.tickCount >= nextPrint && edition == bench.edition
                    && !bench.busy && !bench.called && !bench.onTable()
                    && craftSlots.isEmpty() && getCarried().isEmpty();
        }

        DeskGrid(int id, Inventory inv, PickingEntity bench, ServerLevel server) {
            super(id, inv, ContainerLevelAccess.create(server, bench.worldPosition));
            this.bench = bench;
            this.edition = bench.edition;
        }

        @Override public boolean stillValid(Player player) {
            return player.level() instanceof ServerLevel server && bench.linked(server)
                    && !player.isSpectator() && player.isAlive() && player.mayBuild()
                    && player.isWithinBlockInteractionRange(bench.worldPosition, 0.0)
                    && server.mayInteract(player, bench.worldPosition);
        }

        /// Bootstrap a first machine without owning one: the player's
        /// learned recipe book can supply the sample. Only an explicit
        /// shift-selection on an empty grid can take from bins. If another
        /// worker opened or changed the order, this grid loses that privilege.
        /// Re-resolve the canonical recipe from the server registry. Never
        /// trust ingredients, amounts, or a player-supplied item stack.
        @Override public PostPlaceAction handlePlacement(boolean all, boolean creative, RecipeHolder<?> recipe,
                                                         ServerLevel server, Inventory inventory) {
            if (!(owner() instanceof ServerPlayer worker) || worker.containerMenu != this
                    || worker.getInventory() != inventory || worker.level() != server || !stillValid(worker))
                return PostPlaceAction.NOTHING;
            if (all && craftSlots.isEmpty() && !bench.busy && edition == bench.edition
                    && !bench.onTable() && worker.getRecipeBook().contains(recipe.id())) {
                var id = recipe.id().identifier();
                var product = KitOrder.productOf(id);
                Item sample = BuiltInRegistries.ITEM.getOptional(product).orElse(Items.AIR);
                if (sample != Items.AIR && id.equals(KitOrder.standard(product))
                        && PickSheet.find(server, sample, 1) != null) {
                    if (!canPrepare(worker, server, sample)) return PostPlaceAction.NOTHING;
                    return request(worker, server, sample, 1);
                }
            }
            return super.handlePlacement(all, creative, recipe, server, inventory);
        }

        /// A written list is a one-shot request. Never replace a physical sample,
        /// start an automatic cycle, or fill a different worker's crafting grid.
        @Override public boolean clickMenuButton(Player player, int button) {
            var order = KitOrder.parse(button);
            if (order == null || !(player instanceof ServerPlayer worker) || worker != owner()
                    || worker.containerMenu != this || !stillValid(worker) || !craftSlots.isEmpty()
                    || !getCarried().isEmpty() || bench.busy || bench.edition != edition
                    || bench.called || bench.onTable()) return false;
            var server = worker.level();
            int needed = order.needed(worker.getInventory());
            if (needed <= 0 || !canPrepare(worker, server, order.item())) return false;
            // The picker verifies the live crafting match again when all
            // ingredients are present. Carry the signed authority through
            // that check, not just its list of parts.
            var drawing = order.tool() != 0 ? DieMark.resolve(server, order) : null;
            if (order.tool() != 0 && drawing == null) return false;
            var sheet = drawing != null ? drawing.pick(needed) : PickSheet.find(server, order.item(), needed);
            if (sheet == null) return false;
            bench.busy = true;
            try {
                var ticket = sheet.read(server, bench.worldPosition, worker, null, drawing, null);
                if (!stillValid(worker) || worker.containerMenu != this || !craftSlots.isEmpty()) return false;
                var sources = ticket.take(server, bench.held);
                if (sources == null) {
                    PacketDistributor.sendToPlayer(worker, new KitShort(containerId, button,
                            sheet.copies(), ticket.missing(), List.of(ticket.icons())));
                    return false;
                }
                // Move the actual stacks before firing any comparator update. On
                // close, vanilla returns the contents of this menu to the owner.
                edition = ++bench.edition;
                bench.lastStroke = server.getGameTime();
                try {
                    return receive(server);
                } finally {
                    if (bench.linked(server)) bench.sync(server);
                    sources.forEach(Container::setChanged);
                }
            } finally {
                bench.busy = false;
            }
        }

        // Reject only explicit requests to fill this player's crafting grid.
        // A redstone call on a running bench only moves goods, as before.
        private static boolean canPrepare(ServerPlayer worker, ServerLevel server, Item product) {
            if (worker.hasInfiniteMaterials()) return true;
            var tech = Manufacturing.missing(server, product);
            if (tech == null) return true;
            worker.sendOverlayMessage(Manufacturing.requires(tech));
            return false;
        }

        private PostPlaceAction request(ServerPlayer worker, ServerLevel server, Item sample, int count) {
            bench.busy = true;
            try {
                edition = ++bench.edition;
                bench.target = sample;
                bench.requested = count;
                if (!bench.order(server, worker, false)) {
                    worker.sendOverlayMessage(bench.read(server, worker));
                    return PostPlaceAction.PLACE_GHOST_RECIPE;
                }
                if (worker.containerMenu == this && stillValid(worker) && receive(server)) bench.delivered(server);
                return PostPlaceAction.NOTHING;
            } finally {
                bench.busy = false;
            }
        }

        boolean receive(ServerLevel server) {
            if (!craftSlots.isEmpty()) return false;
            beginPlacingRecipe();
            for (int i = 0; i < bench.held.length; i++) {
                ItemStack item = bench.held[i];
                bench.held[i] = ItemStack.EMPTY;
                craftSlots.setItem(i, item);
            }
            finishPlacingRecipe(server, null);
            broadcastChanges();
            return true;
        }
    }

    Component read(ServerLevel server, @Nullable Player worker) {
        if (phase == State.MISMATCH) return Component.translatable(KEY + "recipe");
        if (target == Items.AIR) return Component.translatable(KEY + "blank");
        if (!onTable() && !called && worker != null && !worker.hasInfiniteMaterials()) {
            var tech = Manufacturing.missing(server, target);
            if (tech != null) return Manufacturing.requires(tech);
        }
        var name = target.getDefaultInstance().getHoverName();
        return switch (phase) {
            case SHORT -> Component.translatable(KEY + "short", icons[Integer.numberOfTrailingZeros(missing)]
                    .getDefaultInstance().getHoverName(), Integer.bitCount(missing));
            case READY -> Component.translatable(KEY + "ready", name, total);
            case POWER -> Component.translatable(KEY + "power", name, total);
            default -> Component.translatable(KEY + "order", name, total);
        };
    }

    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level instanceof ServerLevel server) for (int i = 0; i < held.length; i++) {
            ItemStack item = held[i];
            held[i] = ItemStack.EMPTY;
            if (!item.isEmpty()) Block.popResource(server, pos, item);
        }
        super.preRemoveSideEffects(pos, state);
    }

    int requested() { return requested; }

    boolean installSample(Item product, int quantity) {
        if (quantity < 0 || quantity > 64 || product != Items.AIR && quantity == 0 || onTable()) return false;
        target = product;
        requested = quantity;
        return true;
    }

    void inspectSite(ServerLevel server) {
        if (target != Items.AIR && linked(server)) inspect(server, null);
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.store("target", Identifier.CODEC, BuiltInRegistries.ITEM.getKey(target));
        output.putInt("requested", requested);
        output.putInt("total", total);
        output.putInt("credit", credit);
        output.putBoolean("called", called);
        for (int i = 0; i < held.length; i++) if (!held[i].isEmpty())
            output.store("tray_" + i, ItemStack.OPTIONAL_CODEC, held[i]);
    }

    private static Item readItem(ValueInput input, String key) {
        return input.read(key, Identifier.CODEC).flatMap(BuiltInRegistries.ITEM::getOptional).orElse(Items.AIR);
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        target = readItem(input, "target");
        total = Math.clamp(input.getIntOr("total", 0), 0, 127);
        if (input.getBooleanOr("display", false)) {
            waterSide = WaterShaft.read(input);
            lastStroke = input.getLongOr("moved", Long.MIN_VALUE);
            missing = input.getIntOr("missing", 0) & 511;
            phase = State.values()[Math.clamp(input.getIntOr("phase", 0), 0, State.values().length - 1)];
            for (int i = 0; i < icons.length; i++) icons[i] = readItem(input, "icon_" + i);
            return;
        }
        requested = Math.clamp(input.getIntOr("requested", 1), 1, 64);
        credit = Math.clamp(input.getIntOr("credit", 0), 0, STEP_J);
        for (int i = 0; i < held.length; i++) {
            held[i] = input.read("tray_" + i, ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
            icons[i] = held[i].isEmpty() ? Items.AIR : held[i].getItem();
        }
        phase = onTable() ? State.READY : State.BLANK;
        called = input.getBooleanOr("called", false) && target != Items.AIR && !onTable();
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        tag.putBoolean("display", true);
        tag.putInt("total", total);
        tag.putLong("moved", lastStroke);
        WaterShaft.write(tag, waterSide);
        tag.putInt("phase", phase.ordinal());
        tag.putInt("missing", missing);
        if (target != Items.AIR) tag.putString("target", BuiltInRegistries.ITEM.getKey(target).toString());
        for (int i = 0; i < icons.length; i++) if (icons[i] != Items.AIR)
            tag.putString("icon_" + i, BuiltInRegistries.ITEM.getKey(icons[i]).toString());
        return tag;
    }
}
