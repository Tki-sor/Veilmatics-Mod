package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.ModuleRule.Cost;
import io.github.tki_sor.veilmatics.server.ModuleRule.Note;
import io.github.tki_sor.veilmatics.server.ModuleRule.Source;
import io.github.tki_sor.veilmatics.simulation.ModuleRow;
import io.github.tki_sor.veilmatics.simulation.ModuleSpan;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jspecify.annotations.Nullable;

/// A blueprint is owned by the server. Deliberately not a world snapshot:
/// even a diagram of a full, running line only holds settings, material
/// requirements and relative positions. There is no tag/component fallback.
final class ModuleDrawing {
    private static final List<ModuleRule> RULES = List.of(new RailModules(), new CasingModules(), new RestockModules(), new FreightModules(), new LiftModules(), new AssemblyModules(),
            new WaterModules(), new PowerModules(), new SolarModules(), new StructureModules(), new BlastModules(),
            new HoistModules(), new FactoryModules(), new KilnModules());

    record Part(BlockPos offset, ModuleRule rule, BlockState shape, Note note,
                @Nullable MachinePorts ports, int open, int links) {
        @Nullable MachinePorts turnedPorts(BlockState state, Rotation turn) {
            if (ports == null || ports.type() == null) return null;
            var front = state.getValueOrElse(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
            var rotated = new MachinePorts(ports.type(), front, 0);
            for (var role : ports.type().roles())
                rotated = rotated.with(role, turn.rotate(ports.side(role)));
            return rotated;
        }
    }

    final ModuleSpan span;
    final List<Part> parts;
    final List<Cost> bill;
    final int drawWatts, supplyWatts;
    final Map<Integer, Integer> rated;
    final Map<Integer, ModuleForecast.Rolling> rollers;

    ModuleDrawing(ModuleSpan span, List<Part> parts) {
        this.span = span;
        this.parts = closeRamps(parts);
        rollers = ModuleForecast.rollers(this.parts);
        var stock = new LinkedHashMap<Item, Integer>();
        var products = new LinkedHashMap<Integer, Integer>();
        int draw = ModuleLoad.extraWatts(this.parts), generation = ModuleSteam.recovered(this.parts);
        for (int slot = 0; slot < parts.size(); slot++) {
            var part = parts.get(slot);
            var material = part.rule.material(part.shape, part.note);
            if (material != null) stock.merge(material, 1, Math::addExact);
            for (var extra : part.rule.extras(part.shape, part.note))
                stock.merge(extra.item(), extra.count(), Math::addExact);
            var pass = rollers.get(slot);
            var rating = pass == null ? ModuleDemand.read(part.shape, part.note) : pass.rating(part);
            if (rating.watts() > 0) draw = Math.addExact(draw, rating.watts());
            if (rating.watts() < 0) generation = Math.subtractExact(generation, rating.watts());
            if (rating.itemId() > 0 && rating.milliItemsPerMinute() > 0)
                products.merge(rating.itemId(), rating.milliItemsPerMinute(), Math::addExact);
        }
        bill = stock.entrySet().stream().map(e -> new Cost(e.getKey(), e.getValue())).toList();
        if (bill.isEmpty()) throw new IllegalArgumentException("No paid fittings");
        drawWatts = draw;
        supplyWatts = generation;
        rated = java.util.Collections.unmodifiableMap(products);
    }

    /// Each copy retains the order of the source cells. Stock, clearance,
    /// port checks and placement then run once for the entire row.
    ModuleDrawing repeat(ModuleRow row, BlockPos pin) {
        boolean splice = row.count() > 1 && row.gap() == 0;
        if (splice) {
            if (row.count() > ModuleRow.limit(span,parts.size(),0,row.alongX(),true))
                throw new Refused(ModuleIssue.SIZE,pin);
            ModuleSplice.check(this,row,pin);
        } else if (!row.fits(span, parts.size())) throw new Refused(ModuleIssue.SIZE, pin);
        if (row.count() == 1) return this;
        int dx = row.stepX(span), dz = row.stepZ(span);
        var copies = new ArrayList<Part>(row.count() * parts.size());
        for (int i = 0; i < row.count(); i++) {
            for (var p : parts)
                copies.add(new Part(p.offset.offset(i * dx, 0, i * dz), p.rule, p.shape, p.note, p.ports, p.open, p.links));
        }
        if (splice) {
            var occupied = new java.util.HashSet<BlockPos>(copies.size());
            for (var cell : copies) occupied.add(cell.offset);
            for (int i=0; i<copies.size(); ++i) {
                var p = copies.get(i);
                int open = p.open;
                for (var side : Direction.Plane.HORIZONTAL)
                    if (occupied.contains(p.offset.relative(side))) open &= ~ModuleRule.bit(side);
                if (open != p.open) copies.set(i,new Part(p.offset,p.rule,p.shape,p.note,p.ports,open,
                        p.links & ~(p.open ^ open)));
            }
        }
        return new ModuleDrawing(row.span(span), copies);
    }

    /// Higher neighbors cannot see the ramp's block at their own Y.
    /// Close those internal lips once, including older paper blueprints
    /// whose stored open masks predate two-sided elevation checks.
    private static List<Part> closeRamps(List<Part> parts) {
        var lips = new HashMap<BlockPos, Part>();
        for (var part : parts) {
            var high = ConveyorGeometry.raisedEnd(part.shape);
            if (high != null) lips.put(part.offset.above(), part);
        }
        if (lips.isEmpty()) return List.copyOf(parts);
        var fixed = new ArrayList<Part>(parts.size());
        for (var part : parts) {
            int mask = part.open;
            if (mask != 0) for (var side : Direction.Plane.HORIZONTAL) {
                if ((mask & ModuleRule.bit(side)) == 0) continue;
                var lip = ModuleLinks.neighbor(part.offset, part.shape, side);
                var ramp = lips.get(lip);
                if (ramp != null && ConveyorGeometry.raisedEnd(ramp.shape) == side.getOpposite()
                        && ModuleLinks.goods(part.shape, part.ports, side, ramp.shape, ramp.ports))
                    mask &= ~ModuleRule.bit(side);
            }
            fixed.add(mask == part.open ? part : new Part(part.offset, part.rule, part.shape, part.note,
                    part.ports, mask, part.links & ~(part.open ^ mask)));
        }
        return List.copyOf(fixed);
    }

    private static final ConduitModules BUNDLES = new ConduitModules();

    private static final RepeaterModule REPEATER = new RepeaterModule();

    static @Nullable ModuleRule rule(BlockState state) {
        if (REPEATER.matches(state)) return REPEATER;
        if (BUNDLES.matches(state)) return BUNDLES;
        if (state.isAir() || !state.is(Blocks.BARREL) && !RailModules.track(state)
                && !BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals(Veilmatics.MOD_ID)) return null;
        for (var rule : RULES) if (rule.matches(state)) return rule;
        return null;
    }

    /// Failure always identifies the first position the player can correct.
    static final class Refused extends RuntimeException {
        final ModuleIssue issue;
        final BlockPos where;

        Refused(ModuleIssue issue, BlockPos where) {
            super(issue.name(), null, false, false);
            this.issue = issue;
            this.where = where.immutable();
        }
    }

    static boolean nearby(ServerPlayer actor, BlockPos p) {
        return actor.isWithinBlockInteractionRange(p, 24);
    }

    static boolean accessible(ServerPlayer actor, BlockPos p) {
        var world = actor.level();
        return world.isInWorldBounds(p) && world.getWorldBorder().isWithinBounds(p)
                && world.hasChunkAt(p) && world.mayInteract(actor, p);
    }

    static ModuleDrawing capture(ServerPlayer actor, BlockPos pin, BlockPos corner) {
        if (!ModuleSpan.allowed((long)corner.getX() - pin.getX(), (long)corner.getY() - pin.getY(),
                (long)corner.getZ() - pin.getZ())) throw new Refused(ModuleIssue.SIZE, corner);
        var delta = corner.subtract(pin);
        var span = new ModuleSpan(delta.getX(), delta.getY(), delta.getZ());
        if (!nearby(actor, pin) || !nearby(actor, corner)) throw new Refused(ModuleIssue.RANGE, pin);
        var level = actor.level();
        if (!actor.isAlive() || !actor.mayBuild() || actor.isSpectator() || actor.isSleeping())
            throw new Refused(ModuleIssue.PROTECTED, pin);
        var regions = new LinkedHashMap<BlockPos, ModuleRule>();
        boolean reachable = false;
        for (var p : BlockPos.betweenClosed(pin, corner)) {
            if (!level.isInWorldBounds(p) || !level.hasChunkAt(p)) throw new Refused(ModuleIssue.UNLOADED, p);
            var live = level.getBlockState(p);
            // A cast stand reproduces these attached solids from its single paid
            // head. Neither a protruding shoe nor a clipped shoulder is stock.
            if (live.isAir() || live.getBlock() instanceof RollCastingBlock) continue;
            var rule = rule(live);
            if (rule == null) {
                if (BuiltInRegistries.BLOCK.getKey(live.getBlock()).getNamespace().equals(Veilmatics.MOD_ID))
                    throw new Refused(ModuleIssue.UNKNOWN, p);
                continue; // Natural terrain and unrelated architecture aren't part of this bill.
            }
            if (!accessible(actor, p)) throw new Refused(ModuleIssue.PROTECTED, p);
            if (regions.size() == ModuleSpan.CELLS) throw new Refused(ModuleIssue.SIZE, p);
            if (!reachable && MachinePorts.permitted(actor, level, p) && PortReadout.allowedSight(actor, p))
                reachable = true;
            regions.put(p.immutable(), rule);
        }
        if (regions.isEmpty()) throw new Refused(ModuleIssue.EMPTY, pin);
        if (!reachable) throw new Refused(ModuleIssue.RANGE, regions.keySet().iterator().next());
        return collect(level, pin, span, regions);
    }

    record PlantCut(BlockPos base,ModuleDrawing drawing) {}

    /// From a visible real machine fitting, cut only the authoritative component.
    /// The outside corners encode addresses; they are never used to select blocks.
    static PlantCut capturePlant(ServerPlayer actor,BlockPos hit){
        var level=actor.level();
        if(!actor.isAlive() || !actor.mayBuild() || actor.isSpectator() || actor.isSleeping())
            throw new Refused(ModuleIssue.PROTECTED,hit);
        if(!nearby(actor,hit))throw new Refused(ModuleIssue.RANGE,hit);
        if(!accessible(actor,hit))
            throw new Refused(level.hasChunkAt(hit)?ModuleIssue.PROTECTED:ModuleIssue.UNLOADED,hit);
        if(!MachinePorts.permitted(actor,level,hit) || !PortReadout.allowedSight(actor,hit))
            throw new Refused(ModuleIssue.RANGE,hit);
        var plant=VoxelPlant.read(level,hit);
        if(!plant.formed())throw new Refused(switch(plant.phase()){
            case OFFLINE -> ModuleIssue.UNLOADED;
            case TOO_LARGE -> ModuleIssue.SIZE;
            default -> ModuleIssue.SPLIT;
        },hit);
        var lo=plant.bounds().min();
        var hi=plant.bounds().max();
        var size=hi.subtract(lo);
        if(plant.parts().size()>ModuleSpan.CELLS || !ModuleSpan.allowed(size.getX(),size.getY(),size.getZ()))
            throw new Refused(ModuleIssue.SIZE,hit);
        var regions=new LinkedHashMap<BlockPos,ModuleRule>();
        for(var pos:new java.util.TreeSet<>(plant.parts().keySet())){
            if(!nearby(actor,pos))throw new Refused(ModuleIssue.RANGE,pos);
            if(!accessible(actor,pos))
                throw new Refused(level.hasChunkAt(pos)?ModuleIssue.PROTECTED:ModuleIssue.UNLOADED,pos);
            var live=level.getBlockState(pos);
            var element=rule(live);
            if(element==null || !(live.getBlock() instanceof VoxelPlantBlock))throw new Refused(ModuleIssue.CHANGED,pos);
            regions.put(pos,element);
        }
        return new PlantCut(lo,collect(level,lo,new ModuleSpan(size.getX(),size.getY(),size.getZ()),regions));
    }

    private static ModuleDrawing collect(ServerLevel level, BlockPos pin, ModuleSpan span, Map<BlockPos, ModuleRule> regions) {
        var cells = new ArrayList<Part>();
        for (var pair : regions.entrySet()) {
            var p = pair.getKey();
            var rule = pair.getValue();
            var live = level.getBlockState(p);
            var ports = PortStencil.of(live) == null ? null : MachinePorts.resolve(level, p, live);
            var src = new Source(level, p, live, ports, regions::containsKey);
            if (!rule.complete(src)) throw new Refused(ModuleIssue.SPLIT, p);
            var shell = rule.shell(live);
            if (shell.getBlock() != live.getBlock() || ports != null && !ports.valid())
                throw new Refused(ModuleIssue.UNKNOWN, p);
            var note = rule.read(src);
            int links = ModuleLinks.contacts(src);
            int mask = rule.sockets(shell, note) | links;
            if (ports != null && ports.type() != null) {
                for (var role : ports.type().roles()) {
                    var face = ports.side(role);
                    // Unused optional roles shouldn't make every corner sparkle.
                    if (ModuleLinks.mandatory(ports, role) || ModuleLinks.joined(src, face)) mask |= ModuleRule.bit(face);
                }
            }
            for (var side : Direction.values()) {
                if ((mask & ModuleRule.bit(side)) != 0 && src.inside(ModuleLinks.neighbor(p, shell, side)))
                    mask &= ~ModuleRule.bit(side);
            }
            cells.add(new Part(p.subtract(pin), rule, shell, note, ports, mask, links));
        }
        return new ModuleDrawing(span, cells);
    }
}
