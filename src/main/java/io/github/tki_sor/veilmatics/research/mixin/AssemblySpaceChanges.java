package io.github.tki_sor.veilmatics.research.mixin;

import io.github.tki_sor.veilmatics.server.VoxelPlant;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/// Also catches pistons, commands, fluid updates and other mods, not just player placement.
@Mixin(LevelChunk.class)
abstract class AssemblySpaceChanges {
    @Inject(method="setBlockState",at=@At("RETURN"))
    private void veilmatics$clearanceEdited(BlockPos pos,BlockState next,int flags,CallbackInfoReturnable<BlockState> result){
        var old=result.getReturnValue();
        if(old!=null && old!=next && ((LevelChunk)(Object)this).getLevel() instanceof ServerLevel level)
            VoxelPlant.spaceChanged(level,pos);
    }
}
