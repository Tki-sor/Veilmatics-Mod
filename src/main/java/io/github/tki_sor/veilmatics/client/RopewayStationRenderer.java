package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.DispatchSlip;
import io.github.tki_sor.veilmatics.server.RopeMastBlock;
import io.github.tki_sor.veilmatics.server.RopewayStationEntity;
import io.github.tki_sor.veilmatics.simulation.FreightSight;
import io.github.tki_sor.veilmatics.simulation.SuspendedFoot;
import io.github.tki_sor.veilmatics.simulation.GondolaRig;
import io.github.tki_sor.veilmatics.simulation.CableFeed;
import io.github.tki_sor.veilmatics.simulation.RopeSpan;
import io.github.tki_sor.veilmatics.simulation.RelayGrip;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.world.item.Item;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// One basket per real inventory. Only the drive emits the two continuous ropes.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class RopewayStationRenderer implements BlockEntityRenderer<RopewayStationEntity, RopewayStationRenderer.State> {
    private static final float TRACK = GondolaRig.LANE;
    private final DeckIcons deck;

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.ROPEWAY_STATION_ENTITY.getId(),
                () -> (BlockEntityRendererProvider<RopewayStationEntity, State>) RopewayStationRenderer::new);
    }

    private RopewayStationRenderer(BlockEntityRendererProvider.Context context) {
        deck = new DeckIcons(context.itemModelResolver());
    }

    public static final class State extends BlockEntityRenderState {
        final LandingShade shade = new LandingShade();
        ItemStackRenderState item;
        RopeSpan span;
        float yaw, x, y, z, arm, ceiling;
        float mast, angle, drop, takeUp, loading, entryY;
        SolidView eye = SolidView.RELATIVE;
        GondolaRig.Mount load;
        GondolaRig.Loading approach;
        RelayGrip relay;
        boolean openFloor, upright;
        DispatchSlip slip = DispatchSlip.NONE;
        int latch;
        int stationLight, terminalLight, cabinLight;
        RunLight.Lens flag = RunLight.OFF.still();
        boolean clearLine, active, cabin, freight, drive, amber;
        boolean detail, close, drawLead;
        double cx, cy, cz;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public boolean shouldRender(RopewayStationEntity station, Vec3 camera) {
        var p = station.getBlockPos();
        var f = station.face();
        var line = station.span();
        int run = line == null ? 0 : line.run();
        int rise = line == null ? 0 : line.rise();
        int mast = line == null ? 0 : line.near();
        return FreightSight.visible(camera.x - p.getX() - .5, camera.y - p.getY() - RopeSpan.EYE - mast,
                camera.z - p.getZ() - .5, f.getStepX() * run, rise, f.getStepZ() * run, CameraController.planning());
    }

    @Override public AABB getRenderBoundingBox(RopewayStationEntity station) {
        var pos = station.getBlockPos();
        var here = new AABB(pos);
        var edge = station.span();
        if (edge == null) {
            var level = station.getLevel();
            return level == null ? here : here.expandTowards(0, RopeMastBlock.height(level, pos), 0);
        }
        var dir = station.face();
        int high = Math.max(edge.near(), edge.baseRise() + edge.far());
        return here.expandTowards(dir.getStepX() * edge.run(), high, dir.getStepZ() * edge.run())
                .expandTowards(0, Math.min(0, edge.baseRise()) - 1, 0);
    }

    @Override public void extractRenderState(RopewayStationEntity station, State s, float sub,
                                             Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(station, s, sub, camera, overlay);
        s.shade.clear();
        s.item = null;
        s.active = s.cabin = s.clearLine = s.drawLead = false;
        s.drop = s.angle = s.arm = s.takeUp = 0;
        s.load = null;
        s.approach = null;
        s.relay = null;
        s.latch = 0;
        s.slip = DispatchSlip.NONE;
        var level = station.getLevel();
        if (level == null) return;
        var pos = station.getBlockPos();
        var dir = station.face();
        var head = pos.above(RopeMastBlock.height(level, pos));
        s.mast = (head.getY() - pos.getY()) * 16;
        s.yaw = -dir.toYRot();
        // Keep the filament unbroken across a span by using its actual
        // range at each shared edge, rather than the distance to either end.
        double dx = camera.x - pos.getX() - .5;
        double dz = camera.z - pos.getZ() - .5;
        s.eye = new SolidView(16 * (dx * dir.getStepZ() - dz * dir.getStepX()), 16 * (camera.y - pos.getY()),
                16 * (dx * dir.getStepX() + dz * dir.getStepZ()));
        s.stationLight = LightCoordsUtil.getLightCoords(level, head);
        s.ceiling = WorkshopCutaway.ceiling() == Integer.MAX_VALUE
                ? 10000 : (WorkshopCutaway.ceiling() - pos.getY() + 1) * 16;
        s.active = s.ceiling > s.mast;
        s.close = camera.distanceToSqr(head.getX() + .5, head.getY() + .5, head.getZ() + .5) < 21 * 21;
        s.drive = station.drive();
        s.span = station.span();
        s.flag = RunLight.OFF.still();
        if (s.span == null) return;
        var end = station.target();
        // ClientLevel.hasChunk always says yes, even beyond the view radius.
        var chunks = level.getChunkSource();
        var terminal = chunks.getChunkNow(end.getX() >> 4, end.getZ() >> 4);
        if (terminal == null || !(terminal.getBlockEntity(end) instanceof RopewayStationEntity other)
                || !station.pairedWith(other) || s.mast != 16 * s.span.near()
                || RopeMastBlock.height(level, end) != s.span.far()) return;
        s.clearLine = s.drive;
        if (s.drive) s.terminalLight = LightCoordsUtil.getLightCoords(level, end.above(s.span.far()));
        s.drawLead = true;
        long now = level.getGameTime();
        // Only the real receiving end changes colour. A refused departure
        // is a steady hold; a loaded car stranded above the bay pulses.
        RunLight signal = switch (station.state()) {
            case EMPTY, READY, ARRIVED -> RunLight.IDLE;
            case MOVING -> station.transmitting(now) ? RunLight.WORK : RunLight.IDLE;
            case FULL -> other.awaitingLanding() ? RunLight.BLOCKED
                    : station.holdingBay() ? RunLight.FULL : RunLight.IDLE;
            default -> RunLight.OFF;
        };
        s.flag = signal.at(now, sub, pos);
        double stroke = station.location(now, sub);
        double distance = s.span.distance(stroke);
        double y = s.span.height(distance);
        double drop = s.span.drop(stroke);
        s.z = (float) distance * 16;
        s.y = (float) y * 16;
        s.drop = (float) drop * 16;
        s.angle = (float) station.swing(now, sub);
        s.x = station.otherLane() ? -TRACK : TRACK;
        s.amber = station.otherLane() != s.drive;
        // Each station has both drums. After exchange the same two sheaves
        // reverse without snapping their spokes back to the start of a trip.
        double running = station.otherLane() ? s.span.run() - distance : distance;
        s.arm = (float) Math.toDegrees(16 * running / GondolaRig.DRUM) % 360;
        s.takeUp = (float) Math.sin(Math.PI * running / s.span.run()) * GondolaRig.SLACK;
        var at = pos.relative(dir, (int) Math.round(distance)).above((int) Math.floor(y - drop - .3));
        if (s.y - s.drop + .72F >= s.ceiling || !chunks.hasChunk(at.getX() >> 4, at.getZ() >> 4)) return;
        s.cabin = true;
        s.cabinLight = LightCoordsUtil.getLightCoords(level, at);
        int quantity = station.basketSize();
        s.freight = quantity > 0;
        s.openFloor = !s.freight && !WorkshopMotion.reduced() && (station.state() == RopewayStationEntity.State.ARRIVED
                || station.state() == RopewayStationEntity.State.FULL && stroke == s.span.strokes());
        s.shade.basket(level, pos, dir, camera, s.x / 16d,
                SuspendedFoot.keel(y - drop, s.angle), SuspendedFoot.underBasket(distance, s.angle),
                s.freight, sub);
        double square = camera.distanceToSqr(at.getX() + .5, at.getY() + .5, at.getZ() + .5);
        s.detail = square < 30 * 30;
        if (!s.freight) return;
        s.latch = Math.min(4, Math.ceilDiv(quantity, 4));
        s.slip = station.clip();
        if (square > FreightSight.READ_LOAD * FreightSight.READ_LOAD) return;
        var plain = station.plainLayer();
        if (plain != null) s.item = deck.icon(plain, level);
        else {
            var payload = station.cargo();
            plain = payload.getItem();
            payload.setCount(1);
            s.item = deck.parcel(payload, level);
        }
        s.loading = station.dockedAt() < 0 || WorkshopMotion.reduced()
                ? 1 : CableFeed.slide(now - station.dockedAt(), sub);
        load(s, plain, quantity, station.relayLane(), station.otherLane(), station.trayCount());
    }

    static void load(State s, Item plain, int quantity, int lane, boolean opposite, int count) {
        if (s.item == null) return;
        var box = s.item.getModelBoundingBox();
        s.upright = CarriedPart.upright(plain, box);
        var mount = GondolaRig.saddle(box.getXsize(), box.getYsize(), box.getZsize(),
                s.detail ? quantity : 1, s.upright);
        if (mount.layers() == 0) return;
        s.load = mount;
        if (s.loading < 1) {
            float width = CableFeed.TRAY;
            if (lane != 0) {
                s.relay = RelayGrip.lift(lane, opposite, s.loading);
                s.openFloor = true;
                width = s.relay.width();
            } else s.entryY = CableFeed.stepUp(s.loading, count);
            float fit = s.relay == null ? CableFeed.lane(s.loading) : s.relay.saddle();
            if (fit < 1 && (fit > 0 || s.relay == null))
                s.approach = GondolaRig.loading(mount, box.getXsize(), box.getYsize(), box.getZsize(),
                        s.upright, width, s.relay == null ? 0 : s.relay.yaw(), fit);
        }
        s.cy = (box.minY + box.maxY) * -.5;
        s.cx = (box.minX + box.maxX) * -.5;
        s.cz = (box.minZ + box.maxZ) * -.5;
    }

    @Override public void submit(State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        display(s, poses, out);
    }

    static void display(State s, PoseStack poses, SubmitNodeCollector out) {
        if (!s.active && !s.clearLine && !s.cabin) return;
        s.shade.submit(poses, out);
        poses.pushPose();
        poses.translate(.5F, 0F, .5F);
        poses.rotateDegrees(Axis.YP, s.yaw);
        poses.scale(1 / 16F, 1 / 16F, 1 / 16F);
        var metal = RenderTypes.entitySolid(LiquidMesh.SPRITE);
        if (s.active) {
            poses.pushPose();
            poses.translate(0, s.mast, 0);
            var head = s.eye.relativeTo(0, s.mast, 0);
            out.submitCustomGeometry(poses, metal, (p, mesh) -> crown(s,head,p,mesh));
            for (int side = -1; side <= 1; side += 2) {
                poses.pushPose();
                poses.translate(side * TRACK, 11.34F, GondolaRig.REAR + s.takeUp);
                poses.rotateDegrees(Axis.XP, side * s.arm);
                var wheel = head.relativeTo(side * TRACK, 11.34F, GondolaRig.REAR + s.takeUp).pitched(side * s.arm);
                if (s.close)
                    out.submitCustomGeometry(poses, metal, (p, mesh) -> HaulWheel.draw(wheel,p,mesh,s.stationLight,true));
                // The outboard flange shares exactly the rotation of the
                // recessed sheave. Its exposed cheek faces the access road.
                float offset = side * (7.05F - TRACK);
                poses.translate(offset, 0, 0);
                var flange = wheel.relativeTo(offset, 0, 0);
                out.submitCustomGeometry(poses, metal, (p, mesh) -> HaulWheel.draw(flange,p,mesh,s.stationLight,s.close));
                poses.popPose();
            }
            poses.popPose();
        }
        if (s.clearLine) out.submitCustomGeometry(poses, metal, (p, mesh) -> wires(s, p, mesh));
        if (s.cabin) {
            if (s.relay != null) out.submitCustomGeometry(poses, metal, (p,mesh) ->
                    RopeTurnRenderer.fork(s.relay, s.eye, p, mesh, s.cabinLight, 0, -16, 0));
            poses.translate(s.x, s.y - s.drop, s.z);
            var hook = s.eye.relativeTo(s.x, s.y - s.drop, s.z);
            out.submitCustomGeometry(poses, metal, (p, mesh) -> grip(s,hook,p,mesh));
            poses.rotateDegrees(Axis.XP, s.angle);
            var basket = hook.pitched(s.angle);
            out.submitCustomGeometry(poses, metal, (p, mesh) -> cage(s,basket,p,mesh));
            if (s.load != null) freight(s,poses,out);
        }
        poses.popPose();
    }

    private static void freight(State s, PoseStack poses, SubmitNodeCollector out) {
        var load = s.load;
        var ongoing = s.approach;
        var g = s.relay;
        float spacing = g == null ? CableFeed.lane(s.loading) : g.saddle();
        if (g != null && spacing == 0) {
            // Match the adjacent table until the saddle crosses the floor.
            poses.translate(g.x()-s.x, g.y()-16-s.y+s.drop, g.z()-s.z);
            poses.rotateDegrees(Axis.YP, g.yaw());
            CarriedPart.bed(s.item, poses, out, s.cabinLight, g.width(), RelayGrip.HEAD, s.upright);
            return;
        }
        float centre = ongoing == null ? load.seat() + 9.94F : ongoing.centre();
        if (g != null) poses.translate(0, g.y()-16-s.y+s.drop+centre, 0);
        else if (s.loading < 1)
            poses.translate(s.x * (spacing - 1),
                    s.entryY + centre - s.y + s.drop, -16 * (1 - s.loading) - s.z);
        else poses.translate(0, load.seat(), 0);
        if (ongoing != null) {
            poses.rotateDegrees(Axis.YP, ongoing.yaw());
            poses.rotateDegrees(Axis.XP, ongoing.pitch());
            poses.scale(ongoing.x(), ongoing.y(), ongoing.z());
        } else {
            poses.rotateDegrees(Axis.YP, 90);
            poses.rotateDegrees(Axis.XP, load.pitch());
            poses.scale(load.scale(), load.scale(), load.scale());
        }
        for (int i = 0; i < load.layers(); i++) {
            poses.pushPose();
            poses.translate(s.cx, s.cy, s.cz + load.centre(i)*spacing);
            s.item.submit(poses, out, s.cabinLight, OverlayTexture.NO_OVERLAY, 0);
            poses.popPose();
        }
    }

    private static void bar(SolidView eye, PoseStack.Pose p, VertexConsumer mesh, int light,
                            float x, float y, float z, float X, float Y, float Z, int cap, int face) {
        LiquidMesh.solid(eye, p, mesh, light, x, y, z, X, Y, Z, cap, face, 0xFF263045);
    }

    /// The two brass slippers ride in a common slot on the top joint.
    /// Its travel is only 0.38 pixels, so the wheel never enters the cage.
    private static void crown(State s, SolidView eye, PoseStack.Pose p, VertexConsumer v) {
        int light = s.stationLight;
        int key = s.drive ? 0xFFB97843 : 0xFF3C998F;
        var lens = s.flag;
        int pilot = lens.light(light);
        bar(eye,p,v,light,-.61F,10.62F,-7.15F,.61F,14.74F,-5.1F,0xFF7B9CA6,0xFF354863);
        float z = GondolaRig.REAR + s.takeUp;
        bar(eye,p,v,light,-7.43F,10.99F,z-.33F,7.43F,11.69F,z+.33F,0xFFBAC5B9,0xFF536675);
        bar(eye,p,v,pilot,-.72F,15.62F,-6.68F,.72F,15.85F,-5.03F,lens.top(),lens.side());
        for (int sign = -1; sign <= 1; sign += 2) {
            float x = sign * TRACK;
            float a = sign * 5.54F;
            bar(eye,p,v,light,a-.76F,9.88F,-7.4F,a+.76F,10.38F,-3.31F,0xFF79909C,0xFF344961);
            bar(eye,p,v,light,a-.66F,10.38F,z-.88F,a+.66F,12.16F,z+.88F,0xFFEDBC79,0xFF8A573E);
            if (!s.close) bar(eye,p,v,light,x-.7F,9.29F,z-1.92F,x+.7F,13.45F,z+1.92F,0xFF95AAB4,0xFF846546);
            if (s.drawLead) wire(s,p,v,light,light,x,z,13.5F,0,13.5F,s.mast,
                    thickness(s,x,13.5F+s.mast,z),thickness(s,x,13.5F+s.mast,0),0,1);
            if (s.close) {
                // A polished ram disappears into the stationary damper.
                // Its two copper collars close up as the car reaches midspan.
                bar(eye,p,v,light,a-.32F,10.99F,z+.88F,a+.32F,11.69F,-3.17F,0xFFBDD1CD,0xFF72868C);
                bar(eye,p,v,light,a-.51F,10.86F,z+.88F,a+.51F,11.82F,z+1.1F,0xFFFFD88C,0xFFA2613D);
                bar(eye,p,v,light,a-.59F,10.75F,-3.75F,a+.59F,11.95F,-1.42F,0xFF637B8F,0xFF2B4257);
                bar(eye,p,v,light,a-.65F,10.68F,-3.72F,a+.65F,12.04F,-3.19F,0xFFF6BF7A,0xFFA3613A);
                bar(eye,p,v,light,a-.38F,12.16F,z-.66F,a+.38F,12.42F,z+.47F,0xFFB6DDD4,0xFF24726D);
            }
            // The drive and idler key is paint, not a second work light.
            bar(eye,p,v,sign < 0 ? light : pilot,x-1.37F,14.96F,7.09F,x+1.37F,15.81F,7.24F,
                    sign < 0 ? key : lens.top(),sign < 0 ? key : lens.side());
        }
        bar(eye,p,v,pilot,-1.13F,14.97F,7.745F,1.13F,15.71F,7.86F,lens.top(),lens.side());
    }

    /// The grip remains on the haul wire while the winch lowers the sling.
    /// Cutaway planes may remove the machine room, but not the lower cage.
    private static void grip(State s, SolidView eye, PoseStack.Pose p, VertexConsumer v) {
        int light = s.cabinLight;
        float available = s.ceiling - s.y + s.drop;
        if (s.drop > .16F) {
            float stop = Math.min(s.drop, available - .1F);
            for (int sign = -1; sign <= 1; sign += 2) {
                float x = sign * .63F;
                bar(eye,p,v,light,x-.12F,.05F,-.13F,x+.12F,stop,.13F,0xFFC9DAD4,0xFF778F9A);
            }
        }
        if (available > s.drop + 1.1F) {
            bar(eye,p,v,light,-.92F,s.drop-.65F,-1.53F,.92F,s.drop+.69F,1.53F,0xFFA4BAB8,0xFF415D70);
            if (s.detail) for (int sign = -1; sign <= 1; sign += 2) {
                float z = .91F * sign;
                bar(eye,p,v,light,-1.03F,s.drop-.35F,z-.32F,1.03F,s.drop+.97F,z+.32F,0xFFEDBC71,0xFF985C37);
            }
        }
        bar(eye,p,v,light,-.91F,-1.13F,-.91F,.91F,.31F,.91F,0xFFFAD58C,0xFF956437);
    }

    private static void cage(State s, SolidView eye, PoseStack.Pose p, VertexConsumer v) {
        int light = s.cabinLight;
        int upper = s.amber ? 0xFFFFDB8A : 0xFFB0EAD5;
        int side = s.amber ? 0xFFC77939 : 0xFF338E8D;
        bar(eye,p,v,light,-.38F,-2.5F,-.38F,.38F,-1.13F,.38F,0xFF8F9C9D,0xFF446170);
        bar(eye,p,v,light,-2.96F,-3.34F,-.44F,2.96F,-2.5F,.44F,upper,side);
        // The teal single seal or split copper tab is the shipping
        // ticket. Keep it on the crosshead above the moving goods.
        if (s.detail && s.slip != DispatchSlip.NONE) {
            if (s.slip == DispatchSlip.KIT) {
                for (int sign = -1; sign <= 1; sign += 2) {
                    float x = sign*1.69F;
                    bar(eye,p,v,light,x-.48F,-3.42F,-.51F,x+.48F,-2.38F,.51F,0xffffcb8c,0xffbe6e37);
                }
            } else bar(eye,p,v,light,-2.38F,-3.42F,-.51F,2.38F,-2.38F,.51F,0xff8debdb,0xff3eada2);
        }
        if (s.openFloor) {
            bar(eye,p,v,light,-2.98F,-11,-2.98F,-2.29F,-10,2.98F,0xFF81969D,0xFF344B63);
            bar(eye,p,v,light,2.29F,-11,-2.98F,2.98F,-10,2.98F,0xFF81969D,0xFF344B63);
        } else bar(eye,p,v,light,-2.98F,-11,-2.98F,2.98F,-10,2.98F,0xFF81969D,0xFF344B63);
        for (int sign = -1; sign <= 1; sign += 2) {
            float x = sign * 2.62F, z = sign * 2.67F;
            bar(eye,p,v,light,x-.35F,-4.28F,-.37F,x+.35F,-3.34F,.37F,0xFF91ABA9,0xFF526576);
            bar(eye,p,v,light,-2.93F,-10,z-.31F,2.93F,-8.83F,z+.31F,upper,side);
            if (s.detail) {
                for (int end = -1; end <= 1; end += 2) brace(eye,p,v,light,x,end);
                // Folded sockets carry the underside. The exposed lock grows
                // one notch for each group of four *actual* pieces on board.
                bar(eye,p,v,light,x-.36F,-9.99F,-2.335F,x+.36F,-8.86F,2.335F,0xFFABBFBB,0xFF374F65);
                for (int notch = 0; notch < s.latch; notch++) {
                    float mark = -.47F * 3 + .94F * notch;
                    bar(eye,p,v,light,x-.405F,-9.67F,mark-.33F,x+.405F,-9.16F,mark+.33F,upper,upper);
                }
                bar(eye,p,v,light,x-.325F,-4.32F,-.5F,x+.325F,-3.45F,.5F,0xFFFFDA8E,0xFFB9703D);
                bar(eye,p,v,light,-1.12F,-10.8F,z-.25F,1.12F,-9.8F,z+.25F,0xFFFDE4A2,0xFF596673);
            } else {
                bar(eye,p,v,light,x-.28F,-9.99F,-.32F,x+.28F,-4.28F,.32F,0xFF99B2B3,0xFF506578);
            }
        }
        if (s.freight && s.load == null)
            bar(eye,p,v,light,-2.15F,-10,-2.11F,2.15F,-5.57F,2.11F,0xFFF7DDA4,0xFF937444);
    }

    /// Angled struts afford an unobstructed 4.45px window for the item.
    private static void brace(SolidView eye, PoseStack.Pose p, VertexConsumer v, int light, float x, int end) {
        final float slope = end * (2.1F / (9.08F - 4.14F));
        final float normal = .92F;
        double side = eye.z() - end * .14F + (eye.y() + 4.14F) * slope;
        for (int face = 2; face < 6; face++) {
            var q = LiquidMesh.FACES[face];
            if (q[4] != 0 ? q[4] * (eye.x() - x) <= .24F : q[6] * side <= .235F) continue;
            for (int k = 0; k < 4; k++) {
                int corner = q[k];
                boolean high = (corner & 2) != 0;
                float z = end * (high ? .14F : 2.24F) + ((corner & 4) == 0 ? -.235F : .235F);
                v.addVertex(p,x + ((corner & 1) == 0 ? -.24F : .24F),high ? -4.14F : -9.08F,z)
                        .setColor(face == 2 || face == 4 ? 0xFF485F73 : 0xFF97AFAE)
                        .setUv(LiquidMesh.WHITE,LiquidMesh.WHITE)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                        .setNormal(p,q[4],q[6]*normal*slope,q[6]*normal);
            }
        }
    }

    private static void wires(State s, PoseStack.Pose pose, VertexConsumer mesh) {
        var route = RopeProfile.of(s.span);
        float previous = -1, left = 0, right = 0;
        int from = 0;
        for (int i = 0; i < route.segments(); i++) {
            float z0 = route.z(i), z1 = route.z(i + 1);
            float y0 = route.y(i), y1 = route.y(i + 1);
            if (y0 > s.ceiling && y1 > s.ceiling) continue;
            float slope = route.slope(i), normal = route.normal(i);
            if (y0 > s.ceiling || y1 > s.ceiling) {
                float cut = z0 + (z1 - z0) * ((s.ceiling - y0) / (y1 - y0));
                if (y0 > s.ceiling) { z0 = cut; y0 = s.ceiling; }
                else { z1 = cut; y1 = s.ceiling; }
                if (z0 >= z1) continue;
                slope = (y1 - y0) / Math.max(.001F, z1 - z0);
                normal = RopeProfile.inverseLength(slope);
            }
            // At a shared knot even the distant silhouette has identical
            // width and lighting on both sides of the seam.
            if (z0 != previous) {
                left = thickness(s, -TRACK, y0, z0);
                right = thickness(s, TRACK, y0, z0);
                from = spanLight(s, z0);
            }
            int to = spanLight(s, z1);
            float nextLeft = thickness(s, -TRACK, y1, z1);
            float nextRight = thickness(s, TRACK, y1, z1);
            wire(s, pose, mesh, from, to, -TRACK, z0, y0, z1, y1, 0, left, nextLeft, slope, normal);
            wire(s, pose, mesh, from, to, TRACK, z0, y0, z1, y1, 0, right, nextRight, slope, normal);
            from = to;
            previous = z1;
            left = nextLeft;
            right = nextRight;
        }
    }

    /// Both ropes meet their drums under the local lighting at either end.
    private static int spanLight(State s, float z) {
        if (s.stationLight == s.terminalLight) return s.stationLight;
        float t = z / (s.span.run() * 16);
        return LightCoordsUtil.smoothWeightedBlend(s.stationLight, s.terminalLight, 0, 0, 1 - t, t, 0, 0);
    }

    /// Equal end sections share four vertices exactly, with no caps or little
    /// copper bands per block. Dark seats and a narrow upper glint read at dusk.
    private static float thickness(State s, float x, float y, float z) {
        double dx = (s.eye.x() - x) / 16, dy = (s.eye.y() - y) / 16, dz = (s.eye.z() - z) / 16;
        return GondolaRig.thread(dx * dx + dy * dy + dz * dz);
    }

    private static void wire(State s, PoseStack.Pose pose, VertexConsumer mesh, int from, int to,
                             float x, float z0, float y0, float z1, float y1, float shift,
                             float start, float end, float slope, float normal) {
        double t = (s.eye.z() - z0) / (z1 - z0);
        int faces = SolidView.strand(s.eye.x() - x, s.eye.y() - shift, t,
                y0, y1, start, end, s.ceiling - shift);
        for (; faces != 0; faces &= faces - 1) {
            int face = Integer.numberOfTrailingZeros(faces);
            var quad = LiquidMesh.FACES[face];
            int fixed = face == 0 ? 0xFF192A42 : face == 1 ? 0xFFE1E7D5 : 0;
            float ny = quad[5] * normal;
            for (int i = 0; i < 4; i++) {
                int v = quad[i];
                float gauge = (v & 4) == 0 ? start : end;
                int rgb = fixed != 0 ? fixed : FreightSight.shoulder(gauge, (v & 2) != 0);
                float y = ((v & 4) == 0 ? y0 : y1) + ((v & 2) == 0 ? -gauge : gauge);
                y = Math.min(y, s.ceiling - shift);
                mesh.addVertex(pose, x + ((v & 1) == 0 ? -gauge : gauge), y, (v & 4) == 0 ? z0 : z1)
                        .setColor(rgb).setUv(LiquidMesh.WHITE, LiquidMesh.WHITE)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight((v & 4) == 0 ? from : to)
                        .setNormal(pose, quad[4], ny, -slope * ny);
            }
        }
    }
}
