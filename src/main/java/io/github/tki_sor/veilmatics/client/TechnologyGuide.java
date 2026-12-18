package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.research.TechTree;
import io.github.tki_sor.veilmatics.research.Technology;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import org.jspecify.annotations.Nullable;

/// The technology screen remains usable without a recipe viewer installed.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class TechnologyGuide {
    public interface Handbook {
        boolean crafting(ItemStack stack);
        boolean forItem(ItemStack stack, String project, boolean unlock);
        @Nullable Component example(Item item);
        boolean demonstrate(Item item);
        @Nullable Item pointingAt(Screen screen);
        boolean contains(String techId);
        boolean open(String techId);
    }

    private static @Nullable Handbook handbook;

    private TechnologyGuide() {}

    public static void bind(@Nullable Handbook next) {
        handbook = next;
    }

    public static boolean available() { return handbook != null; }

    public static boolean crafting(ItemStack stack) {
        return handbook != null && !stack.isEmpty() && handbook.crafting(stack);
    }

    /// Opening one sample or unlock is different from opening the whole
    /// industrial chapter. Keep recipe-viewer types behind the optional bridge.
    public static boolean forItem(ItemStack stack, String project, boolean unlock) {
        return handbook != null && !stack.isEmpty() && handbook.forItem(stack, project, unlock);
    }

    public static @Nullable Component example(ItemStack stack) {
        return handbook == null || stack.isEmpty() ? null : handbook.example(stack.getItem());
    }

    public static boolean demonstrate(ItemStack stack) {
        return handbook != null && !stack.isEmpty() && handbook.demonstrate(stack.getItem());
    }

    public static boolean canOpen(String techId) {
        return handbook != null && handbook.contains(techId);
    }

    public static boolean open(String techId) {
        return handbook != null && handbook.open(techId);
    }

    /// Native crafting recipes have no machine header. Keep the same research
    /// binding available on their ingredients, after JEI handles its own input.
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void key(ScreenEvent.KeyPressed.Post event) {
        if (handbook != null && Fieldbook.technologyKey(event.getKeyEvent()) && follow(event.getScreen()))
            event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void click(ScreenEvent.MouseButtonPressed.Post event) {
        if (handbook != null && !event.getClickResult()
                && Fieldbook.technologyBinding().matchesMouse(event.getMouseButtonEvent()) && follow(event.getScreen()))
            event.setResult(ScreenEvent.MouseButtonPressed.Post.Result.FORCE_HANDLED);
    }

    private static boolean follow(Screen screen) {
        Minecraft mc = Minecraft.getInstance();
        if (handbook == null || mc.level == null || mc.gui.screen() != screen) return false;
        Item item = handbook.pointingAt(screen);
        Technology topic = item == null ? null : TechTree.guideFor(item);
        if (topic == null) return false;
        TechnologyScreen.open(screen, topic.id());
        return true;
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void hint(ItemTooltipEvent event) {
        if (handbook == null || !(event.getEntity() instanceof LocalPlayer) || event.getDisplay().hideTooltip()) return;
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isSameThread() || mc.level == null || mc.gui.screen() == null) return;
        var binding = Fieldbook.technologyBinding();
        if (binding.isUnbound()) return;
        Item item = event.getItemStack().getItem();
        Technology topic = TechTree.guideFor(item);
        if (topic == null || handbook.pointingAt(mc.gui.screen()) != item) return;
        var view = ResearchClient.view();
        int color = view.known(topic.id()) ? 0x82D8CF : topic.id().equals(view.project()) ? 0xFFC47C : 0xA6C5D1;
        event.getToolTip().add(Component.translatable("jei.veilmatics.analysis.key",
                binding.getTranslatedKeyMessage(), topic.title()).withColor(color));
    }
}
