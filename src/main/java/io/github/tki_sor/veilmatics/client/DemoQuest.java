package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.DemoWorkshop;
import io.github.tki_sor.veilmatics.server.DemoSession;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.simulation.press.PressRule;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

@EventBusSubscriber(modid = "veilmatics", value = Dist.CLIENT)
public final class DemoQuest {
    private static final String COUNT = "veilmatics.demo.plates", WON = "veilmatics.demo.won";
    private static final KeyMapping GUIDE = new KeyMapping("key.veilmatics.guide", KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYBOARD, InputConstants.KEY_J, ClientEntry.TOGGLE.getCategory());
    private static final int MINT = 0xff70f6cd, COPPER = 0xffffbb77;
    private static boolean collapsed, initialized, celebrated;
    private static volatile boolean attacking;
    private static WorkshopDock.Button panel;

    static int left(int width) {
        return panel != null && visible() ? panel.x() : Fieldbook.left(width);
    }

    static int height(int width) {
        return panel != null && visible() ? panel.h() : Fieldbook.cardHeight(width);
    }

    static boolean contains(double x, double y) {
        return (panel != null && visible() && panel.hit(x,y)) || Fieldbook.contains(x,y);
    }

    private static boolean loaded(Level level, BlockPos pos) {
        return level.getChunkSource().hasChunk(SectionPos.blockToSectionCoord(pos.getX()),
                SectionPos.blockToSectionCoord(pos.getZ()));
    }
    // Only immutable values travel from the integrated server to the renderer.
    private record Progress(int plates, boolean won) {}
    private static volatile Progress snapshot = new Progress(0, false);

    private DemoQuest() {}

    @SubscribeEvent
    public static void stopped(net.neoforged.neoforge.event.server.ServerStoppedEvent event) {
        // A final integrated-server tick can publish after the client has logged out.
        snapshot = new Progress(0, false);
    }

    private static boolean owner(ServerPlayer player) {
        var server = player.level().getServer();
        return DemoSession.active(server) && server.isSingleplayerOwner(player.nameAndId())
                && player.level() == server.overworld();
    }

    @SubscribeEvent
    public static void observe(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !owner(player)) return;
        var data = player.getPersistentData();
        int plates = data.getIntOr(COUNT, 0);
        var level = player.level();
        boolean connected = data.getBooleanOr("veilmatics.demo.linked", false);
        if (!connected && loaded(level, DemoWorkshop.GAP) && linked(level)) {
            connected = true;
            data.putBoolean("veilmatics.demo.linked", true);
        }
        if (connected && plates < 8 && loaded(level, DemoWorkshop.PRESS)) {
            var press = level.getBlockState(DemoWorkshop.PRESS);
            int phase = press.is(ContentRegistry.MECHANICAL_PRESS.get())
                    && press.getValue(MechanicalPressBlock.FACING) == Direction.NORTH
                    ? press.getValue(MechanicalPressBlock.PROGRESS) : -1;
            // PressRule releases a plate only on READY -> EMPTY. Remember READY across saves.
            String ready = "veilmatics.demo.ready";
            boolean waiting = data.getBooleanOr(ready, false);
            if (waiting && phase == PressRule.EMPTY) data.putInt(COUNT, ++plates);
            if (waiting != (phase == PressRule.READY)) data.putBoolean(ready, !waiting);
        }
        boolean won = data.getBooleanOr(WON, false);
        if (snapshot.plates != plates || snapshot.won != won) snapshot = new Progress(plates, won);
    }

    @SubscribeEvent
    public static void hit(LivingDamageEvent.Post event) {
        if (attacking && event.getHealthDamage() > 0 && event.getSource().getDirectEntity() instanceof ServerPlayer player
                && owner(player) && event.getEntity().entityTags().contains(DemoWorkshop.TARGET_TAG)
                && player.getPersistentData().getIntOr(COUNT, 0) >= 8) {
            player.getPersistentData().putBoolean(WON, true);
        }
    }

    @SubscribeEvent
    public static void register(RegisterKeyMappingsEvent event) {
        event.register(GUIDE);
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        collapsed = attacking = false;
        panel = null;
        initialized = celebrated = false;
        snapshot = new Progress(0, false);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!initialized && DemoLaunch.active() && Minecraft.getInstance().player != null) {
            initialized = true;
            WorkshopMode.startBuilding();
        }
        if (DemoLaunch.active() && snapshot.won && !celebrated) {
            celebrated = true;
            collapsed = false;
        }
        attacking = DemoLaunch.active() && CameraController.controlsActive() && WorkshopMode.combat();
        while (GUIDE.consumeClick()) if (DemoLaunch.active()) collapsed = !collapsed;
    }

    private static boolean visible() {
        var mc = Minecraft.getInstance();
        return DemoLaunch.active() && WorkshopDock.visible() && mc.level.dimension() == Level.OVERWORLD;
    }

    private static boolean linked(Level level) {
        var belt = level.getBlockState(DemoWorkshop.GAP);
        return belt.is(ContentRegistry.BELT.get()) && belt.getValue(TransportBlock.FACING) == Direction.NORTH
                && belt.getValue(TransportBlock.SLOPE) == TransportBlock.Slope.FLAT;
    }

    @SubscribeEvent
    public static void marker(RenderFrameEvent.Pre event) {
        var mc = Minecraft.getInstance();
        if (collapsed || !visible() || !mc.gameRenderer.gameRenderState().shouldRenderLevel
                || mc.isPaused() || snapshot.plates >= 8 || !loaded(mc.level, DemoWorkshop.GAP)
                || linked(mc.level)) return;
        var pos = DemoWorkshop.GAP;
        boolean clear = mc.level.isEmptyBlock(pos);
        int color = clear ? MINT : COPPER;
        Gizmos.cuboid(new AABB(.01,.015,.01,.99,clear ? .13 : 1.01,.99).move(pos),
                GizmoStyle.strokeAndFill(color, 2.6f, 0x3074ffcf));
        Vec3 tip = Vec3.atBottomCenterOf(pos).add(0, clear ? .17 : 1.04, -.34);
        Gizmos.arrow(tip.add(0,0,.68), tip, color, 3);
    }

    private static Component msg(String id, Object... args) {
        return Component.translatable("demo.veilmatics." + id, args);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void draw(RenderHudEvent.Post event) {
        if (!visible()) return;
        var mc = Minecraft.getInstance();
        var g = event.getGuiGraphics();
        var font = mc.font;
        var p = snapshot;
        int step = p.won ? 4 : p.plates >= 8 ? 3 : linked(mc.level) ? 2 : 1;
        var mode = ClientEntry.MODE.getTranslatedKeyMessage();
        var attack = mc.options.keyAttack.isDefault() ? msg("left") : mc.options.keyAttack.getTranslatedKeyMessage();
        var use = mc.options.keyUse.isDefault() ? msg("right") : mc.options.keyUse.getTranslatedKeyMessage();
        Component hint = switch (step) {
            case 1 -> WorkshopMode.combat() ? msg("build", mode)
                    : !mc.level.isEmptyBlock(DemoWorkshop.GAP) ? msg("repair", attack)
                    : !mc.player.getMainHandItem().is(ContentRegistry.BELT_ITEM.get()) ? msg("equip")
                    : msg("place", use);
            case 2 -> msg("watch");
            case 3 -> WorkshopMode.combat() ? msg("strike", attack) : msg("attack", mode, attack);
            default -> msg("free", mode);
        };
        Component title = msg("step" + step);
        String toggle = "[" + font.plainSubstrByWidth(GUIDE.getTranslatedKeyMessage().getString(), 62) + "] " + (collapsed ? "+" : "−");
        int w = collapsed ? Math.max(54, font.width(toggle) + 30) : Math.max(146, Math.max(font.width(hint) + 14,
                font.width(title) + font.width(toggle) + 48));
        w = Math.min(w, g.guiWidth() - 140);
        int x = g.guiWidth() - w - 5, y = FactoryLabels.header(g.guiWidth()).guideY(x), right = x + w;
        int bottom = y + (collapsed ? 16 : 47);
        panel = new WorkshopDock.Button(WorkshopDock.Tool.PANEL,x,y,w,bottom-y,-1);
        g.nextStratum();
        g.fill(x,y,right,bottom,0xdc0d2034);
        g.fill(x,y,x+2,bottom,p.won ? MINT : COPPER);
        g.text(font,p.won ? "OK" : "0" + step,x+6,y+4,p.won ? MINT : COPPER,false);
        g.text(font,toggle,right-5-font.width(toggle),y+4,0xffa1bdcb,false);
        if (collapsed) return;
        g.text(font,font.substrByWidth(title, Math.max(0,w-font.width(toggle)-32)).getString(256),x+24,y+4,MINT,false);
        g.text(font,font.substrByWidth(hint, w-14).getString(256),x+7,y+18,0xffedf7ff,false);
        String count = step == 2 ? p.plates + " / 8" : Math.min(3,step-1) + " / 3";
        int n = step == 2 ? 8 : 3, filled = step == 2 ? p.plates : step-1;
        for (int i=0; i<n; i++) {
            g.fill(x+7+i*(w-48)/n,y+35,x+5+(i+1)*(w-48)/n,y+39,i<filled ? MINT : 0xff355367);
        }
        g.text(font,count,right-6-font.width(count),y+33,COPPER,false);
    }
}
