package io.github.tki_sor.veilmatics.client;

import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;

/// Optional, presentation-only integration. Never move the player's overlay or
/// replace Jade's camera ray with the workstation's independent picking ray.
@WailaPlugin
public final class WorkshopJade implements IWailaPlugin {
    @Override
    public void registerClient(IWailaClientRegistration registry) {
        FactoryLabels.identificationAvailable();
        // The survey pointer can reach the ground while Jade still sees the
        // catwalk under the player's crosshair. Do not retarget Jade or ask
        // the server for remote data. Hide only our own unrelated block label.
        registry.addBeforeRenderCallback((box, animation, graphics, accessor) ->
                accessor instanceof BlockAccessor block && WorkshopDock.visible()
                && (SolarSetout.readingOtherTile(block.getPosition())
                    || WorkshopPlan.fittingHost() && !block.getPosition().equals(WorkshopPicking.target()))
                && net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block.getBlock())
                    .getNamespace().equals("veilmatics"));
        registry.addAfterRenderCallback((box, animation, graphics, accessor) -> {
            if (animation.showHideAlpha <= 0 || animation.alpha <= 0) return;
            var current = animation.rect;
            var expected = animation.expectedRect;
            var bounds = FactorySpace.swept(graphics.guiWidth(), graphics.guiHeight(),
                    current.getX(), current.getY(), current.getRight(), current.getBottom(),
                    expected.getX(), expected.getY(), expected.getRight(), expected.getBottom());
            if (bounds == null) return;
            // During fade-out the old tooltip is still an obstacle, not a label
            // for a new target. Keep the full machine name until it is legible.
            var pos = accessor instanceof BlockAccessor block && animation.showHideAlpha >= .85F
                    ? block.getPosition() : null;
            FactoryLabels.identification(bounds, pos);
        });
    }
}
