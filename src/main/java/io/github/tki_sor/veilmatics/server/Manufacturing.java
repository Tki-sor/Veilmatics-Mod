package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.research.TechTree;
import io.github.tki_sor.veilmatics.research.Technology;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.inventory.CrafterMenu;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import org.jspecify.annotations.Nullable;

/// Check a new manufacturing request, not inventory ownership, JEI discovery,
/// machine ticks or restored jobs. A drawing teaches a layout, not a technology.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class Manufacturing {
    private Manufacturing() {}

    public static @Nullable Technology missing(ServerLevel level, Item product) {
        var tech = TechTree.forItem(product);
        return tech != null && !ResearchLedger.has(level, tech.id()) ? tech : null;
    }

    public static Component requires(Technology tech) {
        return Component.translatable("message.veilmatics.research.required", tech.title());
    }

    /// Somebody else can finish the technology while a workbench is open.
    /// Re-evaluate its real grid without taking, returning or restacking parts.
    @SubscribeEvent
    public static void completed(ResearchUnlockedEvent event) {
        for (var player : event.level().getServer().getPlayerList().getPlayers()) {
            if (player.hasDisconnected() || player.isSpectator()) continue;
            switch (player.containerMenu) {
                case CraftingMenu table -> table.slotsChanged(player.getInventory());
                case InventoryMenu backpack -> backpack.slotsChanged(backpack.getCraftSlots());
                case CrafterMenu crafter -> crafter.slotChanged(crafter, 0, crafter.getContainer().getItem(0));
                default -> {}
            }
        }
    }
}
