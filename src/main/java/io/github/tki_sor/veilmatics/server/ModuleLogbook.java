package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.ModuleBench.Stop;
import io.github.tki_sor.veilmatics.server.ModuleTrial.Ask;
import io.github.tki_sor.veilmatics.server.ModuleTrial.Log;
import io.github.tki_sor.veilmatics.server.ModuleTrial.Station;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import org.jspecify.annotations.Nullable;

/// Stick a brass tag on each metered site when cutting. Only successful paid
/// placements add a destination. A tag records a position and expected block,
/// not a block entity or inventory. The log has no tick listener.
final class ModuleLogbook {
    private static final ModuleBench DRAWING = unavailable(Stop.DRAWING);
    private static final Rotation[] TURNS = Rotation.values();
    private static final ModuleBench DISTANT = unavailable(Stop.OUT_OF_REACH);
    private static final ModuleBench REPLACED = unavailable(Stop.REPLACED);

    private static ModuleBench unavailable(Stop why) {
        return new ModuleBench(0, -1, 0, 0, 0, 0, why, 0);
    }

    private record Copy(BlockPos pin, Rotation turn) {}
    private record Tag(BlockPos offset, Block machine, boolean supply, ModuleBench initial) {}
    final long ticket;
    final ResourceKey<Level> dimension;
    private final @Nullable BlockPos origin;
    private final @Nullable BlockPos plant;
    private @Nullable Copy baseline;
    private final List<Tag> tags;
    private final List<Copy> copies = new ArrayList<>();
    private int count, lastBuild;

    ModuleLogbook(ServerPlayer actor, long ticket, @Nullable BlockPos origin, ModuleDrawing drawing) {
        this(actor,ticket,origin,drawing,null);
    }

    ModuleLogbook(ServerPlayer actor,long ticket,@Nullable BlockPos origin,ModuleDrawing drawing,@Nullable BlockPos plant) {
        this.ticket = ticket;
        this.dimension = actor.level().dimension();
        this.origin = origin == null ? null : origin.immutable();
        this.plant = plant == null ? null : plant.immutable();
        var ground = new ModuleDatum(actor);
        var tags = new ArrayList<Tag>();
        for (var part : drawing.parts) {
            Block machine = part.shape().getBlock();
            // Don't double count electricity as it crosses a mast or storage.
            if (machine instanceof SpanMastBlock || machine instanceof GravityWinchBlock
                    || machine instanceof FlywheelStarterBlock || machine instanceof PowerAccumulatorBlock
                    || machine instanceof CapacitorTapBlock) continue;
            boolean supply = machine instanceof PowerPlant || machine instanceof SteamGeneratorBlock
                    || machine instanceof MoonCellGeneratorBlock || machine instanceof RidgeTurbineBlock;
            if (!supply && !(machine instanceof MechanicalPressBlock || machine instanceof PowerInlet
                    || machine instanceof ElectricMotorBlock || machine instanceof ElectricWorkshopBlock
                    || machine instanceof AlloyFurnaceBlock || machine instanceof RockCondenserBlock)) continue;
            var sample = origin == null ? DRAWING : observe(actor, ground, origin.offset(part.offset()), machine);
            tags.add(new Tag(part.offset(), machine, supply, sample));
        }
        this.tags = List.copyOf(tags);
        this.lastBuild = actor.tickCount;
    }

    @Nullable BlockPos origin() { return origin; }
    @Nullable BlockPos plant() { return plant; }
    boolean hasPlacement() { return count > 0; }

    /// Freeze the same pair as the visible page. A completed run is never
    /// silently reassigned when an additional placement shifts the list.
    ModuleChronometer.@Nullable Pair endpoints(ModuleRace.Ask ask) {
        if (ticket != ask.ticket() || count != ask.copies() || ask.station() >= tags.size()
                || ask.previous() >= Math.max(copies.size(), 1)) return null;
        var selected = tags.get(ask.station());
        if (selected.supply || !ModuleRace.supports(selected.machine)) return null;
        var target = copies.isEmpty() ? null : copies.get(ask.previous());
        var first = baseline != null && !baseline.equals(target) ? baseline
                : origin == null ? null : new Copy(origin, Rotation.NONE);
        return new ModuleChronometer.Pair(track(first, selected), track(target, selected));
    }

    private ModuleChronometer.@Nullable Track track(@Nullable Copy end, Tag selected) {
        if (end == null) return null;
        var meters = new ArrayList<ModuleChronometer.Probe>();
        for (var tag : tags) {
            if (!tag.supply) meters.add(new ModuleChronometer.Probe(
                    end.pin.offset(tag.offset.rotate(end.turn)), tag.machine));
        }
        return new ModuleChronometer.Track(end.pin.offset(selected.offset.rotate(end.turn)), List.copyOf(meters));
    }

    void built(int now, BlockPos pin, Rotation turn) {
        if (copies.size() == ModuleTrial.COPIES) copies.removeLast();
        copies.addFirst(new Copy(pin.immutable(), turn));
        if (count == 0 && origin == null) baseline = copies.getFirst();
        count++;
        lastBuild = now;
    }

    boolean recent(int now) {
        int age = now - lastBuild;
        return age >= 0 && age <= ModuleSession.SESSION;
    }

    Log read(ServerPlayer actor, Ask ask) {
        if (dimension != actor.level().dimension() || ask.previous() < 0
                || ask.previous() >= Math.max(copies.size(), 1)) return empty(ask);
        var target = copies.isEmpty() ? null : copies.get(ask.previous());
        var ground = new ModuleDatum(actor);
        var live = new ArrayList<Station>(tags.size());
        // A saved page has no world anchor. From the second stamp on, use
        // the first paid placement as a reference, not a fictional source.
        Copy first = baseline != null && count > 1 ? baseline : null;
        var from = first != null ? first.pin : origin;
        var turn = first != null ? first.turn : Rotation.NONE;
        for (var tag : tags) {
            var offset = tag.offset.rotate(turn);
            var here = from == null ? DRAWING : observe(actor, ground, from.offset(offset), tag.machine);
            var there = target == null ? ModuleBench.NONE
                    : observe(actor, ground, target.pin.offset(tag.offset.rotate(target.turn)), tag.machine);
            live.add(new Station(offset, Item.getId(tag.machine.asItem()), tag.supply, tag.initial, here, there));
        }
        var relative = target == null ? Rotation.NONE : TURNS[(target.turn.ordinal()-turn.ordinal()) & 3];
        return new Log(ask.sequence(), ticket, count, ask.previous(), from == null ? BlockPos.ZERO : from,
                target == null ? BlockPos.ZERO : target.pin, relative,
                List.copyOf(live));
    }

    static Log empty(Ask ask) {
        return new Log(ask.sequence(), 0, 0, 0, BlockPos.ZERO, BlockPos.ZERO, Rotation.NONE, List.of());
    }

    private static ModuleBench observe(ServerPlayer actor, ModuleDatum ground, BlockPos pos, Block machine) {
        if (!ground.permitted(pos)) return DISTANT;
        if (!actor.level().getBlockState(pos).is(machine)) return REPLACED;
        return ModuleBench.read(actor.level(), pos);
    }
}
