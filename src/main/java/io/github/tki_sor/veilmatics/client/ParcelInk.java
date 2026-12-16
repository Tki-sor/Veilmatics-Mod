package io.github.tki_sor.veilmatics.client;

import com.mojang.serialization.MapCodec;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.ParcelItem;
import net.minecraft.client.color.item.ItemTintSource;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/// Pigment is derived from contents, never written into the stack. The canvas
/// and two metal bands keep their contrast on dark coal and bright glass.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public enum ParcelInk implements ItemTintSource {
    STOCK;

    private static final MapCodec<ParcelInk> CODEC = MapCodec.unit(STOCK);

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.ITEM_TINT_SOURCE_TYPE,
                Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "parcel_stock"), () -> CODEC);
    }

    @Override public MapCodec<ParcelInk> type() { return CODEC; }

    @Override public int calculate(ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity owner) {
        var lot = ParcelItem.lot(stack);
        return lot == null ? 0xFFFFFFFF : color(lot.material().value());
    }

    public static int color(Item item) {
        if (item == Items.RAW_COPPER || item == Items.COPPER_NUGGET || item == Items.COPPER_INGOT) return 0xFFFF9555;
        if (item == Items.RAW_GOLD || item == Items.GOLD_NUGGET || item == Items.GOLD_INGOT) return 0xFFFFD850;
        if (item == Items.COAL || item == Items.CHARCOAL) return 0xFF55505E;
        if (item == Items.REDSTONE) return 0xFFFF4333;
        if (item == Items.LAPIS_LAZULI) return 0xFF6597FE;
        if (item == Items.RAW_IRON || item == Items.SAND) return 0xFFFFD49D;
        if (item == Items.GRAVEL || item == Items.COBBLESTONE) return 0xFF999493;
        if (item == Items.GLASS || item == ContentRegistry.MOON_CELL.get()) return 0xFFB8EEFA;
        if (item == Items.AMETHYST_SHARD || item == ContentRegistry.CHARGED_MOON_CELL.get()) return 0xFFC993FF;
        if (item == ContentRegistry.MOON_STEEL.get() || item == ContentRegistry.STEEL_PLATE.get()) return 0xFFAC88FB;
        if (item == ContentRegistry.ETCHED_CRYSTAL.get() || item == ContentRegistry.RESONANT_FLUX.get()) return 0xFF69FDE0;
        if (item == ContentRegistry.ARCANE_CHIP.get()) return 0xFF4FB8CC;
        return 0xFFFFFFFF;
    }
}
