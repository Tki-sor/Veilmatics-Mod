package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.simulation.Playback;
import io.github.tki_sor.veilmatics.simulation.Splice;
import io.github.tki_sor.veilmatics.simulation.TraceRoll;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/// Local rehearsal, one atomic instruction at the press. Closing the screen
/// spends nothing; changing either original invalidates the whole draft.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class SpliceMenu extends AbstractContainerMenu {
    public static final MenuType<SpliceMenu> TYPE =
            IMenuTypeExtension.create((id, inventory, buffer) -> new SpliceMenu(id, null, null, buffer.readInt(),
                    TraceRollItem.STREAM.decode(buffer), TraceRollItem.STREAM.decode(buffer)));
    public static final int OK = 0, PAPER = 1, SPACE = 2, BUSY = 3;
    private static int sequence;
    private final SimpleContainerData feedback = new SimpleContainerData(1);
    private final int token, revision;
    private final @Nullable TapeSplicerEntity unit;
    private final @Nullable ServerPlayer owner;
    private final Playback a, b;
    private long last = Long.MIN_VALUE;

    public record Print(int token, long program) implements CustomPacketPayload {
        private static final Type<Print> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "splice_press"));
        @Override public Type<Print> type() { return TYPE; }
    }

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(Registries.MENU, Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "tape_splicer"), () -> TYPE);
    }

    @SubscribeEvent public static void messages(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(Print.TYPE, StreamCodec.composite(
                ByteBufCodecs.INT, Print::token, ByteBufCodecs.VAR_LONG, Print::program, Print::new),
                (request, context) -> {
                    if (context.player() instanceof ServerPlayer actor && actor.containerMenu instanceof SpliceMenu menu)
                        menu.submit(actor, request);
                });
    }

    static boolean open(ServerPlayer player, TapeSplicerEntity desk) {
        int ticket = ++sequence;
        var a = desk.a();
        var b = desk.b();
        return player.openMenu(new SimpleMenuProvider((id, inv, who) -> new SpliceMenu(id, player, desk, ticket, a, b),
                desk.getBlockState().getBlock().getName()) {
            @Override public void writeClientSideData(ServerPlayer player, AbstractContainerMenu menu,
                                                      RegistryFriendlyByteBuf buffer) {
                buffer.writeInt(ticket);
                TraceRollItem.STREAM.encode(buffer, a);
                TraceRollItem.STREAM.encode(buffer, b);
            }
        }).isPresent();
    }

    private SpliceMenu(int id, @Nullable ServerPlayer owner, @Nullable TapeSplicerEntity unit,
                       int token, TraceRoll a, TraceRoll b) {
        super(TYPE, id);
        this.owner = owner;
        this.unit = unit;
        this.token = token;
        this.revision = unit == null ? -1 : unit.revision();
        this.a = new Playback(a, Playback.NORMAL);
        this.b = new Playback(b, Playback.NORMAL);
        addDataSlots(feedback);
    }

    public Playback reel(boolean right) { return right ? b : a; }
    public int notice() { return feedback.get(0); }
    public Print print(Splice plan) { return new Print(token, plan.word()); }

    @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }

    @Override public boolean stillValid(Player viewer) {
        if (owner == null) return true;
        if (viewer != owner || unit == null || unit.isRemoved() || unit.getLevel() != owner.level()
                || unit.revision() != revision || !viewer.isAlive()) return false;
        var site = unit.getBlockPos();
        return viewer.isWithinBlockInteractionRange(site, 0)
                && TransportBlockEntity.present(owner.level(), site) == unit;
    }

    private void submit(ServerPlayer actor, Print request) {
        if (unit == null || actor != owner || request.token != token || actor.containerMenu != this
                || !stillValid(actor) || !MachinePorts.permitted(actor, actor.level(), unit.getBlockPos())) return;
        var server = actor.level();
        long now = server.getGameTime();
        if (last != Long.MIN_VALUE && now >= last && now - last < 4) return;
        last = now;
        if (unit.busy(now)) {
            feedback.set(0, BUSY);
            return;
        }
        if (unit.a() != a.sheet() || unit.b() != b.sheet()) return;
        var plan = Splice.read(request.program, a.sheet(), b.sheet()).orElse(null);
        if (plan == null) return;
        var result = plan.cut(a, b);
        if (!result.ready()) return;
        int outcome = issue(actor, TraceRollItem.print(result.roll()));
        if (outcome != OK) {
            feedback.set(0, outcome);
            return;
        }
        unit.press(server);
        actor.closeContainer();
        actor.inventoryMenu.broadcastChanges();
        actor.sendOverlayMessage(TapeSplicerBlock.word("issued", result.roll().changes()));
    }

    /// Give a single-sheet slot priority even with a full pack. Only the
    /// operator's normal inventory or offhand is eligible, never other menus,
    /// renamed paper, equipment, or the samples already mounted at the desk.
    private static int issue(ServerPlayer actor, ItemStack chart) {
        var inventory = actor.getInventory();
        int source = -1;
        for (int i = 0; i <= Inventory.INVENTORY_SIZE; i++) {
            int slot = i == Inventory.INVENTORY_SIZE ? Inventory.SLOT_OFFHAND : i;
            var stack = inventory.getItem(slot);
            if (stack.isEmpty() || !PaperCopy.plain(stack)) continue;
            if (stack.getCount() == 1 && !actor.hasInfiniteMaterials()) {
                inventory.setItem(slot, chart);
                inventory.setChanged();
                return OK;
            }
            if (source < 0) source = slot;
        }
        if (source < 0 && !actor.hasInfiniteMaterials()) return PAPER;
        if (inventory.getFreeSlot() == -1 || !actor.addItem(chart)) return SPACE;
        if (!actor.hasInfiniteMaterials()) inventory.getItem(source).shrink(1);
        inventory.setChanged();
        return OK;
    }
}
