package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.tki_sor.veilmatics.server.DispatchSlip;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.ConveyorGeometry;
import io.github.tki_sor.veilmatics.server.JigTableEntity;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock;
import io.github.tki_sor.veilmatics.server.PairingDrumBlock;
import io.github.tki_sor.veilmatics.server.PickerArmBlock;
import io.github.tki_sor.veilmatics.server.PickerArmEntity;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.TransportBlockEntity;
import io.github.tki_sor.veilmatics.server.WeighPanBlock;
import io.github.tki_sor.veilmatics.server.WeighPanEntity;
import io.github.tki_sor.veilmatics.simulation.ConveyorMotion;
import io.github.tki_sor.veilmatics.simulation.FittingMotion;
import io.github.tki_sor.veilmatics.simulation.press.PressRule;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/// A carrier is part of the moving tread, not another representation of the
/// stack. The same two shoes pass underneath the parcel across a turn. When
/// queued, they stay under the parcel, dark, even when the rest of the line runs.
final class BeltContact {
    private BeltContact() {}

    /// The carrier and its load share a tangent. A sorter waits at centre
    /// without promising an outlet; the winning branch turns it on departure.
    static float bearing(Direction entry, Direction exit, float progress, boolean bend, boolean hub) {
        if (!bend && !hub || entry.getAxis().isVertical()) return -exit.toYRot();
        var incoming = entry.getOpposite();
        float yaw = Mth.wrapDegrees(-incoming.toYRot());
        if (hub) return yaw * (1 - 2 * progress);
        return yaw + progress * (incoming.getClockWise() == exit ? -90F : 90F);
    }

    /// Match the wrist in world space. A sloped load rests *normal*
    /// to the belt, so part of its height becomes a horizontal offset.
    static void grasp(TransportRenderer.State s, Direction side, float weight, boolean pickup, boolean bend) {
        boolean ramp = s.tiltX != 0 || s.tiltZ != 0;
        float span = (pickup ? PickerArmRenderer.OPEN_SPAN : PickerArmRenderer.GRIP_SPAN) / 16;
        float limit = (ramp ? PickerArmRenderer.RAMP_HEIGHT : PickerArmRenderer.GRIP_HEIGHT) / 16;
        float height = Math.min(limit, s.height * span / s.span);
        s.height = Mth.lerp(weight, s.height, height);
        s.span = Mth.lerp(weight, s.span, span);
        float up = (s.shoe == null ? .004F : .008F) + height / 2;
        if (ramp) {
            up *= .70710678F;
            s.x -= weight * up * side.getStepX();
            s.z -= weight * up * side.getStepZ();
        }
        s.y += weight * (1F / 16 - up);
        if (bend) {
            s.x = Mth.lerp(weight, s.x, .5F + .25F * side.getStepX());
            s.z = Mth.lerp(weight, s.z, .5F + .25F * side.getStepZ());
            s.bearing += weight * Mth.wrapDegrees(-(pickup ? side : side.getOpposite()).toYRot() - s.bearing);
        }
    }

    /// The receiving shoe stays on its rollers while the piece above it
    /// clears the stop. Only in-flight, accepted work needs this extra pose.
    record Carrier(float x, float y, float z, float pitch, float roll, float yaw) {
        void draw(TransportRenderer.State s, PoseStack poses, SubmitNodeCollector out) {
            poses.pushPose();
            poses.translate(x, y, z);
            if (pitch != 0) poses.rotateDegrees(Axis.XP, pitch);
            if (roll != 0) poses.rotateDegrees(Axis.ZP, roll);
            if (yaw != 0) poses.rotateDegrees(Axis.YP, yaw);
            tread(s, poses, out);
            poses.popPose();
        }
    }

    /// On immediate acceptance the die is already empty. Carry its first
    /// piece across the table; the rest leave from the waiting stop. Rejoin
    /// the ordinary run before the next machine can reach for this load.
    static void receive(TransportRenderer.State s, JigTableEntity die, Direction entry, float age, int duration) {
        float slide = die.stamp() == die.dispatchedAt() ? Math.min(3.5F, .27F * duration) : 0;
        var drop = DieSlide.from(die, entry, age, slide, .5F * duration);
        if (s.shoe != null) s.waiting = new Carrier(s.x, s.y, s.z, s.tiltX, s.tiltZ, s.bearing);
        s.x = Mth.lerp(drop.reach(), drop.x() / 16, s.x);
        s.z = Mth.lerp(drop.reach(), drop.z() / 16, s.z);
        s.bearing = drop.bearing(s.bearing);
        float clearance = s.shoe == null ? .004F : .008F;
        s.y = Mth.lerp(drop.down(), drop.y() / 16 - clearance, s.y);
        s.tiltX *= drop.down();
        s.tiltZ *= drop.down();
        s.span = Mth.lerp(drop.down(), FittingMotion.Lip.WIDTH / 16, s.span);
        s.height = Mth.lerp(drop.down(), drop.height() / 16, s.height);
    }

    /// A parcel leaves at the real jaw or stop. A side pickup first
    /// finds the front gap between the tall strapping reels.
    static void unload(TransportRenderer.State s, Direction face, Direction entry, float phase,
                       float seat, boolean wrapped) {
        if (s.shoe != null) s.waiting = new Carrier(s.x, s.y, s.z, s.tiltX, s.tiltZ, s.bearing);
        boolean side = face.getAxis() != entry.getAxis();
        float gather = side ? ease(phase / .16F) : 0;
        float reach = side ? ease((phase - .06F) / .36F) : ease(2 * phase);
        float origin = side ? 0 : (8 - seat) / 16;
        s.x = Mth.lerp(reach, .5F + entry.getStepX() + origin * face.getStepX(), s.x);
        s.z = Mth.lerp(reach, .5F + entry.getStepZ() + origin * face.getStepZ(), s.z);
        float run = 8 - 16 * ((s.x - .5F) * entry.getStepX() + (s.z - .5F) * entry.getStepZ());
        float join = side ? ease((phase - .30F) / .20F) : ease((run + .2F) / 4.2F);
        if (side) {
            float slide = Mth.lerp(gather, 8 - seat, 6.13F) * (1 - join) / 16;
            s.x += face.getStepX() * slide;
            s.z += face.getStepZ() * slide;
        }
        // Rise over the last roller only after clearing the steel crimp.
        float ramp = face == entry ? 3.90F : Math.min(3.90F, seat);
        float lift = side ? ease((run + 6.7F) / 3F) : ease((run + ramp) / (ramp - 2.88F));
        float clearance = s.shoe == null ? .004F : .008F;
        s.y = Mth.lerp(lift, BandingRenderer.DECK / 16 - clearance, s.y);
        s.bearing += (1 - join) * Mth.wrapDegrees(-face.toYRot() - s.bearing);
        s.span = Mth.lerp(join, Mth.lerp(gather, BandingRenderer.span(wrapped), 2.96F) / 16, s.span);
        s.height = Mth.lerp(join, Mth.lerp(gather, BandingRenderer.height(wrapped), wrapped ? 1.83F : 1.1F) / 16, s.height);
    }

    /// The first half of a successful pull belongs to this belt. Carry
    /// the actual item across the sprung lip, leaving the belt shoe on the
    /// tread. The far side feeds under the gauge: no jump over its needle.
    static void takeOff(TransportRenderer.State s, WeighPanEntity scale, Direction entry,
                        long now, float partial, float phase, boolean hub) {
        var face = scale.getBlockState().getValue(WeighPanBlock.FACE);
        boolean throughDial = face == entry;
        float startX = .5F + entry.getStepX() + face.getStepX() * (1.75F / 16);
        float startZ = .5F + entry.getStepZ() + face.getStepZ() * (1.75F / 16);
        if (s.shoe != null) s.waiting = new Carrier(s.x, s.y, s.z, s.tiltX, s.tiltZ, s.bearing);
        float reach = ease(2 * phase);
        s.x = Mth.lerp(reach, startX, s.x);
        s.z = Mth.lerp(reach, startZ, s.z);

        // Signed distance in pixels beyond the receiving seam. A side
        // outlet stays clear of the dial posts until the load is outside.
        float run = 8 - 16 * ((s.x - .5F) * entry.getStepX() + (s.z - .5F) * entry.getStepZ());
        if (face.getAxis() != entry.getAxis()) {
            float offset = (reach - ease((run - 3.15F) / 2.85F)) * (1.75F / 16);
            s.x += offset * face.getStepX();
            s.z += offset * face.getStepZ();
        }
        float leave = ease(10 * phase);
        float join = ease((run - 3.95F) / 2);
        float bed = WeighPanRenderer.rollerBed(scale, now, partial);
        float foot = bed + WeighPanRenderer.stackHeight(scale, now, partial);
        float lip = Math.max(7.18F, bed + .4F);
        float clearance = s.shoe == null ? .004F : .008F;
        s.y = Mth.lerp(join, Mth.lerp(leave, foot, lip) / 16 - clearance, s.y);
        s.tiltX *= join;
        s.tiltZ *= join;
        float turn = throughDial ? ease((phase - .1F) * 2.5F) : reach;
        s.bearing += (1 - turn) * Mth.wrapDegrees(180 - face.toYRot() - s.bearing);
        // A hub may already turn the load in the 8 × 3.375 throat.
        // Even the diagonal of a square plate must fit between the posts.
        s.span = throughDial && hub
                ? Mth.lerp(join, Mth.lerp(leave, 7.76F / 16, 5.5F / 16), s.span)
                : Mth.lerp(reach, 7.76F / 16, s.span);
        float headroom = throughDial ? Mth.lerp(leave, 2.25F, 1.65F) : 2.25F;
        s.height = Mth.lerp(join, headroom / 16, s.height);
    }

    private static float ease(float u) {
        float t = Math.clamp(u, 0, 1);
        return t * t * (3 - 2 * t);
    }

    /// A missed delivery can be normal at a timed inlet. Require a whole
    /// standard retry on the same load. Only the end stop signals the jam:
    /// the queue behind it has no other lamps to pulse or world to inspect.
    static RunLight.Lens pressure(long tick, float partial, BlockPos at, float age, int duration) {
        return age - duration < TransportBlock.INTERVAL ? RunLight.IDLE.still()
                : RunLight.BLOCKED.at(tick, partial, at);
    }

    /// Let a press finish the previous billet. A jam at its discharge
    /// already has an amber catch there, not a second one at the feed.
    static RunLight mouth(Level level, BlockPos at, BlockState receiver,
                          TransportBlockEntity belt, float delay) {
        if (receiver.getBlock() instanceof PickerArmBlock
                && ConveyorGeometry.slope(belt.getBlockState()) != TransportBlock.Slope.UP
                && level.getBlockEntity(at) instanceof PickerArmEntity arm)
            return pickup(arm, delay);
        if (delay < TransportBlock.INTERVAL) return RunLight.IDLE;
        if (receiver.getBlock() instanceof MechanicalPressBlock && belt.plainCargo() == Items.IRON_INGOT
                && (PressWorks.stoppedAt(level, at) != null
                    || delay <= PressRule.cycleTicks(receiver.getValue(MechanicalPressBlock.UPGRADED))))
            return RunLight.IDLE;
        return RunLight.BLOCKED;
    }

    /// A held motor is dark. A wrist correcting its aim is not a full outlet.
    private static RunLight pickup(PickerArmEntity arm, float delay) {
        return switch (arm.phase()) {
            case POWER, STOP -> RunLight.OFF;
            case AIM, TAKEN, SENT -> RunLight.IDLE;
            default -> delay < 2 * PickerArmEntity.HALF ? RunLight.IDLE : RunLight.BLOCKED;
        };
    }

    /// An occupied gate can be held intentionally. A drum samples its
    /// redstone lock at the end of the stroke, as it does at delivery.
    static RunLight.Lens drive(TransportBlockEntity gate, boolean loaded, long now, float partial) {
        if (!loaded) return RunLight.IDLE.still();
        int duration = gate.travelTicks();
        float age = now - gate.receivedAt() + partial;
        if (age < duration) return RunLight.WORK.still();
        var level = gate.getLevel();
        var pos = gate.getBlockPos();
        if (level == null || !ChunkView.loaded(level, pos, 1)
                || gate.getBlockState().getBlock() instanceof PairingDrumBlock && level.hasNeighborSignal(pos))
            return RunLight.OFF.still();
        return pressure(now, partial, pos, age, duration);
    }

    static void tread(TransportRenderer.State state, PoseStack poses, SubmitNodeCollector collector) {
        var shoe = state.shoe;
        int world = state.lightCoords;
        int light = shoe.light(world);
        boolean fine = state.fine;
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, out) -> {
            // Flush top faces only. No full 3D frame behind a flat item.
            float x = ConveyorMotion.SHOE_X, z = ConveyorMotion.SHOE_Z;
            int bed = state.item instanceof DeckCutout icon && icon.stamped() ? 0xff4b646b : 0xff172831;
            LiquidMesh.cap(pose, out, world, -x, .004F, -z, x, z, bed);
            if (fine) {
                LiquidMesh.cap(pose, out, world, -.244F, .005F, -.124F, -.203F, .124F, 0xff445963);
                LiquidMesh.cap(pose, out, world, .203F, .005F, -.124F, .244F, .124F, 0xff445963);
            }
            if (state.slip == DispatchSlip.NONE)
                LiquidMesh.cap(pose, out, light, -.246F, .007F, -.103F, -.203F, .035F, shoe.side());
            else DispatchPaper.draw(state.slip, pose, out, world, .0625F);
            LiquidMesh.cap(pose, out, light, .203F, .007F, -.103F, .246F, .035F, shoe.side());
        });
    }
}
