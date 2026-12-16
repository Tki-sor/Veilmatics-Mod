package io.github.tki_sor.veilmatics.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/// Jade writes this one optional line in two places, one of them after
/// GatherComponents. Its provider API can rename it but can't omit it.
/// Filter the provider result instead of looking through the player's lore.
@Pseudo
@Mixin(targets = "snownee.jade.JadeClient", remap = false)
abstract class WorkshopItemSourceMixin {
    @ModifyReturnValue(method = "appendModName(Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/network/chat/Component;",
            at = @At("RETURN"), require = 0)
    private static @Nullable Component veilmatics$omitOwnSource(@Nullable Component line, ItemStack item) {
        if (line == null || item.isEmpty()
                || !Veilmatics.MOD_ID.equals(BuiltInRegistries.ITEM.getKey(item.getItem()).getNamespace())) return line;
        var name = line.getString();
        return "Veilmatics".equals(name) || Component.translatable("itemGroup.veilmatics").getString().equals(name)
                ? null : line;
    }
}
