package io.github.tki_sor.veilmatics.client;

import com.google.common.reflect.TypeToken;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.ElectricMotorBlock;
import io.github.tki_sor.veilmatics.server.FluidPipeBlock;
import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.server.PowerCableBlock;
import io.github.tki_sor.veilmatics.server.PowerInlet;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.ConveyorRoute;
import io.github.tki_sor.veilmatics.server.PortStencil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.CircleGizmo;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.renderstate.RegisterRenderStateModifiersEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class WorkshopTarget {
    private record Selection(LocalPlayer player, ClientLevel level, Entity entity, BlockPos pos, Block block) {}
    private static Selection current;

    private WorkshopTarget() {}

    public static void clear() {
        current = null;
    }

    public static void select(Minecraft mc, HitResult hit) {
        clear();
        if (hit instanceof EntityHitResult e && e.getEntity() instanceof LivingEntity) {
            current = new Selection(mc.player, mc.level, e.getEntity(), null, null);
        } else if (hit instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK) {
            var pos = b.getBlockPos().immutable();
            current = new Selection(mc.player, mc.level, null, pos, mc.level.getBlockState(pos).getBlock());
        }
    }

    /// Ctrl+click on a ported unit doubles as a pin. In the plan view this
    /// gesture can also follow a logistics run while the probe is held;
    /// pinned construction paths and Ctrl+use keep their original controls.
    public static boolean canPin(Minecraft mc) {
        if (!CameraController.planning()) return true;
        if (WorkshopDock.pinning()) return false;
        validate(mc);
        return current != null || canInspect(mc, mc.hitResult);
    }

    public static void pin(Minecraft mc, HitResult hit) {
        validate(mc);
        boolean inspect = canInspect(mc, hit);
        if (inspect && current != null && ((BlockHitResult)hit).getBlockPos().equals(current.pos)) {
            clear();
        } else if (inspect || !CameraController.planning()) {
            select(mc,hit);
        } else clear();
    }

    private static boolean canInspect(Minecraft mc, HitResult hit) {
        if (!(hit instanceof BlockHitResult block) || hit.getType() != HitResult.Type.BLOCK || mc.level == null) return false;
        var pos = block.getBlockPos();
        return pos.getY() <= WorkshopCutaway.ceiling() && WorkshopPicking.loaded(mc.level,pos)
                && inspectable(mc, mc.level.getBlockState(pos));
    }

    /// A logistics line is a survey target, not a machine with a port editor.
    /// Apply the same rule on acquisition and validation. Do not forget the
    /// selection while the layer slider only temporarily hides its height.
    private static boolean inspectable(Minecraft mc, BlockState state) {
        if (PortStencil.of(state) != null) return true;
        var block = state.getBlock();
        if(block instanceof io.github.tki_sor.veilmatics.server.EtchingPart.Head)return true;
        return (block instanceof TransportBlock || block instanceof PowerInlet || PowerCableBlock.isConductor(state)
                || block instanceof FluidPipeBlock || block == ContentRegistry.SADDLE_PIPE.get()
                || block == ContentRegistry.PENSTOCK.get()
                || block instanceof ElectricMotorBlock || ConveyorRoute.dock(state) || ConveyorRoute.overhead(state)
                || block == ContentRegistry.DEMAND_FEEDER.get() || block == ContentRegistry.DIE_DRUM.get()
                || block == ContentRegistry.ORDER_RACK.get())
                && mc.player != null && mc.player.isHolding(ContentRegistry.POWER_PROBE.get());
    }

    private static boolean cut(Selection selection) {
        return selection != null && selection.pos != null && CameraController.planning()
                && selection.pos.getY() > CameraController.layer();
    }

    static boolean pickable(Entity entity) {
        return entity.isAlive() && entity.isPickable() && !entity.isSpectator();
    }

    static EntityHitResult contact(Minecraft mc, Entity entity) {
        var player = mc.player;
        if (!pickable(entity) || (player.isPassengerOfSameVehicle(entity) && !entity.canRiderInteract())
                || entity.level() != mc.level || !mc.level.getWorldBorder().isWithinBounds(entity.blockPosition())) return null;
        var eye = player.getEyePosition();
        var box = entity.getBoundingBox();
        Vec3 point = box.contains(eye) ? eye : box.clip(eye, box.getCenter()).orElse(box.getCenter());
        if (!WorkshopPicking.inReach(eye, point, player.entityInteractionRange())) return null;
        var wall = mc.level.clip(new ClipContext(eye, point, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        return wall.getType() == HitResult.Type.MISS ? new EntityHitResult(entity, point) : null;
    }

    static BlockPos blockPosition(Minecraft mc) {
        var s = validate(mc);
        return s == null || cut(s) ? null : s.pos;
    }

    static BlockState blockState(Minecraft mc) {
        var s = validate(mc);
        return s == null || s.pos == null || cut(s) ? null : mc.level.getBlockState(s.pos);
    }

    static Entity entity(Minecraft mc) {
        var s = validate(mc);
        return s == null ? null : s.entity;
    }

    /// The machine sheet borrows the cursor, not the pin. Never expose the
    /// sleeping selection to picking, outlines or packet senders. A removed
    /// machine, a different player, or an unrelated screen still cancels it.
    private static Selection validate(Minecraft mc) {
        var s = current;
        if (s == null) return null;
        if (mc.player != s.player || mc.level != s.level
                || (s.entity != null ? !pickable(s.entity) || s.entity.level() != s.level
                : !WorkshopPicking.loaded(s.level, s.pos) || !s.level.getBlockState(s.pos).is(s.block))
                || CameraController.planning() && (s.pos == null || !inspectable(mc, s.level.getBlockState(s.pos)))) {
            clear();
            return null;
        }
        if (CameraController.controlsActive()) return s;
        if (s.pos != null && CameraController.active() && mc.gui.screen() != null
                && mc.player.containerMenu instanceof MachinePortsMenu menu) {
            var type = PortStencil.of(s.level.getBlockState(s.pos));
            // The model word can arrive one tick after the screen.
            if (type != null && (menu.machine() == null || menu.machine() == type)) return null;
        }
        clear();
        return null;
    }

    public static Component name() {
        var s = validate(Minecraft.getInstance());
        if (s == null || cut(s)) return null;
        return s.entity != null ? s.entity.getName() : s.block.getName();
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        validate(Minecraft.getInstance());
    }

    @SubscribeEvent
    public static void registerOutline(RegisterRenderStateModifiersEvent event) {
        event.registerEntityModifier(new TypeToken<EntityRenderer<?, ?>>() {}, WorkshopTarget::outline);
    }

    private static void outline(Entity entity, EntityRenderState state) {
        if (current == null || current.entity != entity || state.appearsGlowing() || state.isInvisible) return;
        var mc = Minecraft.getInstance();
        if (entity(mc) != entity || mc.gui.hud.isHidden() || entity.isInvisibleTo(mc.player)) return;
        // Vanilla renders the outline without a depth attachment. Suppress the whole
        // silhouette if the camera cannot see the center or the extremities.
        var camera = mc.gameRenderer.mainCamera().position();
        double radius = state.boundingBoxWidth * 0.65;
        for (int i = -1; i <= 1; i++) {
            for (int j = -1; j <= 1; j++) {
                for (int k = 0; k <= 2; k++) {
                    var point = new Vec3(state.x + i * radius, state.y + Math.max(0.04, state.boundingBoxHeight * k * 0.5),
                            state.z + j * radius);
                    var hit = mc.level.clip(new ClipContext(camera, point, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player));
                    if (hit.getType() != HitResult.Type.MISS) return;
                }
            }
        }
        state.outlineColor = 0xffffb53c;
    }

    @SubscribeEvent
    public static void draw(RenderFrameEvent.Pre event) {
        var mc = Minecraft.getInstance();
        var s = validate(mc);
        if (s == null || cut(s) || mc.gui.hud.isHidden() || !mc.gameRenderer.gameRenderState().shouldRenderLevel) return;
        if (s.entity != null) {
            if (s.entity.isInvisibleTo(s.player)) return;
            var feet = s.entity.getPosition(event.getPartialTick().getGameTimeDeltaPartialTick(false));
            Gizmos.circle(feet.add(0, 0.04, 0), s.entity.getBbWidth() * 0.7f,
                    CircleGizmo.Plane.XZ, GizmoStyle.stroke(0xffffb53c, 2.5f));
        } else {
            var shape = s.level.getBlockState(s.pos).getShape(s.level, s.pos, CollisionContext.of(s.player));
            shape.forAllEdges((x, y, z, u, v, w) -> Gizmos.line(
                    Vec3.atLowerCornerOf(s.pos).add(x, y, z), Vec3.atLowerCornerOf(s.pos).add(u, v, w),
                    0xffffb53c, 3));
        }
    }
}
