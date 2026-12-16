package io.github.tki_sor.veilmatics.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.tki_sor.veilmatics.client.FrontierTitle;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.SpriteIconButton;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.DevUtil;
import net.neoforged.neoforge.client.ClientHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TitleScreen.class)
abstract class TitleMixin extends Screen {
    protected TitleMixin(Component title) { super(title); }

    // Only inspect buttons added by vanilla's title builders, before focus and Init.Post.
    // removeWidget also clears the narration list. The caller still assigns the active flag.
    @ModifyExpressionValue(method = {"createNormalMenuOptions", "init"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/TitleScreen;addRenderableWidget(Lnet/minecraft/client/gui/components/events/GuiEventListener;)Lnet/minecraft/client/gui/components/events/GuiEventListener;"))
    private GuiEventListener veilmatics$trim(GuiEventListener added) {
        if (minecraft.isDemo() || !(added instanceof Button button)) return added;
        String key = button.getMessage().getContents() instanceof TranslatableContents text ? text.getKey() : "";
        boolean language = button.getClass() == SpriteIconButton.class && key.equals("options.language");
        boolean testWorld = DevUtil.IS_RUNNING_IN_IDE && button.getWidth() == 20
                && button.getX() == width / 2 + 102 && button.getMessage().equals(Component.literal("TW"));
        if (language || button.getClass() == Button.Plain.class && (key.equals("menu.online") || testWorld)) {
            removeWidget(button);
        }
        return added;
    }

    /// Screen.init recreates the buttons on resize and when a child closes.
    /// Native initial focus runs before our row order exists. Restore only a
    /// live keyboard destination, by translation key rather than pixel or text.
    @Override
    protected void rebuildWidgets() {
        String previous = !minecraft.isDemo() && minecraft.getLastInputType().isKeyboard()
                && getFocused() instanceof Button old
                && old.getMessage().getContents() instanceof TranslatableContents text ? text.getKey() : null;
        super.rebuildWidgets();
        if (previous == null || !minecraft.getLastInputType().isKeyboard()) return;
        for (var child : children()) {
            if (child instanceof Button button && button.isActive() && button.isVisible()
                    && button.getMessage().getContents() instanceof TranslatableContents text
                    && previous.equals(text.getKey())) {
                setFocused(button);
                break;
            }
        }
    }

    // The separate notification screen has its own tick and mouse dispatch in TitleScreen.
    @ModifyReturnValue(method = "realmsNotificationsEnabled", at = @At("RETURN"))
    private boolean veilmatics$notifications(boolean enabled) {
        return enabled && minecraft.isDemo();
    }

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void veilmatics$cover(GuiGraphicsExtractor g, CallbackInfo ci) {
        if (minecraft.isDemo()) return;
        TitleScreen title = (TitleScreen) (Object) this;
        FrontierTitle menu = FrontierTitle.layout(title);
        menu.draw(g, width, height);
        super.extractRenderState(g);
        ClientHooks.renderMainMenu(title, g, font, width, height, 255);
        ci.cancel();
    }
}
