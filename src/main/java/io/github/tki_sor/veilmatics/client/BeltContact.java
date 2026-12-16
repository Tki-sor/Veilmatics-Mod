package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.tki_sor.veilmatics.server.PairingDrumBlock;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.TransportBlockEntity;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;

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

    /// A missed delivery can be normal at a timed inlet. Require a whole
    /// standard retry on the same load. Only the end stop signals the jam:
    /// the queue behind it has no other lamps to pulse or world to inspect.
    static RunLight.Lens pressure(long tick, float partial, BlockPos at, float age, int duration) {
        return age - duration < TransportBlock.INTERVAL ? RunLight.IDLE.still()
                : RunLight.BLOCKED.at(tick, partial, at);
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
        if (level == null || !level.isAreaLoaded(pos, 1)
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
            LiquidMesh.cap(pose, out, world, -.223F, .004F, -.156F, .223F, .156F, 0xff172831);
            if (fine) {
                LiquidMesh.cap(pose, out, world, -.244F, .005F, -.124F, -.203F, .124F, 0xff445963);
                LiquidMesh.cap(pose, out, world, .203F, .005F, -.124F, .244F, .124F, 0xff445963);
            }
            LiquidMesh.cap(pose, out, light, -.246F, .007F, -.103F, -.203F, .035F, shoe.side());
            LiquidMesh.cap(pose, out, light, .203F, .007F, -.103F, .246F, .035F, shoe.side());
        });
    }
}
