package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.BankSite;
import io.github.tki_sor.veilmatics.server.BankSite.Fit;
import io.github.tki_sor.veilmatics.server.BankSite.Slot;
import io.github.tki_sor.veilmatics.server.CrystalBank;
import io.github.tki_sor.veilmatics.server.CrystalBank.Circuit;
import io.github.tki_sor.veilmatics.server.FluidPipeBlock;
import io.github.tki_sor.veilmatics.server.PortPlan;
import io.github.tki_sor.veilmatics.server.PortStencil;
import io.github.tki_sor.veilmatics.server.SteamGeneratorBlock;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import java.lang.ref.WeakReference;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderHudEvent;
import org.jspecify.annotations.Nullable;

/// One explicitly armed drawing, one probe target. No block placement, inventory
/// polling, world scanning, port queries or chunk requests. The site is forgotten
/// when the player leaves; its local snapshot is useful only while looking at it.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class BankProjection {
    private static final int TEAL=0xFF80E4C9, WARN=0xFFFF9867, BLUE=0xFF7DD3FA;
    private static @Nullable Drawing armed;
    private static @Nullable Visit visit;
    private static boolean visible;
    private record Drawing(CrystalBank bank, Circuit layer) {}
    private record Hint(BlockPos at, Component message, int color) {}

    private BankProjection() {}

    /// Deliberately independent of the player's saved socket drawings.
    static @Nullable PortPlan profile(PortStencil kind) {
        return armed == null ? null : armed.bank.profile(kind);
    }

    public static boolean showing(CrystalBank bank, Circuit layer) {
        return armed != null && armed.layer == layer && armed.bank.setup().equals(bank.setup());
    }

    public static void toggle(CrystalBank bank, Circuit layer) {
        armed = showing(bank,layer) ? null : new Drawing(bank,layer);
        visit = null;
        visible = false;
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        armed = null;
        visit = null;
        visible = false;
    }

    private static Component words(String key, Object... args) {
        return Component.translatable("workbench.veilmatics.site."+key,args);
    }

    private static Component compass(Direction side) {
        return Component.translatable("machine_ports.veilmatics.world."+side.getName());
    }

    /// Prefer an action over a generic mismatch, especially when the real
    /// arrow is under a second floor or the player has rotated the camera.
    private static Component repair(Slot slot, BlockState actual, Fit fit) {
        var state = slot.part().state();
        var name = state.getBlock().getName();
        if (fit == Fit.TURN) {
            var face = slot.face();
            if (face != null && actual.getValue(BlockStateProperties.HORIZONTAL_FACING) != face)
                return words("face",name,compass(face));
            var axis = slot.axis();
            if (axis != null) {
                var along = Direction.fromAxisAndDirection(axis,Direction.AxisDirection.POSITIVE);
                return words("align",name,compass(along),compass(along.getOpposite()));
            }
            if (state.getBlock() instanceof TransportBlock && state.getValue(TransportBlock.SLOPE) == TransportBlock.Slope.FLAT)
                return words("flatten",name);
        }
        if (fit == Fit.CLOSED) {
            var arm = slot.blockedFace(actual);
            if (arm != null) return words("unseal",name,compass(arm));
        }
        return words(fit.name().toLowerCase(Locale.ROOT),name);
    }

    private static final class Visit {
        final WeakReference<ClientLevel> world;
        final BankSite site;
        final Fit[] fits;
        long sampled;
        int placed;
        int unseen;
        @Nullable Hint hint;
        Component summary = Component.empty();

        Visit(ClientLevel level, BankSite site) {
            world = new WeakReference<>(level);
            this.site = site;
            fits = new Fit[site.slots().size()];
            read(level);
        }

        /// Count only the gaps actually surveyed, not materials in unvisited chunks.
        /// The player's own inventory is sufficient; do not inspect neighboring storage.
        private Hint stock(Slot slot, Fit missing) {
            var block = slot.part().state().getBlock();
            var item = missing == Fit.UPGRADE ? ContentRegistry.MOON_DRIVE.get() : block.asItem();
            int count = 0;
            for (int i = 0; i < fits.length; i++)
                if (fits[i] == missing && site.slots().get(i).part().state().is(block)) count++;
            var player = Minecraft.getInstance().player;
            var name = missing == Fit.UPGRADE ? item.getDefaultInstance().getHoverName() : block.getName();
            var label = player == null || player.hasInfiniteMaterials()
                    ? words("absent",name,count)
                    : words("stock",name,count,player.getInventory().countItem(item));
            return new Hint(slot.pos(),label,missing == Fit.UPGRADE ? WARN : TEAL);
        }

        void read(ClientLevel level) {
            sampled = level.getGameTime();
            hint = null;
            Hint intake = null;
            Slot next = null, upgrade = null;
            placed = unseen = 0;
            int i = 0;
            for (var slot : site.slots()) {
                var at = slot.pos();
                if (!level.isInWorldBounds(at) || !WorkshopPicking.loaded(level,at)) {
                    fits[i++] = Fit.UNSEEN;
                    unseen++;
                    continue;
                }
                var actual = level.getBlockState(at);
                var fit = slot.inspect(actual);
                fits[i++] = fit;
                if (fit == Fit.PRESENT) placed++;
                else if (fit == Fit.ABSENT) {
                    if (next == null) next = slot;
                } else if (fit == Fit.UPGRADE) {
                    if (upgrade == null) upgrade = slot;
                } else if (hint == null) {
                    hint = new Hint(at,repair(slot,actual,fit),WARN);
                }
                if (intake == null && slot.part().state().is(ContentRegistry.RIVER_PUMP.get())) {
                    var source = at.below();
                    if (level.dimension() != Level.OVERWORLD) intake = new Hint(at,words("world"),WARN);
                    else {
                        var fluid=level.getBlockState(source);
                        if(!fluid.is(Blocks.WATER)||!fluid.getFluidState().isSource())intake=new Hint(source,words("source"),BLUE);
                        else {
                            var biome=level.getBiome(source);
                            if(biome.is(net.minecraft.tags.BiomeTags.IS_OCEAN))intake=new Hint(source,words("lake_or_river"),WARN);
                            // Original-terrain provenance and the shared reserve belong
                            // to the server. An inland lake can sit above sea level.
                        }
                    }
                }
            }
            if (hint == null) {
                var fitting = site.mismatch(FactoryPorts.wiring(site.origin()));
                if (fitting != null) {
                    var role = MachineRoleLabels.name(PortStencil.STEAM,fitting.role());
                    var side = MachineRoleLabels.relative(fitting.relative());
                    hint = new Hint(site.origin(),words("nozzle",role,side),WARN);
                } else if (intake != null) hint = intake;
                else if (upgrade != null) hint = stock(upgrade,Fit.UPGRADE);
                else if (next != null) hint = stock(next,Fit.ABSENT);
            }
            summary = words(unseen == 0 ? "parts" : "partial",placed,fits.length);
        }
    }

    @SubscribeEvent public static void preview(RenderFrameEvent.Pre event) {
        visible = false;
        if (armed == null) return;
        var mc = Minecraft.getInstance();
        var level = mc.level;
        var frame = mc.gameRenderer.gameRenderState();
        if (level == null || mc.player == null || mc.gui.screen() != null || mc.gui.hud.isHidden()
                || mc.isPaused() || !frame.shouldRenderLevel || !CameraController.controlsActive()
                || !CameraController.projectionReady() || !mc.player.isHolding(ContentRegistry.POWER_PROBE.get())
                || !WorkshopPlan.preview().isEmpty()) return;
        var at = PowerLineOverlay.target(mc);
        if (at == null || !WorkshopPicking.loaded(level,at) || !mc.player.blockPosition().closerThan(at,32)) return;
        var state = level.getBlockState(at);
        if (!state.is(ContentRegistry.STEAM_GENERATOR.get())) return;
        var front = state.getValue(SteamGeneratorBlock.FACING);
        if (visit == null || visit.world.get() != level || !visit.site.at(at,front))
            visit = new Visit(level,new BankSite(armed.bank,armed.layer,at,front));
        else if (level.getGameTime() < visit.sampled || level.getGameTime()-visit.sampled >= 4)
            visit.read(level);
        visible = true;
        var frustum = frame.levelRenderState.cameraRenderState.cullFrustum;
        int i = 0;
        for (var slot : visit.site.slots()) {
            var fit = visit.fits[i++];
            if (fit == Fit.PRESENT || fit == Fit.UNSEEN || slot.pos().getY() > WorkshopCutaway.ceiling()) continue;
            if (!frustum.isVisible(new AABB(slot.pos()))) continue;
            outline(slot,fit);
        }
    }

    private static void outline(Slot slot, Fit fit) {
        var expected = slot.part().state();
        boolean absent = fit == Fit.ABSENT;
        int color = !absent ? WARN : switch (slot.part().circuit()) {
            case POWER -> 0xFFFFBF65;
            case WATER -> BLUE;
            case BELT -> 0xFFF7E6BF;
            case FRAME -> 0xFF83989E;
            default -> TEAL;
        };
        var p = Vec3.atCenterOf(slot.pos());
        if (expected.getBlock() instanceof FluidPipeBlock || expected.is(ContentRegistry.POWER_CABLE.get())) {
            for (var edge : PipeBlock.PROPERTY_BY_DIRECTION.entrySet()) {
                if (!expected.getValue(edge.getValue())) continue;
                var end = p.relative(slot.side(edge.getKey()), .5);
                Gizmos.line(p,end,color & 0xBFFFFFFF, absent ? 2f : 3.2f).setAlwaysOnTop();
            }
            if (!absent) Gizmos.point(p,WARN,6).setAlwaysOnTop();
            return;
        }
        boolean belt = expected.is(ContentRegistry.BELT.get());
        double half = absent ? .46 : .502;
        double top = belt ? -.012 : .49;
        int rgb = color & 0x00FFFFFF;
        var style = GizmoStyle.strokeAndFill(rgb | (absent ? 0x99000000 : 0xDB000000),
                absent ? 1.1f : 2f, rgb | (absent ? 0x16000000 : 0x2E000000));
        var bounds = new AABB(p.add(-half,-.5,-half),p.add(half,top,half));
        Gizmos.cuboid(bounds,style);
        Direction face = slot.face();
        if (face != null) {
            var q = p.add(0,top+.055,0);
            Gizmos.arrow(q.relative(face,-.22), q.relative(face,.27),color & 0xDCFFFFFF,1.45f);
        } else {
            var axis = slot.axis();
            if (axis != null) {
                var along = Direction.fromAxisAndDirection(axis,Direction.AxisDirection.POSITIVE);
                var q = p.add(0,top+.035,0);
                Gizmos.line(q.relative(along,-.39),q.relative(along,.39),color & 0xDCFFFFFF,1.8f);
            }
        }
    }

    @SubscribeEvent public static void labels(RenderHudEvent.Post event) {
        if (!visible || visit == null) return;
        var g = event.getGuiGraphics();
        var view = PlantProjection.current(g);
        if (view == null) return;
        var summary = view.project(Vec3.atCenterOf(visit.site.origin()).add(0,.8,0));
        if (summary != null) FactoryLabels.submit(g,summary.x(),summary.y(),TEAL,visit.summary,29);
        var fault = visit.hint;
        if (fault == null || fault.at.getY() > WorkshopCutaway.ceiling()) return;
        var point = view.project(Vec3.atCenterOf(fault.at));
        if (point != null) FactoryLabels.submit(g,point.x(),point.y(),fault.color,fault.message,30);
    }
}
