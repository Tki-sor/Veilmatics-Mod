package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.research.ResearchView;
import java.util.HashMap;
import java.util.List;
import net.minecraft.client.gui.Font;

/// One interpolation clock per open chart. The meter chases receipts, never
/// extrapolates ahead of them. A login, re-layout or return from JEI is not a
/// discovery: animate only a live order becoming known while this screen is open.
final class TechnologyClock {
    private ResearchView previous = ResearchView.EMPTY;
    private String breakthrough = "";
    private List<String> opened = List.of();
    private double now, delivered, shown, start, edge;
    private final HashMap<String,Integer> places = new HashMap<>();
    private final HashMap<String,Caption> captions = new HashMap<>();
    record Caption(String text, int width) {}

    Caption caption(TechnologyChart.Node node, Font font) {
        var old = captions.get(node.id());
        if (old != null) return old;
        var title = node.tech().title().getString();
        var fresh = new Caption(title, font.width(title));
        captions.put(node.id(), fresh);
        return fresh;
    }

    boolean releasing() { return !breakthrough.isEmpty(); }
    int order(String id) { return places.getOrDefault(id,0); }
    private void refreshQueue(List<String> queue) {
        places.clear();
        for (int i=0; i<queue.size(); i++) places.put(queue.get(i),i+1);
    }

    void sync(ResearchView next) {
        breakthrough="";
        captions.clear();
        refreshQueue(next.queue());
        previous=next;
        shown=delivered=read(next);
    }

    void tick(TechnologyChart chart, ResearchView next, double seconds, double elapsed) {
        boolean reduced=WorkshopMotion.reduced();
        now=seconds;
        if (reduced || seconds-start>=.94) breakthrough="";
        if (next!=previous) {
            if (!next.queue().equals(previous.queue())) refreshQueue(next.queue());
            String was=previous.project();
            if (!was.isEmpty() && !previous.known(was) && next.known(was) && !reduced) {
                breakthrough=was;
                start=seconds;
                edge=shown;
                opened=chart.nodes().stream().filter(n->!next.known(n.id())
                        && n.tech().prerequisites().contains(was) && TechnologyPlot.available(n,next))
                        .map(TechnologyChart.Node::id).toList();
            }
            delivered=read(next);
            if (!was.equals(next.project()) || next.paused() || delivered<shown) shown=delivered;
            previous=next;
        }
        if (reduced || delivered-shown<.00002) shown=delivered;
        else shown+=(delivered-shown)*(1-Math.exp(-elapsed*17));
    }

    private static double read(ResearchView state) {
        if (state.project().isEmpty()) return 0;
        return TechnologyPlot.portion(state,state.project(),1_000_000)/1_000_000.;
    }

    int filled(int pixels) {
        return (int)Math.round(shown*pixels);
    }

    boolean closing(String id) {
        return !breakthrough.isEmpty() && breakthrough.equals(id);
    }

    double edge() {
        return edge+(1-edge)*Math.min(1,(now-start)/.18);
    }

    double pulse() {
        return Math.clamp((now-start-.16)/.54,0,1);
    }

    /// New routes are revealed in order once the signal reaches the branch.
    double reveal(String id) {
        if (breakthrough.isEmpty()) return 0;
        if (breakthrough.equals(id)) return Math.sin(Math.PI*Math.min(1,(now-start)/.62));
        int order=opened.indexOf(id);
        if (order<0) return 0;
        double offset=.56+.15*order/Math.max(1,opened.size()-1);
        return Math.sin(Math.PI*Math.clamp((now-start-offset)/.22,0,1));
    }
}
