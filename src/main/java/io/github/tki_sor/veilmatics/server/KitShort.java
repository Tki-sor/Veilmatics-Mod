package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.netty.handler.codec.DecoderException;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/// Reply only to the player at an empty bench. This is the bill of materials,
/// not a view into any container: no quantities, components or locations.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public record KitShort(int menuId, int button, int sets, int shortMask, List<Item> recipe) implements CustomPacketPayload {
    public static final Type<KitShort> TYPE = new Type<>(
            Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "short_pick"));
    private static final StreamCodec<RegistryFriendlyByteBuf, Item> ITEM = ByteBufCodecs.registry(Registries.ITEM);
    private static final StreamCodec<RegistryFriendlyByteBuf, KitShort> CODEC = StreamCodec.ofMember(
            KitShort::write, KitShort::read);

    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, CODEC);
    }

    private void write(RegistryFriendlyByteBuf out) {
        out.writeVarInt(menuId);
        out.writeVarInt(button);
        out.writeByte(sets);
        out.writeShort(shortMask);
        for (int i = 0; i < 9; i++) ITEM.encode(out, recipe.get(i));
    }

    private static KitShort read(RegistryFriendlyByteBuf in) {
        int id = in.readVarInt();
        int token = in.readVarInt();
        int copies = in.readUnsignedByte();
        int missing = in.readUnsignedShort();
        if (copies > 64 || missing > 511) throw new DecoderException("Kitting slip out of range");
        Item[] tiles = new Item[9];
        for (int i = 0; i < 9; i++) tiles[i] = ITEM.decode(in);
        return new KitShort(id, token, copies, missing, List.of(tiles));
    }

    @Override public Type<KitShort> type() { return TYPE; }
}
