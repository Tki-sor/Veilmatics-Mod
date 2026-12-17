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
            if (cart instanceof MinecartChest chest && !state.isInvisible && state.distanceToCameraSq <= 26 * 26
                    && Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(cart) instanceof Carrier renderer) {
                renderer.veilmatics$cradle().extract(chest, state);
            }
        });
    }

    private record Parts(ItemStackRenderState first, @Nullable ItemStackRenderState second,
                         int leftLamp, int rightLamp) {}
    private static final ContextKey<Parts> CUTS = new ContextKey<>(
            Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "wagon_load"));
    private final DeckIcons icons = new DeckIcons(Minecraft.getInstance().getItemModelResolver());

    private void extract(MinecartChest cart, MinecartRenderState state) {
        var load = WagonLoad.visible(cart);
        if (load == null) return;
        var a = icons.icon(load.first(), cart.level());
        if (a == null) return;
        var b = load.second() == Items.AIR ? null : icons.icon(load.second(), cart.level());
        state.setRenderData(CUTS, new Parts(a, b, tab(load.first()), tab(b == null ? load.first() : load.second())));
    }

    private static int tab(Item item) {
        if (item == ContentRegistry.WATER_CANISTER.get() || item == Items.WATER_BUCKET) return 0xFF77D6D7;
        if (item == ContentRegistry.EMPTY_CANISTER.get() || item == Items.BUCKET) return 0xFF627782;
        return 0xFFE8A85F;
    }

    /// Reuse the chest's own transform, including the exact curve tangent,
    /// banking and display offset. Never infer a second world-space pose.
    public static void draw(MinecartRenderState state, PoseStack stack, SubmitNodeCollector out, int light) {
        var parts = state.getRenderData(CUTS);
        if (parts == null || state.isInvisible) return;
        stack.pushPose();
        stack.scale(1/16f, 1/16f, 1/16f);
        out.submitCustomGeometry(stack, RenderTypes.entitySolid(LiquidMesh.SPRITE), (p, v) -> {
            LiquidMesh.volume(p, v, light, 1.35f, 13.88f, 2.75f, 14.65f, 14.85f, 13.25f,
                    0xff29404a, 0xff486271, 0xff1a2b36);
            for (int side = 0; side < 2; side++) {
                float x = 1 + side * 12.9f;
                LiquidMesh.volume(p, v, light, x, 13.92f, 2.5f, x+1.1f, 15.68f, 13.5f,
                        0xffdda267, 0xff9d6139, 0xff563631);
                LiquidMesh.volume(p, v, light, x-.03f, 15.66f, 5.7f, x+1.13f, 15.87f, 10.3f,
                        side == 0 ? parts.leftLamp() : parts.rightLamp(), 0xff325666, 0xff183446);
            }
        });
        if (parts.second() != null) {
            plate(parts.first(), stack, out, light, 5.1f, 5.4f);
            plate(parts.second(), stack, out, light, 10.9f, 5.4f);
        } else plate(parts.first(), stack, out, light, 8, 9.7f);
        stack.popPose();
    }

    private static void plate(ItemStackRenderState part, PoseStack stack, SubmitNodeCollector out,
                              int light, float x, float span) {
        stack.pushPose();
        stack.translate(x, 14.9f, 8);
        CarriedPart.rest(part, stack, out, light, span, 3.5f);
        stack.popPose();
    }
}
