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

/// Stick a brass tag on each metered site when cutting. Only successful paid
/// placements add a destination. A tag records a position and expected block,
/// not a block entity or inventory. The log has no tick listener.
final class ModuleLogbook {
    private static final ModuleBench DISTANT = unavailable(Stop.OUT_OF_REACH);
    private static final ModuleBench REPLACED = unavailable(Stop.REPLACED);

    private static ModuleBench unavailable(Stop why) {
        return new ModuleBench(0, -1, 0, 0, 0, 0, why, 0);
    }

    private record Copy(BlockPos pin, Rotation turn) {}
    private record Tag(BlockPos offset, Block machine, boolean supply, ModuleBench initial) {}
    final long ticket;
    final ResourceKey<Level> dimension;
    final BlockPos origin;
    private final List<Tag> tags;
    private final List<Copy> copies = new ArrayList<>();
    private int count, lastBuild;

    ModuleLogbook(ServerPlayer actor, long ticket, BlockPos origin, ModuleDrawing drawing) {
        this.ticket = ticket;
        this.dimension = actor.level().dimension();
        this.origin = origin.immutable();
        var ground = new ModuleDatum(actor);
        var tags = new ArrayList<Tag>();
        for (var part : drawing.parts) {
            Block machine = part.shape().getBlock();
            // Don't double count electricity as it crosses a mast or storage.
            if (machine instanceof SpanMastBlock || machine instanceof GravityWinchBlock
                    || machine instanceof FlywheelStarterBlock || machine instanceof PowerAccumulatorBlock) continue;
            boolean supply = machine instanceof PowerPlant || machine instanceof SteamGeneratorBlock
                    || machine instanceof MoonCellGeneratorBlock || machine instanceof RidgeTurbineBlock;
            if (!supply && !(machine instanceof MechanicalPressBlock || machine instanceof PowerInlet
                    || machine instanceof ElectricMotorBlock || machine instanceof ElectricWorkshopBlock
                    || machine instanceof AlloyFurnaceBlock || machine instanceof RockCondenserBlock)) continue;
            var sample = observe(actor, ground, origin.offset(part.offset()), machine);
            tags.add(new Tag(part.offset(), machine, supply, sample));
        }
        this.tags = List.copyOf(tags);
        this.lastBuild = actor.tickCount;
    }

    void built(int now, BlockPos pin, Rotation turn) {
        if (copies.size() == ModuleTrial.COPIES) copies.removeLast();
        copies.addFirst(new Copy(pin.immutable(), turn));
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
        for (var tag : tags) {
            var here = observe(actor, ground, origin.offset(tag.offset), tag.machine);
            var there = target == null ? ModuleBench.NONE
                    : observe(actor, ground, target.pin.offset(tag.offset.rotate(target.turn)), tag.machine);
            live.add(new Station(tag.offset, Item.getId(tag.machine.asItem()), tag.supply, tag.initial, here, there));
        }
        return new Log(ask.sequence(), ticket, count, ask.previous(), origin,
                target == null ? BlockPos.ZERO : target.pin, target == null ? Rotation.NONE : target.turn,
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
