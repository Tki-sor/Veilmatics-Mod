package io.github.tki_sor.veilmatics.server;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.FlowChart;
import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;
import java.util.Optional;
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
import org.jspecify.annotations.Nullable;

/// A shareable pressure trace contains only the medium and metered volumes.
/// No server, dimension, owner, coordinates or inventory are serialised.
public final class FlowChartItem extends Item {
    public static final Codec<FlowChart> CODEC = RecordCodecBuilder.<FlowChart>create(builder -> builder.group(
            Codec.BOOL.fieldOf("hot").forGetter(FlowChart::hot),
            Codec.intRange(1, FlowChart.STEP * FlowChart.SIZE).fieldOf("ticks").forGetter(FlowChart::ticks),
            Codec.intRange(0, Integer.MAX_VALUE).listOf(12, FlowChart.CELLS).fieldOf("ports").forGetter(FlowChart::counts)
    ).apply(builder, FlowChart::new)).validate(roll -> roll.valid() ? DataResult.success(roll)
            : DataResult.error(() -> "Incorrect number of hydraulic chart columns"));

    public static final StreamCodec<ByteBuf, FlowChart> STREAM = StreamCodec.composite(
            ByteBufCodecs.BOOL, FlowChart::hot,
            ByteBufCodecs.VAR_INT, FlowChart::ticks,
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(FlowChart.CELLS)), FlowChart::counts,
            (hot, ticks, columns) -> {
                var chart = new FlowChart(hot, ticks, columns);
                if (!chart.valid()) throw new DecoderException("Malformed hydraulic chart");
                return chart;
            });

    public FlowChartItem(Properties properties) { super(properties); }

    static ItemStack paper(FlowChart chart) {
        var copy = new ItemStack(ContentRegistry.FLOW_CHART.get());
        copy.set(ContentRegistry.HYDROGRAM.get(), chart);
        return copy;
    }

    public static @Nullable FlowChart read(ItemStack item) {
        return item.is(ContentRegistry.FLOW_CHART.get()) ? item.get(ContentRegistry.HYDROGRAM.get()) : null;
    }

    public record Thumbnail(FlowChart chart) implements TooltipComponent {}

    @Override public Optional<TooltipComponent> getTooltipImage(ItemStack stack) {
        var series = read(stack);
        return series == null ? Optional.empty() : Optional.of(new Thumbnail(series));
    }

    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (!(player instanceof ServerPlayer actor)) return InteractionResult.SUCCESS;
        var chart = read(actor.getItemInHand(hand));
        if (chart == null) actor.sendOverlayMessage(FlowPlotterBlock.text("blank"));
        else if (!FlowChartMenu.open(actor, chart)) return InteractionResult.FAIL;
        return InteractionResult.SUCCESS;
    }
}
