package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.GeologicSamplerItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.jspecify.annotations.Nullable;

/// 同一取样器的翻页回执与物品同步都到达后，借用手册卡片的末行指路。
@EventBusSubscriber(modid = "veilmatics", value = Dist.CLIENT)
public final class SurveyTrailHint {
    private static final String MINE = "status.veilmatics.powered_mine.";
    private static final String SAMPLE = "message.veilmatics.geologic_sampler.";
    private static @Nullable SurveyTrailHint active;
    private final GeologicSamplerItem.Trail page;
    private final LocalPlayer owner;
    private final Level level;
    private final int slot;
    private final int started;
    private boolean received;
    private @Nullable CustomData checked;
    private @Nullable ItemStack held;
    private @Nullable BlockPos lastPosition;
    private @Nullable Component line;

    private SurveyTrailHint(Minecraft mc, GeologicSamplerItem.Trail page) {
        this.page = page;
        owner = mc.player;
        level = mc.level;
        slot = owner.getInventory().getSelectedSlot();
        started = mc.gui.hud.getGuiTicks();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void turn(PlayerInteractEvent.RightClickItem event) {
        if (!event.getLevel().isClientSide() || event.getHand() != InteractionHand.MAIN_HAND
                || !event.getItemStack().is(ContentRegistry.GEOLOGIC_SAMPLER.get())) return;
        var mc = Minecraft.getInstance();
        if (event.getEntity() != mc.player || event.getLevel() != mc.level) return;
        boolean turning = mc.player.isSecondaryUseActive();
        if (turning) active = null;
        if (!Fieldbook.active(mc) || !CameraController.inGame() || mc.player.isSpectator()
                || WorkshopMode.combat() || CameraController.planning()
                || mc.hitResult == null || mc.hitResult.getType() != HitResult.Type.MISS) return;
        if (!turning) {
            if (active == null || !active.inHand(mc) || CameraController.active()) return;
            var ore = mc.player.getOffhandItem();
            if (ore.getComponentsPatch().isEmpty() && (ore.is(Items.RAW_IRON) || ore.is(Items.RAW_COPPER))) active = null;
            return;
        }
        if (CameraController.active() && (!CameraController.worldPointer() || !CameraController.projectionReady()
                || WorkshopPicking.target() != null)) return;
        var page = GeologicSamplerItem.preview(event.getItemStack(), mc.level, mc.player.blockPosition());
        if (page != null) active = new SurveyTrailHint(mc, page);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void reply(ClientChatReceivedEvent.System event) {
        if (active == null || !event.isOverlay()) return;
        var message = event.getMessage();
        if (!(message.getContents() instanceof TranslatableContents key) || key.getFallback() != null) return;
        if (!active.received && active.page.expected().equals(message)) {
            active.received = true;
            return;
        }
        /// 切井和同点复勘可能不改工具数据。这些回执只撤下旧目标，不指定新目标。
        int fields = switch (key.getKey()) {
            case MINE + "main_selected", MINE + "rear_old_spent", MINE + "rear_marked_spent",
                    MINE + "rear_spent", SAMPLE + "not_spent" -> 0;
            case MINE + "rear_selected" -> 1;
            case SAMPLE + "quiet" -> 2;
            case SAMPLE + "spent" -> 3;
            case SAMPLE + "survey" -> 4;
            default -> -1;
        };
        if (fields == key.getArgs().length && active.inHand(Minecraft.getInstance())) active = null;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (active != null && !active.update(Minecraft.getInstance())) active = null;
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        active = null;
    }

    private boolean inHand(Minecraft mc) {
        return mc.player == owner && mc.level == level && owner.getInventory().getSelectedSlot() == slot
                && owner.getMainHandItem().is(ContentRegistry.GEOLOGIC_SAMPLER.get())
                && (held == null || held == owner.getMainHandItem() && checked == held.get(DataComponents.CUSTOM_DATA));
    }

    private boolean update(Minecraft mc) {
        int age = mc.gui.hud.getGuiTicks() - started;
        if (age >= 1200 || !inHand(mc) || !Fieldbook.active(mc) || owner.isSpectator()
                || WorkshopMode.combat() || CameraController.planning()) return false;
        if (held == null) {
            if (age >= 10) return false;
            var tool = owner.getMainHandItem();
            var data = tool.get(DataComponents.CUSTOM_DATA);
            /// 原生翻页可能先发行动条，后一拍才同步主手记录。
            if (!received || checked == data) return true;
            checked = data;
            if (!page.matches(tool)) return true;
            held = tool;
        }
        var pos = owner.blockPosition();
        if (!pos.equals(lastPosition) || age % 20 == 0) {
            lastPosition = pos;
            line = page.guide(level, pos);
        }
        return line != null;
    }

    static boolean draw(Minecraft mc, GuiGraphicsExtractor g, int x, int y, int width, int color) {
        if (active == null || active.line == null || !active.inHand(mc) || width <= 0) return false;
        var text = active.line;
        float scale = Math.min(1f, (float) width / Math.max(1, mc.font.width(text)));
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        g.text(mc.font, text, 0, 0, color, false);
        g.pose().popMatrix();
        return true;
    }
}
