package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.GOLD;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.MINT;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.PAPER;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.RED;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.SILVER;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.server.FlowChartItem;
import io.github.tki_sor.veilmatics.simulation.BranchBeam;
import io.github.tki_sor.veilmatics.simulation.BranchBeam.Ratio;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.FlowChart;
import io.github.tki_sor.veilmatics.simulation.RelayGear;
import io.github.tki_sor.veilmatics.simulation.WeighTrial;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.recipe.IFocusGroup;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;

import static io.github.tki_sor.veilmatics.simulation.WeighTrial.*;

/// The same escapement drives the demonstration, preview and real valve.
/// Captured discharges can be weighed, but never silently resimulated.
final class YokePlate extends ProcessPlate {
    private static final int RATIO=3, MODE=4, MOTOR=5, JUMP=6, START=32, WIDTH=160, MID=108;
    private static final int WATER=0xff63d9eb, BRASS=0xffffbb63, COPPER=0xffca663a,
            LAC=0xff8b4330, SHADOW=0xff102028, BORE=0xff193849, DULL=0xff5c7b7f;
    private static final Component[] FACE = java.util.Arrays.stream(Direction.values())
            .map(side -> Component.translatable("factory.veilmatics.side."+side.getSerializedName()))
            .toArray(Component[]::new);
    private static final String[] SLOTS = {"yoke","valve","pump","drum","sheet"};
    private static final Scrubber TAPE = new Scrubber() {
        @Override public boolean contains(double x, double y) { return x>=24 && x<202 && y>=96 && y<121; }
        @Override public double fraction(double x, double y) { return Math.clamp((x-START)/WIDTH,0,1); }
    };
    private WeighTrial model;
    private Component[][] labels;
    private Component weight, aFace, bFace, setting;

    YokePlate(MachineRecipe recipe) { super(recipe,null,TAPE); }

    static MachineRecipe lesson() {
        return card(Machine.INTERLOCK, "distributor", "weigh.title", List.of(), List.of(
                stack(Port.FRONT, ContentRegistry.SPLIT_YOKE_ITEM.get(), 1),
                stack(Port.LEFT, ContentRegistry.SHUTTLE_VALVE_ITEM.get(), 1),
                stack(Port.TOP, ContentRegistry.RELAY_PUMP_ITEM.get(), 1),
                stack(Port.REAR, ContentRegistry.FLOW_PLOTTER_ITEM.get(), 1),
                stack(Port.RIGHT, ContentRegistry.FLOW_CHART.get(), 1)),
                List.of(), ProcessStats.unpowered(TICKS), text("weigh.line"), text("weigh.replay"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int i=0; i<SLOTS.length; ++i) builder.addSlot(CRAFTING_STATION,4,24+i*20)
                .addItemStacks(recipe.kept().get(i).displayStacks())
                .addRichTooltipCallback(ProcessLayout.hint(text("weigh."+SLOTS[i])));
    }

    void focus(IFocusGroup group) {
        for (var focus : group.getAllFocuses()) {
            var item = focus.getTypedValue().getItemStack().orElse(null);
            if (item == null || !item.is(ContentRegistry.FLOW_CHART.get())) continue;
            var chart = FlowChartItem.read(item);
            if (chart == null) continue;
            load(chart, WeighTrial.leading(chart,-1), -1);
            return;
        }
    }

    void load(FlowChart chart, int face, int cursor) {
        var p = preview();
        p.hydraulic = chart;
        p.settingAt(3,face + 6*WeighTrial.leading(chart,face));
        p.settingAt(4,1);
        p.cycleTicks(chart.ticks(),now());
        if (cursor >= 0) p.seek((cursor*FlowChart.STEP+.25)/chart.ticks(), now());
    }

    private boolean live() { return preview().hydraulic!=null && preview().setting(4,0)==1; }
    private int left() { return preview().setting(3,6)%6; }
    private int right() { return preview().setting(3,6)/6; }
    private Ratio ratio() { return Ratio.read(preview().setting(0,0)); }
    private RelayGear drive() { return RelayGear.at(preview().setting(1,1)); }
    private int gate() { return preview().setting(2,0); }
    private static Component volume(long amount) {
        String name = amount < 1000000L ? EngineeringUnits.volume((int)amount)
                : EngineeringUnits.number(amount/1000000.0)+" kB";
        return Component.literal(name);
    }

    private WeighTrial reel() {
        var source = live() ? preview().hydraulic : null;
        var r = ratio();
        if (model!=null && model.matches(r,drive(),gate(),source,left(),right())) return model;
        model = new WeighTrial(r,drive(),gate(),source,left(),right());
        labels = new Component[4][model.length()];
        for (int i=0; i<model.length(); ++i) {
            var beat = model.beat(i);
            labels[0][i] = volume(beat.sumA());
            labels[1][i] = volume(beat.sumB());
            labels[2][i] = Component.literal(Integer.toString(beat.comparator()));
            labels[3][i] = text(beat.retreat()?"weigh.refuge":model.measured()?"weigh.hint":"weigh.call",
                    beat.next()?"B":"A");
        }
        weight = Component.literal(r.a+" : "+r.b);
        aFace = model.measured()?text("weigh.face","A",FACE[left()]):text("weigh.left");
        bFace = model.measured()?text("weigh.face","B",FACE[right()]):text("weigh.right");
        setting = source==null ? volume(drive().packetMb) : Component.translatable(
                source.hot()?"block.minecraft.lava":"block.minecraft.water");
        return model;
    }

    @Override int keyAt(double x, double y) {
        if (y<21 || y>=96 || x<23 || x>=201) return -1;
        if (y<35) return x<71 ? MODE : x<153 ? RATIO : MOTOR;
        if (x<72) return A;
        if (x>=153) return B;
        return JUMP;
    }

    private static int neighbor(int selected, int other) {
        int value=(selected+1)%6;
        return value==other ? (value+1)%6 : value;
    }

    @Override void pressKey(int key) {
        var p=preview();
        var m=reel();
        switch (key) {
            case MODE -> {
                if (p.hydraulic != null) {
                    p.settingAt(4,live()?0:1);
                    p.cycleTicks(live()?p.hydraulic.ticks():TICKS,now());
                } else p.settingAt(2,0);
            }
            case RATIO -> p.settingAt(0,ratio().next().ordinal());
            case MOTOR -> {
                if (!live()) p.settingAt(1,drive().next().ordinal());
                else p.settingAt(3,right()+6*left());
            }
            case A, B -> {
                if (live()) p.settingAt(3,key==A ? neighbor(left(),right())+6*right()
                        : left()+6*neighbor(right(),left()));
                else {
                    p.settingAt(2,gate()^key);
                    p.seek((ISOLATE+.25)/LENGTH,now());
                }
            }
            case JUMP -> {
                int i=m.next(m.at(p.frame(now()).phase()));
                p.seek((m.start(i)+.25)/m.ticks(),now());
            }
        }
    }

    @Override Component stage(double phase) {
        var m=reel();
        var s=m.beat(m.at(phase));
        if (m.measured()) return text(s.active()?"weigh.actual":"weigh.none");
        if (s.retreat()) return text("weigh.fallback");
        if (s.source()==0) return text("weigh.empty");
        if (s.closed()!=0) return text("weigh.shut");
        return text("weigh.weight");
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var m=reel();
        int k=m.at(frame.phase());
        var s=m.beat(k);
        double advance = Math.clamp((frame.phase()*m.ticks()-m.start(k))/(m.end(k)-m.start(k)),0,1);
        var prev=m.beat(Math.max(0,k-1));
        double w=Math.min(1,advance*2.8);
        w=w*w*(3-2*w);
        int p=prev.comparator(), q=s.comparator();
        double angle=((p==0?0:p-8)*(1-w)+(q==0?0:q-8)*w)/7;
        boolean actual=m.measured();
        ProcessArt.text(g,text(actual?"weigh.actual":gate()==0?"weigh.trial":"weigh.clear"),47,24,40,
                overKey(MODE)?PAPER:actual?MINT:SILVER);
        ProcessArt.text(g,weight,112,24,44,overKey(RATIO)?PAPER:GOLD);
        ProcessArt.text(g,setting,177,24,41,overKey(MOTOR)?PAPER:actual?MINT:SILVER);
        for (int side=A;side<=B;side++) {
            boolean a=side==A;
            int x=a?48:176, dir=a?1:-1, dye=a?WATER:BRASS;
            int l=a?61:139, r=a?86:164;
            int peg=a?87:136;
            boolean closed=(s.closed() & side)!=0;
            int amount=a?s.fromA():s.fromB();
            int fill=m.height(a?s.sumA():s.sumB());
            ProcessArt.text(g,a?aFace:bFace,x,36,41,overKey(side)?PAPER:closed?RED:a?WATER:GOLD);
            if (fill>0) {
                g.fill(x-7,71-fill,x+7,71,a?0xff226a8f:0xff9b5733);
                g.fill(x-7,71-fill,x+7,72-fill,dye);
            }
            if (amount>0) {
                int front=(int)Math.round(advance*(r-l+9));
                int from=Math.max(0,front-9), to=Math.min(r-l,front);
                if (to>from) {
                    int first=a?r-to:l+from, last=a?r-from:l+to;
                    g.fill(first,57,last,60,dye);
                    g.fill(first,57,last,58,PAPER);
                }
            }
            if (closed) {
                int lever=x+dir*14;
                g.fill(lever-2,54,lever+2,63,LAC);
                g.fill(lever-1,54,lever+1,61,RED);
                g.fill(lever-3,53,lever+3,55,PAPER);
            }
            for (int i=0;i<(a?ratio().a:ratio().b);i++) {
                int bolt=peg-dir*i*4;
                g.fill(bolt,26,bolt+3,31,dye);
                g.fill(bolt,26,bolt+3,27,PAPER);
            }
            int y=57-(int)Math.round(dir*angle*7);
            int piston=a?93:130;
            g.fill(piston-4,y-6,piston+5,y+7,a?0xff216e82:LAC);
            g.fill(piston-3,y-5,piston+4,y+6,dye);
            g.fill(piston-3,y+2,piston+4,y+5,a?0xff3183a0:COPPER);
            g.fill(piston-2,y-5,piston-1,y+5,PAPER);
            ProcessArt.text(g,labels[side-1][k],x,77,42,dye);
            if (overKey(side)) g.fill(x-19,88,x+19,89,dye);
        }
        for (int x=91;x<=132;x++) {
            int y=57+(int)Math.round((x-111.5)*angle*(7/18.5));
            g.fill(x,y-1,x+1,y+3,LAC);
            g.fill(x,y-1,x+1,y+1,BRASS);
            g.fill(x,y-1,x+1,y,PAPER);
        }
        g.fill(107,53,117,63,COPPER);
        g.fill(108,54,116,62,BRASS);
        g.fill(109,55,115,61,SHADOW);
        g.fill(110,56,114,60,s.retreat()?RED:actual?MINT:s.probing()?SILVER:s.next()?BRASS:WATER);
        ProcessArt.text(g,labels[2][k],112,65,26,q==0?DULL:PAPER);
        ProcessArt.text(g,labels[3][k],112,79,68,overKey(JUMP)?PAPER:s.retreat()?RED:s.next()?GOLD:WATER);
        trace(g,m,k);
    }

    private static void trace(GuiGraphicsExtractor g, WeighTrial m, int k) {
        for (int t=0;t<m.length();t++) {
            var sample=m.beat(t);
            int l=START+(int)Math.round(WIDTH*m.start(t)/(double)m.ticks());
            int r=START+(int)Math.round(WIDTH*m.end(t)/(double)m.ticks());
            if (t==m.length()-1) l=Math.min(l,r-1);
            if (sample.fromA()>0) g.fill(l,MID-m.pen(sample.fromA()),r,MID,WATER);
            if (sample.fromB()>0) g.fill(l,MID+1,r,MID+1+m.pen(sample.fromB()),BRASS);
            g.fill(l,97,r,99,sample.retreat()?RED:sample.next()?0xffcb8245:0xff307994);
            if (sample.closed()!=0) g.fill(l,117,r,118,RED);
        }
        int pos=Math.min(START+WIDTH-1,START+(2*m.start(k)+m.end(k)-m.start(k))*WIDTH/(2*m.ticks()));
        g.fill(pos,96,pos+1,119,PAPER);
        g.fill(pos-2,95,pos+3,97,GOLD);
    }

    @Override void describePosition(ITooltipBuilder tip, double phase) {
        var m=reel();
        var s=m.beat(m.at(phase));
        tip.add(text("weigh.pair",s.fromA(),s.fromB()));
        tip.add(text("weigh.total",s.sumA(),s.sumB()));
        tip.add(text("weigh.signal",s.comparator()));
        tip.add(text(m.measured()?"weigh.measure":"weigh.ink"));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        var m=reel();
        int index=m.at(preview().frame(now()).phase());
        var s=m.beat(index);
        switch (keyAt(x,y)) {
            case MODE -> tip.add(text(preview().hydraulic==null?"weigh.demo":"weigh.mode"));
            case MOTOR -> {
                if (m.measured()) tip.add(text("weigh.swap"));
                else {
                    var pump=drive();
                    tip.add(text("weigh.motor",pump.packetMb,EngineeringUnits.power(pump.powerW)));
                    tip.add(text("weigh.stock",volume(s.source())));
                }
            }
            case RATIO -> {
                tip.add(text("weigh.goal",ratio().a,ratio().b,BranchBeam.QUANTUM));
                tip.add(text("weigh.overshoot"));
            }
            case A, B -> {
                boolean first=keyAt(x,y)==A;
                tip.add(text("weigh.measured",first?aFace:bFace,first?s.fromA():s.fromB(),
                        first?s.sumA():s.sumB()));
                tip.add(text(m.measured()?"weigh.face_select":"weigh.fault"));
            }
            case JUMP -> {
                tip.add(text("weigh.signal",s.comparator()));
                tip.add(text(m.measured()?"weigh.measure":"weigh.watch"));
                tip.add(text("weigh.next"));
            }
        }
    }
}
