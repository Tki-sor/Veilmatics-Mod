package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.simulation.FlowChart;
import io.github.tki_sor.veilmatics.simulation.HydraulicReed;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.item.component.ItemLore;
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

/// A direction-resolved, immutable copy travels once on opening. Moving a
/// paper guide cannot command the plotter or read the line again.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class FlowChartMenu extends AbstractContainerMenu {
    public static final MenuType<FlowChartMenu> TYPE =
            IMenuTypeExtension.create((id, inventory, buffer) -> new FlowChartMenu(id, FlowChartItem.STREAM.decode(buffer)));
    private final FlowChart sheet;

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(Registries.MENU, Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "flow_chart"), () -> TYPE);
    }

    static boolean open(ServerPlayer viewer, FlowChart sheet) {
        if (!sheet.valid() || !viewer.isAlive()) return false;
        return viewer.openMenu(new SimpleMenuProvider((id, inv, player) -> new FlowChartMenu(id, sheet),
                Component.translatable("item.veilmatics.flow_chart")) {
            @Override public void writeClientSideData(ServerPlayer player, AbstractContainerMenu menu,
                                                      RegistryFriendlyByteBuf buffer) {
                FlowChartItem.STREAM.encode(buffer, sheet);
            }
        }).isPresent();
    }

    private FlowChartMenu(int id, FlowChart sheet) {
        super(TYPE, id);
        this.sheet = sheet;
        addDataSlot(receipt);
    }

    public FlowChart sheet() { return sheet; }

    public static final int PRINTED = 1, PAPER = 2, FULL = 3;
    private final DataSlot receipt = DataSlot.standalone();

    public int receipt() { return receipt.get(); }

    public static Component range(HydraulicReed cut) {
        return cut.gear() == 0 ? Component.translatable("hydrogram.veilmatics.contact")
                : Component.translatable("hydrogram.veilmatics.grade", cut.sensitivity());
    }

    /// One paid impression per opening. The server retains the immutable
    /// original even when the recorder starts a fresh page while we read.
    @Override public boolean clickMenuButton(Player viewer, int request) {
        if (!(viewer instanceof ServerPlayer actor) || viewer.containerMenu != this
                || !stillValid(viewer) || viewer.isSpectator() || receipt() == PRINTED) return false;
        var cut = HydraulicReed.unpack(request);
        if (!cut.fits(sheet)) return false;
        if (PaperCopy.sheet(actor.getInventory()) < 0) {
            receipt.set(PAPER);
            return true;
        }

        var strip = cut.punch(sheet);
        if (strip.blank()) return false;
        var copy = TraceRollItem.print(strip);
        var face = Component.translatable("factory.veilmatics.side." + Direction.values()[cut.port()].getSerializedName());
        var fluid = Component.translatable(sheet.hot() ? "block.minecraft.lava" : "block.minecraft.water");
        copy.set(DataComponents.LORE, new ItemLore(List.of(
                Component.translatable("hydrogram.veilmatics.tag", fluid, face, range(cut)),
                Component.translatable("hydrogram.veilmatics.blue"),
                Component.translatable("hydrogram.veilmatics.violet"))));
        receipt.set(PaperCopy.issue(actor, copy) ? PRINTED : FULL);
        return true;
    }

    @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }
    @Override public boolean stillValid(Player viewer) { return viewer.isAlive(); }
}
