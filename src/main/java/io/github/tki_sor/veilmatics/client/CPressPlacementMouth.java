package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.MachinePorts;
import io.github.tki_sor.veilmatics.server.PortalPressPlan;
import io.github.tki_sor.veilmatics.server.PressBayEntity;
import io.github.tki_sor.veilmatics.server.PressBedRoute;
import io.github.tki_sor.veilmatics.server.PressHallBed;
import net.minecraft.client.multiplayer.ClientLevel;
import org.jspecify.annotations.Nullable;

final class CPressPlacementMouth {
    private CPressPlacementMouth() {}

    /// The preview may know the ports of an empty, newly placed bed or
    /// receive them from a real retained bed. Never guess an override on a
    /// retained loose bed or flag a separate arm elsewhere in the frame.
    static PressBedRoute.@Nullable MouthConflict conflict(ClientLevel level,PortalPressPlan.Bridge bridge,
                                                            WorkshopPlan.Cell proposed) {
        for (var bay : bridge.stations()) {
            var die=bay.die();
            PressBedRoute.Die ports;
            boolean newBed=die.equals(proposed.pos())&&proposed.state().getBlock() instanceof PressHallBed
                    &&level.getBlockState(die).isAir();
            if (newBed) {
                var defaults=MachinePorts.resolve(level,die,proposed.state());
                ports=new PressBedRoute.Die(die,defaults.side(MachinePorts.Role.FEED),defaults.side(MachinePorts.Role.PRODUCT));
            } else {
                if (!level.hasChunkAt(die)||!(level.getBlockEntity(die) instanceof PressBayEntity existing)) continue;
                ports=existing.previewMouths();
            }
            if (ports==null) continue;
            var hit=PressBedRoute.mouthConflict(bridge,ports);
            if (hit!=null&&(newBed||hit.at().equals(proposed.pos()))) return hit;
        }
        return null;
    }
}
