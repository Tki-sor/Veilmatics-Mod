package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.Conduits;
import io.github.tki_sor.veilmatics.server.LoomOrder;
import io.github.tki_sor.veilmatics.server.LoomPart;
import io.github.tki_sor.veilmatics.server.LoomPart.Kind;
import io.github.tki_sor.veilmatics.server.ServiceDeckBlock;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import org.jspecify.annotations.Nullable;

/// The world pointer supplies the position. Ctrl-drag, pinning, changing floors,
/// corner order and undo stay in WorkshopPlan, so a bundled run behaves like
/// a familiar belt stroke rather than another full-screen builder.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class LoomDraft {
    private LoomDraft() {}

    private static boolean precise;
    private static int lock = -1, axis = -1;
    private static @Nullable Focus selectedPart;
    private static @Nullable LoomSketch draft;
    private static @Nullable LoomSketch shown;
    private static @Nullable Focus focus;
    private static int next, pending, submittedAt, paid;
    private static boolean batch;
    private static boolean used;

    record Focus(BlockPos pos, LoomPart part, List<LoomPart> rack) {}

    static Component word(String suffix, Object... args) {
        return Component.translatable("loom.veilmatics." + suffix, args);
    }

    @SubscribeEvent static void register(RegisterClientPayloadHandlersEvent event) {
        event.register(LoomOrder.Reply.TYPE, (reply, ctx) -> {
            if (pending == 0 || pending != reply.serial()) return;
            pending = 0;
            var mc = Minecraft.getInstance();
            if (reply.success()) {
                if (batch) WorkshopPlan.completed(paid);
                draft = shown = null;
                selectedPart = null;
            } else if (mc.player != null) mc.player.sendOverlayMessage(word("changed"));
            batch = false;
        });
    }

    static void reset() {
        cancel();
        precise = used = false;
        axis = lock = -1;
        pending = 0;
        selectedPart = null;
        focus = null;
        LoomGhost.reset();
    }

    static void cancel() {
        batch = false;
        draft = shown = null;
    }

    static boolean submitted() { return pending != 0 && batch; }
    static boolean held(ItemStack stack) { return LoomSketch.kind(stack) != null; }
    static boolean precise() { return precise; }
    static boolean locked() { return lock >= 0; }
    static @Nullable LoomSketch sketch() { return draft; }
    static @Nullable Focus focus() { return focus; }

    public static int selected(BlockPos pos) {
        return focus != null && focus.pos().equals(pos) ? focus.part().id() : -1;
    }

    private static boolean tooFar(Minecraft mc, Focus part) {
        if (mc.player.isWithinBlockInteractionRange(part.pos(), 0)) return false;
        mc.player.sendOverlayMessage(word("closer"));
        return true;
    }

    static boolean imprint(Focus part, @Nullable Direction face) {
        return send(LoomOrder.imprint(++next,part.pos(),part.part().id(),part.rack(),face),false,0);
    }

    static boolean read(Focus part) {
        return send(LoomOrder.read(++next, part.pos(), part.part().id(), part.rack()), false, 0);
    }

    static boolean probe(Minecraft mc) {
        return mc.player.getMainHandItem().is(ContentRegistry.POWER_PROBE.get())
                || mc.player.getOffhandItem().is(ContentRegistry.POWER_PROBE.get());
    }

    static boolean enabled(Minecraft mc) {
        return mc.player != null && mc.level != null && mc.gui.screen() == null && mc.gui.overlay() == null
                && !mc.player.isSpectator() && mc.player.isAlive() && !ModulePlanner.active()
                && (!CameraController.active() || !WorkshopMode.combat() && CameraController.projectionReady());
    }

    private static Vec3 ray(Minecraft mc) {
        var camera = mc.gameRenderer.mainCamera();
        var w = mc.getWindow();
        return WorkshopPicking.cursorRay(WorkshopPicking.inverseProjection(camera),
                CameraController.active() ? CameraController.cursorX() : w.getGuiScaledWidth() * .5,
                CameraController.active() ? CameraController.cursorY() : w.getGuiScaledHeight() * .5,
                w.getGuiScaledWidth(), w.getGuiScaledHeight());
    }

    static @Nullable Focus pick(Minecraft mc) {
        if (!enabled(mc) || CameraController.active() && !CameraController.worldPointer()
                || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return null;
        var p = hit.getBlockPos();
        if (!ChunkView.loaded(mc.level, p)) return null;
        var rack = Conduits.at(mc.level, p);
        if (rack.isEmpty()) return null;
        // Keep a cycled part by identity, not by ray depth. A tiny change of
        // perspective must not switch which parallel line a click will remove.
        if (selectedPart != null && (!p.equals(selectedPart.pos()) || !rack.equals(selectedPart.rack())))
            selectedPart = null;
        var eye = mc.gameRenderer.mainCamera().position();
        var end = eye.add(ray(mc).scale(eye.distanceTo(Vec3.atCenterOf(p)) + 2));
        int front = Conduits.select(mc.level, p, eye, end, 0);
        if (front < 0 && !probe(mc)) return null;
        // Hands and buckets target the lid or belt deck they actually hit. A probe
        // is the explicit way to reach a buried line through that cover.
        if (!probe(mc)) {
            var part = Conduits.find(mc.level,p,front);
            var ray = part == null ? null : Conduits.shape(mc.level,p,part).clip(eye,end,p);
            if (ray == null || eye.distanceToSqr(hit.getLocation()) + .0001 < eye.distanceToSqr(ray.getLocation())) return null;
        }
        if (selectedPart != null) {
            if (probe(mc) || Conduits.exposedToRay(mc.level, p, selectedPart.part(), eye, end)) return selectedPart;
            selectedPart = null;
        }
        for (var part : rack) if (part.id() == front) return new Focus(p.immutable(), part, rack);
        return null;
    }

    private static boolean send(LoomOrder.Ask order, boolean run, int count) {
        if (pending != 0) return false;
        var mc = Minecraft.getInstance();
        pending = order.serial();
        submittedAt = mc.player.tickCount;
        batch = run;
        paid = count;
        ClientPacketDistributor.sendToServer(order);
        return true;
    }

    static boolean edit(Focus focus, int id, @Nullable LoomPart replacement) {
        return send(LoomOrder.edit(++next, focus.pos(), id, replacement, focus.rack()), false, 0);
    }

    private static boolean lay(Minecraft mc, LoomSketch plan, boolean run) {
        if (!plan.ready() || plan.world() != mc.level || LoomSketch.kind(mc.player.getMainHandItem()) != plan.kind()) return false;
        if (plan.bundle() != null)
            return io.github.tki_sor.veilmatics.server.LoomHarness.equipped(mc.player)
                    && send(LoomOrder.bundle(++next,plan.path(),plan.kind(),plan.survey()),run,plan.need());
        return send(LoomOrder.lay(++next, plan.path(), plan.kind(), plan.along(),
                plan.snap(), plan.survey()), run, plan.need());
    }

    static void markShown() { shown = draft; }

    static boolean confirm(Minecraft mc) {
        if (draft == null) return false;
        if (!draft.inReach()) {
            mc.player.sendOverlayMessage(word("far"));
            return true;
        }
        if (draft.same(shown) && !WorkshopPlan.overflow() && !mc.gui.hud.isHidden()
                && draft.path().equals(WorkshopPlan.preview().stream().map(WorkshopPlan.Cell::pos).toList()))
            lay(mc, draft, true);
        return true;
    }

    static void pin() {
        if (precise && lock < 0 && draft != null && draft.snap() >= 0) lock = draft.snap();
    }

    static int peg() {
        return locked() ? lock : draft != null ? draft.snap() : -1;
    }

    static void choose(int slot) {
        if (slot < 0 || slot > 8 || submitted()) return;
        precise = lock != slot;
        lock = precise ? slot : -1;
        if (!precise) axis = -1;
        draft = shown = null;
    }

    static void shift(int delta) {
        if (submitted()) return;
        int base = lock >= 0 ? lock : draft != null && draft.snap() >= 0 ? draft.snap() : 4;
        precise = true;
        lock = Math.floorMod(base + delta, 9);
        draft = shown = null;
    }

    static boolean rotateSingle() {
        if (draft == null || draft.path().size() != 1 || submitted()) return false;
        axis = (draft.along().getAxis().ordinal() + 1) % 3;
        draft = shown = null;
        return true;
    }

    static boolean keys(boolean guide, boolean swap, boolean minus, boolean plus, boolean rotate) {
        var mc = Minecraft.getInstance();
        if (!enabled(mc) || submitted()) return false;
        if (held(mc.player.getMainHandItem())) {
            if (guide) {
                precise = !precise;
                lock = -1;
                draft = shown = null;
                if (!precise) axis = -1;
            } else if (swap && precise) {
                if (locked()) lock = -1;
                else pin();
            } else if (!CameraController.planning() && minus != plus) shift(plus ? 1 : -1);
            else if (!CameraController.planning() && rotate && precise) rotateSingle();
            else return false;
            return true;
        }
        if (swap || guide) {
            var selected = pick(mc);
            if (selected != null) {
                var rack = selected.rack();
                int current = rack.indexOf(selected.part());
                var eye = mc.gameRenderer.mainCamera().position();
                var end = eye.add(ray(mc).scale(eye.distanceTo(Vec3.atCenterOf(selected.pos())) + 2));
                for (int offset = 1; offset < rack.size(); offset++) {
                    var next = rack.get((current + offset) % rack.size());
                    if (probe(mc) || Conduits.exposedToRay(mc.level, selected.pos(), next, eye, end)) {
                        focus = selectedPart = new Focus(selected.pos(), next, rack);
                        break;
                    }
                }
                return true;
            }
            // A service cover may hide every bore at this angle. The probe
            // can deliberately enter that rack without guessing at a target.
            if (probe(mc) && (!CameraController.active() || CameraController.worldPointer())
                    && mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                    && ChunkView.loaded(mc.level, hit.getBlockPos())) {
                var rack = Conduits.at(mc.level, hit.getBlockPos());
                if (!rack.isEmpty()) {
                    focus = selectedPart = new Focus(hit.getBlockPos().immutable(), rack.getFirst(), rack);
                    return true;
                }
            }
        }
        return false;
    }

    private static Direction single(Minecraft mc) {
        return axis == 0 ? Direction.EAST : axis == 1 ? Direction.UP : axis == 2 ? Direction.SOUTH
                : PlanPlacement.direction(mc.player);
    }

    private static int slot(Minecraft mc, List<BlockPos> path, Kind kind, Direction along) {
        if (!precise) return -1;
        if (lock >= 0) return lock;
        if (CameraController.active() && (!CameraController.worldPointer() || CameraController.orbiting()))
            return draft != null && draft.snap() >= 0 ? draft.snap() : 4;
        return LoomSketch.underCursor(path.getLast(), along, kind, mc.gameRenderer.mainCamera().position(), ray(mc));
    }

    static @Nullable LoomSketch trace(Minecraft mc, List<BlockPos> path, ItemStack material) {
        var kind = LoomSketch.kind(material);
        if (kind == null || path.isEmpty() || kind != Kind.SIGNAL && !precise && WorkshopPlan.anchorCount() == 0
                && !bundle(mc, path.getFirst())) {
            draft = shown = null;
            return null;
        }
        var along = path.size() == 1 ? single(mc) : LoomSketch.direction(path.get(0), path.get(1));
        int snap = slot(mc, path, kind, along);
        var view = LoomSketch.survey(mc, draft, path, kind, along, snap);
        if (!view.same(draft)) shown = null;
        return draft = view;
    }

    static boolean bundle(Minecraft mc, BlockPos pos) {
        return ChunkView.loaded(mc.level, pos) && (!Conduits.preview(mc.level, pos).isEmpty()
                || Conduits.canHost(mc.level.getBlockState(pos))
                || (precise || mc.player.isShiftKeyDown()) && mc.level.getBlockState(pos).getBlock() instanceof ServiceDeckBlock);
    }

    static @Nullable BlockPos planTarget(Minecraft mc) {
        if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                && hit.getBlockPos().getY() == CameraController.layer() && bundle(mc, hit.getBlockPos()))
            return hit.getBlockPos();
        return WorkshopPicking.target();
    }

    private static @Nullable BlockPos target(Minecraft mc) {
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return null;
        var p = hit.getBlockPos();
        if (bundle(mc, p)) return p;
        return precise || LoomSketch.kind(mc.player.getMainHandItem()) == Kind.SIGNAL ? p.relative(hit.getDirection()) : null;
    }

    static void update() {
        var mc = Minecraft.getInstance();
        if (!mc.options.keyUse.isDown()) used = false;
        if (pending != 0 && (mc.player == null || mc.player.tickCount - submittedAt > 120)) {
            pending = 0;
            batch = false;
        }
        focus = pick(mc);
        if (focus == null) selectedPart = null;
        if (!enabled(mc) || !held(mc.player.getMainHandItem())) {
            draft = shown = null;
            return;
        }
        if (!CameraController.planning()) {
            var p = target(mc);
            trace(mc, p == null ? List.of() : List.of(p), mc.player.getMainHandItem());
        }
    }

    static boolean use(Minecraft mc) {
        if (!enabled(mc) || CameraController.active() && !CameraController.worldPointer()) return false;
        if (used) return true;
        if (CameraController.controlsActive()) WorkshopPicking.update(mc);
        var tool = mc.player.getMainHandItem();
        if (held(tool)) {
            if (CameraController.planning() && WorkshopPlan.anchorCount() > 0) return true;
            var p = CameraController.planning() ? planTarget(mc) : target(mc);
            if (p == null || LoomSketch.kind(tool) != Kind.SIGNAL && !precise && !bundle(mc, p)) return false;
            var current = trace(mc, List.of(p), tool);
            if (current == null) return false;
            if (!precise && current.clear() && current.need() == 0) return false;
            used = true;
            if (!lay(mc, current, false) && pending == 0)
                mc.player.sendOverlayMessage(word(!current.clear() ? "clash" : !current.inReach() ? "far"
                        : current.need() == 0 ? "occupied" : "short"));
            return true;
        }
        if (LoomOrder.bucketAction(tool) != 0) {
            var target = pick(mc);
            if (target == null) return false;
            // A surrounding lava bucket must not spill onto a cable when the
            // indicated bore is closed, covered, or replaced before the reply.
            used = true;
            if (!tooFar(mc, target) && target.part().kind() == Kind.WATER)
                send(LoomOrder.bucket(++next, target.pos(), target.part().id(), tool, target.rack()), false, 0);
            return true;
        }
        if (!probe(mc)) return false;
        var selected = pick(mc);
        if (selected == null) return false;
        used = true;
        if (tooFar(mc, selected)) return true;
        if (mc.player.isShiftKeyDown()) read(selected);
        else mc.gui.setScreen(new LoomEditor(selected));
        return true;
    }

    /// Suppress vanilla continuous mining until this button is released.
    /// A second part must never disappear because the first one's pick box did.
    public static boolean attack(Minecraft mc) {
        if (!enabled(mc) || !probe(mc) && !mc.player.getMainHandItem().isEmpty()) return false;
        if (CameraController.controlsActive()) WorkshopPicking.update(mc);
        var selected = pick(mc);
        if (selected == null) return false;
        if (!tooFar(mc, selected)) edit(selected, selected.part().id(), null);
        return true;
    }
}
