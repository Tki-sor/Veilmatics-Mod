package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.ModuleDrawing.Part;
import io.github.tki_sor.veilmatics.simulation.Expansion;
import io.github.tki_sor.veilmatics.simulation.SteamCourse;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/// The boiler and its high-pressure stage share one throttle. The latter
/// stretches the same firing, not a second 8 kW generator. Only a complete
/// low-pressure bank can add a second electrical outlet to the drawing.
final class ModuleSteam implements ExhaustBank.Site {
    private final Map<BlockPos, Part> parts = new HashMap<>();
    private final Map<BlockPos, Rotor> driven = new HashMap<>();

    private ModuleSteam(List<Part> cells) {
        for (var cell : cells) parts.put(cell.offset(), cell);
    }

    @Override public BlockState read(BlockPos pos) {
        var cell = parts.get(pos);
        return cell == null ? Blocks.AIR.defaultBlockState() : cell.shape();
    }

    private record Rotor(ExhaustBank bank, List<BlockPos> boilers) {}

    static int recovered(List<Part> cells) {
        if (cells.stream().noneMatch(p -> p.shape().getBlock() instanceof ExhaustTurbineBlock)) return 0;
        var plan = new ModuleSteam(cells);
        var rotors = new ArrayList<Rotor>();
        for (var cell : cells) {
            if (!(cell.shape().getBlock() instanceof ExhaustTurbineBlock)) continue;
            var bank = ExhaustBank.survey(plan, cell.offset());
            if (bank.gainJ() == 0) continue;
            for (var head : bank.rotors()) {
                var sources = plan.sources(plan.parts.get(head));
                if (!sources.isEmpty()) rotors.add(new Rotor(bank, sources));
            }
        }
        // Count an independent admission for each rated rotor. When a
        // header branches, prefer the bank that can vent more of each
        // stroke. A second valve on a storage drum is not a new boiler.
        rotors.sort(Comparator.comparingInt((Rotor r) -> r.bank.gainJ()).reversed());
        Map<ExhaustBank, Integer> output = new HashMap<>();
        int watts = 0;
        for (var rotor : rotors) {
            var bank = rotor.bank;
            int was = output.getOrDefault(bank, 0);
            if (was == bank.ratedW() || !plan.assign(rotor, new HashSet<>())) continue;
            int share = Expansion.RATED_W * bank.gainJ() / Expansion.EXPANDED_J;
            int next = Math.min(bank.ratedW(), was + share);
            output.put(bank, next);
            watts += next - was;
        }
        return watts;
    }

    /// If an earlier head can reach a different boiler, freeing its
    /// first choice is better than counting the new branch as starved.
    private boolean assign(Rotor rotor, Set<BlockPos> seen) {
        for (var source : rotor.boilers) {
            if (!seen.add(source)) continue;
            var prior = driven.get(source);
            if (prior == null || assign(prior, seen)) {
                driven.put(source, rotor);
                return true;
            }
        }
        return false;
    }

    private boolean boiler(BlockPos p, Direction outlet) {
        var part = parts.get(p);
        return part != null && part.shape().getBlock() instanceof SteamGeneratorBlock
                && !SteamGeneratorBlock.maintenance(part.shape()) && part.ports() != null
                && part.ports().side(Role.POWER_OUT) == outlet;
    }

    private boolean duct(BlockPos p) {
        var part = parts.get(p);
        return part != null && part.shape().getBlock() instanceof SteamDuctBlock
                && !part.shape().getValue(SteamDuctBlock.CLOSED);
    }

    private record Hop(BlockPos p, int depth) {}

    /// Follow only the plan's own steam path. Pipe sockets are regenerated
    /// at placement; the captured attachment mask is for external cuts.
    private List<BlockPos> sources(Part head) {
        if (head.ports() == null) return List.of();
        var from = head.ports().side(Role.HEAT_IN);
        var first = head.offset().relative(from);
        if (boiler(first, from.getOpposite())) return List.of(first);
        if (!duct(first)) return List.of();
        var sources = new ArrayList<BlockPos>();
        var queue = new ArrayDeque<Hop>();
        var seen = new HashSet<BlockPos>();
        queue.add(new Hop(first, 1));
        seen.add(first);
        while (!queue.isEmpty()) {
            var hop = queue.removeFirst();
            for (var face : SteamDuctBlock.SIDES) {
                var next = hop.p.relative(face);
                if (boiler(next, face.getOpposite())) sources.add(next);
                else if (hop.depth < SteamCourse.REACH && seen.size() < SteamCourse.SEARCH
                        && duct(next) && seen.add(next)) queue.addLast(new Hop(next, hop.depth + 1));
            }
        }
        return sources;
    }
}
