package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.simulation.TraceRoll;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Offline playback of a single immutable tear-off. Panning and both cursors
/// are local: no buttons, no live network, no world access after opening.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class TraceMenu extends AbstractContainerMenu {
    public static final MenuType<TraceMenu> TYPE =
            IMenuTypeExtension.create((id, inventory, buffer) -> new TraceMenu(id, TraceRollItem.STREAM.decode(buffer)));
    private final TraceRoll sheet;

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(Registries.MENU, Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "trace_roll"), () -> TYPE);
    }

    static boolean open(ServerPlayer viewer, TraceRoll sheet) {
        if (sheet.blank() || !viewer.isAlive()) return false;
        return viewer.openMenu(new SimpleMenuProvider((id, inv, player) -> new TraceMenu(id, sheet),
                Component.translatable("item.veilmatics.trace_roll")) {
            @Override public void writeClientSideData(ServerPlayer player, AbstractContainerMenu menu,
                                                      RegistryFriendlyByteBuf buffer) {
                TraceRollItem.STREAM.encode(buffer, sheet);
            }
        }).isPresent();
    }

    private TraceMenu(int id, TraceRoll sheet) {
        super(TYPE, id);
        this.sheet = sheet;
    }

    public TraceRoll sheet() { return sheet; }

    @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }
    @Override public boolean stillValid(Player viewer) { return viewer.isAlive(); }
}
