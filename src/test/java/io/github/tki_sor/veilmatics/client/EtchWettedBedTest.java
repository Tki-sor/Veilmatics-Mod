package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.EtchBathLayout;
import io.github.tki_sor.veilmatics.server.EtchBathPlan.*;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

/// These use the actual structure-revision envelope and the same runs the renderer draws.
final class EtchWettedBedTest {
    @Test void joinedMetalAndSplitFluidHaveDifferentCrossSections() {
        var line=EtchBathLayout.read(new int[]{1,0,0,0,2, 1,0,0,8});
        assertEquals(1,line.basins().basins().size());
        var runs=EtchBathBody.capRuns(line.basins().basins().getFirst());
        assertEquals(1,runs.size());
        var joined=runs.getFirst();
        assertEquals(.15f,joined.left(.15f),1e-6);
        assertEquals(1.85f,joined.right(.15f),1e-6);
        var isolated=EtchBathLayout.read(new int[]{1,0,0,0,0, 1,0,0,0});
        var pools=isolated.basins().basins();
        assertEquals(2,pools.size());
        var left=EtchBathBody.capRuns(pools.get(0)).getFirst();
        var right=EtchBathBody.capRuns(pools.get(1)).getFirst();
        assertEquals(.85f,left.right(.15f),1e-6);
        assertEquals(1.15f,right.left(.15f),1e-6);
        assertEquals(.312f,EtchBathLayout.surface(pools.get(0),1000)-EtchBathLayout.surface(pools.get(1),0),1e-6);
    }

    @Test void notchedBedLeavesWalkwayOpenAndOnlyRealTerminalsGainBlades() {
        var layout=EtchBathLayout.read(new int[]{1,0,0,0,6|256,1,0,0,8,0,0,1,1});
        assertEquals(1,layout.electrodes().size());
        assertEquals(.5f,EtchBathLayout.JAW_CHANNEL,1e-6f);
        assertTrue(2*io.github.tki_sor.veilmatics.server.EtchGantryClearance.JAW_HALF<EtchBathLayout.JAW_CHANNEL);
        assertEquals(Side.NORTH,layout.electrodes().getFirst().side());
        var pool=layout.basins().basins().getFirst();
        for(var run:EtchBathBody.capRuns(pool)){
            assertFalse(run.z()==1&&run.x1()>1);
            assertFalse(run.z()==0&&run.x1()>1&&run.front(.15f)>1);
        }
        assertTrue(EtchBathLayout.read(new int[]{1,0,0,0,2|512}).basins().basins().isEmpty());
        assertTrue(EtchBathLayout.read(new int[]{1,0,0,0,256|512}).basins().basins().isEmpty());
    }
}
