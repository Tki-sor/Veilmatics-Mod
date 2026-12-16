package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.simulation.FloatContact;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/// One release submits both dogs and the held revision. A level change while
/// dragging is fine; another operator moving either dog invalidates the gesture.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class FloatSwitchMenu extends AbstractContainerMenu {
    public static final Identifier ID = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "float_switch");
    public static final MenuType<FloatSwitchMenu> TYPE = IMenuTypeExtension.create(
            (id, inventory, buffer) -> new FloatSwitchMenu(id, null, null));

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(Registries.MENU, ID, () -> TYPE);
    }

    private static final int CAP = 0, AMOUNT = 1, FLAGS = 2, STOPS = 3, STAMP = 4;
    private final SimpleContainerData fields = new SimpleContainerData(5);
    private final @Nullable ServerPlayer owner;
    private final @Nullable FloatSwitch contact;

    FloatSwitchMenu(int id, @Nullable ServerPlayer owner, @Nullable FloatSwitch contact) {
        super(TYPE, id);
        this.owner = owner;
        this.contact = contact;
        collect();
        addDataSlots(fields);
    }

    static boolean open(ServerPlayer player, FloatSwitch contact) {
        if (!player.isWithinBlockInteractionRange(contact.getBlockPos(), 0)) return false;
        return player.openMenu(new SimpleMenuProvider((id, inv, who) -> new FloatSwitchMenu(id, player, contact),
                contact.getBlockState().getBlock().getName())).isPresent();
    }

    @Override public ItemStack quickMoveStack(Player viewer, int index) { return ItemStack.EMPTY; }

    @Override public boolean stillValid(Player viewer) {
        if (owner == null) return true;
        if (viewer != owner || contact == null || viewer.level() != contact.getLevel() || contact.isRemoved())
            return false;
        var pos = contact.getBlockPos();
        return viewer.isAlive() && viewer.isWithinBlockInteractionRange(pos, 0)
                && TransportBlockEntity.present(owner.level(), pos) == contact;
    }

    private void collect() {
        if (contact == null || owner == null || !stillValid(owner)) return;
        fields.set(CAP, contact.capacity());
        fields.set(AMOUNT, contact.amount());
        fields.set(FLAGS, (contact.twin() ? 1 : 0) | (contact.powered() ? 2 : 0)
                | (MachinePorts.permitted(owner, owner.level(), contact.getBlockPos()) ? 4 : 0));
        fields.set(STOPS, contact.setting().code());
        fields.set(STAMP, contact.revision());
    }

    @Override public void broadcastChanges() {
        collect();
        super.broadcastChanges();
    }

    @Override public boolean clickMenuButton(Player viewer, int request) {
        if (owner == null || contact == null || request < 0 || !stillValid(viewer) || viewer.containerMenu != this
                || !MachinePorts.permitted(owner, owner.level(), contact.getBlockPos())) return false;
        int code = request & 1023;
        boolean ok = FloatContact.valid(code) && request >>> 10 == fields.get(STAMP)
                && fields.get(STAMP) == contact.revision() && fields.get(STOPS) == contact.setting().code()
                && contact.set(owner.level(), FloatContact.decode(code));
        broadcastChanges();
        return ok;
    }

    public FloatContact setting() { return FloatContact.decode(fields.get(STOPS)); }
    public int request(FloatContact next) { return fields.get(STAMP) << 10 | next.code(); }
    public int capacity() { return fields.get(CAP); }
    public int amount() { return fields.get(AMOUNT); }
    public boolean twin() { return (fields.get(FLAGS) & 1) != 0; }
    public boolean powered() { return (fields.get(FLAGS) & 2) != 0; }
    public boolean editable() { return (fields.get(FLAGS) & 4) != 0; }
}
