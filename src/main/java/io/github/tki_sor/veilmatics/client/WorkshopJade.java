package io.github.tki_sor.veilmatics.client;

import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;

/// Jade constructs this entry point on both physical sides. Defer all HUD
/// types and state, including the palette, to its client-only callback.
@WailaPlugin
public final class WorkshopJade implements IWailaPlugin {
    @Override
    public void registerClient(IWailaClientRegistration registry) {
        new WorkshopJadeOverlay().register(registry);
    }
}
