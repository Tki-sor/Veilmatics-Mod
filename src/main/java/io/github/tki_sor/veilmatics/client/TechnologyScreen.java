package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.TechnologyPlot.*;
import static com.mojang.blaze3d.platform.InputConstants.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.research.ResearchView;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.research.ResearchBill;
import io.github.tki_sor.veilmatics.research.ResearchRoute;
import io.github.tki_sor.veilmatics.research.ResearchSupply;
import io.github.tki_sor.veilmatics.research.TechTree;
import io.github.tki_sor.veilmatics.research.Technology;
import io.github.tki_sor.veilmatics.client.TechnologyChart.Node;
import io.github.tki_sor.veilmatics.client.TechnologyChart.Viewport;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/// A non-pausing industrial drafting table. Research progress and recipe permission
/// come exclusively from the server. The client retains only navigation preferences.
public final class TechnologyScreen extends Screen implements WorkshopSurface {
    private enum Drag { NONE, MAP, PREVIEW, SCROLL }
    private record Intent(Box area, Runnable run) {}
    private record Box(int x, int y, int w, int h) {
        boolean hit(double u, double v) { return u>=x && u<x+w && v>=y && v<y+h; }
        boolean hover(GuiGraphicsExtractor g) { return hit(g.mouseX(),g.mouseY()); }
    }
    private record Bookmark(String id, double x, double y, double zoom) {}
    private static @Nullable Boolean folded;
    private static boolean milestones;
    private final TechnologyClock clock = new TechnologyClock();
    private String planning = "";
    private static @Nullable Bookmark memory;
    private static final Box NONE = new Box(0,0,0,0);
    private final @Nullable Screen back;
    private final TechnologyChart chart = new TechnologyChart();
    private final Viewport map = new Viewport();
    private final ResearchPreview scene = new ResearchPreview();
    private final ResearchShelf shelf = new ResearchShelf(scene);
    private boolean showCosts;
    private final List<Intent> actions = new ArrayList<>();
    private final List<Intent> markActions = new ArrayList<>();
    private final java.util.Map<ResearchSupply.Line, StudyMarks.Choice> scopes = new java.util.IdentityHashMap<>();
    private final String request;
    private final List<String> topics = TechTree.fields().stream().filter(k -> !chart.topic(k).isEmpty()).toList();
    private EditBox search;
    private String query = "", selected = "", field = "", watching = "";
    private int nav, side, split, header, footer, detailScroll, maxScroll, topicOffset;
    private boolean compact, railIcons, primer, billOpen;
    private int queueOffset, queueLimit, detailsSaved;
    private boolean singleBill, queueOpen, jump;
    private long reviewRevision;
    private List<String> removing=List.of();
    private @Nullable ResearchBill shownBill;
    private List<ResearchSupply.Line> shopping=List.of();
    private Box queueBounds=NONE;
    private Box viewport = NONE, scrollBox = NONE, grip = NONE, topicBox = NONE, searchBox = NONE;
    private Drag drag = Drag.NONE;
    private double travel;
    private boolean doubleClick;
    private long lastFrame;
    private Fieldbook.@Nullable Symbol hover;
    private ResearchView state = ResearchView.EMPTY;

    public TechnologyScreen(@Nullable Screen back, String techId) {
        super(tr("title"));
        this.back = back;
        this.request = techId;
    }

    public static void open(@Nullable Screen back, String techId) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        if (back == null) WorkshopMode.interrupt(mc);
        mc.gui.setScreen(new TechnologyScreen(back, techId));
    }

    static void forget() { memory = null; }
    Fieldbook.@Nullable Symbol symbol() { return hover; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(GuiGraphicsExtractor g) {}
    @Override public void onClose() {
        remember();
        minecraft.gui.setScreen(back);
    }

    @Override public void removed() {
        remember();
        super.removed();
    }

    private void remember() {
        // A transient view from a search, a filter or a JEI jump must not
        // replace the player's zoomed view, or turn into the next default.
        if (!selected.isEmpty() && map.z > 0 && map.manual)
            memory = new Bookmark(selected,map.targetX,map.targetY,map.targetZoom);
    }

    static Component tr(String key, Object... args) {
        return Component.translatable("research_map.veilmatics."+key,args);
    }

    @Override protected void init() {
        state = ResearchClient.view();
        compact = width < 474 || height < 282;
        railIcons = width<394 || (folded==null ? width<500 : folded);
        header = compact ? 35 : 41;
        footer = milestones ? compact?23:26 : compact?17:19;
        nav = railIcons ? 27 : Math.clamp(width/7,77,115);
        side = Math.clamp((width+2)/3,119,254);
        split = width-side;
        // The same instance is restored by JEI, by the fold button and on
        // a window resize. A new project in the meantime is not a camera order.
        boolean same=!selected.isEmpty();
        var saved = same ? new Bookmark(selected,map.targetX,map.targetY,map.targetZoom):memory;
        int toolbar = compact ? 20 : 23;
        map.bounds(nav,header+toolbar,split-nav,height-header-footer-toolbar,chart.xMax,chart.yMax);
        int extra = map.width>270 ? 112 : map.width>208 ? 85 : 66;
        searchBox = new Box(nav+4,header+3,Math.min(170,map.width-extra-8),toolbar-6);
        search = addWidget(new EditBox(font,searchBox.x+13,searchBox.y+(searchBox.h-8)/2,
                searchBox.w-23,11,tr("search")));
        search.setBordered(false);
        search.setTextShadow(false);
        search.setTextColor(TEXT);
        search.setMaxLength(64);
        search.setHint(tr("search_hint").copy().withColor(DIM&0xffffff));
        search.setValue(query);
        search.setResponder(this::searchChanged);
        drag = Drag.NONE;
        if (chart.nodes().isEmpty()) return;
        if (!same && chart.find(request)!=null) {
            select(request);
            map.begin(chart.find(request),List.of());
        } else if (saved!=null && chart.find(saved.id)!=null) {
            if (!same) select(saved.id);
            if (!same) map.manual=true;
            map.set(saved.x,saved.y,saved.zoom,true);
        } else {
            var frontier=chart.nodes().stream().filter(n->!state.known(n.id())&&available(n,state)).toList();
            var focus=chart.find(state.project());
            if (focus==null) {
                // Prefer the player's furthest reachable stage over a
                // skipped starter branch at the opposite end of the chart.
                var choices=frontier.isEmpty()?chart.nodes():frontier;
                focus=choices.getFirst();
                for (var n:choices) if (n.x()>focus.x()) focus=n;
            }
            select(focus.id());
            map.begin(focus,frontier);
        }
        watching=state.project();
        clock.sync(state);
    }

    private void select(String id) {
        if (chart.find(id)==null) return;
        if (primer) togglePrimer();
        if (billOpen) toggleBill();
        if (queueOpen) toggleQueue();
        if (!id.equals(selected)) {
            detailScroll = 0;
            showCosts = false;
            shelf.reset();
        }
        selected = id;
        chart.select(id);
    }

    private void locate(String id) {
        var node = chart.find(id);
        if (node == null) return;
        select(id);
        field = "";
        map.show(node);
    }

    private String filter() { return query.strip().toLowerCase(Locale.ROOT); }

    private void searchChanged(String term) {
        query = term;
        field = "";
        String key = filter();
        if (key.isEmpty()) return;
        var hits = chart.nodes().stream().filter(n->n.matches(key)).toList();
        if (!hits.isEmpty()) {
            remember();
            map.manual=false;
            select(hits.getFirst().id());
            map.frame(hits);
        }
    }

    private void findNext(boolean reverse) {
        var current=chart.find(selected);
        var nodes=chart.nodes();
        int idx=nodes.indexOf(current);
        for (int i=1;i<=nodes.size();i++) {
            Node hit=nodes.get(Math.floorMod(idx+(reverse?-i:i),nodes.size()));
            if (hit.matches(filter())) { locate(hit.id()); break; }
        }
    }

    private void home() {
        search.setValue("");
        field = "";
        map.fit(false);
    }

    private void topic(String name) {
        search.setValue("");
        field = name.equals(field) ? "" : name;
        if (field.isEmpty()) { home(); return; }
        var list = chart.topic(field);
        if (!list.contains(chart.find(selected)))
            select(list.stream().filter(n->!state.known(n.id()) && available(n,state)).findFirst()
                    .orElseGet(()->list.stream().filter(n->!state.known(n.id())).findFirst().orElse(list.getFirst())).id());
        remember();
        map.manual=false;
        map.frame(list);

    }

    @Override public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
        if (!e.isLeftMouse() && !e.isMiddleMouse() && !e.isRightMouse()) return false;
        double x=e.x(), y=e.y();
        drag=Drag.NONE;
        if (searchBox.hit(x,y) && e.isLeftMouse()) {
            setFocused(search);
            if (x >= searchBox.x+searchBox.w-10) search.setValue("");
            else search.mouseClicked(e,twice);
            return true;
        }
        clearFocus();
        if (!primer && !billOpen && !queueOpen && shelf.click(e)) return true;
        jump=e.hasShiftDown();
        if (billOpen && e.isRightMouse()) for (var mark:markActions) {
            if (mark.area.hit(x,y)) { mark.run.run(); return true; }
        }
        if (e.isLeftMouse()) for (var action:actions) {
            if (action.area.hit(x,y)) { action.run.run(); return true; }
        }
        if (viewport.hit(x,y)) {
            if (twice || !e.isLeftMouse()) scene.reset();
            else drag=Drag.PREVIEW;
        } else if (map.contains(x,y)) {
            map.stop();
            drag=Drag.MAP;
            travel=0;
            doubleClick=twice;
        } else if (grip.hit(x,y)) drag=Drag.SCROLL;
        return true;
    }

    @Override public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        switch (drag) {
            case MAP -> {
                travel += Math.abs(dx)+Math.abs(dy);
                if (travel>2) map.pan(dx,dy);
            }
            case PREVIEW -> scene.drag(dx,dy);
            case SCROLL -> scroll((int)Math.round(dy*maxScroll/Math.max(1,scrollBox.h-grip.h)));
            default -> { if (search.isFocused()) return search.mouseDragged(e,dx,dy); }
        }
        return true;
    }

    @Override public boolean mouseReleased(MouseButtonEvent e) {
        if (drag == Drag.MAP && travel<=2 && e.isLeftMouse()) {
            var n=pick(chart,map,e.x(),e.y());
            if (n!=null) {
                select(n.id());
                field="";
                if (doubleClick) map.show(n);
                else map.reveal(n);
            } else if (doubleClick) home();
        }
        drag=Drag.NONE;
        return super.mouseReleased(e) || map.contains(e.x(),e.y()) || viewport.hit(e.x(),e.y());
    }

    private void scroll(int dy) { detailScroll=Math.clamp(detailScroll+dy,0,maxScroll); }

    @Override public boolean mouseScrolled(double x,double y,double dx,double dy) {
        if (queueBounds.hit(x,y)) queueOffset=Math.clamp(queueOffset-(int)Math.signum(dy),0,queueLimit);
        else if (viewport.hit(x,y)) scene.zoom(dy);
        else if (map.contains(x,y)) map.zoom(x,y,dy);
        else if (x>=split) scroll((int)Math.round(-dy*22));
        else if (topicBox.hit(x,y)) topicOffset=Math.clamp(topicOffset-(int)Math.signum(dy),0,Math.max(0,topics.size()-1));
        return true;
    }

    @Override public boolean keyPressed(KeyEvent e) {
        int key=e.input();
        if (key==KEY_F && (e.modifiers() & MOD_CONTROL)!=0) {
            setFocused(search);
            return true;
        }
        if (search.isFocused()) {
            if (key==KEY_ESCAPE) {
                if (!search.getValue().isEmpty()) home();
                clearFocus();
                return true;
            }
            if (key==KEY_RETURN || key==KEY_NUMPADENTER) {
                findNext((e.modifiers() & MOD_SHIFT)!=0);
                return true;
            }
            return super.keyPressed(e);
        }
        if (queueOpen && key==KEY_ESCAPE) {
            if (!removing.isEmpty()) cancelRemoval(); else toggleQueue();
            return true;
        }
        if (billOpen && key==KEY_ESCAPE) { toggleBill(); return true; }
        if (primer && key==KEY_ESCAPE) { togglePrimer(); return true; }
        if (Fieldbook.technologyKey(e)) { onClose(); return true; }
        switch (key) {
            case KEY_HOME -> home();
            case KEY_SPACE -> locate(watching.isEmpty()?selected:watching);
            case KEY_F -> locate(selected);
            case KEY_PAGEDOWN -> scroll(64);
            case KEY_PAGEUP -> scroll(-64);
            case KEY_EQUALS -> map.zoom(map.centerX(),map.centerY(),1);
            case KEY_MINUS -> map.zoom(map.centerX(),map.centerY(),-1);
            case KEY_LEFT, KEY_UP -> findNext(true);
            case KEY_RIGHT, KEY_DOWN -> findNext(false);
            default -> { return super.keyPressed(e); }
        }
        return true;
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        state=ResearchClient.view();
        if (queueOpen && state.project().isEmpty()) toggleQueue();
        if (!removing.isEmpty() && state.revision()!=reviewRevision) cancelRemoval();
        if (!watching.equals(state.project())) {
            watching=state.project();
            if (billOpen && watching.isEmpty() && planning.isEmpty()) toggleBill();
        }
        long now=System.nanoTime();
        double dt=Math.max(0,Math.min(.2,(now-lastFrame)*1.e-9));
        lastFrame=now;
        clock.tick(chart,state,now*1.e-9,dt);
        map.tick(WorkshopMotion.reduced()?1:1-Math.exp(-dt*17));
        hover=null;
        actions.clear();
        markActions.clear();
        g.fill(0,0,width,height,INK);
        if (chart.nodes().isEmpty()) { g.text(font,tr("empty"),16,16,TEXT,false); return; }
        new TechnologyPlot(chart,map,g,font,state,selected,field,filter(),now*1.e-9,clock).draw();
        g.nextStratum();
        drawRail(g);
        drawTools(g);
        drawDetails(g,chart.find(selected));
        drawHeader(g);
        drawAchievements(g);
    }

    private static String shortNumber(BigInteger n) {
        if (n.signum()<=0) return "0";
        String digits = n.toString();
        if (digits.length()<=5) return digits;
        int scale = (digits.length()-1)/3;
        int keep = digits.length()-scale*3;
        String suffix = switch (scale) {
            case 1 -> "k"; case 2 -> "M"; case 3 -> "G"; case 4 -> "T"; default -> "e"+(scale*3);
        };
        return digits.substring(0,keep)+(digits.charAt(keep)=='0' ? "" : "."+digits.charAt(keep))+suffix;
    }

    private static String metric(long watts) { return EngineeringUnits.power(watts); }

    static String time(@Nullable BigInteger seconds) {
        return seconds==null ? tr("eta_unknown").getString() : EngineeringUnits.clock(seconds);
    }

    // Eight GUI pixels high, like the existing stamped field symbols. No
    // dependence on a resource pack having lightning or clock characters.
    private static void bolt(GuiGraphicsExtractor g,int x,int y,int ink) {
        g.fill(x+3,y,x+6,y+1,ink);
        g.fill(x+2,y+1,x+5,y+3,ink);
        g.fill(x+1,y+3,x+7,y+4,ink);
        g.fill(x+3,y+4,x+6,y+5,ink);
        g.fill(x+2,y+5,x+5,y+6,ink);
        g.fill(x+2,y+6,x+4,y+7,ink);
        g.fill(x+1,y+7,x+3,y+8,ink);
    }

    private static void dial(GuiGraphicsExtractor g,int x,int y,int ink) {
        g.fill(x+2,y,x+7,y+1,ink);
        g.fill(x+2,y+8,x+7,y+9,ink);
        g.fill(x,y+2,x+1,y+7,ink);
        g.fill(x+8,y+2,x+9,y+7,ink);
        for (int dx:new int[]{1,7}) {
            g.fill(x+dx,y+1,x+dx+1,y+2,ink);
            g.fill(x+dx,y+7,x+dx+1,y+8,ink);
        }
        g.fill(x+4,y+2,x+5,y+5,ink);
        g.fill(x+4,y+4,x+7,y+5,ink);
    }

    private boolean inside(Box b, GuiGraphicsExtractor g) { return b.hover(g); }
    private void action(Box b, Runnable run) { actions.add(new Intent(b,run)); }

    private void hint(GuiGraphicsExtractor g, Box b, Component tooltip) {
        if (b.hover(g)) g.setTooltipForNextFrame(tooltip,g.mouseX(),g.mouseY());
    }

    private void label(GuiGraphicsExtractor g, String s, int x, int y, int w, int color) {
        if (w<5) return;
        if (font.width(s)>w) s=font.plainSubstrByWidth(s,Math.max(1,w-font.width("…")))+"…";
        g.text(font,s,x,y,color,false);
    }

    private void middle(GuiGraphicsExtractor g, String s, Box b, int color) {
        int u=b.x+Math.max(2,(b.w-font.width(s))/2);
        label(g,s,u,b.y+(b.h-8)/2,b.w-3,color);
    }

    private void button(GuiGraphicsExtractor g, Box b, String s, int color, @Nullable Runnable run, Component tooltip) {
        boolean hot=b.hover(g) && run!=null;
        if (run!=null) action(b,run);
        g.fill(b.x,b.y,b.x+b.w,b.y+b.h,hot?0xff355561:PANEL);
        if (hot) g.fill(b.x+2,b.y+b.h-1,b.x+b.w-2,b.y+b.h,color);
        middle(g,s,b,run==null ? DIM : hot ? TEXT : color);
        hint(g,b,tooltip);
    }

    private int drawQueue(GuiGraphicsExtractor g,int start,int end,int mid) {
        queueBounds=NONE;
        int size=state.queue().size();
        if (size==0) { queueOffset=0; return end; }
        int widthAvailable=Math.min(122,end-start-(compact?176:230));
        int count=Math.min(size,Math.min(4,(widthAvailable-8)/20));
        boolean page=count<size;
        if (page) count=Math.min(4,(widthAvailable-40)/20);
        if (count<=0) return end;
        queueLimit=size-count;
        queueOffset=Math.clamp(queueOffset,0,queueLimit);
        int q=end-(count*20+(page?40:8));
        queueBounds=new Box(q,0,end-q,header);
        g.fill(q,7,q+1,header-7,EDGE);
        if (page) {
            int span=count;
            int first=queueOffset;
            button(g,new Box(q+4,mid-9,13,18),"<",SOFT,first>0?()->queueOffset=Math.max(0,first-span):null,tr("queue_prev"));
            button(g,new Box(end-16,mid-9,13,18),">",SOFT,first<queueLimit?()->queueOffset=Math.min(queueLimit,first+span):null,tr("queue_next"));
            int left=q+19,width=20*count;
            g.fill(left,mid+11,left+width,mid+12,EDGE);
            g.fill(left+first*width/size,mid+11,left+(first+span)*width/size,mid+12,MINT);
        }
        for (int i=0;i<count;i++) {
            var queued=chart.find(state.queue().get(i+queueOffset));
            if (queued==null) continue;
            var box=new Box(q+(page?19:5)+20*i,mid-10,19,20);
            if (box.hover(g)) g.fill(box.x,box.y,box.x+19,box.y+20,EDGE);
            icon(g,queued.icon(),box.x+9,mid,15);
            action(box,()->locate(queued.id()));
            hint(g,box,tr("queued",queueOffset+i+1,queued.tech().title()));
        }
        return q-6;
    }

    private void starter(GuiGraphicsExtractor g, int start,int end,int mid) {
        int learned=state.book().known().size();
        boolean complete=learned>=chart.nodes().size();
        boolean noLab=!complete && state.stations()==0;
        if (railIcons) {
            g.fill(start,8,start+2,header-8,complete?MINT:COPPER);
            start+=8;
        }
        if (noLab) {
            int w=Math.min(118,(end-start)*2/5);
            var analyzer=ContentRegistry.INDUSTRIAL_ANALYZER_ITEM.get().getDefaultInstance();
            var box=new Box(end-w,mid-10,w,20);
            button(g,box,"",MINT,()->{
                if (!TechnologyGuide.crafting(analyzer) && !primer) togglePrimer();
            },TechnologyGuide.available()?tr("open_recipe"):tr("primer_hint"));
            icon(g,analyzer,box.x+11,mid,15);
            label(g,tr("primer_recipe").getString(),box.x+22,mid-4,w-25,MINT);
            end=box.x-6;
        }
        label(g,tr(complete?"finished":"standby").getString(),start,mid-10,end-start,complete?MINT:TEXT);
        var info=noLab && PlantRoute.GUIDANCE.get() ? tr("lab_prompt") : tr("count",learned,chart.nodes().size());
        label(g,info.getString(),start,mid+2,end-start,SOFT);
    }

    private void drawHeader(GuiGraphicsExtractor g) {
        queueBounds=NONE;
        g.fillGradient(0,0,width,header,0xff203b47,0xff162d38);
        g.fill(0,header-1,width,header,0xff0c212b);
        int cw=compact ? 23 : 29;
        Box close = new Box(width-cw-4,(header-cw)/2,cw,cw);
        button(g,close,"×",SOFT,this::onClose,Component.translatable("gui.close"));
        int mid = header/2;
        if (!railIcons) {
            brackets(g,18,mid,10,COPPER);
            g.fill(14,mid-3,16,mid+4,MINT);
            g.fill(18,mid-6,20,mid+4,MINT);
            g.fill(22,mid-1,24,mid+4,MINT);
            label(g,tr("title").getString(),34,mid-4,nav-36,TEXT);
            g.fill(nav-1,6,nav,header-6,EDGE);
        }
        int start = railIcons?6:nav+5;
        int end=close.x-5;
        Node active=chart.find(state.project());
        if (active==null) {
            starter(g,start,end,mid);
            return;
        }
        int tally=Math.min(90,font.width(tr("bill_button"))+25);
        if(end-start<tally+296) tally=22;
        billButton(g,end-tally,mid,tally);
        end-=tally+4;
        if (!state.queue().isEmpty() || queueOpen) {
            String size=Integer.toString(state.queue().size());
            int span=20+font.width(size);
            end-=span;
            Box tab=new Box(end,mid-11,span,22);
            int color=queueOpen?MINT:tab.hover(g)?TEXT:SOFT;
            g.fill(end,tab.y,end+span,mid+11,tab.hover(g)?EDGE:queueOpen?0xff395651:PANEL);
            for(int i=-4;i<=4;i+=4) {
                g.fill(end+4,mid+i-1,end+6,mid+i+1,i<0?COPPER:color);
                g.fill(end+8,mid+i-1,end+13,mid+i+1,color);
            }
            g.text(font,size,end+16,mid-4,color,false);
            action(tab,this::toggleQueue);
            hint(g,tab,tr("queue_expand"));
            end-=3;
        }
        end=drawQueue(g,start,end,mid);
        int ix=start+12;
        icon(g,active.icon(),ix,mid,compact?19:22);
        int tx=ix+16;
        int stopWidth=compact ? 19 : 24;
        int right=end-stopWidth-5;
        var box=new Box(start,1,right-start,header-3);
        int barWidth=Math.max(44,right-tx);
        int filled=clock.filled(barWidth);
        var paid=joules(state,active.id());
        var goal=state.required(active.id());
        String volume=EngineeringUnits.energy(paid,goal);
        boolean working=state.status()==ResearchView.Status.WORKING;
        boolean shortfall=working && state.demandW()>state.watts();
        String watts=working ? metric(state.watts()) : "";
        String status=working ? time(ResearchBill.single(state,active.id()).estimatedSeconds()):
                tr("state."+state.status().name().toLowerCase(Locale.ROOT)).getString();
        Technology.Cost missing=null;
        if (state.status()==ResearchView.Status.MISSING) {
            for(var cost:active.tech().costs()) {
                if(unsupplied(cost).signum()>0) {
                    missing=cost;
                    if (state.scheduled(cost.item())==0) break;
                }
            }
        }
        var sample=missing==null?ItemStack.EMPTY:missing.item().getDefaultInstance();
        if (missing!=null) {
            int enroute=state.scheduled(missing.item());
            var count=unsupplied(missing);
            boolean covered=count.compareTo(BigInteger.valueOf(enroute))<=0;
            status=tr(covered?"enroute":"shortage",sample.getHoverName(),shortNumber(count)).getString();
        }
        String percent=portion(state,active.id(),100)+"%";
        int top=mid-(compact?13:15);
        label(g,active.tech().title().getString(),tx,top,barWidth-font.width(percent)-5,TEXT);
        g.text(font,percent,right-font.width(percent),top,COPPER,false);
        g.fill(tx,mid-2,right,mid+1,0xff081a24);
        if (filled>0) g.fill(tx,mid-2,tx+filled,mid+1,state.paused()?AMBER:COPPER);
        int powerWidth=font.width(watts)+16;
        int etaWidth=font.width(status)+(working?12:0);
        boolean showPower=working && barWidth>=etaWidth+powerWidth+6;
        int infoWidth=etaWidth+(showPower?powerWidth:0);
        boolean separate=working && barWidth-infoWidth<font.width(volume)+6;
        int sx=Math.max(tx+(working?0:Math.min(font.width(volume)+5,barWidth/2)),right-infoWidth);
        if (separate) {
            // Compact HUD: no half-unit strings. Move the complete meter
            // beside the title when possible; the icon always has the value.
            int edge=right-font.width(percent)-6;
            if (edge-tx>=font.width(volume)+font.width(active.tech().title())+6)
                g.text(font,volume,edge-font.width(volume),top,SOFT,false);
        } else if (sx-tx>=font.width(volume)+3)
            g.text(font,volume,tx,mid+4,SOFT,false);
        var sign=new Box(sx-1,mid+3,right-sx+2,12);
        if (shortfall && sign.hover(g)) hint(g,sign,tr("watt_needed",metric(state.demandW()-state.watts())));
        if (missing!=null && TechnologyGuide.available()) {
            action(sign,()->TechnologyGuide.forItem(sample,active.id(),false));
            if (sign.hover(g)) {
                g.fill(sx,mid+13,right,mid+14,AMBER);
                offer(sample,sign.x,sign.y,sign.w,sign.h);
                hint(g,sign,tr("shortage_recipe",sample.getHoverName(),unsupplied(missing).toString()));
            }
        } else if(state.status()==ResearchView.Status.NO_LAB) {
            action(sign,()->{ if(!primer) togglePrimer(); });
            hint(g,sign,tr("station_needed"));
        }
        if (working) {
            int px=sx;
            if (showPower) {
                bolt(g,px,mid+4,shortfall?AMBER:COPPER);
                g.text(font,watts,px+9,mid+4,shortfall?AMBER:MINT,false);
                px+=powerWidth;
            }
            dial(g,px,mid+3,SOFT);
            label(g,status,px+12,mid+4,right-px-12,MINT);
            if (!shortfall) hint(g,sign,tr("eta_read"));
        } else label(g,status,sx,mid+4,right-sx,AMBER);
        action(box,()->locate(active.id()));
        hint(g,new Box(start,1,tx-start,header-3),tr("running",state.busy(),state.stations(),volume));
        var pause=new Box(end-stopWidth,mid-stopWidth/2,stopWidth,stopWidth);
        button(g,pause,state.paused()?">":"II",state.paused()?MINT:COPPER,
                state.paused()?ResearchClient::resume:ResearchClient::pause,tr(state.paused()?"resume":"pause"));
    }

    private void drawRail(GuiGraphicsExtractor g) {
        int base=height-footer;
        g.fill(0,header,nav,base,0xff152e38);
        int line=map.top-header;
        int start=map.top+2, end=base-1;
        int pitch=Math.clamp((end-start)/Math.max(1,topics.size()+1),19,27);
        int visible=Math.max(1,(end-start)/pitch-1);
        topicOffset=Math.clamp(topicOffset,0,Math.max(0,topics.size()-visible));
        topicBox=new Box(0,start,nav,end-start);
        var fold=new Box(2,header+3,nav-4,line-6);
        int mid=fold.y+fold.h/2, cx=railIcons?13:nav-11;
        if(width>=394) {
            if (fold.hover(g)) g.fill(fold.x,fold.y,fold.x+fold.w,fold.y+fold.h,0xff254551);
            if (!railIcons) label(g,tr("fields").getString(),8,mid-4,nav-25,SOFT);
            int dir=railIcons?1:-1;
            for (int i=-3;i<=3;i++) {
                int u=cx-dir*(Math.abs(i)-1);
                g.fill(u,mid+i,u+2,mid+i+1,fold.hover(g)?TEXT:SOFT);
            }
            action(fold,()->{ folded=!railIcons; rebuildWidgets(); });
            hint(g,fold,tr(railIcons?"fields_open":"fields_hide"));
        }
        var all=new Box(1,start,nav-2,pitch-1);
        boolean overview=field.isEmpty() && query.isBlank();
        if (overview || all.hover(g)) {
            g.fill(1,start,nav-1,start+pitch-1,overview?0xff21414b:0xff193642);
            if(overview) g.fill(0,start+1,2,start+pitch-2,MINT);
        }
        for(int j=0;j<4;j++) {
            int x=8+6*(j%2), y=start+pitch/2-5+6*(j/2);
            g.fill(x,y,x+4,y+4,overview?MINT:DIM);
        }
        if (!railIcons) label(g,tr("all").getString(),26,start+pitch/2-4,nav-28,overview?MINT:SOFT);
        action(all,this::home);
        hint(g,all,tr("home"));
        int index=1;
        for (String key:topics.subList(topicOffset,Math.min(topics.size(),topicOffset+visible))) {
            int y=start+pitch*index++;
            boolean picked=field.equals(key);
            var b=new Box(1,y,nav-2,pitch-1);
            var list=chart.topic(key);
            Component name=Technology.fieldTitle(key);
            if (picked || b.hover(g)) {
                g.fill(1,y,nav-1,y+pitch-1,picked?0xff234652:0xff1d3944);
                g.fill(0,y+1,2,y+pitch-2,picked?MINT:EDGE);
            }
            int known=0, available=0;
            for (var n:list) {
                if (state.known(n.id())) known++;
                else if (available(n,state) && !n.id().equals(state.project())) available++;
            }
            int row=y+pitch/2;
            icon(g,list.getFirst().icon(),13,row-(railIcons?1:0),Math.min(16,pitch-5));
            if (!railIcons) label(g,name.getString(),26,row-7,nav-29,picked?MINT:TEXT);
            int left=railIcons?6:26, next=railIcons?nav-6:nav-9;
            int bottom=railIcons?y+pitch-2:row+5;
            g.fill(left,bottom,next,bottom+1,0xff385762);
            if (known>0) g.fill(left,bottom,left+(next-left)*known/list.size(),bottom+1,MINT);
            action(b,()->topic(key));
            if (b.hover(g)) g.setComponentTooltipForNextFrame(font,
                    List.of(name,tr("field_count",known,available,list.size())),g.mouseX(),g.mouseY());
        }
        if (visible<topics.size()) {
            int t=start+pitch,a=t+topicOffset*(end-t)/topics.size();
            g.fill(nav-2,a,nav-1,a+visible*(end-t)/topics.size(),DIM);
        }
    }

    private void drawTools(GuiGraphicsExtractor g) {
        g.fill(nav,header,split,map.top,BACK);
        var b=searchBox;
        g.fill(b.x,b.y,b.x+b.w,b.y+b.h,INK);
        g.fill(b.x,b.y+b.h-1,b.x+b.w,b.y+b.h,search.isFocused()?MINT:EDGE);
        int x=b.x+4,y=b.y+b.h/2-4;
        g.outline(x,y,6,6,DIM);
        g.fill(x+5,y+5,x+7,y+7,DIM);
        g.fill(x+7,y+7,x+8,y+8,DIM);
        search.extractRenderState(g);
        if (!query.isEmpty()) {
            boolean hit=chart.nodes().stream().anyMatch(n->n.matches(filter()));
            g.text(font,"×",b.x+b.w-8,y,hit?SOFT:AMBER,false);
            if (!hit) label(g,tr("no_match").getString(),nav+7,map.top+7,map.width-14,AMBER);
        }
        int h=b.h,w=Math.min(21,h+2);
        int right=split-4;
        var focus=new Box(right-w,b.y,w,h);
        button(g,focus,"◎",MINT,()->locate(watching.isEmpty()?selected:watching),tr("focus"));
        button(g,new Box(right-2*w-2,b.y,w,h),"+",SOFT,()->map.zoom(map.centerX(),map.centerY(),1),tr("closer"));
        button(g,new Box(right-3*w-4,b.y,w,h),"−",SOFT,()->map.zoom(map.centerX(),map.centerY(),-1),tr("further"));
        if (right-3*w-6-b.x-b.w>=34)
            label(g,Math.round(map.z*100)+"%",right-3*w-37,y,32,DIM);
        if (right-3*w-6-b.x-b.w>=117) {
            int count=0;
            for (var n:chart.nodes()) if (state.known(n.id())) count++;
            label(g,tr("count",count,chart.nodes().size()).getString(),b.x+b.w+7,y,right-3*w-48-(b.x+b.w),SOFT);
        }
    }

    private void drawDetails(GuiGraphicsExtractor g,Node n) {
        int x=split+8, w=side-16, top=header;
        shelf.hide();
        g.fill(split,top,width,height,0xff142f39);
        g.fill(split,top,split+1,height,EDGE);
        if (billOpen) { drawBill(g,n); return; }
        if (queueOpen) { drawSchedule(g,n); return; }
        var tech=n.tech();
        boolean known=state.known(n.id()), active=n.id().equals(state.project()), ready=available(n,state);
        int tone=known?MINT:active?(state.paused()?AMBER:COPPER):ready?TEXT:SOFT;
        String key=known?"known":active?(state.paused()?"paused":"active"):state.queue().contains(n.id())?"waiting":ready?"ready":"locked";
        var starter=chart.find("electrolysis");
        var status=primer && starter!=null?tr("primer_sample",starter.tech().title()):tr("label."+key);
        Component title=primer?tr("primer"):tech.title();
        int badge=font.width(status)+9;
        boolean beside=font.width(title)+badge+5<=w;
        int hh=compact?20:24;
        if (beside) {
            label(g,title.getString(),x,top+(hh-8)/2,w-badge-2,TEXT);
        } else {
            var lines=font.split(title,w);
            int count=Math.min(2,lines.size());
            for (int line=0;line<count;line++) g.text(font,lines.get(line),x,top+4+line*11,TEXT,false);
            hh=19+count*11;
        }
        int sx=beside?x+w-badge:x, sy=top+(beside?(hh-8)/2:hh-13);
        if (known && !primer) check(g,sx+3,sy+3,tone);
        else g.fill(sx,sy+2,sx+4,sy+6,tone);
        label(g,status.getString(),sx+8,sy,x+w-sx-7,tone);
        hint(g,new Box(x,top,w,hh),primer?tr("primer_hint"):tech.title());
        top+=hh;
        int floor=height-(compact?41:49);
        // Reserve enough room for the product rail, not just a spinning model,
        // on the shortest supported GUI canvas (320 x 240).
        int limit=Math.max(38,floor-top-(compact?77:99));
        int sceneHeight=Math.min(limit,Math.min(side*2/3,Math.clamp((height-header)/3,46,148)));
        viewport=new Box(split+1,top,side-1,sceneHeight);
        g.fillGradient(split+1,top,width,top+sceneHeight,0xff0d202a,0xff1b3740);
        g.enableScissor(split+1,top,width,top+sceneHeight);
        scene.render(g,primer?"industrial_analyzer":n.id(),
                primer?ContentRegistry.INDUSTRIAL_ANALYZER_ITEM.get().getDefaultInstance():n.icon(),
                split+1,top,side-1,sceneHeight,g.partialTicks());
        g.disableScissor();
        if (viewport.hover(g)) {
            var reset=new Box(width-19,top+3,16,15);
            button(g,reset,"↺",TEXT,scene::reset,tr("reset"));
            if (side>157) label(g,tr("orbit").getString(),x,top+sceneHeight-12,w,SOFT);
        }
        int clipY=top+sceneHeight;
        scrollBox=new Box(split+1,clipY,side-1,floor-clipY);
        g.enableScissor(split+1,clipY,width,floor);
        int y=clipY+6-detailScroll;
        y=primer?primerNotes(g,x,y,w):technologyNotes(g,n,x,y,w,known,active);
        finishNotes(g,y,floor);
        if (primer) primerActions(g,floor,n);
        else drawActions(g,n,floor,known,active,ready);
    }

    private void finishNotes(GuiGraphicsExtractor g,int y,int floor) {
        int clipY=scrollBox.y;
        g.disableScissor();
        maxScroll=Math.max(0,y+detailScroll+8-floor);
        detailScroll=Math.min(maxScroll,detailScroll);
        grip=NONE;
        if (maxScroll>0) {
            int track=Math.max(12,scrollBox.h-6);
            int size=Math.clamp(track*track/(track+maxScroll),12,track);
            int py=clipY+3+(track-size)*detailScroll/maxScroll;
            g.fill(width-4,clipY+3,width-3,floor-3,EDGE);
            g.fill(width-5,py,width-2,py+size,SOFT);
            grip=new Box(width-8,py,8,size);
        }
    }

    private void toggleQueue() {
        if (primer) togglePrimer();
        if (billOpen) toggleBill();
        removing=List.of();
        queueOpen=!queueOpen;
        if (queueOpen) detailsSaved=detailScroll;
        detailScroll=queueOpen?0:detailsSaved;
    }

    private void reviewRemoval(String id) {
        if (state.revision()!=ResearchClient.view().revision() || !state.queue().contains(id)) return;
        if (!queueOpen) toggleQueue();
        removing=ResearchRoute.affected(state.queue(),id);
        reviewRevision=state.revision();
        detailScroll=0;
    }

    private void cancelRemoval() {
        removing=List.of();
        detailScroll=0;
    }

    private void confirmRemoval() {
        // A teammate may have appended another dependant while the
        // confirmation was visible. Do not send a newly priced deletion.
        if (!removing.isEmpty() && ResearchClient.view().revision()==reviewRevision)
            ResearchClient.remove(removing.getFirst());
        cancelRemoval();
    }

    private void drawSchedule(GuiGraphicsExtractor g,Node previous) {
        viewport=NONE;
        int x=split+8, w=side-16, y=header+7, h=compact?17:20, floor=height-h-5;
        boolean warning=!removing.isEmpty();
        var title=warning?tr("queue_check",removing.size()):tr("queue_title",state.queue().size());
        label(g,title.getString(),x,y,w-17,warning?AMBER:TEXT);
        hint(g,new Box(x,y,w-17,11),title);
        button(g,new Box(width-22,header+2,18,17),"×",SOFT,this::toggleQueue,tr("primer_return",previous.tech().title()));
        y+=15;
        var itinerary=ResearchBill.timeline(state);
        if (!warning) {
            var bill=ResearchBill.of(state);
            var duration=time(bill.estimatedSeconds());
            String forecast=bill.estimatedSeconds()==null
                    ?tr("state."+state.status().name().toLowerCase(Locale.ROOT)).getString():duration;
            int space=Math.min(w/2,font.width(forecast));
            dial(g,x,y,DIM);
            label(g,tr(w<107?"eta":"queue_eta").getString(),x+12,y,w-space-16,SOFT);
            label(g,forecast,x+w-space,y,space,bill.estimatedSeconds()==null?AMBER:MINT);
            hint(g,new Box(x,y-1,w,12),tr("eta_read"));
            y+=14;
        }
        g.fill(split+1,y-1,width,y,EDGE);
        scrollBox=new Box(split+1,y,side-1,floor-y);
        g.enableScissor(split+1,y,width,floor);
        y+=3-detailScroll;
        if (warning) {
            var initial=chart.find(removing.getFirst());
            y=paragraph(g,tr(removing.size()==1?"queue_solo":"queue_drop",initial.tech().title()),x,y+3,w,TEXT)+5;
            if (removing.size()>1) {
                for (int i=1;i<removing.size();i++) {
                    String id=removing.get(i);
                    var n=chart.find(id);
                    if (n!=null && visible(new Box(x,y,w,18))) {
                        icon(g,n.icon(),x+8,y+9,15);
                        var b=clipNotes(new Box(x,y,w,18));
                        label(g,n.tech().title().getString(),x+20,y+5,w-21,b.hover(g)?TEXT:AMBER);
                        hint(g,b,tr("locate",n.tech().title()));
                        action(b,()->locate(id));
                    }
                    y+=19;
                }
            }
            y=paragraph(g,tr("queue_keep"),x,y+3,w,SOFT)+3;
        } else {
            for (var step:itinerary) y=scheduleRow(g,step,x,y,w);
            if (state.queue().isEmpty())
                y=paragraph(g,tr("queue_empty"),x,y+5,w,SOFT)+4;
        }
        finishNotes(g,y,floor);
        g.fill(split+1,floor,width,height,BACK);
        g.fill(split+1,floor,width,floor+1,EDGE);
        if (warning) {
            int half=(w-2)/2;
            button(g,new Box(x,floor+3,half,h),Component.translatable("gui.cancel").getString(),
                    SOFT,this::cancelRemoval,tr("queue_cancel"));
            button(g,new Box(x+half+2,floor+3,w-half-2,h),tr("queue_remove",removing.size()).getString(),
                    AMBER,this::confirmRemoval,tr("queue_check",removing.size()));
        } else {
            button(g,new Box(x,floor+3,w,h),tr("bill_title").getString(),MINT,this::toggleBill,tr("bill_all_hint"));
        }
    }

    private int scheduleRow(GuiGraphicsExtractor g, ResearchBill.Step step,int x,int y,int w) {
        String id=step.id();
        var node=chart.find(id);
        if (node==null) return y;
        boolean active=id.equals(state.project());
        boolean tight=w<134;
        int rowHeight=tight?33:29;
        if (!visible(new Box(x,y,w,rowHeight))) return y+rowHeight;
        int buttons=active?0:tight?15:42;
        int edge=x+w-buttons;
        var name=clipNotes(new Box(x-3,y,w+3-buttons,tight?15:rowHeight-1));
        var price=clipNotes(new Box(x-3,y+15,w+3-(active?0:42),rowHeight-16));
        boolean hot=name.hover(g) || price.hover(g);
        int ink=active?COPPER:hot?TEXT:SOFT;
        if (hot || active) g.fill(x-3,y,edge,y+rowHeight-1,hot?0xff254551:PANEL);
        if (active) {
            bolt(g,x+1,y+5,ink);
            int bar=clock.filled(w);
            g.fill(x,y+rowHeight-2,x+w,y+rowHeight-1,EDGE);
            if (bar!=0) g.fill(x,y+rowHeight-2,x+bar,y+rowHeight-1,ink);
        } else label(g,Integer.toString(clock.order(id)),x,y+4,19,ink);
        icon(g,node.icon(),x+26,y+8,14);
        label(g,node.tech().title().getString(),x+36,y+4,edge-x-38,ink);
        String each=time(step.seconds()), running=time(step.cumulative());
        int span=w-43;
        int offset=span>=96?18:0;
        int half=(span-offset-2)/2;
        // A very narrow inspector has room for only one clock. Keep
        // the running total intact and put both durations in the hint.
        if (half<Math.max(font.width(each),font.width(running))) {
            each="";
            offset=0;
            half=span;
        }
        int baseline=y+(tight?19:16);
        label(g,each,x+offset,baseline,half,step.seconds()==null?DIM:SOFT);
        label(g,running,x+offset+(each.isEmpty()?0:half+2),baseline,half,step.cumulative()==null?DIM:MINT);
        if (hot) {
            var tips=new ArrayList<Component>();
            tips.add(tr("locate",node.tech().title()));
            if (step.seconds()!=null) tips.add(tr("queue_time",time(step.seconds()),running));
            else tips.add(tr("eta_read"));
            for (var parent:node.tech().prerequisites()) if (!state.known(parent))
                tips.add(tr("queue_after",chart.find(parent).tech().title()).copy().withColor(COPPER&0xffffff));
            g.setComponentTooltipForNextFrame(font,tips,g.mouseX(),g.mouseY());
        }
        action(name,()->locate(id));
        if (tight) action(price,()->locate(id));
        if (!active) {
            int ay=tight?y+15:y+6;
            reorder(g,x+w-42,ay,id,-1);
            reorder(g,x+w-28,ay,id,1);
            int rx=x+w-13,ry=tight?y:y+6;
            var remove=clipNotes(new Box(rx,ry,13,15));
            if (remove.hover(g)) g.fill(rx,ry,rx+13,ry+15,EDGE);
            g.text(font,"×",rx+4,ry+4,remove.hover(g)?AMBER:DIM,false);
            action(remove,()->reviewRemoval(id));
            hint(g,remove,tr("queue_review",node.tech().title()));
        }
        return y+rowHeight;
    }

    private void toggleBill() {
        if (queueOpen) toggleQueue();
        if (primer) togglePrimer();
        planning="";
        billOpen=!billOpen;
        singleBill=false;
        if (billOpen) detailsSaved=detailScroll;
        detailScroll=billOpen?0:detailsSaved;
    }

    private void plan(String target) {
        if (!billOpen) toggleBill();
        planning=target;
        singleBill=false;
        detailScroll=0;
    }

    private void confirmPlan() {
        var id=planning;
        if(id.isEmpty() || ResearchBill.append(state,id).projects().isEmpty()) return;
        if (ResearchClient.plan(id)) toggleBill();
    }

    private void billButton(GuiGraphicsExtractor g,int x,int mid,int width) {
        var area=new Box(x,mid-11,width,22);
        boolean hot=area.hover(g);
        g.fill(x,area.y,x+area.w,area.y+22,hot?EDGE:billOpen?0xff395651:PANEL);
        int ink=billOpen?MINT:hot?TEXT:SOFT;
        for(int i=0;i<3;i++) {
            int py=mid-5+i*4;
            g.fill(x+5,py,x+7,py+2,i==0?COPPER:ink);
            g.fill(x+9,py,x+(i==2?14:17),py+1,ink);
        }
        if (width>24) label(g,tr("bill_button").getString(),x+21,mid-4,width-23,ink);
        action(area,this::toggleBill);
        hint(g,area,tr("bill_hint"));
    }

    /// Reuse the details column rather than opening another task screen.
    /// This is a read-only tally: no items are reserved or spent here.
    private void drawBill(GuiGraphicsExtractor g,Node previous) {
        boolean plan=!planning.isEmpty();
        var all=plan?ResearchBill.plan(state,planning):ResearchBill.of(state);
        var extra=plan?ResearchBill.append(state,planning):all;
        String focus=plan ? planning : all.projects().contains(selected) ? selected : state.project();
        Node subject=chart.find(focus);
        boolean canSplit=subject!=null && all.projects().size()>1;
        var bill=canSplit && singleBill ? ResearchBill.single(state,focus) : all;
        if (shownBill!=bill) {
            shopping=ResearchSupply.split(state,bill);
            scopes.clear();
            for (var line:shopping) {
                var scope=StudyMarks.choice(state,bill,line);
                if (scope!=null) scopes.put(line,scope);
            }
            shownBill=bill;
        }
        int x=split+8,w=side-16,y=header+7;
        var caption=bill!=all ? subject.tech().title()
                :plan?tr("path_title",previous.tech().title()):tr("bill_title");
        label(g,caption.getString(),x,y,w-18,TEXT);
        hint(g,new Box(x,y,w-18,11),caption);
        button(g,new Box(width-22,header+2,18,17),"×",SOFT,this::toggleBill,tr("primer_return",previous.tech().title()));
        y+=14;
        if (canSplit) {
            int half=(w-2)/2;
            button(g,new Box(x,y,half,15),tr("bill_all").getString(),singleBill?SOFT:MINT,
                    ()->{singleBill=false;detailScroll=0;},tr("bill_all_hint"));
            button(g,new Box(x+half+2,y,w-half-2,15),tr("bill_one").getString(),singleBill?MINT:SOFT,
                    ()->{singleBill=true;detailScroll=0;},tr("bill_one_hint",subject.tech().title()));
            y+=18;
        }
        String energy=EngineeringUnits.energy(bill.joules());
        int tw=font.width(energy);
        label(g,tr("bill_energy",bill.projects().size()).getString(),x,y,w-tw-5,SOFT);
        g.text(font,energy,x+w-tw,y,COPPER,false);
        hint(g,new Box(x,y-1,w,12),tr("bill_joules",energy));
        y+=12;
        String eta=time(bill.estimatedSeconds());
        int ew=font.width(eta);
        label(g,tr("eta").getString(),x,y,w-ew-5,SOFT);
        g.text(font,eta,x+w-ew,y,bill.estimatedSeconds()==null?DIM:MINT,false);
        hint(g,new Box(x,y-1,w,12),tr("eta_read"));
        y+=15;
        g.fill(x,y-2,x+w,y-1,EDGE);
        viewport=NONE;
        int h=compact?17:20;
        int floor=height-h-5;
        scrollBox=new Box(split+1,y,side-1,floor-y);
        g.enableScissor(split+1,y,width,floor);
        y+=4-detailScroll;
        if (!plan && (!scopes.isEmpty() || StudyMarks.count()>0)) {
            int top=y;
            y=paragraph(g,tr("mark_brief",StudyMarks.count()),x,y,w,MINT)+4;
            var note=new Box(x,top,w,y-top-4);
            if (StudyMarks.count()>0 && visible(note)) {
                var area=clipNotes(note);
                hint(g,area,tr("mark_clear"));
                markActions.add(new Intent(area,StudyMarks::clear));
            }
        } else if (bill.projects().size()>1) y=paragraph(g,tr("bill_batch"),x,y,w,SOFT)+4;
        ResearchSupply.Group group=null;
        for (var line:shopping) {
            if (line.group()!=group) {
                group=line.group();
                y=section(g,switch(group) {
                    case NOW -> "bill_now";
                    case LATER -> "bill_later";
                    case LOCKED -> "bill_locked";
                },x,y+2,w);
            }
            y=drawSample(g,line,x,y,w);
        }
        if (shopping.isEmpty()) y=paragraph(g,tr("bill_supplied"),x,y+3,w,MINT)+6;
        if (plan && all!=extra && bill==all)
            y=paragraph(g,tr("path_delta",extra.projects().size(),EngineeringUnits.energy(extra.joules())),x,y+3,w,SOFT)+6;
        y=section(g,"bill_order",x,y,w);
        int index=0;
        for (String id:all.projects()) {
            var node=chart.find(id);
            if (node==null) continue;
            index++;
            var box=new Box(x-2,y,w+2,19);
            if (visible(box)) {
                boolean current=state.project().equals(id);
                boolean move=!plan && !current && state.queue().size()>1;
                int controls=move?29:0;
                var area=clipNotes(new Box(box.x,y,box.w-controls,box.h));
                boolean hot=area.hover(g);
                if (hot) g.fill(box.x,y,x+w-controls,y+19,PANEL);
                int color=current?COPPER:hot?TEXT:SOFT;
                label(g,""+index,x,y+5,14,color);
                icon(g,node.icon(),x+21,y+9,14);
                label(g,node.tech().title().getString(),x+31,y+5,w-34-controls,color);
                if (move) {
                    reorder(g,x+w-28,y+1,id,-1);
                    reorder(g,x+w-14,y+1,id,1);
                } else if (plan && !extra.projects().contains(id)) {
                    check(g,x+w-4,y+9,current?COPPER:DIM);
                }
                action(area,()->locate(id));
                hint(g,area,tr("locate",node.tech().title()));
            }
            y+=20;
        }
        finishNotes(g,y,floor);
        g.fill(split+1,floor,width,height,BACK);
        g.fill(split+1,floor,width,floor+1,EDGE);
        var button=new Box(x,floor+3,w,h);
        if (plan) {
            int count=extra.projects().size();
            boolean hot=button.hover(g);
            g.fill(x,button.y,x+w,button.y+h,count>0?hot?0xffffc986:0xffe5ab6d:PANEL);
            middle(g,count>0?tr("path_accept",count).getString():tr("path_taken").getString(),button,count>0?INK:DIM);
            if (count>0) action(button,this::confirmPlan);
            hint(g,button,tr(bill==all?"path_hint":"bill_staged"));
        } else button(g,button,tr("primer_return",previous.tech().title()).getString(),
                MINT,this::toggleBill,previous.tech().title());
    }

    private int drawSample(GuiGraphicsExtractor g,ResearchSupply.Line line,int x,int y,int w) {
        var row=line.row();
        var stack=row.item().getDefaultInstance();
        boolean shared=line.now().signum()>0 && line.later().signum()>0;
        boolean transit=line.enRoute()>0 && !shared;
        var box=new Box(x-2,y,w+2,shared||transit?28:17);
        if (visible(box)) {
            var area=clipNotes(box);
            boolean hot=area.hover(g);
            boolean guide=TechnologyGuide.available();
            if (guide) action(area,()->TechnologyGuide.forItem(stack,line.project(),false));
            var scope=scopes.get(line);
            boolean canMark=scope!=null && !scope.preview() && !scope.full();
            if (canMark) markActions.add(new Intent(area,()->scope.toggle(ResearchClient.view())));
            boolean marked=scope!=null && scope.some();
            if (hot && (guide||canMark)) g.fill(box.x,y,x+w,y+box.h,PANEL);
            else if (marked) g.fill(box.x,y,x+w,y+box.h,0xff19373d);
            int color=line.stalled()?AMBER:line.now().signum()>0?COPPER:TEXT;
            if (line.stalled()) g.fill(x-3,y+2,x-2,y+box.h-2,AMBER);
            icon(g,stack,x+6,y+8,14);
            String need=shortNumber(row.missing());
            int edge=x+w-font.width(need);
            // Keep the small check box beside the quantity, clear of the sample.
            int gap=0;
            if (scope!=null && !scope.preview()) {
                gap=8;
                int tab=marked?MINT:hot&&canMark?COPPER:EDGE;
                g.fill(edge-9,y+5,edge-3,y+11,tab);
                if (!marked || !scope.all()) g.fill(edge-8,y+6,edge-4,y+10,PANEL);
                if (marked) g.fill(edge-8,y+8,edge-4,y+9,MINT);
            }
            label(g,stack.getHoverName().getString(),x+16,y+4,edge-x-19-gap,line.stalled()?TEXT:SOFT);
            g.text(font,need,edge,y+4,color,false);
            if (shared) {
                String split=tr("bill_split",shortNumber(line.now()),shortNumber(line.later())).getString();
                label(g,split,x+16,y+16,w-17,SOFT);
            } else if (transit)
                label(g,tr("part_approach",line.enRoute()).getString(),x+16,y+16,w-17,MINT);
            if (hot) {
                offer(stack,x,y,15,17);
                var tip=new ArrayList<Component>();
                tip.add(stack.getHoverName());
                if (line.stalled()) tip.add(tr("bill_hold").copy().withColor(AMBER&0xffffff));
                tip.add(tr("bill_due",row.remaining().toString()));
                if (row.active()>0 || row.stocked()>0)
                    tip.add(tr("in_lab",row.active(),row.stocked()));
                tip.add(tr("bill_now_later",line.now().toString(),line.later().toString()));
                if (line.enRoute()>0) tip.add(tr("on_belt",line.enRoute()));
                if (scope!=null) {
                    String mark=scope.preview()?"pending":scope.full()?"full":scope.all()?"remove":marked?"expand":"set";
                    tip.add(tr("mark_"+mark).copy().withColor((canMark?COPPER:SOFT)&0xffffff));
                    if (canMark) tip.add(tr("mark_draft",scope.projects().size()));
                }
                if (guide) tip.add(tr("open_recipe").copy().withColor(MINT&0xffffff));
                g.setComponentTooltipForNextFrame(font,tip,g.mouseX(),g.mouseY());
            }
        }
        y+=box.h+1;
        return line.source()==null?y:unlockLink(g,line.source(),x,y,w);
    }

    private int unlockLink(GuiGraphicsExtractor g,Technology source,int x,int y,int w) {
        var link=new Box(x+12,y,w-12,14);
        if (visible(link)) {
            var area=clipNotes(link);
            boolean hot=area.hover(g);
            if (hot) g.fill(x+12,y,x+w,y+14,PANEL);
            label(g,tr("bill_unlock",source.title()).getString(),x+16,y+2,w-26,hot?TEXT:COPPER);
            g.text(font,">",x+w-8,y+2,COPPER,false);
            action(area,()->locate(source.id()));
            hint(g,area,tr("bill_locate",source.title()));
        }
        return y+15;
    }

    private void reorder(GuiGraphicsExtractor g,int x,int y,String id,int step) {
        var box=new Box(x,y,13,17);
        if(!visible(box)) return;
        var touch=clipNotes(box);
        boolean allowed=ResearchBill.movable(state,id,step);
        boolean hot=touch.hover(g) && allowed;
        if (hot) g.fill(x,y,x+13,y+17,EDGE);
        for(int i=-3;i<=3;i++) {
            int v=y+8+(1-Math.abs(i))*step;
            g.fill(x+6+i,v,x+7+i,v+2,hot?TEXT:allowed?MINT:0xff415c65);
        }
        if (allowed) {
            long revision=state.revision();
            action(touch,()->{
                if (ResearchClient.view().revision()!=revision) return;
                if (jump) ResearchClient.prioritize(id,step,revision);
                else if (step<0) ResearchClient.earlier(id);
                else ResearchClient.later(id);
            });
            hint(g,touch,tr(step<0?"queue_up":"queue_down"));
        } else if (touch.hover(g)) {
            int next=state.queue().indexOf(id)+step;
            if (next<0 || next>=state.queue().size()) hint(g,touch,tr("move_blocked"));
            else {
                var other=chart.find(state.queue().get(next));
                hint(g,touch,tr(step<0?"queue_after":"queue_before",other.tech().title()));
            }
        }
    }

    private void togglePrimer() {
        if (queueOpen) toggleQueue();
        if (billOpen) toggleBill();
        primer=!primer;
        if (primer) detailsSaved=detailScroll;
        detailScroll=primer?0:detailsSaved;
        scene.reset();
    }

    private int primerNotes(GuiGraphicsExtractor g,int x,int y,int w) {
        y=section(g,"primer_connection",x,y,w);
        y=paragraph(g,tr("primer_power"),x,y,w,SOFT)+5;
        y=section(g,"primer_belt",x,y,w);
        y=paragraph(g,tr("primer_feed"),x,y,w,SOFT)+5;
        y=section(g,"primer_cycle",x,y,w);
        y=paragraph(g,tr("primer_charge"),x,y,w,TEXT)+3;
        return paragraph(g,tr("primer_saved"),x,y,w,MINT);
    }

    private void primerActions(GuiGraphicsExtractor g,int floor,Node n) {
        var analyzer=ContentRegistry.INDUSTRIAL_ANALYZER_ITEM.get().getDefaultInstance();
        int x=split+6,w=side-12,h=compact?17:20;
        int controls=compact?30:Math.clamp(w/3,52,72);
        boolean hints=PlantRoute.GUIDANCE.get();
        button(g,new Box(x,floor+3,w-controls-2,h),tr("primer_recipe").getString(),COPPER,
                TechnologyGuide.available()?()->TechnologyGuide.crafting(analyzer):null,
                TechnologyGuide.available()?analyzer.getHoverName():tr("guide_missing"));
        String key=hints?"primer_hide":"primer_show";
        String toggle=font.width(tr(key))<controls-6?tr(key).getString():hints?"− ?":"+ ?";
        button(g,new Box(x+w-controls,floor+3,controls,h),toggle,hints?MINT:DIM,()->{
            PlantRoute.GUIDANCE.set(!PlantRoute.GUIDANCE.get());
            minecraft.options.save();
        },tr(hints?"hide":"show"));
        button(g,new Box(x,height-h-2,w,h),tr("primer_return",n.tech().title()).getString(),MINT,
                this::togglePrimer,n.tech().title());
    }

    private int prerequisites(GuiGraphicsExtractor g,Technology tech,int x,int y,int w) {
        if (tech.prerequisites().isEmpty()) return y;
        // Share one strip when the localized names fit. Never hide a prerequisite
        // just because the selected project is already in the queue.
        boolean pair=tech.prerequisites().size()>1;
        for (var id:tech.prerequisites()) {
            var dep=chart.find(id);
            if (dep!=null && font.width(dep.tech().title())+32 > w/2) pair=false;
        }
        y=detailHeading(g,"requires",x,y,w);
        int index=0, cols=pair?2:1;
        for (var id:tech.prerequisites()) {
            var dep=chart.find(id);
            if (dep==null) continue;
            boolean met=state.known(id);
            var b=new Box(x+(index%cols)*w/cols,y+(index/cols)*17,w/cols-1,16);
            index++;
            if (!visible(b)) continue;
            var target=clipNotes(b);
            boolean hot=target.hover(g);
            if (hot) g.fill(b.x,b.y,b.x+b.w,b.y+b.h,0xff24434d);
            icon(g,dep.icon(),b.x+7,b.y+8,13);
            label(g,dep.tech().title().getString(),b.x+16,b.y+4,b.w-28,met?MINT:TEXT);
            if (met) check(g,b.x+b.w-6,b.y+7,MINT);
            else g.text(font,">",b.x+b.w-8,b.y+4,COPPER,false);
            hint(g,target,tr("locate",dep.tech().title()));
            action(target,()->locate(id));
        }
        return y+17*((index+cols-1)/cols)+4;
    }

    private int detailHeading(GuiGraphicsExtractor g,String key,int x,int y,int w) {
        if (visible(new Box(x,y,w,14))) label(g,tr(key).getString(),x,y+2,w,SOFT);
        return y+14;
    }

    private Box clipNotes(Box b) {
        int top=Math.max(scrollBox.y,b.y);
        return new Box(b.x,top,b.w,Math.min(scrollBox.y+scrollBox.h,b.y+b.h)-top);
    }

    /// Active and queued specimens are already inside a machine. Project a deficit
    /// only for samples that have not been paid and are not held by any analyzer.
    private BigInteger unsupplied(Technology.Cost cost) {
        var item=cost.item();
        long local=(long)state.active(item)+state.stocked(item);
        return cost.total().subtract(state.paid(state.project(),item)).subtract(BigInteger.valueOf(local)).max(BigInteger.ZERO);
    }

    private @Nullable Component waitingFor() {
        var project=chart.find(state.project());
        if (project==null || state.paused() || state.waiting()==0) return null;
        for (var cost:project.tech().costs()) {
            var item=cost.item();
            if (state.stocked(item)==0 && state.active(item)==0 && unsupplied(cost).signum()>0)
                return tr("awaiting",item.getDefaultInstance().getHoverName());
        }
        return null;
    }

    private int supplies(GuiGraphicsExtractor g,Node n,int x,int y,int w,boolean known,boolean active) {
        if (!known) y=detailHeading(g,"supplies",x,y,w);
        for (var cost:n.tech().costs()) {
            var item=cost.item();
            var total=cost.total();
            var paid=known?total:state.paid(n.id(),item);
            boolean done=paid.compareTo(total)>=0;
            boolean detail=active && !done;
            var b=new Box(x-1,y-1,w,detail?28:17);
            if (visible(b)) {
                var bounds=clipNotes(b);
                boolean hot=bounds.hover(g);
                boolean craft=TechnologyGuide.available();
                var icon=item.getDefaultInstance();
                if (craft) action(bounds,()->TechnologyGuide.forItem(icon,n.id(),false));
                if (hot&&craft) g.fill(b.x,b.y,b.x+b.w,b.y+b.h,PANEL);
                icon(g,icon,x+7,y+7,15);
                String count=shortNumber(paid)+"/"+shortNumber(total);
                int cw=font.width(count);
                label(g,icon.getHoverName().getString(),x+18,y+3,w-cw-23,TEXT);
                g.text(font,count,x+w-cw-1,y+3,done?MINT:COPPER,false);
                int analyzing=state.active(item), held=state.stocked(item);
                var need=detail?unsupplied(cost):BigInteger.ZERO;
                if (detail) {
                    int moving=state.scheduled(item);
                    boolean missing=held==0 && analyzing==0 && moving==0 && !state.paused();
                    String line=tr("flow",analyzing,held,shortNumber(need)).getString();
                    if (font.width(line)>w-17) line=tr("to_lab",shortNumber(need)).getString();
                    if (moving>0 && held==0 && analyzing==0) line=tr("part_approach",moving).getString();
                    g.fill(x+6,y+18,x+9,y+21,missing?AMBER:analyzing>0?MINT:SOFT);
                    label(g,line,x+18,y+16,w-19,missing?AMBER:SOFT);
                }
                if (hot) {
                    offer(icon,x,y,16,16);
                    var tip=new ArrayList<Component>();
                    tip.add(tr("submitted",icon.getHoverName(),paid.toString(),total.toString()));
                    if (detail) {
                        tip.add(tr("in_lab",analyzing,held));
                        if (state.scheduled(item)>0) tip.add(tr("part_en_route",state.scheduled(item)).copy().withColor(COPPER&0xffffff));
                        tip.add(tr("to_lab",need.toString()));
                    }
                    if (craft) tip.add(tr("open_recipe").copy().withColor(MINT&0xffffff));
                    g.setComponentTooltipForNextFrame(font,tip,g.mouseX(),g.mouseY());
                }
            }
            y+=b.h+1;
            var source=done?null:TechTree.missingSource(item,state);
            if (source!=null) y=unlockLink(g,source,x,y,w);
        }
        return y;
    }

    private int capacity(GuiGraphicsExtractor g,int x,int y,int w) {
        if (state.stations()==0)
            return paragraph(g,tr("station_needed"),x,y,w,AMBER)+5;
        var station=new Box(x,y,w,29);
        boolean shortfall=state.watts()<state.demandW();
        if (visible(station)) {
            label(g,tr("meter_util",state.busy(),state.stations(),state.efficiency()).getString(),x,y,w,TEXT);
            y+=11;
            long max=Math.max(1,state.ratedW());
            int load=(int)Math.min(w,state.watts()*w/max);
            int request=(int)Math.min(w,state.demandW()*w/max);
            g.fill(x,y,x+w,y+3,INK);
            if (request>load) g.fill(x+load,y,x+request,y+3,0xff905733);
            if (load>0) g.fill(x,y,x+load,y+3,MINT);
            y+=6;
            String watts=EngineeringUnits.power(state.watts(),max);
            int length=font.width(watts);
            label(g,tr("power_total").getString(),x,y,w-length-3,SOFT);
            g.text(font,watts,x+w-length,y,shortfall?AMBER:SOFT,false);
            y+=12;
            if (scrollBox.hover(g)&&station.hover(g))
                hint(g,station,tr("meter_rate",metric(state.watts()),metric(state.demandW()),metric(max)));
        } else y+=29;
        if (state.paused()) return paragraph(g,tr("state.paused"),x,y,w,COPPER)+5;
        if (shortfall) y=paragraph(g,tr("watt_needed",metric(state.demandW()-state.watts())),x,y,w,AMBER)+3;
        var missing=waitingFor();
        if (missing!=null) y=paragraph(g,missing,x,y,w,AMBER)+3;
        return y+3;
    }

    private int budget(GuiGraphicsExtractor g,Node n,int x,int y,int w) {
        var area=clipNotes(new Box(x,y,w,28));
        if (area.h<=0) return y+30;
        var bill=ResearchBill.single(state,n.id());
        var left=bill.joules();
        String cost=EngineeringUnits.energy(left);
        int cw=font.width(cost);
        label(g,tr("part_energy").getString(),x,y+2,w-cw-3,SOFT);
        g.text(font,cost,x+w-cw-1,y+2,TEXT,false);
        BigInteger seconds=bill.estimatedSeconds();
        String time=time(seconds);
        int tw=font.width(time);
        label(g,tr("eta").getString(),x,y+15,w-tw-3,SOFT);
        g.text(font,time,x+w-tw-1,y+15,seconds==null?SOFT:MINT,false);
        if (area.hover(g)) {
            var tip=new ArrayList<Component>();
            tip.addAll(WorkshopNotes.lines(font,tr("bill_joules",cost),TEXT&0xffffff,195));
            var note=seconds==null?tr("part_no_time"):tr("part_measured");
            tip.addAll(WorkshopNotes.lines(font,note,SOFT&0xffffff,195));
            g.setComponentTooltipForNextFrame(font,tip,g.mouseX(),g.mouseY());
        }
        return y+30;
    }

    private int technologyNotes(GuiGraphicsExtractor g,Node n,int x,int y,int w,boolean known,boolean active) {
        var tech=n.tech();
        int lines=Math.clamp((scrollBox.h-54)/11,2,5);
        var description=tech.description();
        var splitText=WorkshopNotes.lines(font,description,0xc1d4d5,w-1);
        int limit=Math.min(splitText.size(),lines);
        for (int i=0;i<limit;i++) {
            var line=splitText.get(i);
            if (i==limit-1 && splitText.size()>limit)
                line=Component.literal(font.plainSubstrByWidth(line.getString(),w-font.width("…")-1)+"…");
            g.text(font,line,x,y+11*i,0xffc1d4d5,false);
        }
        if (limit<splitText.size() && clipNotes(new Box(x,y,w,11*limit)).hover(g))
            g.setComponentTooltipForNextFrame(font,WorkshopNotes.lines(font,description,0xc1d4d5,190),g.mouseX(),g.mouseY());
        y+=limit*11+4;
        y=shelf.layout(tech,x,y,w,scrollBox.y,scrollBox.y+scrollBox.h);
        var product=shelf.draw(g,font);
        if (product!=null) hover=product;
        y=prerequisites(g,tech,x,y,w);
        if (known) {
            var box=new Box(x,y,w,16);
            if (visible(box)) {
                var hit=clipNotes(box);
                if (hit.hover(g)) g.fill(x,y,x+w,y+16,PANEL);
                String caption=tr("supplies").getString();
                label(g,caption,x,y+4,w-14,SOFT);
                g.text(font,showCosts?"−":"+",x+w-10,y+4,MINT,false);
                action(hit,()->showCosts=!showCosts);
            }
            y+=18;
        }
        if (!known || showCosts) y=supplies(g,n,x,y,w,known,active);
        if (!known) y=budget(g,n,x,y,w);
        if (active) y=capacity(g,x,y+3,w);
        var drawing=PlantRoute.drawing(tech.milestone());
        if (drawing!=null && PlantRoute.GUIDANCE.get()) {
            y=section(g,"practice",x,y,w);
            var icons = List.of(drawing.feed(),drawing.machine(),drawing.product());
            for (int i=0;i<icons.size();i++) {
                int u=x+w/2+(i-1)*28;
                icon(g,icons.get(i),u,y+8,16);
                if (i<2) g.text(font,">",u+12,y+4,DIM,false);
                if (scrollBox.hover(g) && new Box(u-8,y,16,16).hover(g)) {
                    offer(icons.get(i),u-8,y,16,16);
                    g.setTooltipForNextFrame(font,icons.get(i),g.mouseX(),g.mouseY());
                }
            }
            y=paragraph(g,drawing.copy("work"),x,y+20,w,SOFT);
            y=paragraph(g,drawing.copy("why"),x,y+3,w,MINT);
        }
        return y;
    }

    private void offer(ItemStack stack,int x,int y,int w,int h) {
        hover=new Fieldbook.Symbol(stack,new Rect2i(x,y,w,h));
    }

    private boolean visible(Box b) {
        return b.y < scrollBox.y+scrollBox.h && b.y+b.h > scrollBox.y;
    }

    private int paragraph(GuiGraphicsExtractor g,Component content,int x,int y,int width,int color) {
        for (var line:font.split(content,width-1)) {
            if (visible(new Box(x,y,width,10))) g.text(font,line,x,y,color,false);
            y+=11;
        }
        return y;
    }

    private int section(GuiGraphicsExtractor g,String key,int x,int y,int w) {
        if (visible(new Box(x,y,w,13))) {
            String heading=tr(key).getString();
            int len=font.width(heading);
            label(g,heading,x,y+2,w,DIM);
            if (w-len>12) g.fill(x+len+6,y+6,x+w,y+7,EDGE);
        }
        return y+14;
    }

    private void drawActions(GuiGraphicsExtractor g,Node n,int floor,boolean known,boolean active,boolean ready) {
        g.fill(split+1,floor,width,height,BACK);
        g.fill(split+1,floor,width,floor+1,EDGE);
        String id=n.id();
        boolean queued=state.queue().contains(id);
        int x=split+6,w=side-12,h=compact?17:20;
        boolean showQueue=!active && !known && !state.project().isEmpty() && ready;
        int qw=showQueue?Math.min(55,w/3):0;
        boolean guide=TechnologyGuide.canOpen(id);
        String key=known?"known":active?state.paused()?"resume":"pause":
                queued&&!ready?"remove":!ready?"plan":state.project().isEmpty()?"start":"switch";
        Runnable run=switch(key) {
            case "pause" -> ResearchClient::pause;
            case "resume" -> ResearchClient::resume;
            case "plan" -> ()->plan(id);
            case "remove" -> ()->reviewRemoval(id);
            case "start","switch" -> ()->ResearchClient.start(id);
            default -> null;
        };
        var main = new Box(x,floor+3,w-qw,h);
        boolean hot=main.hover(g);
        int bg=known?0xff214641:!ready?0xff2d4c58:hot?0xffffc986:0xffd99e5e;
        g.fill(x,main.y,x+main.w,main.y+h,bg);
        middle(g,tr("action."+key).getString(),main,known?MINT:!ready?TEXT:INK);
        if (run!=null) {
            action(main,run);
            hint(g,main,tr("hint."+key));
        }
        if (showQueue) {
            var qb=new Box(x+w-qw+2,floor+3,qw-2,h);
            button(g,qb,queued?"−":"+ 1",queued?AMBER:MINT,
                    queued?()->reviewRemoval(id):()->ResearchClient.enqueue(id),tr(queued?"hint.remove":"hint.queue"));
        }
        var handbook=new Box(x,height-h-2,w,h);
        button(g,handbook,tr("guide").getString(),MINT,guide?()->TechnologyGuide.open(id):null,tr(guide?"guide_hint":"guide_missing"));
    }

    private void drawAchievements(GuiGraphicsExtractor g) {
        int top=height-footer;
        g.fill(0,top,split,height,0xff142b35);
        int mid=top+footer/2;
        boolean guidance=PlantRoute.GUIDANCE.get();
        int count=0,total=PlantRoute.MARKS.length;
        for (var m:PlantRoute.MARKS) if (m.done()) count++;
        String caption=tr("milestones").getString()+"  "+count+"/"+total;
        int fw=!milestones || split>310 ? font.width(caption)+23 : 19;
        var fold=new Box(3,top+1,fw,footer-2);
        action(fold,()->{ milestones=!milestones; rebuildWidgets(); });
        hint(g,fold,tr(milestones?"marks_hide":"marks_open"));
        int tone=fold.hover(g)?TEXT:SOFT;
        if(fw>19) label(g,caption,19,mid-4,fw-17,tone);
        for (int i=-3;i<=3;i++) {
            int v=mid+(milestones?1:-1)*(Math.abs(i)-1);
            g.fill(10+i,v,11+i,v+1,tone);
        }
        int x=fw+4;
        if (milestones) {
            int stride=Math.clamp((split-x-28)/total,13,22);
            for(var m:PlantRoute.MARKS) {
                var b=new Box(x,top+2,stride-1,footer-4);
                if (b.hover(g)) g.fill(x,b.y,x+b.w,b.y+b.h,EDGE);
                icon(g,m.symbol(),x+stride/2,mid-1,Math.min(15,stride-2));
                if (!m.done() && !b.hover(g)) g.fill(x,b.y,x+b.w,b.y+b.h,0x62152c36);
                g.fill(x+2,height-3,x+stride-2,height-2,m.done()?MINT:EDGE);
                if(b.hover(g)) g.setComponentTooltipForNextFrame(font,List.of(
                        tr(m.done()?"recorded":"possible",m.title()),
                        tr("reason."+m.name().toLowerCase(Locale.ROOT))),g.mouseX(),g.mouseY());
                action(b,()->locate(m.tech));
                x+=stride;
            }
        } else if (x+83<split) {
            for(var m:PlantRoute.MARKS) {
                g.fill(x,mid-1,x+4,mid+1,m.done()?0xff559d99:EDGE);
                x+=6;
            }
        }
        int space=split-x-6;
        String s=space>=font.width(tr("guidance"))+10?tr("guidance").getString():"?";
        int buttonWidth=Math.min(space,font.width(s)+10);
        var b=new Box(split-buttonWidth-3,top+1,buttonWidth,footer-2);
        button(g,b,s,primer?COPPER:guidance?MINT:DIM,this::togglePrimer,tr("primer_hint"));
    }

}
