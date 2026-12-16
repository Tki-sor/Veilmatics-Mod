package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.ConveyorGeometry;
import io.github.tki_sor.veilmatics.server.LandingHeadBlock;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock;
import io.github.tki_sor.veilmatics.server.BeltCrown;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.TransportBlockEntity;
import io.github.tki_sor.veilmatics.server.RopeLoaderBlock;
import io.github.tki_sor.veilmatics.server.RopeLoaderEntity;
import io.github.tki_sor.veilmatics.simulation.CableFeed;
import io.github.tki_sor.veilmatics.simulation.ConveyorMotion;
import io.github.tki_sor.veilmatics.simulation.LiftKinematics;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class TransportRenderer implements BlockEntityRenderer<TransportBlockEntity, TransportRenderer.State> {
    private static final float SCALE = .4F;
    private final ItemModelResolver models;

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.TRANSPORT.getId(),
                () -> (BlockEntityRendererProvider<TransportBlockEntity, State>) TransportRenderer::new);
    }

    private TransportRenderer(BlockEntityRendererProvider.Context context) {
        models = context.itemModelResolver();
    }

    public static final class State extends BlockEntityRenderState {
        final ItemStackRenderState item = new ItemStackRenderState();
        float x, y, z, tiltX, tiltZ, thicknessOffset;
        float stopLift;
        float shoeAngle;
        boolean fine;
        @org.jspecify.annotations.Nullable BeltSkin rollers;
        RunLight.@org.jspecify.annotations.Nullable Lens shoe;
        RunLight.@org.jspecify.annotations.Nullable Lens brake;
        @org.jspecify.annotations.Nullable PairingDrumFace drum;
        @org.jspecify.annotations.Nullable LotGateFace lot;
        int stopSlope;
        Direction stopDirection;
        Direction pusher;
        float throwDistance, hubY, ejectLift, scale;
        boolean push, laidFlat;
        boolean carriage;
        RunLight.Lens liftLenses = RunLight.OFF.still();
        Direction fork;
        float forkOffset;
        LandingTicket ticket;
        Direction stamped;
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(TransportBlockEntity entity, State state, float partialTicks,
                                   Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(entity, state, partialTicks, camera, overlay);
        state.item.clear();
        state.stopLift = 0;
        state.shoe = null;
        state.rollers = null;
        state.brake = null;
        state.drum = null;
        state.lot = null;
        state.push = false;
        state.ejectLift = 0;
        state.carriage = false;
        state.fork = null;
        if (state.ticket != null) state.ticket.clear();
        state.stamped = null;
        var level = entity.getLevel();
        if (level == null || entity.getBlockPos().getY() > WorkshopCutaway.ceiling()) return;
        var key = entity.intakeMark();
        if ((key != null || entity.getBlockState().getBlock() instanceof LandingHeadBlock)
                && entity.getBlockPos().closerToCenterThan(camera, 18)) {
            var sample = key != null ? key : entity.landingSample();
            if (key != null) state.stamped = TransportBlock.output(entity.getBlockState());
            if (sample != null) {
                if (state.ticket == null) state.ticket = new LandingTicket();
                state.ticket.extract(sample, models, level, TransportBlock.output(entity.getBlockState()));
            }
        }
        var cargo = entity.cargo();
        if (entity.getBlockState().is(ContentRegistry.PAIRING_DRUM.get())) {
            state.drum = PairingDrumFace.capture(entity, camera, !cargo.isEmpty(), level.getGameTime(), partialTicks);
        }
        if (entity.getBlockState().is(ContentRegistry.LOT_GATE.get()))
            state.lot = LotGateFace.capture(entity, camera, !cargo.isEmpty(), level.getGameTime(), partialTicks);
        if (cargo.isEmpty()) return;
        models.updateForTopItem(state.item, cargo, ItemDisplayContext.FIXED, level, null, 0);

        /// 分流器到交割时才选出口，货物从真实入口移至盘心等待。
        boolean splitter = entity.getBlockState().is(ContentRegistry.SPLITTER.get())
                || BeltCrown.centered(level, entity.getBlockPos(), entity.getBlockState());
        Direction entry = entity.entrySide();
        Direction exit = TransportBlock.output(entity.getBlockState());
        float age = (level.getGameTime() - entity.receivedAt()) + partialTicks;
        float progress = Math.clamp(age / entity.travelTicks(), 0F, 1F);
        var block = entity.getBlockState();
        boolean fromSorter = false, fromPress = false;
        float loaderY = Float.NaN;
        if (progress < 1 && entry.getAxis().isHorizontal()) {
            var source = entity.getBlockPos().relative(entry);
            if (grade(block, entry) > 0) source = source.above();
            var feeder = level.getBlockState(source);
            if (feeder.getBlock() instanceof RopeLoaderBlock
                    && feeder.getValue(RopeLoaderBlock.FACING) == entry.getOpposite()
                    && level.getBlockEntity(source) instanceof RopeLoaderEntity dock)
                loaderY = CableFeed.pan(dock.scale(level.getGameTime(), partialTicks)) / 16F;
            fromSorter = feeder.getBlock() instanceof TransportBlock.Splitter
                    || BeltCrown.centered(level, source, feeder);
            // Keep custom side outlets legal: only an open throat shows the lower die.
            fromPress = feeder.getBlock() instanceof MechanicalPressBlock
                    && feeder.getValue(MechanicalPressBlock.FACING).getAxis() == entry.getAxis()
                    && cargo.is(ContentRegistry.IRON_PLATE.get());
        }
        progress = fromPress ? ConveyorMotion.discharge(progress, splitter)
                : ConveyorMotion.position(progress, fromSorter || Float.isFinite(loaderY), splitter);
        state.scale = fromPress && progress < 0 ? SCALE - .32F * progress : SCALE;
        if (progress < 0 && Float.isFinite(loaderY))
            state.scale += (-2 * progress) * (CableFeed.TRAY / 16F - SCALE);
        state.tiltX = state.tiltZ = 0F;
        var bounds = state.item.getModelBoundingBox();
        state.laidFlat = ConveyorMotion.laidFlat(bounds.maxX - bounds.minX,
                bounds.maxY - bounds.minY, bounds.maxZ - bounds.minZ);
        // Use the same pose for the bottom contact, ramp lips and end stops.
        // A sprite turned 90 degrees around X rests on maxZ, a sheet on minY.
        state.thicknessOffset = (float) (state.laidFlat ? -bounds.minY : bounds.maxZ) * state.scale + .004F;
        float halfX = state.scale * (float) Math.max(-bounds.minX, bounds.maxX);
        float halfZ = state.scale * (float) (state.laidFlat ? Math.max(-bounds.minZ, bounds.maxZ)
                : Math.max(-bounds.minY, bounds.maxY));
        // A car reaching the end of its paid stroke can wait either for the
        // motor or for a floor. A stationary car alone cannot tell us which.
        if (block.getBlock() instanceof LandingHeadBlock || block.getBlock() instanceof TransportBlock.Lift)
            state.liftLenses = (age >= 0 && age < entity.travelTicks() ? RunLight.WORK : RunLight.OFF).still();
        if (block.getBlock() instanceof LandingHeadBlock) {
            // The landing, not the lift, knows the selected floor after a successful
            // hand-off. Carry the parcel from the actual shaft out over the rollers.
            var receiver = level.getBlockState(entity.getBlockPos().relative(exit));
            boolean through = receiver.getBlock() instanceof TransportBlock
                    && ConveyorGeometry.admits(receiver, exit, false, false);
            float extent = exit.getAxis() == Direction.Axis.X ? halfX : halfZ;
            float offset = LiftKinematics.catchOffset(progress);
            if (!through) {
                float contact = ConveyorMotion.terminal(1F, extent, false);
                offset = ConveyorMotion.coast(offset + .5F, contact) - .5F;
                state.stopDirection = exit;
                state.stopSlope = 0;
                state.stopLift = ConveyorMotion.rollerLift(age, entity.travelTicks());
                // The head owns the parcel only once the shaft motor paid
                // for it. A raised detent means this *outlet* is waiting.
                if (state.stopLift > 0)
                    state.brake = level.hasChunkAt(entity.getBlockPos().relative(exit))
                            ? BeltContact.pressure(level.getGameTime(), partialTicks, entity.getBlockPos(),
                                    age, entity.travelTicks()) : RunLight.OFF.still();
            }
            state.carriage = true;
            state.fork = exit;
            state.forkOffset = offset;
            state.x = .5F + offset * exit.getStepX();
            state.y = LiftKinematics.forkHeight(offset);
            state.z = .5F + offset * exit.getStepZ();
            if (through && offset > .25F) {
                int next = grade(receiver, exit.getOpposite());
                if (next > 0) incline(state, exit, extent, .5F-offset, 0, next);
            }
            return;
        }
        if (fromPress && progress < .25F) {
            float radius = entry.getAxis() == Direction.Axis.X ? halfX : halfZ;
            float height = ConveyorMotion.ejectLift(progress, radius);
            float release = ConveyorMotion.ejectReturn(progress);
            state.pusher = entry.getOpposite();
            state.hubY = ConveyorMotion.DIE + (grade(block, entry) > 0 ? 1 : 0);
            state.throwDistance = Math.min(.35F, progress + .5F) * release;
            state.ejectLift = height * release;
        }
        if (fromSorter && progress < .2F) {
            // Drive only the outlet that actually accepted this item. Adjacent sorters
            // can select different branches in the same tick. No new packet or timer.
            state.pusher = entry.getOpposite();
            state.hubY = ConveyorMotion.DECK + (grade(block, entry) > 0 ? 1 : 0);
            state.push = true;
            state.throwDistance = progress + .5F;
        }
        if (progress < 0F) {
            state.x = .5F + entry.getStepX() * (.5F - progress);
            state.z = .5F + entry.getStepZ() * (.5F - progress);
            int entryGrade = grade(block, entry);
            state.y = ConveyorMotion.DECK + (entryGrade > 0 ? 1F : 0F);
            if (fromPress) state.y = state.hubY + state.ejectLift;
            if (Float.isFinite(loaderY)) state.y += (-2 * progress) * (loaderY - ConveyorMotion.DECK);
            if (entryGrade != 0) {
                float radius = entry.getAxis() == Direction.Axis.X ? halfX : halfZ;
                if (-progress < radius) incline(state, entry.getOpposite(), radius, -progress, 0, -entryGrade);
            }
            return;
        }
        boolean bend = !splitter && exit.getAxis().isHorizontal() && entry.getAxis().isHorizontal()
                && entry.getAxis() != exit.getAxis();
        if (bend) progress = ConveyorMotion.turn(progress);
        boolean moving = age < entity.travelTicks();
        boolean belt = block.is(ContentRegistry.BELT.get()) && !splitter;
        if (progress >= .5F && (belt
                || block.is(ContentRegistry.LOT_GATE.get())
                || entity.getBlockState().is(ContentRegistry.PAIRING_DRUM.get()))) {
            int rise = grade(entity.getBlockState(), exit);
            var next = entity.getBlockPos().relative(exit);
            if (rise > 0) next = next.above();
            var receiver = level.getBlockState(next);
            boolean down = receiver.isAir();
            if (down) receiver = level.getBlockState(next.below());
            if (state.lot != null && state.lot.order().paused()) {
                float extent = exit.getAxis() == Direction.Axis.X ? halfX : halfZ;
                progress = Math.min(progress, Math.max(.5F, .88F - extent));
            } else if (!(receiver.getBlock() instanceof TransportBlock) || !ConveyorGeometry.admits(receiver, exit, down, false)) {
                float extent = exit.getAxis() == Direction.Axis.X ? halfX : halfZ;
                float stop = ConveyorMotion.terminal(1F, extent, bend);
                progress = ConveyorMotion.coast(progress, stop);
                moving &= progress < stop;
                state.stopDirection = exit;
                state.stopSlope = rise;
                state.stopLift = ConveyorMotion.rollerLift(age, entity.travelTicks());
                if (belt && state.stopLift > 0)
                    state.brake = level.getChunkSource().hasChunk(next.getX() >> 4, next.getZ() >> 4)
                            ? BeltContact.pressure(level.getGameTime(), partialTicks, entity.getBlockPos(),
                                    age, entity.travelTicks()) : RunLight.OFF.still();
            }
        }
        if (block.is(ContentRegistry.BELT.get())) {
            double range = entity.getBlockPos().distToCenterSqr(camera);
            state.fine = range < 16 * 16;
            if (moving && age >= 0 && range < 26 * 26)
                state.rollers = BeltSkin.moving(level, entity.getBlockPos(), block);
            if (belt && (entry.getAxis().isHorizontal() || progress >= .5F))
                BeltContact.take(state, entry, exit, progress, bend, moving);
        }
        Direction side = splitter || progress < 0.5F ? entry : exit;
        float offset = Math.abs(progress - 0.5F);
        float beltHeight = ConveyorMotion.DECK;
        float center = exit.getAxis().isVertical() ? 0.5F : beltHeight;
        state.x = 0.5F + side.getStepX() * offset;
        state.z = 0.5F + side.getStepZ() * offset;
        if (bend) {
            // Quarter circle tangent to both belt centres at the shared block boundaries.
            float a = ConveyorMotion.cornerOffset(progress);
            float b = ConveyorMotion.cornerOffset(1F - progress);
            // At a ramp the parcel must rock on the actual lip of the curve, not
            // on a straight track travelling at the same fraction of a step.
            offset = progress < .5F ? a : b;
            state.x = .5F + entry.getStepX() * a + exit.getStepX() * b;
            state.z = .5F + entry.getStepZ() * a + exit.getStepZ() * b;
        }
        float edge = switch (side) {
            case UP -> 1F;
            case DOWN -> 0F;
            default -> beltHeight;
        };
        state.y = center + (edge - center) * offset * 2F;
        if (exit == Direction.UP) {
            state.carriage = true;
            boolean sideStop = block.getValueOrElse(TransportBlock.Lift.LANDINGS, 0) != 0;
            if (entry == Direction.DOWN) {
                boolean below = level.getBlockState(entity.getBlockPos().below())
                        .getValueOrElse(TransportBlock.Lift.LANDINGS, 0) != 0;
                state.y = LiftKinematics.rise(progress, below, sideStop);
            } else if (sideStop && progress >= .5F) {
                state.y = .5F + (LiftKinematics.LIP - .5F) * offset * 2F;
            }
            return;
        }
        if (side == Direction.DOWN && level.getBlockState(entity.getBlockPos().below())
                .getValueOrElse(TransportBlock.Lift.LANDINGS, 0) != 0)
            state.y += (LiftKinematics.LIP - 1F) * offset * 2F;
        if (side == Direction.DOWN && entity.getBlockState().is(ContentRegistry.BELT.get())
                && grade(entity.getBlockState(), exit) > 0) {
            /// 货物从下方升起，半程时与坡面中心的高度和倾角一致。
            float rise = progress * 2F;
            float start = level.getBlockState(entity.getBlockPos().below())
                    .getValueOrElse(TransportBlock.Lift.LANDINGS, 0) == 0 ? 0 : LiftKinematics.LIP - 1;
            state.y = start + (beltHeight + .5F - start) * rise;
            state.tiltX = -45F * rise * exit.getStepZ();
            state.tiltZ = 45F * rise * exit.getStepX();
        } else if (side.getAxis().isHorizontal() && exit.getAxis().isHorizontal()) {
            int grade = grade(block, side);
            if (grade != 0) state.y += .5F + grade * offset;
            float radius = side.getAxis() == Direction.Axis.X ? halfX : halfZ;
            float distance = .5F - offset;
            int next = grade;
            if (distance < radius) {
                var seam = entity.getBlockPos().relative(side);
                next = nextGrade(level, grade > 0 ? seam.above() : seam, side);
            }
            incline(state, side, radius, distance, grade, next);
        }
    }

    private static void incline(State state, Direction side, float radius, float distance, int grade, int next) {
        float tangent = grade;
        if (next != grade) {
            // Bridge a valley on both edges or pivot on a crest, even at a sorting hub.
            tangent = ConveyorMotion.edge(radius, distance, grade, next);
            state.y += ConveyorMotion.rise(radius, distance, grade, next, tangent);
        }
        if (tangent == 0F) return;
        float angle = (float) Math.toDegrees(Math.atan(tangent));
        state.tiltX = -angle * side.getStepZ();
        state.tiltZ = angle * side.getStepX();
    }

    private static int grade(BlockState block, Direction side) {
        var slope = block.getValueOrElse(TransportBlock.SLOPE, TransportBlock.Slope.FLAT);
        if (slope == TransportBlock.Slope.FLAT) return 0;
        Direction exit = block.getValue(TransportBlock.FACING);
        if (exit.getAxis() != side.getAxis()) return 0;
        return (exit == side) == (slope == TransportBlock.Slope.UP) ? 1 : -1;
    }

    private static int nextGrade(BlockGetter world, BlockPos seam, Direction side) {
        var adjacent = world.getBlockState(seam);
        if (adjacent.isAir()) return Math.min(0, grade(world.getBlockState(seam.below()), side));
        return Math.max(0, grade(adjacent, side));
    }

    @Override
    public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        if (state.stamped != null) showStencil(state, poses, collector);
        else if (state.ticket != null) state.ticket.draw(poses, collector, state.lightCoords);
        if (state.drum != null) state.drum.draw(poses, collector, state.lightCoords);
        if (state.lot != null) state.lot.draw(poses, collector, state.lightCoords);
        if (state.item.isEmpty()) return;
        if (state.rollers != null) state.rollers.roll(poses, collector, state.lightCoords, state.fine);
        if (state.carriage) LiftCarriage.submit(state, poses, collector);
        if (state.ejectLift > .002F) fingerLift(state, poses, collector);
        if (state.push) shuttle(state, poses, collector);
        if (state.stopLift > 0) detent(state, poses, collector);
        poses.pushPose();
        poses.translate(state.x, state.y, state.z);
        if (state.tiltX != 0F) poses.rotateDegrees(Axis.XP, state.tiltX);
        if (state.tiltZ != 0F) poses.rotateDegrees(Axis.ZP, state.tiltZ);
        if (state.shoe != null) BeltContact.tread(state, poses, collector);
        poses.translate(0, state.thicknessOffset, 0);
        if (!state.laidFlat) poses.rotateDegrees(Axis.XP, 90F);
        poses.scale(state.scale, state.scale, state.scale);
        state.item.submit(poses, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
        poses.popPose();
    }

    /// The two rails under the press open into lifting fingers. Their path comes
    /// from this accepted delivery. A blocked outlet never pumps the fingers.
    private static void fingerLift(State state, PoseStack poses, SubmitNodeCollector collector) {
        float h = state.ejectLift, z = state.throwDistance;
        int light = state.lightCoords;
        poses.pushPose();
        poses.translate(.5F, state.hubY, .5F);
        poses.rotateDegrees(Axis.YP, -state.pusher.toYRot());
        poses.translate(0, 0, -1);
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, out) -> {
            for (int i = -1; i <= 1; i += 2) {
                float x = i * .108F;
                LiquidMesh.volume(pose, out, light, x - .026F, -.012F, z - .084F, x + .026F, h * .83F, z + .026F,
                        0xFF839FA4, 0xFF546C76, 0xFF293C4D);
                LiquidMesh.volume(pose, out, light, x - .038F, h * .83F, z - .108F, x + .038F, h, z + .092F,
                        0xFFF6C08F, 0xFFAF6744, 0xFF653B2F);
            }
        });
        poses.popPose();
    }

    /// Enamel tab on the intake lip. Unlike cargo, a stencil is fixed
    /// beside the roller and scaled to a little less than four texels.
    private static void showStencil(State state, PoseStack poses, SubmitNodeCollector collector) {
        int light = state.lightCoords;
        poses.pushPose();
        poses.translate(.5F, .4375F, .5F);
        poses.rotateDegrees(Axis.YP, -state.stamped.toYRot());
        poses.translate(-.363F, 0, -.286F);
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, out) -> {
            LiquidMesh.volume(pose, out, light, -.135F, -.04F, -.17F, .135F, .034F, .18F,
                    0xFFD49050, 0xFF915135, 0xFF533531);
            LiquidMesh.volume(pose, out, light, -.12F, .034F, -.146F, .12F, .052F, .11F,
                    0xFF273941, 0xFF17242B, 0xFF0D1A23);
            LiquidMesh.volume(pose, out, light, -.058F, .034F, .126F, .058F, .05F, .154F,
                    0xFFFFE3A5, 0xFFD99B51, 0xFF7A4832);
        });
        state.ticket.drawAt(poses, collector, light, 0, .053F, -.018F, .221F);
        poses.popPose();
    }

    /// The shoes belong to the previous block's table, not to the destination ramp.
    private static void shuttle(State state, PoseStack poses, SubmitNodeCollector collector) {
        float t = state.throwDistance;
        float h = .082F * Math.clamp(Math.min((t + .04F) * 8, (.70F - t) * 5), 0F, 1F);
        float z = Math.min(.36F, t - .225F);
        int light = state.lightCoords;
        poses.pushPose();
        poses.translate(.5F, state.hubY, .5F);
        poses.rotateDegrees(Axis.YP, -state.pusher.toYRot());
        poses.translate(0, 0, -1);
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, out) -> {
            for (int i = -1; i <= 1; i += 2) {
                float x = i * .135F;
                LiquidMesh.volume(pose, out, light, x-.06F,0,z-.09F,x+.06F,h,z,
                        0xFFE59F64,0xFF966046,0xFF543B36);
                LiquidMesh.volume(pose, out, light, x-.043F,h,z-.07F,x+.043F,h+.012F,z-.025F,
                        0xFF92F1CF,0xFF50887B,0xFF315044);
            }
        });
        poses.popPose();
    }

    /// A pair of copper catches rises at the actual full outlet. Backed-up cargo stays on
    /// the slipping rollers. No polling of a remote chest, timer packet or item entity.
    private static void detent(State state, PoseStack poses, SubmitNodeCollector collector) {
        float height = ConveyorMotion.DECK + (state.stopSlope == 0 ? 0 : .5F + state.stopSlope * .405F);
        float top = height + state.stopLift * .165F;
        int light = state.lightCoords;
        var lens = state.brake;
        poses.pushPose();
        poses.translate(.5F, 0, .5F);
        poses.rotateDegrees(Axis.YP, -state.stopDirection.toYRot());
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, out) -> {
            for (int i = -1; i <= 1; i += 2) {
                float x = i * .34F;
                LiquidMesh.volume(pose, out, light, x-.075F,height-.05F,.337F,x+.075F,top,.465F,
                        lens == null ? 0xFFFCAC54 : 0xff89624b,
                        lens == null ? 0xFFB64A31 : 0xff61433a,
                        lens == null ? 0xFF603125 : 0xff362e2f);
                if (lens != null)
                    LiquidMesh.volume(pose, out, lens.light(light), x-.055F,top,.344F,x+.055F,top+.036F,.451F,
                            lens.top(), lens.side(), lens.shade());
                else
                    LiquidMesh.volume(pose, out, light, x-.047F,top,.344F,x+.047F,top+.027F,.451F,
                            0xFFFFEBA0,0xFFFFCF74,0xFFBC552D);
            }
        });
        poses.popPose();
    }
}
