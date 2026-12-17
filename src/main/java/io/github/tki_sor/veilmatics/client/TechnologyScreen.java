package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.TechnologyPlot.*;
import static com.mojang.blaze3d.platform.InputConstants.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.research.ResearchView;
import io.github.tki_sor.veilmatics.research.ResearchBill;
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
    private record Bookmark(String id, String active, double x, double y, double zoom, double fit) {}
    private static @Nullable Bookmark memory;
    private static final Box NONE = new Box(0,0,0,0);
    private final @Nullable Screen back;
    private final TechnologyChart chart = new TechnologyChart();
    private final Viewport map = new Viewport();
    private final ResearchPreview scene = new ResearchPreview();
    private final List<Intent> actions = new ArrayList<>();
    private final String request;
    private final List<String> topics = TechTree.fields().stream().filter(k -> !chart.topic(k).isEmpty()).toList();
    private EditBox search;
    private String query = "", selected = "", field = "", watching = "";
    private int nav, side, split, header, footer, detailScroll, maxScroll, topicOffset;
    private boolean compact, railIcons, primer, billOpen;
    private int queueOffset, queueLimit, detailsSaved;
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
        if (!selected.isEmpty() && map.z > 0)
            memory = new Bookmark(selected,watching,map.targetX,map.targetY,map.targetZoom,map.overview());
    }

    static Component tr(String key, Object... args) {
        return Component.translatable("research_map.veilmatics."+key,args);
    }

    @Override protected void init() {
        state = ResearchClient.view();
        compact = width < 474 || height < 282;
        railIcons = width < 520;
        header = compact ? 35 : 43;
        footer = compact ? 23 : 28;
        nav = railIcons ? 29 : Math.clamp(width / 7,78,132);
        side = Math.clamp((width+2)/3,119,254);
        split = width-side;
        var saved = selected.isEmpty() ? memory :
                new Bookmark(selected,watching,map.targetX,map.targetY,map.targetZoom,map.overview());
        int toolbar = compact ? 20 : 25;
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
        if (selected.isEmpty() && chart.find(request) != null) {
            select(request);
            map.fit(true);
            map.show(chart.find(request));
            map.tick(1);
        } else if (chart.find(state.project()) != null && (saved == null || !saved.active.equals(state.project()))) {
            select(state.project());
            map.fit(true);
            map.show(chart.find(selected));
            map.tick(1);
        } else if (saved != null && chart.find(saved.id) != null) {
            select(saved.id);
            map.set(saved.x,saved.y,saved.zoom * map.overview()/Math.max(.01,saved.fit),true);
        } else {
            var first = chart.nodes().stream().filter(n->!state.known(n.id())&&available(n,state))
                    .findFirst().orElse(chart.nodes().getFirst());
            select(first.id());
            map.fit(true);
        }
        watching = state.project();
    }

    private void select(String id) {
        if (chart.find(id)==null) return;
        if (primer) togglePrimer();
        if (billOpen) toggleBill();
        if (!id.equals(selected)) detailScroll = 0;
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
            select(list.stream().filter(n->!state.known(n.id())).findFirst().orElse(list.getFirst()).id());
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
        if (e.isLeftMouse()) for (var action:actions) {
            if (action.area.hit(x,y)) { action.run.run(); return true; }
        }
        if (viewport.hit(x,y)) {
            if (twice || !e.isLeftMouse()) scene.reset();
            else drag=Drag.PREVIEW;
        } else if (map.contains(x,y)) {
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
        if (!watching.equals(state.project())) {
            watching=state.project();
            if (billOpen && watching.isEmpty()) toggleBill();
            if (!billOpen && !primer && !watching.isEmpty() && drag==Drag.NONE && !search.isFocused()) locate(watching);
        }
        long now=System.nanoTime();
        double dt=Math.max(0,Math.min(.2,(now-lastFrame)*1.e-9));
        lastFrame=now;
        map.tick(WorkshopMotion.reduced()?1:1-Math.exp(-dt*15));
        hover=null;
        actions.clear();
        g.fill(0,0,width,height,INK);
        if (chart.nodes().isEmpty()) { g.text(font,tr("empty"),16,16,TEXT,false); return; }
        new TechnologyPlot(chart,map,g,font,state,selected,field,filter(),now*1.e-9).draw();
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

    private static String metric(long watts) {
        return watts<1000 ? watts+" W" :
                String.format(Locale.ROOT,watts%1000==0?"%.0f kW":"%.1f kW",watts/1000.);
    }

    private String duration(String key) {
        if (state.watts()<1 || state.paused()) return "";
        var left=state.required(key).subtract(joules(state,key)).max(BigInteger.ZERO);
        var time=left.add(BigInteger.valueOf(state.watts()-1)).divide(BigInteger.valueOf(state.watts()));
        if (time.compareTo(BigInteger.valueOf(360000))>=0)
            return shortNumber(time.divide(BigInteger.valueOf(3600)))+" h";
        return String.format(Locale.ROOT,"%d:%02d",time.intValue()/60,time.intValue()%60);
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

    private void drawHeader(GuiGraphicsExtractor g) {
        queueBounds=NONE;
        g.fillGradient(0,0,width,header,0xff203b47,0xff162d38);
        g.fill(0,header-1,width,header,EDGE);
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
            int x=start;
            int learned=state.book().known().size();
            boolean complete=learned>=chart.nodes().size();
            if (railIcons) {
                g.fill(x,8,x+2,header-8,COPPER);
                x+=7;
            }
            label(g,tr(complete?"finished":"idle").getString(),x,mid-10,end-x,complete?MINT:TEXT);
            var info=complete || !PlantRoute.GUIDANCE.get()
                    ? tr("count",learned,chart.nodes().size()) : tr("idle_tip");
            label(g,info.getString(),x,mid+2,end-x,SOFT);
            return;
        }
        int tally=Math.min(90,font.width(tr("bill_button"))+25);
        if(end-start<tally+296) tally=22;
        billButton(g,end-tally,mid,tally);
        end=drawQueue(g,start,end-tally-4,mid);
        int ix=start+12;
        icon(g,active.icon(),ix,mid,compact?19:22);
        int tx=ix+16;
        int stopWidth=compact ? 19 : 24;
        int right=end-stopWidth-5;
        var box=new Box(start,1,right-start,header-3);
        action(box,()->locate(active.id()));
        int barWidth=Math.max(44,right-tx);
        int filled=portion(state,active.id(),barWidth);
        int pct=portion(state,active.id(),100);
        var paid=joules(state,active.id());
        var goal=state.required(active.id());
        String volume=shortNumber(paid)+" / "+shortNumber(goal)+" J";
        String speed=state.status()==ResearchView.Status.WORKING ?
                metric(state.watts())+"   "+duration(active.id()):
                tr("state."+state.status().name().toLowerCase(Locale.ROOT)).getString();
        if (state.status()==ResearchView.Status.MISSING) {
            var missing=waitingFor();
            if (missing!=null && font.width(missing)<barWidth/2-12) speed=missing.getString();
        }
        String percent=pct+"%";
        int top=mid-(compact?13:15);
        label(g,active.tech().title().getString(),tx,top,barWidth-font.width(percent)-5,TEXT);
        g.text(font,percent,right-font.width(percent),top,COPPER,false);
        g.fill(tx,mid-2,right,mid+1,0xff081a24);
        if (filled>0) g.fill(tx,mid-2,tx+filled,mid+1,state.paused()?AMBER:COPPER);
        int space=barWidth-font.width(volume)-8;
        if (font.width(speed)>space && state.status()==ResearchView.Status.WORKING)
            speed=metric(state.watts())+" "+duration(active.id());
        label(g,volume,tx,mid+4,barWidth/2+10,SOFT);
        int sx=Math.max(tx+Math.min(font.width(volume),barWidth/2+10)+6,right-font.width(speed));
        label(g,speed,sx,mid+4,right-sx,state.status()==ResearchView.Status.WORKING?MINT:AMBER);
        hint(g,new Box(start,1,tx-start,header-3),tr("running",state.busy(),state.stations(),paid.toString(),goal.toString()));
        var pause=new Box(end-stopWidth,mid-stopWidth/2,stopWidth,stopWidth);
        button(g,pause,state.paused()?">":"II",state.paused()?MINT:COPPER,
                state.paused()?ResearchClient::resume:ResearchClient::pause,tr(state.paused()?"resume":"pause"));
    }

    private void drawRail(GuiGraphicsExtractor g) {
        g.fill(0,header,nav,height-footer,0xff132a34);
        g.fill(nav-1,header,nav,height-footer,EDGE);
        int start=header+5, end=height-footer-3;
        int pitch=Math.clamp((end-start)/Math.max(1,topics.size()+1),21,39);
        int visible=Math.max(1,(end-start)/pitch-1);
        topicOffset=Math.clamp(topicOffset,0,Math.max(0,topics.size()-visible));
        topicBox=new Box(0,start,nav,end-start);
        var all=new Box(2,start,nav-5,pitch-1);
        boolean overview=field.isEmpty() && query.isBlank();
        if (overview || all.hover(g)) g.fill(2,start,nav-3,start+pitch-1,PANEL);
        for(int j=0;j<4;j++) {
            int x=9+6*(j%2), y=start+pitch/2-5+6*(j/2);
            g.fill(x,y,x+4,y+4,overview?MINT:DIM);
        }
        if (!railIcons) label(g,tr("all").getString(),28,start+pitch/2-4,nav-30,overview?MINT:SOFT);
        action(all,this::home);
        hint(g,all,tr("home"));
        int index=1;
        for (String key:topics.subList(topicOffset,Math.min(topics.size(),topicOffset+visible))) {
            int y=start+pitch*index++;
            boolean picked=field.equals(key);
            var b=new Box(1,y,nav-3,pitch-1);
            var list=chart.topic(key);
            Component name=Technology.fieldTitle(key);
            if (picked || b.hover(g)) {
                g.fill(0,y,nav-1,y+pitch-1,picked?0xff214652:0xff1b3843);
                g.fill(0,y,2,y+pitch-1,picked?MINT:EDGE);
            }
            int mid=y+(pitch-1)/2;
            icon(g,list.getFirst().icon(),14,mid,16);
            if (!railIcons) {
                int baseline=mid-(pitch>=27?7:4);
                label(g,name.getString(),28,baseline,nav-31,picked?MINT:TEXT);
                if (pitch>=27) {
                    int unit=Math.min(9,(nav-32)/list.size());
                    for (int k=0;k<list.size();k++) {
                        String id=list.get(k).id();
                        int x=28+unit*k, tone=state.known(id)?MINT:id.equals(state.project())?COPPER:EDGE;
                        g.fill(x,mid+6,x+unit-1,mid+8,tone);
                    }
                }
            }
            action(b,()->topic(key));
            hint(g,b,name);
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
        g.fill(split,top,width,height,0xff132933);
        g.fill(split,top,split+1,height,EDGE);
        if (billOpen) { drawBill(g,n); return; }
        var tech=n.tech();
        boolean known=state.known(n.id()), active=n.id().equals(state.project()), ready=available(n,state);
        int tone=known?MINT:active?COPPER:ready?TEXT:SOFT;
        int hName=compact?30:36;
        String title=primer?tr("primer").getString():tech.title().getString();
        label(g,title,x,top+(compact?5:8),w,TEXT);
        String key=known?"known":active?(state.paused()?"paused":"active"):state.queue().contains(n.id())?"waiting":ready?"ready":"locked";
        int sy=top+(compact?18:22);
        g.fill(x,sy+2,x+4,sy+6,tone);
        var starter=chart.find("electrolysis");
        var summary=primer && starter!=null?tr("primer_sample",starter.tech().title()):tr("label."+key);
        label(g,summary.getString(),x+8,sy,w-8,tone);
        hint(g,new Box(x,top,w,hName),primer?tr("primer_hint"):tech.title());
        top+=hName;
        int sceneHeight=Math.min(side*5/8,Math.clamp((height-header)/3,48,144));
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
        top+=sceneHeight;
        g.fill(split+1,top,width,top+1,EDGE);
        int footerH=compact?41:49;
        int floor=height-footerH;
        int clipY=top+1;
        scrollBox=new Box(split+1,clipY,side-1,floor-clipY);
        g.enableScissor(split+1,clipY,width,floor);
        int y=clipY+7-detailScroll;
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

    private void toggleBill() {
        if (primer) togglePrimer();
        billOpen=!billOpen;
        if (billOpen) detailsSaved=detailScroll;
        detailScroll=billOpen?0:detailsSaved;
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
        var bill=ResearchBill.of(state);
        int x=split+8,w=side-16,y=header+7;
        label(g,tr("bill_title").getString(),x,y,w-18,TEXT);
        button(g,new Box(width-22,header+2,18,17),"×",SOFT,this::toggleBill,tr("primer_return",previous.tech().title()));
        y+=14;
        String energy=shortNumber(bill.joules())+" J";
        int tw=font.width(energy);
        label(g,tr("bill_energy",bill.projects().size()).getString(),x,y,w-tw-5,SOFT);
        g.text(font,energy,x+w-tw,y,COPPER,false);
        hint(g,new Box(x,y-1,w,12),tr("bill_joules",bill.joules().toString()));
        y+=15;
        g.fill(split+1,y-2,width,y-1,EDGE);
        viewport=NONE;
        int h=compact?17:20;
        int floor=height-h-5;
        scrollBox=new Box(split+1,y,side-1,floor-y);
        g.enableScissor(split+1,y,width,floor);
        y=section(g,"bill_needed",x,y+4-detailScroll,w);
        boolean cleared=true;
        for (var row:bill.rows()) {
            if (row.missing().signum()==0) continue;
            cleared=false;
            var box=new Box(x-2,y,w+2,17);
            if (visible(box)) {
                var icon=row.item().getDefaultInstance();
                var area=clipNotes(box);
                boolean hot=area.hover(g);
                boolean link=TechnologyGuide.available();
                if (link) action(area,()->TechnologyGuide.forItem(icon,state.project(),false));
                if (hot && link) g.fill(box.x,y,x+w,y+17,PANEL);
                String need=shortNumber(row.missing());
                int cw=font.width(need);
                icon(g,icon,x+6,y+8,14);
                var label=icon.getHoverName();
                boolean first=state.remaining(state.project(),row.item()).signum()>0;
                label(g,label.getString(),x+16,y+4,w-cw-20,first?TEXT:SOFT);
                g.text(font,need,x+w-cw,y+4,first?COPPER:TEXT,false);
                if (hot) {
                    offer(icon,x,y,15,17);
                    var hint=new ArrayList<Component>();
                    hint.add(label);
                    hint.add(tr("bill_due",row.remaining().toString()));
                    hint.add(tr("in_lab",row.active(),row.stocked()));
                    hint.add(tr("to_lab",row.missing().toString()));
                    if (link) hint.add(tr("open_recipe").copy().withColor(MINT&0xffffff));
                    g.setComponentTooltipForNextFrame(font,hint,g.mouseX(),g.mouseY());
                }
            }
            y+=18;
        }
        y=paragraph(g,tr(cleared?"bill_supplied":"bill_credit"),x,y+3,w,cleared?MINT:SOFT)+6;
        y=section(g,"bill_order",x,y,w);
        int index=0;
        for (String id:bill.projects()) {
            var node=chart.find(id);
            if (node==null) continue;
            index++;
            var box=new Box(x-2,y,w+2,19);
            if (visible(box)) {
                var area=clipNotes(box);
                boolean hot=area.hover(g), current=state.project().equals(id);
                if (hot) g.fill(box.x,y,x+w,y+19,PANEL);
                int color=current?COPPER:hot?TEXT:SOFT;
                label(g,""+index,x,y+5,14,color);
                icon(g,node.icon(),x+21,y+9,14);
                label(g,node.tech().title().getString(),x+31,y+5,w-39,color);
                g.text(font,">",x+w-6,y+5,color,false);
                action(area,()->locate(id));
                hint(g,area,tr("locate",node.tech().title()));
            }
            y+=20;
        }
        finishNotes(g,y,floor);
        g.fill(split+1,floor,width,height,BACK);
        g.fill(split+1,floor,width,floor+1,EDGE);
        button(g,new Box(x,floor+3,w,h),tr("primer_return",previous.tech().title()).getString(),
                MINT,this::toggleBill,previous.tech().title());
    }

    private void togglePrimer() {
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
        if (!tech.prerequisites().isEmpty()) {
            y=section(g,"requires",x,y,w);
            for (var id:tech.prerequisites()) {
                var dep=chart.find(id);
                if (dep==null) continue;
                boolean met=state.known(id);
                var b=new Box(x-1,y-1,w,15);
                boolean in=visible(b);
                if (in) {
                    boolean hot=scrollBox.hover(g)&&b.hover(g);
                    if (hot) g.fill(b.x,b.y,b.x+b.w,b.y+b.h,0xff24434d);
                    icon(g,dep.icon(),x+6,y+6,12);
                    label(g,dep.tech().title().getString(),x+16,y+2,w-29,met?MINT:TEXT);
                    if (met) check(g,x+w-7,y+5,MINT);
                    else g.text(font,">",x+w-10,y+2,COPPER,false);
                    if (hot) g.setTooltipForNextFrame(tr("locate",dep.tech().title()),g.mouseX(),g.mouseY());
                    if (scrollBox.hover(g)) action(b,()->locate(id));
                }
                y+=16;
            }
            y+=3;
        }
        return y;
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
        y=section(g,"supplies",x,y,w);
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
                    boolean missing=held==0 && analyzing==0 && !state.paused();
                    String line=tr("flow",analyzing,held,shortNumber(need)).getString();
                    if (font.width(line)>w-17) line=tr("to_lab",shortNumber(need)).getString();
                    g.fill(x+6,y+18,x+9,y+21,missing?AMBER:analyzing>0?MINT:SOFT);
                    label(g,line,x+18,y+16,w-19,missing?AMBER:SOFT);
                }
                if (hot) {
                    offer(icon,x,y,16,16);
                    var tip=new ArrayList<Component>();
                    tip.add(tr("submitted",icon.getHoverName(),paid.toString(),total.toString()));
                    if (detail) {
                        tip.add(tr("in_lab",analyzing,held));
                        tip.add(tr("to_lab",need.toString()));
                    }
                    if (craft) tip.add(tr("open_recipe").copy().withColor(MINT&0xffffff));
                    g.setComponentTooltipForNextFrame(font,tip,g.mouseX(),g.mouseY());
                }
            }
            y+=b.h+1;
        }
        if (!known && state.required(n.id()).signum()>0) {
            String suffix=shortNumber(state.required(n.id()))+" J";
            int sw=font.width(suffix);
            label(g,tr("energy").getString(),x,y+3,w-sw-2,SOFT);
            g.text(font,suffix,x+w-sw-1,y+3,SOFT,false);
            y+=15;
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
            long max=state.ratedW();
            int load=(int)Math.min(w,state.watts()*w/max);
            int request=(int)Math.min(w,state.demandW()*w/max);
            g.fill(x,y,x+w,y+3,INK);
            if (request>load) g.fill(x+load,y,x+request,y+3,0xff905733);
            if (load>0) g.fill(x,y,x+load,y+3,MINT);
            y+=6;
            String watts=metric(state.watts())+" / "+metric(max);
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

    private int technologyNotes(GuiGraphicsExtractor g,Node n,int x,int y,int w,boolean known,boolean active) {
        var tech=n.tech();
        if (active) y=capacity(g,x,y,w);
        else y=paragraph(g,tech.description(),x,y,w,SOFT)+6;
        if (!active) y=prerequisites(g,tech,x,y,w);
        y=supplies(g,n,x,y,w,known,active);
        if (active) y=prerequisites(g,tech,x,y,w);
        y=section(g,"unlocks",x,y+3,w);
        int columns=Math.max(1,w/20);
        for (int i=0;i<tech.unlocks().size();i++) {
            var icon=tech.unlocks().get(i).getDefaultInstance();
            int u=x+(i%columns)*20, v=y+(i/columns)*21;
            var b=new Box(u,v,19,19);
            if (!visible(b)) continue;
            boolean hot=scrollBox.hover(g)&&b.hover(g);
            if (TechnologyGuide.available()) action(clipNotes(b),()->TechnologyGuide.forItem(icon,n.id(),true));
            g.fill(u,v,u+19,v+19,hot?EDGE:INK);
            icon(g,icon,u+9,v+9,16);
            if (hot) {
                offer(icon,u,v,19,19);
                if (TechnologyGuide.available())
                    g.setComponentTooltipForNextFrame(font,List.of(icon.getHoverName(),
                            tr("open_recipe").copy().withColor(MINT&0xffffff)),g.mouseX(),g.mouseY());
                else g.setTooltipForNextFrame(font,icon,g.mouseX(),g.mouseY());
            }
        }
        y+=21*((tech.unlocks().size()+columns-1)/columns)+5;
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
        if (active) y=paragraph(g,tech.description(),x,y+4,w,SOFT);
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
            case "plan" -> ()->ResearchClient.plan(id);
            case "remove" -> ()->ResearchClient.remove(id);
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
                    queued?()->ResearchClient.remove(id):()->ResearchClient.enqueue(id),tr(queued?"hint.remove":"hint.queue"));
        }
        var handbook=new Box(x,height-h-2,w,h);
        button(g,handbook,tr("guide").getString(),MINT,guide?()->TechnologyGuide.open(id):null,tr(guide?"guide_hint":"guide_missing"));
    }

    private void drawAchievements(GuiGraphicsExtractor g) {
        int top=height-footer;
        g.fill(0,top,split,height,0xff152c36);
        g.fill(0,top,split,top+1,EDGE);
        int mid=top+footer/2;
        int x=6;
        boolean guidance=PlantRoute.GUIDANCE.get();
        int stride=Math.clamp((split-37)/PlantRoute.MARKS.length,15,23);
        int count=0;
        for (var m:PlantRoute.MARKS) if (m.done()) count++;
        String caption=tr("milestones").getString()+"  "+count+"/"+PlantRoute.MARKS.length;
        if (split>stride*PlantRoute.MARKS.length+font.width(caption)+66) {
            g.text(font,caption,x+2,mid-4,SOFT,false);
            x+=font.width(caption)+13;
        }
        for (var m:PlantRoute.MARKS) {
            var b=new Box(x,top+2,stride-1,footer-4);
            int cx=x+stride/2;
            if (b.hover(g)) g.fill(x,b.y,x+b.w,b.y+b.h,EDGE);
            icon(g,m.symbol(),cx,mid-1,Math.min(16,stride-4));
            if (!m.done() && !b.hover(g)) g.fill(x,b.y,x+b.w,b.y+b.h,0x98152c36);
            g.fill(x+3,height-3,x+stride-3,height-2,m.done()?MINT:EDGE);
            hint(g,b,tr(m.done()?"recorded":"possible",m.title()));
            action(b,()->locate(m.tech));
            x+=stride;
        }
        int space=split-x-8;
        String s=space>=font.width(tr("guidance"))+10?tr("guidance").getString():"?";
        var b=new Box(split-Math.min(space,font.width(s)+12)-4,top+3,Math.min(space,font.width(s)+12),footer-6);
        button(g,b,s,primer?COPPER:guidance?MINT:DIM,this::togglePrimer,tr("primer_hint"));
        String notice = guidance?tr(state.stations()==0?"build_hint":state.project().isBlank()?"begin_hint":"feed_hint").getString():"";
        if (b.x-x>font.width(notice)+9) label(g,notice,x+6,mid-4,b.x-x-8,SOFT);
    }
}
