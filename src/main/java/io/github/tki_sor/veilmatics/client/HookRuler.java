package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.CraneRailBlock;
import io.github.tki_sor.veilmatics.server.CraneStopBlock;
import io.github.tki_sor.veilmatics.server.CraneStopEntity;
import java.lang.ref.WeakReference;
import io.github.tki_sor.veilmatics.server.WorksCrateBlock;
import io.github.tki_sor.veilmatics.simulation.HoistChain;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderHudEvent;
import org.jspecify.annotations.Nullable;

/// A plumb bob for one berth. Only test the visible shape of the shaft;
/// never open a container, infer its contents or set a card from the client.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class HookRuler {
    private static final String KEY = "survey.veilmatics.crane.";
    private static final int COPPER = 0xFFFFC274, TEAL = 0xFF64DFBE;
    private static final int PALE = 0xFFDAE3E9, STOP = 0xFFFF7864;
    private record Note(Vec3 at, int color, Component message) {}
    private static @Nullable Note note;

    /// A player can carry one measured plate into the local trial.
    /// Keep neither a chunk nor an inventory alive. Only read the currently installed
    /// sign in this level; a replaced plate is a different work order.
    private static WeakReference<CraneStopEntity> last = new WeakReference<>(null);
    private static long readable;
    public record Reading(int depth, boolean pickup) {}

    public static @Nullable Reading reading() {
        var level = Minecraft.getInstance().level;
        var stop = last.get();
        if (level == null || stop == null || stop.getLevel() != level || stop.isRemoved()
                || level.getGameTime() > readable || !WorkshopPicking.loaded(level, stop.getBlockPos())
                || level.getBlockEntity(stop.getBlockPos()) != stop) return null;
        var state = stop.getBlockState();
        if (!(state.getBlock() instanceof CraneStopBlock)) return null;
        return new Reading(CraneStopBlock.depth(state), state.getValue(CraneStopBlock.SOURCE));
    }

    private HookRuler() {}

    @SubscribeEvent public static void draw(RenderFrameEvent.Pre event) {
        note = null;
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null || mc.player == null || mc.gui.hud.isHidden() || mc.gui.screen() != null
                || !mc.gameRenderer.gameRenderState().shouldRenderLevel) return;
        var tool = mc.player.getMainHandItem();
        boolean probe = tool.is(ContentRegistry.POWER_PROBE.get());
        if (!tool.is(Items.IRON_CHAIN) && !tool.is(ContentRegistry.CRANE_STOP_ITEM.get()) && !probe) return;
        boolean overhead = CameraController.controlsActive();
        if (overhead && !CameraController.projectionReady()) return;
        BlockPos pos = overhead ? WorkshopPicking.target()
                : mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                ? hit.getBlockPos() : null;
        if (pos == null || !WorkshopPicking.loaded(level, pos) || pos.getY() > WorkshopCutaway.ceiling()) return;
        BlockPos beam = level.getBlockState(pos).getBlock() instanceof CraneStopBlock ? pos.below() : pos;
        if (!level.isInWorldBounds(beam) || !level.isInWorldBounds(beam.above())) return;
        var rail = level.getBlockState(beam);
        if (!(rail.getBlock() instanceof CraneRailBlock)) return;
        var card = level.getBlockState(beam.above());
        if (!(card.getBlock() instanceof CraneStopBlock) && !card.canBeReplaced()) return;
        Direction across = rail.getValue(CraneRailBlock.AXIS) == Direction.Axis.X ? Direction.SOUTH : Direction.EAST;
        int drop = CraneStopBlock.depth(card);
        boolean signed = card.getBlock() instanceof CraneStopBlock;
        if (probe && !signed) return;
        if (signed && beam.getY() + 1 <= WorkshopCutaway.ceiling()
                && level.getBlockEntity(beam.above()) instanceof CraneStopEntity station
                && (probe || tool.is(Items.IRON_CHAIN))) {
            if (last.get() != station) last = new WeakReference<>(station);
            readable = level.getGameTime() + 1200;
        }
        int tint = signed && card.getValue(CraneStopBlock.SOURCE) ? TEAL : COPPER;
        measure(level, beam, across, drop, signed, tint);
    }

    private static void measure(ClientLevel level, BlockPos beam, Direction side, int drop, boolean signed, int tint) {
        var pin = Vec3.atBottomCenterOf(beam);
        // The first solid cell is the only reachable one. A second bay
        // behind it, even at the right depth, must never get a green light.
        for (int depth = 1; depth <= HoistChain.DEEP; depth++) {
            var cell = beam.below(depth);
            if (!level.isInWorldBounds(cell)) {
                note = new Note(pin, STOP, Component.translatable(KEY + "edge", depth));
                return;
            }
            var floor = level.getBlockState(cell);
            var lip = Vec3.atBottomCenterOf(cell).add(0, 1, 0);
            if (depth <= drop) {
                double width = depth == drop ? .36 : .095;
                Gizmos.line(lip.relative(side, -width), lip.relative(side, width),
                        depth == drop ? tint : PALE, depth == drop ? 2.4F : 1.1F);
            }
            if (!floor.isAir()) {
                if (depth >= HoistChain.SHALLOW && dock(floor)) {
                    boolean aligned = depth == drop;
                    frame(cell, aligned ? tint : TEAL);
                    Component label;
                    if (aligned) label = Component.translatable(KEY + (signed ? "aligned" : "plate"), depth);
                    else if (signed) label = Component.translatable(KEY + "wind", drop, depth,
                            Math.floorMod(depth - drop, HoistChain.DEEP - HoistChain.SHALLOW + 1));
                    else label = Component.translatable(KEY + "fit", depth);
                    note = new Note(pin, aligned ? tint : COPPER, label);
                    return;
                }
                if (depth > drop) break;
                Gizmos.cuboid(new AABB(cell).inflate(.007), GizmoStyle.strokeAndFill(STOP, 1.5F, 0x33E44935));
                note = new Note(pin, STOP, Component.translatable(KEY + "blocked", depth));
                return;
            }
            if (depth == drop) frame(cell, PALE);
            if (depth < HoistChain.DEEP) {
                var tip = lip.add(0, -.87, 0);
                Gizmos.line(lip.add(0, -.07, 0), tip, depth < drop ? tint : 0x8C99AEBE, 1.6F);
            }
        }
        note = new Note(pin, PALE, Component.translatable(KEY + "vacant", drop, beam.getY() - drop));
    }

    private static boolean dock(BlockState state) {
        return WorksCrateBlock.dock(state) || state.is(ContentRegistry.PALLET_RACK.get());
    }

    /// Leave the middle clear so the item and the jaws remain readable.
    private static void frame(BlockPos cell, int color) {
        var center = Vec3.atBottomCenterOf(cell).add(0, 1.014, 0);
        for (var side : Direction.Plane.HORIZONTAL) {
            var corner = center.relative(side, .46).relative(side.getClockWise(), .46);
            Gizmos.line(corner, corner.relative(side, -.23), color, 2.2F);
            Gizmos.line(corner, corner.relative(side.getCounterClockWise(), .23), color, 2.2F);
        }
    }

    @SubscribeEvent public static void label(RenderHudEvent.Post event) {
        if (note == null) return;
        var g = event.getGuiGraphics();
        if (!CameraController.controlsActive()) {
            FactoryLabels.submit(g, g.guiWidth() / 2, g.guiHeight() / 2 + 14, note.color(), note.message(), 31);
            return;
        }
        var view = PlantProjection.current(g);
        if (view == null) return;
        var point = view.project(note.at());
        if (point != null) FactoryLabels.submit(g, point.x(), point.y(), note.color(), note.message(), 31);
    }
}
