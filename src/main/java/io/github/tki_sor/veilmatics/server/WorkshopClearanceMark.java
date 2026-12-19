package io.github.tki_sor.veilmatics.server;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;

/// A one-shot locator for the person inspecting an obstruction. Never a
/// persistent overlay or a broadcast animation on every idle machine.
final class WorkshopClearanceMark {
    private WorkshopClearanceMark() {}
    static void show(ServerPlayer viewer,BlockPos pos){
        for(int i=0;i<8;i++)viewer.level().sendParticles(viewer,ParticleTypes.WAX_OFF,false,false,
                pos.getX()+((i&1)==0?.02:.98),pos.getY()+((i&2)==0?.02:.98),
                pos.getZ()+((i&4)==0?.02:.98),1,0,0,0,0);
    }
}
