package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.WorkshopCutaway;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(RenderSectionRegion.class)
abstract class CutawayRegionMixin implements WorkshopCutaway.Snapshot {
    @Shadow @Final private ClientLevel level;
    @Shadow @Final private int minSectionX;
    @Shadow @Final private int minSectionY;
    @Shadow @Final private int minSectionZ;

    // Workers must see one consistent plane for the entire mesh.
    @Unique private final int veilmatics$ceiling = WorkshopCutaway.ceiling();

    @Inject(method = "getBlockState", at = @At("HEAD"), cancellable = true)
    private void veilmatics$block(BlockPos pos, CallbackInfoReturnable<BlockState> result) {
        if (pos.getY() > veilmatics$ceiling) result.setReturnValue(Blocks.AIR.defaultBlockState());
    }

    @Inject(method = "getFluidState", at = @At("HEAD"), cancellable = true)
    private void veilmatics$fluid(BlockPos pos, CallbackInfoReturnable<FluidState> result) {
        if (pos.getY() > veilmatics$ceiling) result.setReturnValue(Fluids.EMPTY.defaultFluidState());
    }

    @Inject(method = "getBlockEntity", at = @At("HEAD"), cancellable = true)
    private void veilmatics$entity(BlockPos pos, CallbackInfoReturnable<BlockEntity> result) {
        if (pos.getY() > veilmatics$ceiling) result.setReturnValue(null);
    }

    @Override
    public void veilmatics$checkCutaway() {
        int current = WorkshopCutaway.ceiling();
        if (current == veilmatics$ceiling) return;
        int y = minSectionY + RenderSectionRegion.RADIUS;
        if (y < SectionPos.blockToSectionCoord(Math.min(current, veilmatics$ceiling))
                || y > WorkshopCutaway.lastAffectedSection(current, veilmatics$ceiling)) return;
        Minecraft client = Minecraft.getInstance();
        client.execute(() -> {
            if (client.level == level) {
                client.levelExtractor.setSectionDirty(minSectionX + RenderSectionRegion.RADIUS, y,
                                                      minSectionZ + RenderSectionRegion.RADIUS);
            }
        });
    }
}
