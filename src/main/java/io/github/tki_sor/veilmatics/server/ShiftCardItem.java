package io.github.tki_sor.veilmatics.server;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.ShiftBook;
import io.github.tki_sor.veilmatics.simulation.ShiftStrip;
import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/// The card transfers only the already sealed counters. It contains no
/// machine coordinates, player identifiers, item components or controls.
public final class ShiftCardItem extends Item {
    public static final Identifier NONE = Identifier.withDefaultNamespace("air");

    public record Card(Identifier product, List<Integer> columns, List<Integer> punches) {
        public Card {
            columns = List.copyOf(columns);
            punches = List.copyOf(punches);
        }

        public int at(int index) { return columns.get(index); }

        boolean valid() {
            if (!ShiftBook.valid(columns) || at(ShiftBook.MARK) == ShiftBook.RUN
                    || !ShiftStrip.valid(punches, at(ShiftBook.AGE))) return false;
            int sum = 0;
            for (int i = 0; i < ShiftBook.BINS; i++) sum += at(ShiftBook.PIECES + i);
            return (sum == 0) == product.equals(NONE);
        }

        int itemIndex() { return BuiltInRegistries.ITEM.getOptional(product).map(Item::getId).orElse(0); }
    }

    public static final Codec<Card> CODEC = RecordCodecBuilder.<Card>create(builder -> builder.group(
            Identifier.CODEC.fieldOf("output").forGetter(Card::product),
            ShiftClockEntity.COLUMNS.fieldOf("columns").forGetter(Card::columns),
            ShiftClockEntity.SAMPLES.optionalFieldOf("punches", List.of()).forGetter(Card::punches)
    ).apply(builder, Card::new)).validate(card -> card.valid() ? DataResult.success(card)
            : DataResult.error(() -> "Incomplete or invalid shift report"));

    public static final StreamCodec<ByteBuf, Card> STREAM = StreamCodec.composite(
            Identifier.STREAM_CODEC, Card::product,
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(ShiftBook.SIZE)), Card::columns,
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(ShiftStrip.SIZE)), Card::punches,
            (id, counters, punches) -> {
                Card card = new Card(id, counters, punches);
                if (!card.valid()) throw new DecoderException("Invalid shift report");
                return card;
            });

    public ShiftCardItem(Properties properties) { super(properties); }

    static ItemStack print(Card report) {
        var stack = new ItemStack(ContentRegistry.SHIFT_CARD.get());
        stack.set(ContentRegistry.SHIFT_REPORT.get(), report);
        return stack;
    }

    static @Nullable Card read(ItemStack stack) {
        return stack.is(ContentRegistry.SHIFT_CARD.get()) ? stack.get(ContentRegistry.SHIFT_REPORT.get()) : null;
    }

    public record Thumb(Card report) implements TooltipComponent {}

    @Override public Optional<TooltipComponent> getTooltipImage(ItemStack stack) {
        var data = read(stack);
        return data == null ? Optional.empty() : Optional.of(new Thumb(data));
    }

    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (!(player instanceof ServerPlayer actor)) return InteractionResult.SUCCESS;
        if (!actor.isAlive()) return InteractionResult.FAIL;
        var report = read(actor.getItemInHand(hand));
        if (report == null) actor.sendOverlayMessage(Component.translatable("shift.veilmatics.blank"));
        else if (!ShiftClockMenu.review(actor, report, read(actor.getItemInHand(
                hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND))))
            return InteractionResult.FAIL;
        return InteractionResult.SUCCESS;
    }
}
