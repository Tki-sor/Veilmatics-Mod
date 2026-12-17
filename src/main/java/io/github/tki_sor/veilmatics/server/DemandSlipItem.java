package io.github.tki_sor.veilmatics.server;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.DemandTape;
import io.github.tki_sor.veilmatics.simulation.DemandWatch;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/// Exactly twenty half-second readings at most. No endpoint, owner or
/// reference to a loaded block travels with an operator's slip.
public final class DemandSlipItem extends Item {
    private static final Codec<DemandTape> CABLE = RecordCodecBuilder.create(b -> b.group(
            Codec.intRange(1, 4).fieldOf("source").forGetter(DemandTape::source),
            Codec.intRange(0, 7).fieldOf("entry").forGetter(DemandTape::entry),
            Codec.intRange(1, 4).fieldOf("pin").forGetter(DemandTape::pin),
            Codec.intRange(0, DemandWatch.MAX).listOf(1, DemandTape.LIMIT).fieldOf("watts").forGetter(DemandTape::loads)
    ).apply(b, DemandTape::new));

    private static final Codec<DemandTape> RESERVE = RecordCodecBuilder.<DemandTape>create(b -> b.group(
            Codec.intRange(1, 4).fieldOf("source").forGetter(DemandTape::source),
            Codec.intRange(0, 7).fieldOf("entry").forGetter(DemandTape::entry),
            Codec.intRange(1, 4).fieldOf("pin").forGetter(DemandTape::pin),
            Codec.intRange(0, DemandTape.MAX_J).listOf(1, DemandTape.LIMIT).fieldOf("joules").forGetter(DemandTape::loads),
            Codec.intRange(1, DemandTape.MAX_J).fieldOf("target_j").forGetter(DemandTape::goalJ)
    ).apply(b, DemandTape::new)).validate(t -> t.valid() ? DataResult.success(t)
            : DataResult.error(() -> "Invalid storage trace"));

    public static final Codec<DemandTape> CODEC = Codec.either(CABLE, RESERVE).xmap(
            either -> either.map(t -> t, t -> t), t -> t.reserve() ? Either.right(t) : Either.left(t));

    // The original pin occupies three bits. A zero high part encodes the
    // original W trace byte for byte, otherwise it carries the refill goal.
    public static final StreamCodec<ByteBuf, DemandTape> STREAM = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, t -> (t.goalJ() << 3) | t.source(),
            ByteBufCodecs.VAR_INT, DemandTape::entry,
            ByteBufCodecs.VAR_INT, DemandTape::pin,
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(DemandTape.LIMIT)), DemandTape::loads,
            (source, entry, pin, loads) -> {
                var tape = new DemandTape(source & 7, entry, pin, loads, source >>> 3);
                if (!tape.valid()) throw new DecoderException("Invalid demand trace");
                return tape;
            });

    public DemandSlipItem(Properties properties) { super(properties); }

    static ItemStack copy(DemandTape tape) {
        var copy = new ItemStack(ContentRegistry.DEMAND_SLIP.get());
        copy.set(ContentRegistry.DEMAND_TAPE.get(), tape);
        return copy;
    }

    public static @Nullable DemandTape read(ItemStack stack) {
        return stack.is(ContentRegistry.DEMAND_SLIP.get()) ? stack.get(ContentRegistry.DEMAND_TAPE.get()) : null;
    }

    public record Thumb(DemandTape tape) implements TooltipComponent {}

    @Override public Optional<TooltipComponent> getTooltipImage(ItemStack stack) {
        var data = read(stack);
        return data == null ? Optional.empty() : Optional.of(new Thumb(data));
    }

    static Component caption(DemandTape tape) {
        var dial = tape.replay();
        if (tape.reserve()) return Component.translatable("status.veilmatics.demand_watch.reserve_copy",
                EngineeringUnits.duration(Electrical.seconds(tape.durationTicks())),
                DemandWatch.percent(dial.peak()), DemandWatch.percent(dial.threshold()));
        return Component.translatable("status.veilmatics.demand_watch.copy",
                EngineeringUnits.duration(Electrical.seconds(tape.durationTicks())),
                EngineeringUnits.power(dial.peak()), EngineeringUnits.power(dial.threshold()));
    }

    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (!(player instanceof ServerPlayer operator)) return InteractionResult.SUCCESS;
        var stack = operator.getItemInHand(hand);
        if (!operator.isAlive() || operator.isSpectator() || !stack.is(this)) return InteractionResult.FAIL;
        var tape = read(stack);
        if (tape == null) operator.sendOverlayMessage(Component.translatable("status.veilmatics.demand_watch.blank"));
        else {
            if (operator.isSecondaryUseActive()) {
                tape = tape.turn();
                stack.set(ContentRegistry.DEMAND_TAPE.get(), tape);
                level.playSound(null, player.blockPosition(), SoundEvents.LEVER_CLICK, SoundSource.PLAYERS,
                        .22F, .7F + .16F * tape.pin());
            }
            operator.sendOverlayMessage(caption(tape));
        }
        return InteractionResult.SUCCESS;
    }
}
