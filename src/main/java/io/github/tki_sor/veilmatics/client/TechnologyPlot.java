package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.research.ResearchView;
import java.math.BigInteger;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import static io.github.tki_sor.veilmatics.client.TechnologyChart.*;

/// The trace and its termini are drawn in GUI pixels, even at the smallest overview.
/// No item models are baked by the chart. Labels vanish before they become illegible.
final class TechnologyPlot {
    static final int INK = 0xff0e1e26, BACK = 0xff122832, PANEL = 0xff172f39,
            TEXT = 0xffe2eee9, SOFT = 0xffa2bac0, DIM = 0xff7998a2, EDGE = 0xff36535d,
            MINT = 0xff6ce1cf, COPPER = 0xffefae69, AMBER = 0xffffbe60;
    // Below this scale the nearest row would collide with the baseline.
    private static final double LABEL_Z = .45;
    private static final int FUTURE = 0xff436b78, PAPER = 0xff091922;
    private final TechnologyChart chart;
    private final Viewport map;
    private final Font font;
    private final GuiGraphicsExtractor g;
    private final ResearchView view;
    private final String selected, field, query;
    private final TechnologyClock clock;
    private final int mx, my;
    private final double phase;
    private final boolean reduced;

    TechnologyPlot(TechnologyChart chart, Viewport map, GuiGraphicsExtractor g, Font font,
                   ResearchView view, String selected, String field, String query, double seconds, TechnologyClock clock) {
        this.chart = chart;
        this.map = map;
        this.g = g;
        this.font = font;
        this.view = view;
        this.selected = selected;
        this.field = field;
        this.query = query;
        this.clock = clock;
        this.mx = g.mouseX();
        this.my = g.mouseY();
        this.phase = seconds;
        reduced = WorkshopMotion.reduced();
    }

    static @Nullable Node pick(TechnologyChart chart, Viewport map, double x, double y) {
        if (!map.contains(x,y)) return null;
        for (var n : chart.nodes()) {
            int r=n.radius(map.z);
            double dx = Math.abs(map.screenX(n.x()) - x), dy = y - map.screenY(n.y());
            if (dx <= r + 2 && Math.abs(dy) <= r + 2) return n;
            if (map.z >= LABEL_Z && dy > r && dy < r + 15 && dx < PITCH * map.z * .44) return n;
        }
        return null;
    }

    static boolean available(Node n, ResearchView view) {
        for (var id : n.tech().prerequisites()) if (!view.known(id)) return false;
        return true;
    }

    static BigInteger joules(ResearchView view, String id) {
        var energy = view.invested(id);
        return id.equals(view.project()) ? energy.add(BigInteger.valueOf(view.inFlightJ())) : energy;
    }

    static int portion(ResearchView view, String id, int span) {
        if (view.known(id)) return span;
        BigInteger need = view.required(id);
        if (need.signum() <= 0) return 0;
        return joules(view,id).multiply(BigInteger.valueOf(span)).divide(need).min(BigInteger.valueOf(span)).intValue();
    }

    void draw() {
        int l = map.left, t = map.top, r = l+map.width, b = t+map.height;
        g.enableScissor(l,t,r,b);
        g.fill(l,t,r,b,PAPER);
        grid(l,t,r,b);
        for (var track : chart.paintOrder()) {
            var wire = track.route();
            if (!clock.closing(wire.from().id()) && !wire.to().id().equals(view.project()))
                trace(wire, track.ink());
        }
        // Paid work and a breakthrough take precedence over every guide line.
        if (!view.project().isEmpty() || clock.releasing()) {
            for (var track : chart.paintOrder()) {
                var wire = track.route();
                if (clock.closing(wire.from().id()) || wire.to().id().equals(view.project()))
                    trace(wire,3);
            }
        }
        Node hover = pick(chart,map,mx,my);
        for (var n : chart.nodes()) {
            int x = map.screenX(n.x()), y = map.screenY(n.y()), radius = n.radius(map.z);
            if (x + 88 < l || x - 88 > r || y + radius + 16 < t || y - radius > b) continue;
            drawNode(n, x, y, hover == n);
        }
        g.disableScissor();
    }

    private void grid(int left, int top, int right, int bottom) {
        // Draw a coarser subset of the SAME sheet at low magnification.
        // Rounding a screen-space stride instead would shear it every notch.
        int pitch=32;
        while (pitch*map.z < 16) pitch*=2;
        int x0=(int)Math.floor((map.x+(left-map.centerX())/map.z)/pitch);
        int y0=(int)Math.floor((map.y+(top-map.centerY())/map.z)/pitch);
        int x1=x0+(int)Math.ceil(map.width/(map.z*pitch))+1;
        int y1=y0+(int)Math.ceil(map.height/(map.z*pitch))+1;
        for (int j=y0;j<=y1;j++) {
            int y=map.screenY(j*pitch);
            if ((j&3)==0) g.fill(left,y,right,y+1,0xff0e2029);
        }
        for (int i=x0;i<=x1;i++) {
            int x=map.screenX(i*pitch);
            if ((i&3)==0) g.fill(x,top,x+1,bottom,0xff0e2029);
            for (int j=y0;j<=y1;j++) {
                int y=map.screenY(j*pitch);
                g.fill(x,y,x+1,y+1,0xff203945);
            }
        }
    }

    private void trace(Wire w, int kind) {
        int startRadius=w.from().radius(map.z), endRadius=w.to().radius(map.z);
        int x1=map.screenX(w.from().x())+startRadius, x2=map.screenX(w.to().x())-endRadius;
        int y1=map.screenY(w.from().y());
        int offset=(int)Math.round(w.inlet()*endRadius/17.);
        int y2=map.screenY(w.to().y())+offset;
        if (x2<map.left || x1>map.left+map.width || x2<=x1) return;
        int y=map.screenY(w.rail());
        if (Math.min(y,Math.min(y1,y2))>map.top+map.height+5 || Math.max(y,Math.max(y1,y2))<map.top-5) return;
        boolean powered=view.known(w.from().id());
        boolean closing=clock.closing(w.from().id());
        boolean active=w.to().id().equals(view.project());
        int color = active ? COPPER : closing ? 0xff4b9392 :
                kind==0 ? powered ? 0xff29454d : 0xff1c3039 :
                powered ? kind==1 ? 0xff416d71 : MINT : kind==2 ? COPPER : FUTURE;
        int x=map.screenX(w.channel());
        int stem=w.bypass()>=0?map.screenX(w.bypass()):x1;
        if (stem!=x1) {
            wire(x1,y1,stem,y1,color);
            wire(stem,y1,stem,y,color);
        }
        wire(stem,y,x,y,color);
        if (y!=y2) wire(x,y,x,y2,color);
        wire(x,y2,x2,y2,color);
        // Real joins receive copper/rivet terminals. Unrelated crossings
        // are separated by a one-pixel clearance along the topmost trace.
        if (map.z>=.48 && kind>0) {
            if (w.split()) g.fill(stem-1,y1-1,stem+2,y1+2,color);
            if (w.junction()) g.fill(x-1,y-1,x+2,y+2,color);
            if (w.tap() && y2!=y) g.fill(x-1,y2-1,x+2,y2+2,color);
        }
        if (x2-x>=8 && kind>0 && map.z>=.58) {
            g.fill(x2-5,y2-1,x2-3,y2+2,color);
            if (map.z>.87) g.fill(x2-6,y2-2,x2-5,y2+3,color);
        }
        if (closing) {
            int left=(int)Math.round(clock.pulse()*(x2-x1+Math.abs(y-y1)+Math.abs(y-y2)));
            left=signal(x1,y1,stem,y1,left);
            left=signal(stem,y1,stem,y,left);
            left=signal(stem,y,x,y,left);
            left=signal(x,y,x,y2,left);
            signal(x,y2,x2,y2,left);
        } else if (!reduced && active && view.watts()>0 && !view.paused() && map.z>.5) {
            int a=x+(int)((phase*.78%1)*(x2-x));
            g.fill(a-2,y2-1,a+1,y2+2,0xffffd5a3);
        }
    }

    private int signal(int x1,int y1,int x2,int y2,int left) {
        int length = Math.abs(x2-x1)+Math.abs(y2-y1);
        if (left>0 && length>0) {
            int part=Math.min(left,length);
            int x=x1+Integer.signum(x2-x1)*part,y=y1+Integer.signum(y2-y1)*part;
            g.fill(Math.min(x,x1),Math.min(y,y1),Math.max(x,x1)+1,Math.max(y,y1)+1,MINT);
            if (left<length) g.fill(x-1,y-1,x+2,y+2,0xffa6f6e8);
        }
        return left-length;
    }

    private void wire(int x1,int y1,int x2,int y2,int color) {
        int l=Math.min(x1,x2),r=Math.max(x1,x2)+1,t=Math.min(y1,y2),b=Math.max(y1,y2)+1;
        if (r<=map.left || l>=map.left+map.width || b<=map.top || t>=map.top+map.height) return;
        if (r-l==1 && b-t>6) g.fill(l-1,t+2,r+1,b-2,PAPER);
        else if (b-t==1 && r-l>6) g.fill(l+2,t-1,r-2,b+1,PAPER);
        g.fill(l,t,r,b,color);
    }

    private void drawNode(Node n, int x, int y, boolean hovered) {
        int radius=n.radius(map.z);
        boolean chosen=n.id().equals(selected), active=n.id().equals(view.project());
        boolean known=view.known(n.id()), free=available(n,view);
        boolean directed=chart.before(n.id()) || chart.after(n.id());
        boolean hit=(field.isEmpty() || n.tech().field().equals(field)) && n.matches(query);
        boolean dim=!chosen && !hovered && !active && (!hit || !directed && field.isEmpty() && query.isEmpty());
        double flash=clock.reveal(n.id());
        int rim=active ? view.paused()?AMBER:0xff93613b : known ? 0xff5dc7bb : free ? 0xff9ebdc5 : 0xff537582;
        if (dim && !known) rim=free?0xff79a5ac:0xff41616c;
        if (flash>.06) rim=MINT;
        if (hovered || chosen) {
            cut(g,x,y,radius+3,chosen?0xff57412f:0xff304e5b);
            brackets(g,x,y,radius+4,chosen?COPPER:TEXT);
        }
        if (flash>.10) cut(g,x,y,radius+2,flash>.56?0xff4e968b:0xff275251);
        int body=chosen || active?0xff483829:known?0xff1d4044:free?0xff294755:0xff1d3541;
        cut(g,x,y,radius,rim);
        cut(g,x,y,radius-1,body);
        // Two breaks in the metal rim distinguish a major machine even
        // when text has been suppressed at the widest magnification.
        if (n.tech().rank()==2 && radius>=9) {
            int d=radius/3;
            g.fill(x-d-2,y-radius-1,x+d+2,y-radius+1,rim);
            g.fill(x-d,y-radius-1,x+d,y-radius+1,body);
            g.fill(x-d-2,y+radius-1,x+d+2,y+radius+1,rim);
            g.fill(x-d,y+radius-1,x+d,y+radius+1,body);
        }
        int size = Math.min(64,2*radius-(radius<14?1:3));
        if (size>=4) icon(g,n.icon(),x,y,size);
        if (!active && !chosen && !hovered && (dim || !known && !free)) {
            cut(g,x,y,radius-1,dim && !hit?0x4c0c1c25:dim && !free?0x2710212a:0x1410212a);
        }
        boolean closing=clock.closing(n.id());
        if (active || closing) {
            int circumference=4*(2*radius-Math.clamp(radius/3,2,6));
            int filled=closing?(int)Math.round(clock.edge()*circumference):clock.filled(circumference);
            rim(g,x,y,radius,filled,closing && clock.pulse()>0?MINT:active && view.paused()?AMBER:COPPER);
        } else if (!known && view.invested(n.id()).signum()>0) {
            int filled=portion(view,n.id(),2*radius-4);
            if (filled>0) g.fill(x-radius+2,y+radius-1,x-radius+2+filled,y+radius+1,COPPER);
        }
        if (known && radius>=6 && (!closing || clock.edge()>=1)) {
            int px=x+radius-1,py=y-radius+1;
            g.fill(px-4,py-3,px+4,py+4,PAPER);
            check(g,px,py,MINT);
        } else if (active && view.paused()) {
            g.fill(x+radius-5,y-radius-2,x+radius+3,y-radius+6,PAPER);
            g.fill(x+radius-4,y-radius-1,x+radius-2,y-radius+5,AMBER);
            g.fill(x+radius,y-radius-1,x+radius+2,y-radius+5,AMBER);
        } else if (clock.order(n.id())>0) {
            String order=Integer.toString(clock.order(n.id()));
            // Keep the serial outside the device, clear of the outlet in
            // the middle of the rim. Small overviews use a copper notch.
            if (map.z>=.5) {
                int px=x+radius+2,py=y-Math.max(11,radius+1);
                float scale=(float)Math.clamp((map.z*(PITCH*.5-20)-radius-3)/font.width(order),.75,1.);
                var p=g.pose();
                p.pushMatrix();
                p.translate(px,py);
                p.scale(scale,scale);
                g.fill(-1,-1,font.width(order)+1,9,PAPER);
                g.text(font,order,0,0,COPPER,false);
                p.popMatrix();
            } else g.fill(x+radius,y-radius,x+radius+2,y-radius+3,COPPER);
        }
        boolean abbreviated = map.z < LABEL_Z;
        if (!abbreviated) {
            var caption=clock.caption(n,font);
            String title=caption.text();
            int tint=hovered?TEXT:chosen || active?COPPER:flash>.1?MINT:dim?0xff88a8b1:known?MINT:free?TEXT:SOFT;
            int span=(int)Math.floor(map.z*(PITCH-40))-5;
            float textScale=(float)Math.clamp(Math.min(span/(double)Math.max(1,caption.width()),map.z*1.60),.80,1);
            int capacity=(int)(span/textScale);
            if (caption.width()>capacity) {
                title=font.plainSubstrByWidth(title,capacity-font.width("…"))+"…";
                abbreviated=true;
            }
            int base=y+radius+(map.z<.56?2:map.z<.68?3:5);
            int half=((abbreviated?font.width(title):caption.width())+1)/2;
            var pose=g.pose();
            pose.pushMatrix();
            pose.translate(x,base);
            pose.scale(textScale,textScale);
            g.fill(-half-1,-1,half+1,9,PAPER);
            g.text(font,title,-half,0,tint,false);
            pose.popMatrix();
        }
        if (hovered && abbreviated)
            g.setTooltipForNextFrame(n.tech().title(),mx,my);
    }

    /// Clockwise progress follows the clipped corners rather than drawing
    /// another rectangular meter through the model. Only the active rim moves.
    private static void rim(GuiGraphicsExtractor g,int x,int y,int r,int fill,int color) {
        int corner=Math.clamp(r/3,2,6), half=r-corner;
        int consumed=0;
        for(int side=0;side<=4 && consumed<fill;side++) {
            int length=Math.min(fill-consumed,side==0 || side==4?half:2*half);
            switch(side) {
                case 0 -> g.fill(x,y-r,x+length,y-r+1,color);
                case 1 -> g.fill(x+r-1,y-half,x+r,y-half+length,color);
                case 2 -> g.fill(x+half-length,y+r-1,x+half,y+r,color);
                case 3 -> g.fill(x-r,y+half-length,x-r+1,y+half,color);
                case 4 -> g.fill(x-half,y-r,x-half+length,y-r+1,color);
                default -> throw new IllegalStateException();
            }
            consumed+=length;
            for(int j=0;j<corner && consumed<fill;j++,consumed++) {
                int u=half+j,v=-r+1+j;
                int sx=switch(side) { case 0->u; case 1->-v-1; case 2->-u-1; default->v; };
                int sy=switch(side) { case 0->v; case 1->u; case 2->-v-1; default->-u-1; };
                g.fill(x+sx,y+sy,x+sx+1,y+sy+1,color);
            }
        }
    }

    static void icon(GuiGraphicsExtractor g, ItemStack item, int x, int y, int size) {
        if (item.isEmpty() || size<=0) return;
        var p = g.pose();
        p.pushMatrix();
        p.translate(x-size/2f,y-size/2f);
        p.scale(size/16f,size/16f);
        g.item(item,0,0);
        p.popMatrix();
    }

    static void cut(GuiGraphicsExtractor g, int x, int y, int radius, int color) {
        if (radius<=0) return;
        int bevel = Math.clamp(radius/3,2,6);
        g.fill(x-radius,y-radius+bevel,x+radius,y+radius-bevel,color);
        for (int d = 0; d < bevel; d++) {
            int m = radius-bevel+d;
            g.fill(x-m,y-radius+d,x+m,y-radius+d+1,color);
            g.fill(x-m,y+radius-d-1,x+m,y+radius-d,color);
        }
    }

    static void brackets(GuiGraphicsExtractor g,int x,int y,int d,int color) {
        for (int i=-1; i<=1; i+=2) for (int j=-1; j<=1; j+=2) {
            int u=x+i*d, v=y+j*d;
            g.fill(Math.min(u,u-4*i),v,Math.max(u,u-4*i)+1,v+1,color);
            g.fill(u,Math.min(v,v-4*j),u+1,Math.max(v,v-4*j)+1,color);
        }
    }

    static void check(GuiGraphicsExtractor g,int x,int y,int color) {
        g.fill(x-3,y,x-2,y+1,color);
        g.fill(x-2,y+1,x,y+2,color);
        for (int i=0; i<4; i++) g.fill(x+i,y+1-i,x+i+1,y+2-i,color);
    }
}
