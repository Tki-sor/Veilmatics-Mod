package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.WagonLoad;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.MinecartRenderer;
import net.minecraft.client.renderer.entity.state.MinecartRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.renderstate.RegisterRenderStateModifiersEvent;
import org.jspecify.annotations.Nullable;

/// The same deck cutouts as the assembly bench. This lives on the renderer:
/// both the cache and its model bounds are discarded on a resource reload.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class WagonCradle {
    public interface Carrier {
        WagonCradle veilmatics$cradle();
    }

    @SubscribeEvent
    public static void register(RegisterRenderStateModifiersEvent event) {
        // NeoForge clears render data AFTER extractRenderState and immediately
        // before running these modifiers. Only prepare a load on this side of it.
        event.registerEntityModifier(MinecartRenderer.class, (cart, state) -> {
            if (cart instanceof MinecartChest chest && !state.isInvisible && state.distanceToCameraSq <= 64 * 64
                    && Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(cart) instanceof Carrier renderer) {
                TipplerDisplay.extractCart(chest,state);
                if(state.distanceToCameraSq<=26*26)renderer.veilmatics$cradle().extract(chest, state);
            }
        });
    }

    private record Parts(ItemStackRenderState first, @Nullable ItemStackRenderState second,
                         int leftLamp, int rightLamp, boolean leftRaised, boolean rightRaised) {}
    private static final ContextKey<Parts> CUTS = new ContextKey<>(
            Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "wagon_load"));
    private final DeckIcons icons = new DeckIcons(Minecraft.getInstance().getItemModelResolver());

    private void extract(MinecartChest cart, MinecartRenderState state) {
        var load = WagonLoad.visible(cart);
        if (load == null) return;
        var a = icons.icon(load.first(), cart.level());
        if (a == null) return;
        var b = load.second() == Items.AIR ? null : icons.icon(load.second(), cart.level());
        state.setRenderData(CUTS, new Parts(a, b, tab(load.first()), tab(b == null ? load.first() : load.second()),
                raised(load.first(), a), raised(load.second(), b)));
    }

    private static boolean raised(Item item, @Nullable ItemStackRenderState model) {
        return item == ContentRegistry.WATER_CANISTER.get() || item == ContentRegistry.EMPTY_CANISTER.get()
                || CarriedPart.upright(item, model);
    }

    private static int tab(Item item) {
        if (item == ContentRegistry.WATER_CANISTER.get() || item == Items.WATER_BUCKET) return 0xFF77D6D7;
        if (item == ContentRegistry.EMPTY_CANISTER.get() || item == Items.BUCKET) return 0xFF627782;
        return 0xFFE8A85F;
    }

    /// Reuse the chest's own transform, including the exact curve tangent,
    /// banking and display offset. Never infer a second world-space pose.
    public static boolean draw(MinecartRenderState state, PoseStack stack, SubmitNodeCollector out, int light) {
        if(TipplerDisplay.drawCartChest(state,stack,out,light))return true;
        var parts = state.getRenderData(CUTS);
        if (parts == null || state.isInvisible) return false;
        stack.pushPose();
        stack.scale(1/16f, 1/16f, 1/16f);
        // This is still a chest minecart. Its latched insert occupies the
        // vanilla display footprint; only the two dock-certified seats open.
        out.submitCustomGeometry(stack, RenderTypes.entitySolid(LiquidMesh.SPRITE), (p, v) -> {
            LiquidMesh.volume(p, v, light, 1, 1, 1, 15, 10, 15,
                    0xff29404a, 0xff3c5968, 0xff1a2b36);
            LiquidMesh.volume(p, v, light, .88f, 7.25f, .88f, 15.12f, 8.1f, 15.12f,
                    0xffb97045, 0xff925039, 0xff4b352d);
            for (int side = 0; side < 2; side++) {
                float x = .8f + side * 13.2f;
                // This axis is transverse to the track. Both sides of a car
                // remain readable as it banks through a bend.
                LiquidMesh.volume(p,v,light,x,9.25f,1,x+1.2f,11.15f,15,
                        0xff8ba7a6,0xff416174,0xff172b39);
                LiquidMesh.volume(p,v,light,x-.12f,8.4f,6,x+1.32f,11.53f,10,
                        0xffdda267,0xff9d6139,0xff563631);
                LiquidMesh.volume(p,v,light,x-.17f,9.5f,2,x+1.37f,11.35f,5.6f,
                        parts.leftLamp(),parts.leftLamp(),0xff193a49);
                LiquidMesh.volume(p,v,light,x-.17f,9.5f,10.4f,x+1.37f,11.35f,14,
                        parts.rightLamp(),parts.rightLamp(),0xff193a49);
            }
        });
        if (parts.second() != null) {
            plate(parts.first(), stack, out, light, 4.55f, 6.6f, parts.leftRaised());
            plate(parts.second(), stack, out, light, 11.45f, 6.6f, parts.rightRaised());
        } else plate(parts.first(), stack, out, light, 8, 10.9f, parts.leftRaised());
        stack.popPose();
        return true;
    }

    private static void plate(ItemStackRenderState part, PoseStack stack, SubmitNodeCollector out,
                              int light, float z, float span, boolean raised) {
        stack.pushPose();
        stack.translate(8, 10.01f, z);
        CarriedPart.bed(part, stack, out, light, span, raised ? 8 : 4, raised);
        stack.popPose();
    }
}
