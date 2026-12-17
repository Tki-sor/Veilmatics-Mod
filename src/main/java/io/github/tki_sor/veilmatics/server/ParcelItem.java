package io.github.tki_sor.veilmatics.server;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.Holder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/// A band around a stack, not a recursive inventory. Its only payload is one
/// whitelisted registry entry and its actual count. No entities or item NBT.
public final class ParcelItem extends Item {
    public record Lot(Holder<Item> material, int count) {
        public static final Codec<Lot> CODEC = RecordCodecBuilder.create(b -> b.group(
                Item.CODEC.fieldOf("material").forGetter(Lot::material),
                Codec.intRange(2, 64).fieldOf("count").forGetter(Lot::count)
        ).apply(b, Lot::new));
        public static final StreamCodec<RegistryFriendlyByteBuf, Lot> STREAM = StreamCodec.composite(
                Item.STREAM_CODEC, Lot::material, ByteBufCodecs.VAR_INT, Lot::count, Lot::new);

        public boolean valid() {
            return count >= 2 && count <= 64 && material.isBound() && permitted(material.value())
                    && count <= material.value().getDefaultInstance().getMaxStackSize();
        }

        public ItemStack open() {
            return valid() ? new ItemStack(material.value(), count) : ItemStack.EMPTY;
        }
    }

    public ParcelItem(Properties properties) { super(properties); }

    public static boolean permitted(Item item) {
        return item == Items.IRON_INGOT || item == Items.GOLD_INGOT || item == Items.COPPER_INGOT
                || item == Items.IRON_NUGGET || item == Items.GOLD_NUGGET || item == Items.COPPER_NUGGET
                || item == Items.RAW_IRON || item == Items.RAW_COPPER || item == Items.RAW_GOLD
                || item == Items.COAL || item == Items.CHARCOAL || item == Items.REDSTONE
                || item == Items.QUARTZ || item == Items.AMETHYST_SHARD || item == Items.LAPIS_LAZULI
                || item == ContentRegistry.SILICA_PLATE.get()
                || item == Items.COBBLESTONE || item == Items.SAND || item == Items.GRAVEL || item == Items.GLASS
                || item == ContentRegistry.IRON_PLATE.get() || item == ContentRegistry.STEEL_PLATE.get()
                || item == ContentRegistry.MACHINE_CASING.get()
                || item == ContentRegistry.CONTROL_CIRCUIT.get()
                || item == ContentRegistry.PRECISION_BEARING.get()
                || item == ContentRegistry.MOON_STEEL.get() || item == ContentRegistry.ARCANE_CHIP.get()
                || item == ContentRegistry.ETCHED_CRYSTAL.get() || item == ContentRegistry.RESONANT_FLUX.get()
                || item == ContentRegistry.MOON_CELL.get() || item == ContentRegistry.CHARGED_MOON_CELL.get();
    }

    public static boolean loose(ItemStack goods) {
        return !goods.isEmpty() && permitted(goods.getItem()) && goods.getComponentsPatch().isEmpty()
                && goods.getCount() <= goods.getMaxStackSize() && goods.getMaxStackSize() > 1;
    }

    public static ItemStack seal(ItemStack goods) {
        if (!loose(goods) || goods.getCount() < 2 || goods.getCount() > 64) return ItemStack.EMPTY;
        var parcel = new ItemStack(ContentRegistry.PARCEL.get());
        parcel.set(ContentRegistry.PARCEL_LOT.get(), new Lot(goods.typeHolder(), goods.getCount()));
        return parcel;
    }

    public static @Nullable Lot lot(ItemStack parcel) {
        if (parcel.getCount() != 1 || !parcel.is(ContentRegistry.PARCEL.get())) return null;
        var lot = parcel.get(ContentRegistry.PARCEL_LOT.get());
        return lot != null && lot.valid() ? lot : null;
    }

    /// Automated handling rejects modified labels; players can still unwrap
    /// their own named parcel by hand without granting any additional goods.
    public static boolean authorized(ItemStack parcel) {
        return manifest(parcel) != null;
    }

    /// A depot may read a material and its strap size. It never needs a copy
    /// of the parcel or a second, unpacked inventory to make that decision.
    public static @Nullable Lot manifest(ItemStack stack) {
        return stack.is(ContentRegistry.PARCEL.get()) && stack.getComponentsPatch().size() == 1
                ? lot(stack) : null;
    }

    /// Material tags admit both single units and unaltered lots. The previous
    /// bare parcel key still recognises any valid bundle in an existing save.
    public static boolean carries(ItemStack stack, Item material) {
        if (!stack.is(ContentRegistry.PARCEL.get())) return stack.is(material);
        Lot lot = manifest(stack);
        return lot != null && (lot.material.value() == material || material == ContentRegistry.PARCEL.get());
    }

    static boolean exact(ItemStack stack, Item material, int pieces) {
        Lot lot = manifest(stack);
        return lot != null && lot.material.value() == material && lot.count == pieces;
    }

    static Component description(Item material, int pieces) {
        Component title = material.getDefaultInstance().getHoverName();
        return pieces == 0 ? title : Component.translatable("item.veilmatics.parcel.filled", title, pieces);
    }

    @Override public Component getName(ItemStack stack) {
        var lot = lot(stack);
        return lot == null ? super.getName(stack) : Component.translatable("item.veilmatics.parcel.filled",
                lot.material().value().getDefaultInstance().getHoverName(), lot.count());
    }

    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        var contents = lot(player.getItemInHand(hand));
        if (contents == null || player.isSpectator() || !player.isAlive()) return InteractionResult.PASS;
        return InteractionResult.SUCCESS.heldItemTransformedTo(contents.open());
    }
}
