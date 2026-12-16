package io.github.tki_sor.veilmatics.client;

import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import org.jspecify.annotations.Nullable;

/// One set of assets for both the standard HUD and the clickable workshop dock.
/// The original renderers still own item stacks, key bindings, scale and hit tests.
@EventBusSubscriber(modid = "veilmatics", value = Dist.CLIENT)
public final class WorkshopFinish {
    static final Identifier RACK = plate("hotbar");
    static final Identifier COLLAR = plate("hotbar_selection");
    static final Identifier POCKET = plate("pocket");
    static final Identifier NUMBERS = plate("numbers");
    static final Identifier SELECTED_NUMBER = plate("selected_number");
    static final Identifier TOOL = plate("tool");
    static final Identifier TOOL_ACTIVE = plate("tool_active");
    public static final Identifier RECIPE = plate("recipe");

    private static final Identifier LEFT = plate("hotbar_offhand_left");
    private static final Identifier RIGHT = plate("hotbar_offhand_right");
    private static final Identifier JUMP_RAIL = plate("jump_rail");
    private static final Identifier JUMP_LOCK = plate("jump_lock");
    private static final Identifier JUMP_CHARGE = plate("jump_charge");
    private static final Identifier LOCATOR_RAIL = plate("locator_rail");
    private static final Identifier RECHARGING = plate("hotbar_attack_indicator_background");
    private static final Identifier RECHARGED = plate("hotbar_attack_indicator_progress");
    private static final Identifier TOOLTIP = Identifier.fromNamespaceAndPath("veilmatics", "workshop");

    private WorkshopFinish() {}

    private static Identifier plate(String name) {
        return Identifier.fromNamespaceAndPath("veilmatics", "workshop/" + name);
    }

    public static Identifier hotbar(Identifier original) {
        if (!original.getNamespace().equals("minecraft")) return original;
        return switch (original.getPath()) {
            case "hud/hotbar" -> RACK;
            case "hud/hotbar_selection" -> COLLAR;
            case "hud/hotbar_offhand_left" -> LEFT;
            case "hud/hotbar_offhand_right" -> RIGHT;
            case "hud/hotbar_attack_indicator_background" -> RECHARGING;
            case "hud/hotbar_attack_indicator_progress" -> RECHARGED;
            default -> original;
        };
    }

    /// Keep charge cutoffs and waypoint indicators in the native bar renderer.
    public static Identifier contextual(Identifier original) {
        if (!original.getNamespace().equals("minecraft")) return original;
        return switch (original.getPath()) {
            case "hud/jump_bar_background" -> JUMP_RAIL;
            case "hud/jump_bar_cooldown" -> JUMP_LOCK;
            case "hud/jump_bar_progress" -> JUMP_CHARGE;
            case "hud/locator_bar_background" -> LOCATOR_RAIL;
            default -> original;
        };
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void frame(RenderTooltipEvent.Texture event) {
        if (event.getTexture() == null) event.setTexture(TOOLTIP);
    }

    /// An explicit tooltip style from a component or another mod always takes precedence.
    public static Identifier tooltip(@Nullable Identifier style) {
        return style == null ? TOOLTIP : style;
    }
}
