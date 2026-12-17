package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import java.lang.ref.WeakReference;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import snownee.jade.api.ITooltip;
import snownee.jade.api.JadeIds;
import snownee.jade.api.theme.IThemeHelper;
import snownee.jade.api.theme.TextSetting;
import snownee.jade.api.theme.Theme;
import snownee.jade.api.ui.BoxElement;
import snownee.jade.api.ui.BoxStyle;
import snownee.jade.api.ui.ColorPalette;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IWailaClientRegistration;

/// These callbacks and their cached rendering objects belong to the client.
/// Keep the annotated plugin itself safe for discovery on a dedicated server.
final class WorkshopJadeOverlay {
    private static final Identifier SIGNAL = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "indication");
    private static final Identifier READOUT = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "readout");
    private static final ColorPalette COLORS = new ColorPalette(0xFFE1EDE9, 0xFFB6CACE, 0xFFE1EDE9,
            0xFF86DDD1, 0xFFF3BC79, 0xFFFF997D, 0xFFFF997D);
    private static final Identifier STANDARD = Identifier.fromNamespaceAndPath("jade", "dark");

    private final FactoryInspection inspection = new FactoryInspection();
    private @Nullable Theme base;
    private @Nullable Theme framed;
    private @Nullable WeakReference<BoxElement> reported;

    /// Only skin the default panel, and only in Jade's temporary collection
    /// context. A user-selected high-contrast or pack theme remains untouched.
    private Theme panel(Theme theme) {
        if (base == theme && framed != null) return framed;
        var frame = BoxStyle.tooltip(WorkshopFinish.tooltip(null), new int[] {3, 4, 3, 4});
        var type = new TextSetting(COLORS, false, theme.text.modNameStyle(), theme.text.itemAmountColor());
        var plate = new Theme(theme.styleName, frame, theme.nestedBoxStyle, theme.viewGroupStyle, type,
                theme.changeOpacity, false, Optional.empty(), 0, theme.sneakyDetails, theme.progressColors,
                theme.spriteMapping);
        plate.id = theme.id;
        base = theme;
        return framed = plate;
    }

    private static boolean own(BlockAccessor b) {
        return BuiltInRegistries.BLOCK.getKey(b.getBlock()).getNamespace().equals(Veilmatics.MOD_ID);
    }

    private static boolean floor(BlockAccessor b) {
        var block = b.getBlock();
        return block == ContentRegistry.MILL_FLOOR.get() || block == ContentRegistry.BAY_PANEL.get()
                || block == ContentRegistry.SERVICE_DECK.get();
    }

    /// A raised camera can see past a crate that stops the player's hand.
    /// Jade may then fall back to a different block along the player's own
    /// line of sight. Never retarget it or request data through the obstacle.
    private static boolean competing(BlockAccessor block) {
        if (ModulePlanner.active() && floor(block)) return true;
        if (!WorkshopDock.visible()) return false;
        var at = block.getPosition();
        var loom = LoomDraft.sketch();
        if (CameraController.planning() && WorkshopPlan.loom() && loom != null && floor(block)
                && !at.equals(loom.path().getLast())) return true;
        if (SolarSetout.readingOtherTile(at)) return true;
        var target = WorkshopPicking.target();
        if (at.equals(target)) return false;
        if (WorkshopPlan.fittingHost()) return true;
        if (target == null || WorkshopPicking.reachable() || CameraController.planning()
                || !CameraController.worldPointer()) return false;
        var hand = Minecraft.getInstance().gameMode;
        return hand != null && !hand.isDestroying();
    }

    /// Only wrap the lines we own; in particular, never turn a Jade harvest
    /// icon or another provider's annotated line into flat text.
    private static int line(ITooltip tip, int at, Component value, int color, Identifier id) {
        var client = Minecraft.getInstance();
        int width = Math.clamp(client.getWindow().getGuiScaledWidth() / 2 - 30, 128, 216);
        for (var part : WorkshopNotes.lines(client.font, value, color, width)) tip.add(at++, part, id);
        return at;
    }

    private static final Direction[] FACES = Direction.values();

    private static Component face(int bit) {
        return Component.translatable("machine_ports.veilmatics.world." + FACES[Integer.numberOfTrailingZeros(bit)].getName());
    }

    /// Use the fitting the player can actually service. The receipt sent
    /// to clients has direction and an intensity tier, not a numeric rate.
    private boolean fitting(BoxElement box, BlockAccessor block, ITooltip tip) {
        var mc = Minecraft.getInstance();
        var focus = LoomDraft.focus();
        if (focus == null || LoomDraft.sketch() != null || !LoomDraft.enabled(mc)
                || !block.getPosition().equals(focus.pos())) return false;
        var name = focus.part().kind().item().getDefaultInstance().getHoverName();
        tip.replace(JadeIds.CORE_OBJECT_NAME, name);
        var pulse = LoomGhost.transfer(mc,focus);
        // Do not infer a path between branches after multiple coalesced flows.
        if (pulse != null && pulse.in() != pulse.out()
                && Integer.bitCount(pulse.in()) == 1 && Integer.bitCount(pulse.out()) == 1) {
            var way = face(pulse.in()).copy().append(" → ").append(face(pulse.out()));
            line(tip, Math.min(1,tip.size()), way, IThemeHelper.get().theme().text.colors().success(), SIGNAL);
        }
        reported = new WeakReference<>(box);
        return true;
    }

    private void label(BoxElement box, BlockAccessor block) {
        ITooltip tip = box.getTooltip();
        // Don't rebuild a tooltip from text. In particular Jade's real tool
        // requirement, breaking progress and other providers survive this.
        tip.remove(JadeIds.CORE_MOD_NAME);
        if (!(block.getLevel() instanceof ClientLevel level)) return;
        if (fitting(box,block,tip)) return;
        boolean details = block.showDetails();
        boolean waterShown = details && !tip.get(JadeIds.UNIVERSAL_FLUID_STORAGE).isEmpty();
        var row = inspection.read(level, block.getPosition(), block.getBlockState(), details, waterShown);
        if (row == null) return;
        if (!details) {
            tip.remove(JadeIds.UNIVERSAL_ENERGY_STORAGE);
            tip.remove(JadeIds.UNIVERSAL_FLUID_STORAGE);
            tip.remove(JadeIds.UNIVERSAL_ITEM_STORAGE);
        }
        // Jade has resolved the actual theme for this block by now. In
        // particular a pale accessibility panel must not get pale cyan ink.
        ColorPalette colors = IThemeHelper.get().theme().text.colors();
        int ink = switch (row.mode()) {
            case ProcessBuffer.RUNNING -> colors.success();
            case ProcessBuffer.IDLE, ProcessBuffer.PAUSED -> colors.info();
            default -> colors == COLORS ? 0xFFAF7D : colors.warning();
        };
        int at = line(tip, Math.min(1, tip.size()), row.head(), ink, SIGNAL);
        // A precise storage component takes precedence over its corresponding
        // gauge only. A tank never replaces e.g. a machine's actual delivery.
        if (row.readout() != null) {
            boolean covered = switch (row.detail()) {
                case NOTE -> false;
                case FLUID -> waterShown;
                case ENERGY -> !tip.get(JadeIds.UNIVERSAL_ENERGY_STORAGE).isEmpty();
                case CARGO -> !tip.get(JadeIds.UNIVERSAL_ITEM_STORAGE).isEmpty();
            };
            if (!covered) line(tip, at, row.readout(), colors.info(), READOUT);
        }
        reported = new WeakReference<>(box);
    }

    void register(IWailaClientRegistration registry) {
        FactoryLabels.identificationAvailable();
        registry.addBeforeTooltipCollectCallback((choice, accessor) -> {
            var theme = choice.getValue();
            if (accessor instanceof BlockAccessor && theme != null && STANDARD.equals(theme.id)
                    && !theme.lightColorScheme && STANDARD.equals(theme.tooltipStyle.sprite))
                choice.setValue(panel(theme));
            return true;
        });
        registry.addTooltipCollectedCallback((box, accessor) -> {
            reported = null;
            if (accessor instanceof BlockAccessor block && own(block)) label(box, block);
        });
        registry.addBeforeRenderCallback((box, animation, graphics, accessor) ->
                accessor instanceof BlockAccessor block && own(block) && competing(block));
        registry.addAfterRenderCallback((box, animation, graphics, accessor) -> {
            if (animation.showHideAlpha <= 0 || animation.alpha <= 0) return;
            var current = animation.rect;
            var expected = animation.expectedRect;
            var bounds = FactorySpace.swept(graphics.guiWidth(), graphics.guiHeight(),
                    current.getX(), current.getY(), current.getRight(), current.getBottom(),
                    expected.getX(), expected.getY(), expected.getRight(), expected.getBottom());
            if (bounds == null) return;
            // During fade-out the old tooltip is still an obstacle, not a label
            // for a new target. Keep the full machine name until it is legible.
            var pos = accessor instanceof BlockAccessor block && animation.showHideAlpha >= .85F
                    ? block.getPosition() : null;
            FactoryLabels.identification(bounds, pos, reported != null && reported.refersTo(box));
        });
    }
}
