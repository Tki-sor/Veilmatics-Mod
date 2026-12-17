package io.github.tki_sor.veilmatics.bootstrap;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

/** 客户端与专用服务器共用的模组入口。 */
@Mod(Veilmatics.MOD_ID)
public final class Veilmatics {
    public static final String MOD_ID = "veilmatics";

    public Veilmatics(IEventBus modBus) {
        ContentRegistry.register(modBus);
        io.github.tki_sor.veilmatics.server.WagonLoad.register(modBus);
    }
}
