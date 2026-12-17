package io.github.tki_sor.veilmatics.research;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import org.jspecify.annotations.Nullable;

/// Split the *net* order. An item appears on exactly one line, even if
/// several stages consume it. A belt reservation is visible but not a
/// delivery; an idle analyzer's excess stock cannot pay the next study.
public final class ResearchSupply {
    private ResearchSupply() {}

    public enum Group { NOW, LATER, LOCKED }
    public record Line(ResearchBill.Row row, String project, BigInteger now, BigInteger later,
                       int enRoute, boolean stalled, @Nullable Technology source) {
        public Group group() {
            if (source!=null) return Group.LOCKED;
            return now.signum()>0 ? Group.NOW : Group.LATER;
        }
    }

    public static List<Line> split(ResearchView view, ResearchBill bill) {
        var first=new LinkedHashMap<net.minecraft.world.item.Item,String>();
        for (String id:bill.projects()) {
            var tech=TechTree.find(id);
            if (tech==null) continue;
            for (var cost:tech.costs()) if (view.remaining(id,cost.item()).signum()>0)
                first.putIfAbsent(cost.item(),id);
        }
        boolean live=bill.projects().contains(view.project());
        boolean blocked=view.status()==ResearchView.Status.MISSING || view.waiting()>0;
        var lines=new ArrayList<Line>();
        for (var row:bill.rows()) {
            if (row.missing().signum()==0) continue;
            var item=row.item();
            var now=live ? view.remaining(view.project(),item)
                    .subtract(BigInteger.valueOf((long)row.active()+row.stocked()))
                    .max(BigInteger.ZERO).min(row.missing()) : BigInteger.ZERO;
            int transit=now.signum()==0?0:view.scheduled(item);
            boolean urgent=blocked && !view.paused() && now.signum()>0
                    && row.active()==0 && row.stocked()==0 && transit==0;
            lines.add(new Line(row,first.get(item),now,row.missing().subtract(now),transit,
                    urgent,TechTree.missingSource(item,view)));
        }
        // Preserve the order on the production line for equal priorities.
        lines.sort(Comparator.comparing(Line::group).thenComparing(line->!line.stalled())
                .thenComparing(line->line.enRoute()>0));
        return List.copyOf(lines);
    }
}
