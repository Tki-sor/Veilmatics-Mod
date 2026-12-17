package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.LoomPart.Kind;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import static io.github.tki_sor.veilmatics.server.LoomPart.bit;

/// A player's actual open rack is the pattern. Order lanes by the source
/// parts, not by a projection onto the camera or by their material. Through
/// a turn the inside lanes take the short elbow and never cross the outside.
public final class LoomHarness {
    private LoomHarness() {}

    public record Plan(List<List<LoomPart>> rows, List<List<LoomPart>> layouts, int clash, long stamp,
                       @Nullable RackGauge gauge, boolean fromGauge) {}

    public static boolean equipped(Player player) {
        return player.getOffhandItem().is(ContentRegistry.POWER_PROBE.get());
    }

    private static Direction leg(BlockPos a, BlockPos b) {
        for (var d : Conduits.FACES) if (a.relative(d).equals(b)) return d;
        throw new IllegalArgumentException("not a unit step");
    }

    /// Both endpoints of the bend are fixed by its incoming cross section.
    /// For a quarter turn U -> V, the transported axis V becomes -U.
    static LoomPart carry(LoomPart prev, Direction u, Direction v) {
        boolean forward = prev.sends(u);
        boolean reverse = prev.accepts(u);
        int a = bit(u.getOpposite()), b = bit(v);
        int mask = a | b;
        int input = LoomPart.ALL ^ ((forward ? 0 : a) | (reverse ? 0 : b));
        int output = LoomPart.ALL ^ ((forward ? 0 : b) | (reverse ? 0 : a));
        int along = u == v ? 8 : u.getAxisDirection() == v.getAxisDirection()
                ? 16 - prev.offset(v.getAxis()) : prev.offset(v.getAxis());
        return new LoomPart(0,prev.kind(),
                u.getAxis() == Direction.Axis.X ? along : prev.x(),
                u.getAxis() == Direction.Axis.Y ? along : prev.y(),
                u.getAxis() == Direction.Axis.Z ? along : prev.z(),
                mask,0,input,output,prev.fixed());
    }

    private static @Nullable LoomPart reuse(List<LoomPart> old, LoomPart want) {
        for (var part : old) {
            if (part.kind() == want.kind() && part.x() == want.x() && part.y() == want.y() && part.z() == want.z()
                    && (want.sides() & part.sides() & ~part.blocked()) == want.sides()
                    && ((part.input() ^ want.input()) & want.sides()) == 0
                    && ((part.output() ^ want.output()) & want.sides()) == 0) return part;
        }
        return null;
    }

    /// Null means there isn't an open pattern at the anchor. A blocked
    /// pattern is deliberately distinct: it must not fall back to a solo run.
    public static @Nullable Plan quote(Level level, List<BlockPos> path, Kind held) {
        return quote(level,path,held,null);
    }

    public static @Nullable Plan quote(Level level, List<BlockPos> path, Kind held, @Nullable RackGauge gauge) {
        if (path.size() < 2 || !LoomOrder.continuous(path)) return null;
        var source = path.getFirst();
        var first = leg(source,path.get(1));
        var seen = new HashMap<BlockPos,List<LoomPart>>();
        Function<BlockPos,List<LoomPart>> before = pos -> seen.computeIfAbsent(pos,
                p -> Conduits.preview(level,p));
        var initial = before.apply(source);
        var pattern = initial.stream().filter(p -> p.open(first)).toList();
        boolean fromGauge = pattern.size()<2 || pattern.stream().noneMatch(p -> p.kind() == held);
        if (fromGauge) {
            if (gauge == null) return null;
            pattern = gauge.project(first);
            if (pattern.stream().noneMatch(p -> p.kind() == held)) return null;
        }
        var future = new HashMap<BlockPos,List<LoomPart>>();
        Function<BlockPos,List<LoomPart>> after = p -> {
            var row = future.get(p);
            return row != null ? row : before.apply(p);
        };
        var rows = new ArrayList<List<LoomPart>>();
        var layouts = new ArrayList<List<LoomPart>>();
        var lead = new ArrayList<LoomPart>();
        if (!fromGauge) {
            rows.add(pattern);
            layouts.add(initial);
            lead.add(pattern.getFirst());
        }
        int clash = pattern.stream().anyMatch(p -> !p.accepts(first) && !p.sends(first)) ? 0 : path.size();
        var extended = new boolean[pattern.size()];
        var previous = pattern;
        for (int i = fromGauge?0:1; i < path.size(); ++i) {
            var pos = path.get(i);
            var u = i == 0 ? first : leg(path.get(i-1),pos);
            var v = i+1 == path.size() ? u : leg(pos,path.get(i+1));
            var block = PowerCableBlock.loaded(level,pos);
            if (block == null || !Conduits.site(level,pos,block)) clash = Math.min(clash,i);
            var old = before.apply(pos);
            var group = new ArrayList<LoomPart>();
            var total = new ArrayList<>(old);
            for (int n = 0; n < previous.size(); ++n) {
                var want = carry(previous.get(n),u,v);
                var same = reuse(old,want);
                if (same == null) {
                    total.add(want);
                    extended[n] = true;
                } else if (extended[n]) {
                    // Past the first new section, don't bridge two live nets.
                    clash = Math.min(clash,i);
                }
                group.add(same == null ? want : same);
            }
            var layout = total.size() == old.size() ? old : List.copyOf(total);
            var keyed = Conduits.keyed(layout);
            future.put(pos,keyed);
            layouts.add(layout);
            rows.add(List.copyOf(group));
            lead.add(group.getFirst());
            var back = pos.relative(u.getOpposite());
            var upstream = after.apply(back);
            var keyedGroup = new ArrayList<LoomPart>();
            int next = old.size();
            for (int n = 0; n < group.size(); ++n) {
                var part = group.get(n);
                var actual = part.id() == 0 ? keyed.get(next++) : part;
                keyedGroup.add(actual);
                if (i == 0) {
                    if (extended[n] && (PowerCableBlock.loaded(level,back) == null
                            || LoomLinks.mate(keyed,upstream,actual,u.getOpposite()) > 0)) clash = 0;
                } else if (LoomLinks.mate(upstream,keyed,previous.get(n),u) != actual.id()
                        || LoomLinks.mate(keyed,upstream,actual,u.getOpposite()) != previous.get(n).id()) {
                    clash = Math.min(clash,i);
                }
                if (i == path.size()-1 && extended[n]) {
                    // Leave the new end open for a machine or for continuing
                    // the run. Splicing to another rack takes a separate edit.
                    var end = pos.relative(v);
                    if (PowerCableBlock.loaded(level,end) == null
                            || LoomLinks.mate(keyed,after.apply(end),actual,v) > 0) clash = Math.min(clash,i);
                }
            }
            previous = keyedGroup;
        }
        for (int i = fromGauge?0:1; i < clash; ++i) {
            var pos = path.get(i);
            if (!LoomRoute.neighborhood(level,pos,before,after)) clash = i;
        }
        return new Plan(List.copyOf(rows),List.copyOf(layouts),clash == path.size() ? -1 : clash,
                LoomOrder.runStamp(level,path,lead) ^ (fromGauge ? 0x1eaa45f79L*gauge.hashCode() : 0L),gauge,fromGauge);
    }
}
