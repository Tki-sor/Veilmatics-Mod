package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MinecartRenderer;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Native rail interpolation and suspension; the shell's baked sight glass
/// reads the recorded cargo band, not an unmetered second tank.
@EventBusSubscriber(modid=Veilmatics.MOD_ID,value=Dist.CLIENT)
public final class RailTankRenderer {
    private RailTankRenderer(){}
    @SubscribeEvent static void register(RegisterEvent e){
        e.register(ClientRegistries.ENTITY_RENDERER,ContentRegistry.RAIL_TANK_CART.getId(),
                ()->(EntityRendererProvider<AbstractMinecart>)c->new MinecartRenderer(c,ModelLayers.MINECART));
    }
}
