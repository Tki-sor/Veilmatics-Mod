package io.github.tki_sor.veilmatics.server;

import com.mojang.serialization.Codec;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.TraceRoll;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/// The same validated sequence goes to disk, the item, and the read-only viewer.
/// A blank creative roll is a printable sheet, not a synthetic production record.
public final class TraceRollItem extends Item {
    public static final Codec<TraceRoll> CODEC = Codec.intRange(0, TraceRoll.MAX_WORD)
            .listOf(2, TraceRoll.CAPACITY + 1).xmap(TraceRoll::unpack, TraceRoll::pack);
    public static final StreamCodec<ByteBuf, TraceRoll> STREAM = ByteBufCodecs.VAR_INT
            .apply(ByteBufCodecs.list(TraceRoll.CAPACITY + 1)).map(TraceRoll::unpack, TraceRoll::pack);

    public record Proof(TraceRoll roll) implements TooltipComponent {}

    public TraceRollItem(Properties properties) { super(properties); }

    public static TraceRoll read(ItemStack stack) {
        return stack.getOrDefault(ContentRegistry.CONTACT_CHART.get(), TraceRoll.BLANK);
    }

    static ItemStack print(TraceRoll chart) {
        var stack = new ItemStack(ContentRegistry.TRACE_ROLL.get());
        if (!chart.blank()) stack.set(ContentRegistry.CONTACT_CHART.get(), chart);
        return stack;
    }

    @Override public Component getName(ItemStack stack) {
        return switch (read(stack).end()) {
            case EMPTY -> Component.translatable("splice.veilmatics.blank");
            case SPLICE -> Component.translatable("splice.veilmatics.product");
            case HYDRAULIC -> Component.translatable("chart.veilmatics.end.hydraulic");
            case SAMPLE -> Component.translatable("chart.veilmatics.end.sample");
            default -> Component.translatable("splice.veilmatics.original");
        };
    }

    @Override public Optional<TooltipComponent> getTooltipImage(ItemStack stack) {
        var chart = read(stack);
        return chart.blank() ? Optional.empty() : Optional.of(new Proof(chart));
    }

    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer actor) {
            var stack = actor.getItemInHand(hand);
            if (!actor.isAlive() || !stack.is(this)) return InteractionResult.FAIL;
            var chart = read(stack);
            if (chart.blank()) actor.sendOverlayMessage(Component.translatable("chart.veilmatics.blank"));
            else if (!TraceMenu.open(actor, chart)) return InteractionResult.FAIL;
        }
        return InteractionResult.SUCCESS;
    }
}
