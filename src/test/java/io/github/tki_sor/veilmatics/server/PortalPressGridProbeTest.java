package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

public final class PortalPressGridProbeTest {
    public static void main(String[] args){
        var existing=new PressCrossbarDrive.Grid(BlockPos.ZERO,Direction.WEST);
        var connectedAndShown=PortalPressRun.probeGrid(existing,true,true);
        var actualBreak=PortalPressRun.probeGrid(existing,false,true);
        var electricalOnly=PortalPressRun.probeGrid(existing,false,false);
        var needsGridPicture=PortalPressRun.probeGrid(existing,true,false);
        var missingGrid=PortalPressRun.probeGrid(null,false,false);
        if(connectedAndShown||!actualBreak||!electricalOnly||!needsGridPicture||missingGrid)
            throw new AssertionError("Only redundant visual grid reads may be removed");
        System.out.println("PORTAL_GRID_PROBE live_visible_shaft_visits=0 real_shaft_break_visits=1 electrical_only_visits=1");
    }
}
