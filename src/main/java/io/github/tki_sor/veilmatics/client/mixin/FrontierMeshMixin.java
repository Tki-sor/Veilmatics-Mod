package io.github.tki_sor.veilmatics.client.mixin;

import io.github.tki_sor.veilmatics.client.FrontierSpawn;
import net.minecraft.client.Minecraft;
import net.minecraft.client.SectionUpdateTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.core.SectionPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(LevelExtractor.class)
abstract class FrontierMeshMixin {
    // Delay only *uncompiled* distant sections. Returning false leaves their
    // dirty bit set, so the regular renderer picks them up once the floor is ready.
    @Redirect(method = "extract", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/SectionUpdateTracker;hasAllNeighbors(Lnet/minecraft/client/multiplayer/ClientLevel;J)Z"))
    private boolean veilmaticsNearFirst(SectionUpdateTracker tracker, ClientLevel level, long node) {
        var mc = Minecraft.getInstance();
        if (FrontierSpawn.loading(mc.getSingleplayerServer()) && mc.player != null) {
            var player = mc.player.blockPosition();
            var camera = mc.gameRenderer.mainCamera().blockPosition();
            if (node != SectionPos.asLong(camera) &&
                    (Math.abs(SectionPos.x(node) - (player.getX() >> 4)) > 1
                    || Math.abs(SectionPos.z(node) - (player.getZ() >> 4)) > 1
                    || Math.abs(SectionPos.y(node) - (player.getY() >> 4)) > 1)) return false;
            if (node == SectionPos.asLong(player.below()) && tracker.hasAllNeighbors(level, node)) {
                FrontierSpawn.meshing();
                return true;
            }
        }
        return tracker.hasAllNeighbors(level, node);
    }
}
