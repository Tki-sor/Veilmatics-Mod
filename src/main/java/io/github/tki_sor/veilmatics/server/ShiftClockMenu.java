package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.ShiftCardItem.Card;
import io.github.tki_sor.veilmatics.simulation.ShiftBook;
import io.github.tki_sor.veilmatics.simulation.ShiftStrip;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/// Both a station panel and a portable light table. The server supplies every
/// point on both curves. A reader of two cards cannot control a machine.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class ShiftClockMenu extends AbstractContainerMenu {
    public static final MenuType<ShiftClockMenu> TYPE =
            net.neoforged.neoforge.common.extensions.IMenuTypeExtension.create((id, inventory, buffer) ->
                    new ShiftClockMenu(id, null, null, null, null));
    public static final int STOP = 0, PRINT = 1000;
    public static final int OK = 1, PAPER = 2, SPACE = 3, ABSENT = 4, STALE = 5;
    private static final int CARD = ShiftBook.SIZE + 1, DATA = 2 * CARD;
    private static final int STATION = DATA, TOKEN = DATA + 1, RESULT = DATA + 2, RECORD = DATA + 3;
    public static final int LOCATE = 1024, RESOLVED = 6;
    private static final int STRIP = 2 * (RECORD + 1);
    private static int counter;
    private final SimpleContainerData fields = new SimpleContainerData(STRIP + 2 * ShiftStrip.SIZE);
    private int scanned;
    private final @Nullable ServerPlayer owner;
    private final @Nullable ShiftClockEntity clock;
    private final @Nullable Card reference;
    private int serial = -1, mark = -1, ticket;
    private long last = Long.MIN_VALUE;

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(Registries.MENU, Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "shift_clock"), () -> TYPE);
    }

    static boolean open(ServerPlayer actor, ShiftClockEntity clock, @Nullable Card reference) {
        return actor.openMenu(new SimpleMenuProvider((id, inventory, viewer) ->
                new ShiftClockMenu(id, actor, clock, null, reference), clock.getBlockState().getBlock().getName())).isPresent();
    }

    static boolean review(ServerPlayer actor, Card primary, @Nullable Card reference) {
        return actor.openMenu(new SimpleMenuProvider((id, inventory, viewer) ->
                new ShiftClockMenu(id, actor, null, primary, reference),
                Component.translatable("item.veilmatics.shift_card"))).isPresent();
    }

    private ShiftClockMenu(int id, @Nullable ServerPlayer owner, @Nullable ShiftClockEntity clock,
                           @Nullable Card primary, @Nullable Card reference) {
        super(TYPE, id);
        this.owner = owner;
        this.clock = clock;
        this.reference = reference;
        if (primary != null) putCard(0, primary);
        if (reference != null) putCard(CARD, reference);
        write(RECORD, (clock != null ? 1 : 0) | (reference != null ? 2 : 0));
        collect();
        addDataSlots(fields);
    }

    /// Use nonnegative 15-bit words even when packets use a signed short.
    /// A five-second bucket can exceed 32,767 joules.
    private void write(int key, int value) {
        fields.set(2 * key, value & 0x7fff);
        fields.set(2 * key + 1, value >>> 15);
    }

    private int read(int key) {
        return (fields.get(2 * key) & 0x7fff) | ((fields.get(2 * key + 1) & 0x7fff) << 15);
    }

    private void putCard(int offset, @Nullable Card card) {
        for (int k = 0; k < ShiftBook.SIZE; k++) write(offset + k, card == null ? 0 : card.at(k));
        write(offset + ShiftBook.SIZE, card == null ? 0 : card.itemIndex());
        int base = offset == 0 ? STRIP : STRIP + ShiftStrip.SIZE;
        for (int k = 0; k < ShiftStrip.SIZE; k++)
            fields.set(base + k, card == null || k >= card.punches().size() ? 0 : card.punches().get(k));
    }

    public boolean local() { return (read(RECORD) & 1) != 0; }
    public boolean pinned() { return (read(RECORD) & 2) != 0; }
    public int at(int key) { return read(key); }
    public int before(int key) { return read(CARD + key); }
    public int item() { return at(ShiftBook.SIZE); }
    public int otherItem() { return before(ShiftBook.SIZE); }
    public int station() { return read(STATION); }
    public int ticket() { return read(TOKEN); }
    public int result() { return read(RESULT); }
    public int command(int action) { return (ticket() << 11) | action; }
    public int stamp(int sample, boolean previous) {
        if (sample < 0 || sample >= ShiftStrip.SIZE) return 0;
        return fields.get(STRIP + (previous ? ShiftStrip.SIZE : 0) + sample);
    }

    @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }

    @Override public boolean stillValid(Player viewer) {
        if (owner == null) return true;
        if (owner != viewer || !viewer.isAlive()) return false;
        return clock == null || (!clock.isRemoved() && clock.getLevel() == owner.level()
                && viewer.isWithinBlockInteractionRange(clock.getBlockPos(), 0)
                && TransportBlockEntity.present(owner.level(), clock.getBlockPos()) == clock);
    }

    @Override public void broadcastChanges() {
        collect();
        super.broadcastChanges();
    }

    private void bump() {
        ticket = 1 + (++counter & 0x7ffff);
        write(TOKEN, ticket);
    }

    private void collect() {
        if (clock == null || owner == null || !stillValid(owner)) return;
        var book = clock.book();
        if (clock.serial() != serial || mark != book.mark()) {
            if (serial != clock.serial()) {
                for (int k = 0; k < scanned; k++) fields.set(STRIP + k, 0);
                scanned = 0;
            }
            serial = clock.serial();
            mark = book.mark();
            if (reference == null) putCard(CARD, clock.previous());
            write(RESULT, 0);
            bump();
        }
        var strip = clock.strip();
        while (scanned < strip.length()) {
            fields.set(STRIP + scanned, strip.at(scanned));
            scanned++;
        }
        for (int k = 0; k < ShiftBook.SIZE; k++) write(k, book.at(k));
        var item = clock.product();
        write(ShiftBook.SIZE, item == null ? 0 : BuiltInRegistries.ITEM.getOptional(item).map(Item::getId).orElse(0));
        write(STATION, clock.station(owner.level()));
    }

    @Override public boolean clickMenuButton(Player viewer, int button) {
        if (owner == null || clock == null || button < 0 || viewer.containerMenu != this || !stillValid(viewer)
                || (button >>> 11) != ticket || ticket == 0) return false;
        var level = owner.level();
        if (!MachinePorts.permitted(owner, level, clock.getBlockPos())
                || !PowerCableBlock.activePosition(level, clock.getBlockPos())) return false;
        long now = level.getGameTime();
        if (now == last) return false;
        last = now;
        var book = clock.book();
        int action = button & 2047;
        int outcome = 0;
        if (clock.serial() != serial || mark != book.mark()) {
            collect();
            outcome = STALE;
        } else if (action >= LOCATE && action < LOCATE + ShiftStrip.SIZE) {
            if (ShiftWatch.inspect(owner, clock, action - LOCATE)) return true;
            outcome = RESOLVED;
        } else if (action == STOP && book.running()) clock.stop(level);
        else if (action == PRINT && !book.running()) {
            var card = clock.seal();
            if (card == null) return false;
            if (PaperCopy.sheet(owner.getInventory()) < 0) outcome = PAPER;
            else if (!PaperCopy.issue(owner, ShiftCardItem.print(card))) outcome = SPACE;
            else {
                owner.inventoryMenu.broadcastChanges();
                outcome = OK;
            }
        } else if (action >= 1 && action <= ShiftBook.MAX_GOAL && !book.running()) {
            if (!clock.start(level, action)) outcome = ABSENT;
        } else return false;
        if (outcome != 0) {
            bump();
            write(RESULT, outcome);
        }
        broadcastChanges();
        return true;
    }
}
