package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import static io.github.tki_sor.veilmatics.client.KineticSkin.box;
import static io.github.tki_sor.veilmatics.client.KineticSkin.cut;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.PickerArmBlock;
import io.github.tki_sor.veilmatics.server.PickerArmEntity;
import io.github.tki_sor.veilmatics.server.PickerRoute.Tip;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.simulation.GripperMotion;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/// A short rotary shoulder and two steel links. The tip points are the actual pocket coordinates.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class PickerArmRenderer implements BlockEntityRenderer<PickerArmEntity, PickerArmRenderer.State> {
    private static final Identifier SKIN = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,
            "textures/block/picker_joint.png");
    private static final KineticSkin PIN = cut(0, 0, 8, 8), RING = cut(8, 0, 16, 8);
    private static final KineticSkin NAVY = cut(0, 8, 8, 12), STEEL = cut(0, 12, 8, 16);
    private static final KineticSkin ENAMEL = cut(8, 8, 16, 11), BRASS = cut(8, 12, 16, 15);
    static final float OPEN_SPAN = 3.7F, GRIP_SPAN = 2.65F, GRIP_HEIGHT = 1.65F, RAMP_HEIGHT = 1.125F;
    private static final Tip[] LEVEL_DECK = deck(8), RAMP_DECK = deck(12);
    private final DeckIcons icons;

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.PICKER_SERVO.getId(),
                () -> (BlockEntityRendererProvider<PickerArmEntity, State>) PickerArmRenderer::new);
    }

    private PickerArmRenderer(BlockEntityRendererProvider.Context context) { icons = new DeckIcons(context.itemModelResolver()); }

    public static final class State extends BlockEntityRenderState {
        @Nullable ItemStackRenderState cargo, sample;
        GripperMotion.Pose pose, opposing;
        float front, contactAge, cargoTilt, cargoSpan, cargoHeight, swivel;
        Tip pickup, release;
        RunLight.Lens lamp, wrist;
        Direction facing;
        @Nullable Direction refused;
        SolidView rotary = SolidView.RELATIVE, other = SolidView.RELATIVE;
        boolean draw, near, detailed, installed, upright;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public AABB getRenderBoundingBox(PickerArmEntity arm) {
        var p = arm.getBlockPos();
        return new AABB(p.getX() - 1, p.getY() - .16, p.getZ() - 1, p.getX() + 2, p.getY() + 1.7, p.getZ() + 2);
    }

    @Override public void extractRenderState(PickerArmEntity arm, State state, float partial,
                                             Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(arm, state, partial, camera, overlay);
        var level = arm.getLevel();
        var pos = arm.getBlockPos();
        state.draw = level != null && pos.getY() <= WorkshopCutaway.ceiling();
        if (!state.draw) return;
        state.facing = arm.getBlockState().getValue(PickerArmBlock.FACING);
        state.front = 180 - state.facing.toYRot();
        state.near = camera.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) < 26 * 26;
        var a = contact(level, pos, arm.from());
        var b = contact(level, pos, arm.to());
        var c = arm.rotary() ? contact(level, pos, arm.counter()) : arm.counter();
        boolean closed = arm.carrying() != Items.AIR;
        long now = level.getGameTime();
        float age = now - arm.movedAt() + partial;
        float elapsed = age / arm.travelTicks();
        state.installed = arm.getBlockState().getValue(PickerArmBlock.ROTARY);
        state.opposing = null;
        boolean transit = arm.movedAt() >= 0 && elapsed < 1 && !a.equals(b);
        if (arm.movedAt() < 0 && !closed && !arm.rotary()) state.pose = GripperMotion.solve(state.front, 5, 11, 0);
        else if (!transit) state.pose = rest(b, state.front, closed);
        else state.pose = GripperMotion.stroke(a.x(), a.y(), a.z(), b.x(), b.y(), b.z(),
                state.front, elapsed, closed, arm.trimming());
        if (state.installed && arm.rotary()) {
            boolean returning = closed && !arm.trimming();
            state.opposing = transit && returning
                    ? GripperMotion.returning(c.x(), c.y(), c.z(), a.x(), a.y(), a.z(), b.x(), b.z(), elapsed)
                    : rest(returning ? a : c, state.front, false);
        }
        double dx = 16 * (camera.x() - pos.getX() - .5);
        double dz = 16 * (camera.z() - pos.getZ() - .5);
        double dy = 16 * (camera.y() - pos.getY());
        state.detailed = dx * dx + dy * dy + dz * dz < 16 * 16 * 13 * 13;
        state.pickup = state.release = null;
        if (state.detailed && age >= 0 && age < WorkDust.WINDOW && WorkDust.enabled()) {
            state.contactAge = age;
            if (closed && arm.phase() == PickerArmEntity.Phase.TAKEN) state.pickup = a;
            if (arm.rotary() && arm.oppositeRelease()) state.release = c;
            else if (!arm.rotary() && arm.phase() == PickerArmEntity.Phase.SENT) state.release = a;
        }
        state.rotary = viewpoint(dx, dy, dz, state.pose.yaw());
        if (state.opposing != null) state.other = viewpoint(dx, dy, dz, state.opposing.yaw());
        state.refused = arm.refused();
        RunLight signal = switch (arm.phase()) {
            case TAKEN, SENT, AIM -> transit ? RunLight.WORK : RunLight.IDLE;
            case POWER, STOP -> RunLight.OFF;
            case BLOCKED -> RunLight.BLOCKED;
            case NO_TRAY, CONFLICT, WAIT, FEED -> RunLight.IDLE;
        };
        state.lamp = signal.at(now, partial, pos);
        // A rejection before pickup does not strand anything in the jaws.
        state.wrist = signal == RunLight.BLOCKED && !closed ? RunLight.IDLE.still() : state.lamp;
        state.cargo = state.near && closed ? icons.icon(arm.carrying(), level) : null;
        state.swivel = 0;
        if (state.cargo != null) {
            state.cargoSpan = GRIP_SPAN;
            state.upright = CarriedPart.upright(arm.carrying(), state.cargo.getModelBoundingBox());
            state.cargoTilt = 12;
            if (a != arm.from() && !arm.trimming() && transit) {
                state.swivel = GripperMotion.counterTurn(a.x(), a.z(), state.pose.yaw(), elapsed);
                state.cargoSpan = Mth.lerp(state.pose.jaw(), OPEN_SPAN, GRIP_SPAN);
                state.cargoTilt = Mth.lerp(Math.clamp((elapsed - .12F) * 4, 0F, 1F), a.y() == 8 ? 0 : 45, 12);
            }
            if (b != arm.to())
                state.cargoTilt = Mth.lerp(Math.clamp((elapsed - .63F) * 4, 0F, 1F), state.cargoTilt,
                        b.y() == 8 ? 0 : -45);
            state.cargoHeight = Mth.lerp(Math.max(0, Math.abs(state.cargoTilt) - 12) / 33, GRIP_HEIGHT, RAMP_HEIGHT);
        }
        state.sample = state.detailed && arm.pattern() != Items.AIR ? icons.icon(arm.pattern(), level) : null;
    }

    /// The arm and the near pocket of a tray both use (12,6) in saved
    /// routes. A belt is higher, and a sloped lip rises four more pixels
    /// between the block edge and the jaw. Only move the rendered wrist.
    private static Tip contact(Level level, BlockPos origin, Tip tip) {
        if (tip.y() != 6 || Math.abs(tip.x()) + Math.abs(tip.z()) != 12) return tip;
        var side = tip.x() == 0 ? tip.z() > 0 ? Direction.SOUTH : Direction.NORTH
                : tip.x() > 0 ? Direction.EAST : Direction.WEST;
        var state = level.getBlockState(origin.relative(side));
        if (!(state.getBlock() instanceof TransportBlock.Belt)) return tip;
        return (state.getValue(TransportBlock.SLOPE) == TransportBlock.Slope.FLAT
                ? LEVEL_DECK : RAMP_DECK)[side.ordinal()];
    }

    private static Tip[] deck(int y) {
        var stroke = new Tip[Direction.values().length];
        for (var side : Direction.Plane.HORIZONTAL)
            stroke[side.ordinal()] = new Tip(side.getStepX() * 12, y, side.getStepZ() * 12);
        return stroke;
    }

    /// After arrival, keep the settled item exactly in its real pocket.
    /// Idle arms need neither an arc search nor another lift calculation.
    private static GripperMotion.Pose rest(Tip tip, float front, boolean closed) {
        float jaw = closed ? 1 : 0;
        if (tip.x() == 0 && tip.z() == 0)
            return GripperMotion.solve(front, GripperMotion.HATCH_RADIUS, GripperMotion.hatchHeight(tip.y()), jaw);
        return GripperMotion.solve((float) Math.toDegrees(Math.atan2(tip.x(), tip.z())),
                (float) Math.hypot(tip.x(), tip.z()), tip.y(), jaw);
    }

    static SolidView viewpoint(double dx, double dy, double dz, float yaw) {
        double theta = Math.toRadians(yaw);
        double sin = Math.sin(theta), cos = Math.cos(theta);
        return new SolidView(dx * cos - dz * sin, dy, dz * cos + dx * sin);
    }

    /// The filings stay on the contacted lip, never ride the travelling tip.
    private static void contact(PoseStack.Pose pose, VertexConsumer out, int light, float front,
                                float age, Tip tip, boolean opening) {
        float x = tip.x(), z = tip.z(), y = tip.y();
        if (x == 0 && z == 0) {
            // Same recessed collar as GripperMotion's through-floor stroke.
            z = GripperMotion.HATCH_RADIUS;
            y = GripperMotion.hatchHeight(y);
        } else {
            // Contact coordinates arrive in world axes. Undo the selector's
            // cardinal turn so the lamp and both jaws can share one batch.
            for (int turns = (int) (front / 90) & 3; turns > 0; turns--) {
                float oldX = x;
                x = -z;
                z = oldX;
            }
        }
        Direction along = Math.abs(x) > Math.abs(z)
                ? x > 0 ? Direction.EAST : Direction.WEST : z > 0 ? Direction.SOUTH : Direction.NORTH;
        Direction side = opening ? along.getClockWise() : along.getCounterClockWise();
        x += 1.93F * side.getStepX();
        z += 1.93F * side.getStepZ();
        WorkDust.GRIP.drawPixels(pose, out, light, x, y - .2F, z, side, age);
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        display(state, poses, collector);
    }

    static void display(State state, PoseStack poses, SubmitNodeCollector collector) {
        if (!state.draw) return;
        int light = state.lightCoords;
        var lamp = state.lamp;
        var facing = state.facing;
        var refused = state.refused;
        Tip pickup = state.pickup, release = state.release;
        float front = state.front, age = state.contactAge;
        poses.pushPose();
        poses.translate(.5F, 0, .5F);
        poses.scale(.0625F, .0625F, .0625F);

        // Fixed selector on the plinth; never follows the load or spins under it.
        poses.pushPose();
        poses.rotateDegrees(Axis.YP, front);
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(SKIN), (m, out) -> {
            selector(m, out, light, lamp, facing, refused);
            if (pickup != null) contact(m, out, light, front, age, pickup, false);
            if (release != null) contact(m, out, light, front, age, release, true);
        });
        if (state.sample != null) {
            poses.translate(0, 4.83F, 6.43F);
            CarriedPart.hold(state.sample, poses, collector, light, 2.2F, .6F, 25);
        }
        poses.popPose();

        GripperMotion.Pose second = state.opposing;
        if (second == null) {
            poses.rotateDegrees(Axis.YP, state.pose.yaw());
            links(poses, collector, light, state.rotary, state.pose, state.near, state.detailed, state.installed);
        } else {
            // The slides ride a lifted crosshead. Each may extend to a
            // different pocket, but neither may sweep through the other.
            float lift = Math.max(18F, Math.max(second.height(), state.pose.height()) + 6.1F);
            poses.pushPose();
            poses.rotateDegrees(Axis.YP, second.yaw());
            slide(poses, collector, light, state.other, second, lift, false, state.near, state.detailed, null);
            wrist(poses, collector, light, state.other, second, 0, state.near, state.detailed, null);
            poses.popPose();
            poses.rotateDegrees(Axis.YP, state.pose.yaw());
            slide(poses, collector, light, state.rotary, state.pose, lift, true, state.near, state.detailed, state.wrist);
        }
        wrist(poses, collector, light, state.rotary, state.pose, state.swivel, state.near, state.detailed,
                second == null ? state.wrist : null);
        if (state.cargo != null) CarriedPart.hold(state.cargo, poses, collector, light,
                state.cargoSpan, state.cargoHeight, state.cargoTilt, state.upright);
        poses.popPose();
    }

    /// Fold the existing selector lens over the top lip. On a remapped
    /// rejection, the amber mark moves to that edge rather than blaming
    /// the feed. Vertical strokes use the same rear hatch as the jaw.
    private static void selector(PoseStack.Pose pose, VertexConsumer out, int light, RunLight.Lens lamp,
                                 Direction facing, @Nullable Direction refused) {
        boolean other = refused != null && refused != facing;
        var front = other ? RunLight.IDLE.still() : lamp;
        LiquidMesh.volume(pose, out, front.light(light), -1.78F, 3.19F, -8.025F, 1.78F, 4.04F, -6.65F,
                front.top(), front.side(), front.shade());
        if (!other) return;
        if (refused == facing.getClockWise() || refused == facing.getCounterClockWise()) {
            float x = refused == facing.getClockWise() ? 6.5F : -6.5F;
            LiquidMesh.volume(pose, out, lamp.light(light), x-.53F, 2.27F, -1.76F, x+.53F, 3.04F, 1.76F,
                    lamp.top(), lamp.side(), lamp.shade());
        } else {
            LiquidMesh.volume(pose, out, lamp.light(light), -1.78F, 3.19F, 6.65F, 1.78F, 4.04F, 8.025F,
                    lamp.top(), lamp.side(), lamp.shade());
        }
    }

    private static void links(PoseStack poses, SubmitNodeCollector collector, int light, SolidView rotor,
                              GripperMotion.Pose pose, boolean near, boolean detailed, boolean installed) {
        float r = pose.reach(), y = pose.height();
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(SKIN), (m, out) -> {
            JointMetal.cut(m, out, light, rotor, false, 0, 5.14F, 0, 4.48F, .56F, RING, NAVY);
            JointMetal.cut(m, out, light, rotor, false, 0, 6.09F, 0, 3.79F, .48F, RING, STEEL);
            if (installed) JointMetal.cut(m, out, light, rotor, false, 0, 6.82F, 0, 3.42F, .31F, RING, BRASS);
            for (int i = -1; i <= 1; i += 2) {
                float x = i * 1.87F;
                box(m, out, light, rotor, x - .61F, 6.42F, -1.52F, x + .61F, 8.97F, 1.52F, STEEL, NAVY);
            }
            if (near) {
                box(m, out, light, rotor, -1.34F, 5.78F, 3.28F, 1.34F, 6.8F, 4.49F, BRASS, BRASS);
                box(m, out, light, rotor, -1.62F, 5.94F, -3.85F, 1.62F, 7.72F, -1.78F, NAVY, NAVY);
            }
        });
        beam(poses, collector, light, rotor, 0, GripperMotion.PIN, pose.elbowR(), pose.elbowY(), true, near, detailed);
        beam(poses, collector, light, rotor, pose.elbowR(), pose.elbowY(), r, y + GripperMotion.WRIST, false, near, detailed);
    }

    private static void slide(PoseStack poses, SubmitNodeCollector collector, int light, SolidView eye,
                              GripperMotion.Pose pose, float h, boolean hub, boolean near, boolean detailed,
                              RunLight.@Nullable Lens lamp) {
        float r = pose.reach(), y = pose.height() + GripperMotion.WRIST;
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(SKIN), (m, out) -> {
            if (hub) {
                JointMetal.cut(m, out, light, eye, false, 0, 5.51F, 0, 4.46F, .85F, RING, NAVY);
                JointMetal.cut(m, out, light, eye, false, 0, GripperMotion.HATCH_RADIUS, 0, 3.47F, 1.06F, PIN, ENAMEL);
                box(m, out, light, eye, -1.46F, 8.39F, -1.46F, 1.46F, h - .25F, 1.46F, STEEL, STEEL);
                JointMetal.cut(m, out, light, eye, false, 0, h, 0, 3.29F, 1.68F, PIN, NAVY);
                if (near) {
                    JointMetal.cut(m, out, light, eye, false, 0, 11.05F, 0, 2.46F, 2.58F, STEEL, ENAMEL);
                    JointMetal.cut(m, out, light, eye, false, 0, 13.79F, 0, 2.53F, .45F, RING, BRASS);
                    JointMetal.cut(m, out, light, eye, false, 0, h + 1.88F, 0, 1.67F, .26F, RING, STEEL);
                }
            }
            float sleeve = 3.1F + (r - 3.1F) * .49F;
            box(m, out, light, eye, -1.35F, h - 1, 2.2F, 1.35F, h + 1, sleeve, ENAMEL, NAVY);
            if (near) {
                box(m, out, light, eye, -1.51F, h - 1.11F, sleeve - .99F, 1.51F,
                        h + 1.11F, sleeve + .19F, BRASS, NAVY);
                for (int s = -1; s <= 1; s += 2) {
                    float rail = .69F * s;
                    box(m, out, light, eye, rail - .37F, h - .56F, sleeve,
                            rail + .37F, h + .63F, r, STEEL, STEEL);
                }
            } else {
                box(m, out, light, eye, -1, h - .65F, sleeve, 1, h + .65F, r, STEEL, STEEL);
            }
            // Sleeve and telescoping piston meet the ordinary wrist axle.
            box(m, out, light, eye, -.73F, y, r - .73F, .73F, h - .61F, r + .73F, STEEL, STEEL);
            box(m, out, light, eye, -1.47F, h - 1.39F, r - 1.19F, 1.47F,
                    h + 1.15F, r + 1.19F, RING, ENAMEL);
            // The crosshead hides a wrist-mounted lens from above.
            if (lamp != null && eye.y() > h + 1.17F)
                LiquidMesh.cap(m,out,lamp.light(light),-1.10F,h+1.17F,r-.52F,1.10F,r+.52F,lamp.top());
            if (detailed) {
                float collar = (y + h) * .5F;
                box(m, out, light, eye, -1.00F, collar, r - 1.00F, 1.00F, h - 1.30F, r + 1.00F, ENAMEL, NAVY);
                box(m, out, light, eye, -1.06F, collar - .48F, r - 1.06F, 1.06F, collar + .11F, r + 1.06F, BRASS, BRASS);
            }
        });
    }

    private static void wrist(PoseStack poses, SubmitNodeCollector collector, int light, SolidView rotor,
                              GripperMotion.Pose pose, float swivel, boolean near, boolean detailed, RunLight.@Nullable Lens lamp) {
        float r = pose.reach(), y = pose.height();
        poses.translate(0, y, r);
        if (swivel != 0) poses.rotateDegrees(Axis.YP, swivel);
        float gap = 2.39F - .67F * pose.jaw();
        SolidView eye = swivel != 0 ? viewpoint(rotor.x(), rotor.y() - y, rotor.z() - r, swivel)
                : new SolidView(rotor.x(), rotor.y() - y, rotor.z() - r);
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(SKIN), (m, out) -> {
            box(m, out, light, eye, -2.43F, 1.92F, -1.06F, 2.43F, 3.54F, 1.07F, NAVY, NAVY);
            if (near) {
                JointMetal.cut(m, out, light, eye, true, 0, GripperMotion.WRIST, 0, 1.14F, 1.43F, RING, NAVY);
                box(m, out, light, eye, -1.56F, 2.13F, -1.15F, 1.56F, 3.37F, 1.15F, BRASS, BRASS);
            }
            float top = near ? 4.17F : 3.56F;
            if (lamp != null && eye.y() > top)
                LiquidMesh.cap(m, out, lamp.light(light), -1.18F, top, -.41F, 1.18F, .41F, lamp.top());
            for (int side = -1; side <= 1; side += 2) {
                float x = side * gap;
                box(m, out, light, eye, x - .36F, -.81F, -.73F, x + .36F, 2.13F, .73F, STEEL, STEEL);
                if (!near) continue;
                box(m, out, light, eye, x - .52F, -.89F, -.86F, x + .52F, .06F, .86F, NAVY, NAVY);
                box(m, out, light, eye, x - .49F, 1.49F, -.95F, x + .49F, 2.25F, .95F, BRASS, BRASS);
                if (detailed) {
                    float shoe = x - side * .40F;
                    LiquidMesh.solid(eye, m, out, light, shoe - .12F, -.68F, -.67F, shoe + .12F, .62F, .67F,
                            0xFF4A6A69, 0xFF2F514B, 0xFF213B3C);
                }
            }
        });
    }

    /// Pivot at the centre of the octagonal axle. The upper member is a
    /// fixed casting; only the twin exposed rails on the forearm telescope.
    private static void beam(PoseStack poses, SubmitNodeCollector collector, int light, SolidView rotary,
                             float startR, float startY, float endR, float endY,
                             boolean base, boolean near, boolean detailed) {
        float length = Math.max(.2F, (float) Math.hypot(endR - startR, endY - startY));
        float sin = (startY - endY) / length, cos = (endR - startR) / length;
        double dy = rotary.y() - startY, dr = rotary.z() - startR;
        SolidView eye = new SolidView(rotary.x(), dy * cos + dr * sin, dr * cos - dy * sin);
        poses.pushPose();
        poses.translate(0, startY, startR);
        poses.rotateDegrees(Axis.XP, (float) Math.toDegrees(Math.atan2(sin, cos)));
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(SKIN), (m, out) -> {
            JointMetal.cut(m, out, light, eye, true, 0, 0, 0, base ? 2.02F : 1.94F, base ? 2.62F : 2.16F,
                    PIN, NAVY);
            if (!near || length < 5.3F) {
                float half = base ? 1.33F : 1.22F;
                box(m, out, light, eye, -half, -.85F, 1.42F, half, .85F, length,
                        base ? ENAMEL : STEEL, base ? ENAMEL : STEEL);
                return;
            }
            if (base) {
                box(m, out, light, eye, -1.28F, -1.02F, 1.45F, 1.28F, 1.07F, length - .9F, ENAMEL, ENAMEL);
                box(m, out, light, eye, -.94F, -1.64F, .47F, .94F, -.96F, length - .65F, NAVY, NAVY);
                if (eye.y() > 1.07) LiquidMesh.cap(m, out, light, -.64F, 1.09F, 2.15F, .64F, 5.97F, 0xFF3B5369);
                if (detailed) {
                    box(m, out, light, eye, -1.4F, -1.17F, 2.09F, 1.4F, 1.17F, 2.69F, NAVY, NAVY);
                    box(m, out, light, eye, -.46F, -1.91F, 1.94F, .46F, -1.59F, length - .66F, STEEL, STEEL);
                }
            } else {
                for (int side = -1; side <= 1; side += 2) {
                    float x = side * .9F;
                    box(m, out, light, eye, x - .51F, -.86F, 1.2F, x + .51F, .86F, 5.76F, NAVY, NAVY);
                    box(m, out, light, eye, x - .34F, -.57F, 5.46F, x + .34F, .57F, length, STEEL, STEEL);
                }
                box(m, out, light, eye, -1.49F, -.98F, 4.9F, 1.49F, 1.03F, 5.93F, BRASS, BRASS);
                if (detailed)
                    box(m, out, light, eye, -.26F, -.79F, 1.63F, .26F, -.09F, length - .69F, NAVY, NAVY);
            }
        });
        poses.popPose();
    }
}
