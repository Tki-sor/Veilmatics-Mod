package io.github.tki_sor.veilmatics.client.processscene;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.tki_sor.veilmatics.client.WorkshopSurface;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

abstract class BenchScreen extends Screen implements WorkshopSurface {
    static final int NIGHT=0xFF0B141A, BASE=0xFF121D22, PANEL=0xFF172930, RAISED=0xFF233941,
            RIM=0xFF476069, INK=0xFFF5E5BE, STEEL=0xFF9BB6BC, GREEN=0xFF63D9C0,
            WATER=0xFF77D0EC, COPPER=0xFFF2A854, RED=0xFFF18460;
    final Screen parent;
    ScreenRectangle frame = ScreenRectangle.empty();
    int x, y, widthPx, heightPx, edge, foot, split, dock;
    int accent;
    float yaw, pitch, zoom = 1, zoomGoal = 1;
    double phase;
    long completedBatches;
    boolean playing = true;
    private long previous = 0;
    private enum Gesture {
        IDLE, SELECT, TURN, INSPECT, SCRUB;
        boolean accepts(MouseButtonEvent e) {
            return switch (this) {
                case SELECT, SCRUB -> e.isLeftMouse();
                case TURN -> e.isMiddleMouse();
                case INSPECT -> e.isRightMouse();
                case IDLE -> false;
            };
        }
    }
    private Gesture drag = Gesture.IDLE;
    private int entryX, entryY, headerLeft;
    private boolean moved, entry;
    private double startX, startY;
    private double travel;
    private float homeYaw,homePitch;

    BenchScreen(Screen parent,Component title,float yaw,float pitch,int accent) {
        super(title);
        this.parent=parent;
        this.accent=accent;
        home(yaw,pitch);
    }

    final void home(float yaw,float pitch) {
        this.yaw=homeYaw=yaw;
        this.pitch=homePitch=pitch;
        zoom=zoomGoal=1;
    }

    static Component word(String key,Object... args) {
        return Component.translatable("workbench.veilmatics."+key,args);
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { Minecraft.getInstance().gui.setScreen(parent); }

    @Override public void added() {
        super.added();
        previous=0;
        moved=entry=false;
        drag=Gesture.IDLE;
    }

    @Override protected final void init() {
        drag=Gesture.IDLE;
        widthPx=Math.min(width-12,636);
        heightPx=Math.min(height-14,366);
        x=(width-widthPx)/2;
        y=(height-heightPx)/2;
        edge=x+widthPx;
        foot=y+heightPx;
        dock=Math.clamp(widthPx*29/100,92,148);
        split=edge-dock-7;
        frame = new ScreenRectangle(x+6,y+27,split-x-11,foot-y-59);
        key(x+5,y+5,29,16,() -> word("back"),this::onClose,() -> false);
        if(playback()){
            key(x+6,foot-24,34,17,() -> word(playing ? "pause" : "play"),this::toggle,() -> !playing);
            key(x+43,foot-24,34,17,() -> word("again"),this::again,() -> false);
        }
        key(edge-46,foot-24,40,17,() -> word("home"),() -> home(homeYaw,homePitch),() -> false);
        headerLeft=edge-5;
        controls();
    }

    boolean playback(){return true;}
    abstract void controls();
    abstract double seconds();
    abstract float fit();
    abstract BenchRenderer.Subject model();
    abstract void details(GuiGraphicsExtractor graphics,BenchProjection lens);
    void tapped(BenchProjection lens,double px,double py,boolean alternate) {}
    int steps() { return 4; }
    void step(int target) { seek((target+.5)/steps()); }

    private void toggle() {
        if (phase>=1) { phase=0; completedBatches++; }
        playing=!playing;
    }
    private void again() { phase=0; completedBatches=0; playing=true; }
    final void seek(double t) { phase=Math.clamp(t,0,1);playing=false; }
    final int step() { return Math.min(steps()-1,(int)(phase*steps())); }
    final int toolY() { return y+29; }
    final int room() { return foot-y-64; }
    final int railLeft() { return x+85; }
    final int railRight() { return edge-101; }
    final int railY() { return foot-16; }

    final void key(int left,int top,int w,int h,Supplier<Component> label,Runnable action,BooleanSupplier selected) {
        addRenderableWidget(new Tool(left,top,w,h,label,action,selected));
    }

    final void head(int dx,int w,String label,Runnable action,BooleanSupplier selected) {
        head(dx, w, () -> word(label), action, selected);
    }

    final void head(int dx,int w,Supplier<Component> label,Runnable action,BooleanSupplier selected) {
        headerLeft=Math.min(headerLeft,edge-dx-w);
        key(edge-dx-w,y+5,w,16,label,action,selected);
    }

    final void keyRow(int rowY,String[] names,java.util.function.IntConsumer action,
                      java.util.function.IntSupplier active) {
        for (int i=0;i<names.length;i++) {
            int slot=i, left=split+dock*i/names.length, right=split+dock*(i+1)/names.length;
            key(left,rowY,right-left-2,16,() -> word(names[slot]),() -> action.accept(slot),() -> active.getAsInt()==slot);
        }
    }

    @Override public void extractBackground(GuiGraphicsExtractor g) {
        g.fill(0,0,width,height,0xB2040A10);
    }

    @Override public final void extractRenderState(GuiGraphicsExtractor g) {
        long now=System.nanoTime();
        double dt=previous==0?0:Math.clamp((now-previous)*1e-9,0,.12);
        previous=now;
        double duration=seconds();
        if (playing && duration>0) {
            phase+=dt/duration;
            completedBatches+=(long)phase;
            phase%=1;
        }
        zoom+=(zoomGoal-zoom)*(float)(1-Math.exp(-dt*16));
        if (!entry) { entryX=g.mouseX();entryY=g.mouseY();entry=true; }
        moved|=entryX!=g.mouseX() || entryY!=g.mouseY();
        if (moved) draw(g);
        else g.extractWithoutMouse(() -> draw(g));
    }

    private void draw(GuiGraphicsExtractor g) {
        g.fill(x+2,y+4,edge+2,foot+4,0x80000000);
        g.fill(x,y,edge,foot,BASE);
        g.outline(x,y,widthPx,heightPx,RIM);
        g.fill(x+2,y+2,edge-2,y+24,PANEL);
        g.fill(x+1,y+2,x+3,y+24,accent);
        g.fill(x+5,foot-30,edge-5,foot-29,RIM);
        g.text(font,font.plainSubstrByWidth(title.getString(),Math.max(0,headerLeft-x-44)),x+41,y+9,INK,false);
        g.fill(frame.left(),frame.top(),frame.right(),frame.bottom(),NIGHT);
        var view=new BenchRenderer.View(frame,yaw,pitch,fit()*zoom,model());
        var lens=view.lens();
        reticle(g,lens);
        g.submitPictureInPictureRenderState(view);
        g.nextStratum();
        details(g,lens);
        if(playback())rail(g);
        super.extractRenderState(g);
    }

    private void reticle(GuiGraphicsExtractor g,BenchProjection lens) {
        int l=frame.left(),r=frame.right(),t=frame.top(),b=frame.bottom();
        for (int i=l+4;i<r;i+=14) for (int j=t+4;j<b;j+=14) {
            g.fill(i,j,i+1,j+1,0xFF192F38);
        }
        for (int a : new int[]{l,r-8}) for (int d : new int[]{t,b-1}) {
            g.fill(a,d,a+8,d+1,RIM);
            int end=a==l?l:r-1;
            g.fill(end,d==t?t:b-8,end+1,d==t?t+8:b,RIM);
        }
        int cx=r-20,cy=b-18;
        var center=lens.project(0,0,0);
        var north=lens.project(0,0,14/lens.scale());
        int dx=(int)Math.round(north.x()-center.x()), dy=(int)Math.round(north.y()-center.y());
        line(g,cx-dx,cy-dy,cx+dx,cy+dy,0xFF38545B);
        g.fill(cx-1,cy-1,cx+2,cy+2,STEEL);
        g.fill(cx+dx-1,cy+dy-1,cx+dx+2,cy+dy+2,accent);
    }

    private void rail(GuiGraphicsExtractor g) {
        int left=railLeft(),right=railRight(),cy=railY();
        int mark=left+(int)Math.round((right-left)*phase);
        g.fill(left,cy-1,right,cy+2,RAISED);
        g.fill(left,cy-1,mark,cy+2,accent);
        for (int i=0;i<=steps();i++) {
            int spot=left+(right-left)*i/steps();
            g.fill(spot,cy-3,spot+1,cy+4,spot<=mark?INK:RIM);
        }
        g.fill(mark-2,cy-4,mark+3,cy+5,INK);
        g.fill(mark,cy-3,mark+1,cy+4,COPPER);
        String duration = seconds()==0 ? "–" : EngineeringUnits.duration(seconds());
        g.text(font,duration,right+24-font.width(duration)/2,cy-4,INK,false);
        if (g.mouseX()>=left && g.mouseX()<=right && Math.abs(g.mouseY()-cy)<7 && seconds()>0) {
            var reading = EngineeringUnits.duration(seconds()*(g.mouseX()-left)/(right-left));
            g.setTooltipForNextFrame(font,Component.literal(reading),g.mouseX(),g.mouseY());
        }
    }

    static void line(GuiGraphicsExtractor g,int x0,int y0,int x1,int y1,int color) {
        int dx=Math.abs(x1-x0),sx=x0<x1?1:-1,dy=-Math.abs(y1-y0),sy=y0<y1?1:-1,error=dx+dy;
        while (true) {
            g.fill(x0,y0,x0+1,y0+1,color);
            if (x0==x1 && y0==y1) return;
            int twice=error*2;
            if (twice>=dy) { error+=dy;x0+=sx; }
            if (twice<=dx) { error+=dx;y0+=sy; }
        }
    }

    final void label(GuiGraphicsExtractor g,int px,int py,int width,Component name,int color) {
        g.text(font,font.plainSubstrByWidth(name.getString(),width),px,py,color,false);
    }

    final void pair(GuiGraphicsExtractor g,int py,Component name,String value,int color) {
        int length=font.width(value);
        label(g,split+3,py,Math.max(0,dock-length-10),name,STEEL);
        g.text(font,value,split+dock-4-length,py,color,false);
    }

    final void chip(GuiGraphicsExtractor g,int px,int py,Component label,int color) {
        int w=Math.min(font.width(label)+10,frame.width()-14);
        g.fill(px,py,px+w,py+14,0xE0162830);
        g.fill(px,py,px+2,py+14,color);
        label(g,px+5,py+3,w-8,label,color);
    }

    @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice) {
        // MouseButtonEvent knows the platform's actual button mapping. One
        // capture at a time: a second button must not end a middle-button orbit.
        if (drag != Gesture.IDLE) return true;
        if (playback() && e.isLeftMouse() && Math.abs(e.y()-railY())<=8 && e.x()>=railLeft()-3 && e.x()<=railRight()+3) {
            drag=Gesture.SCRUB;
            seek((e.x()-railLeft())/(railRight()-railLeft()));
            return true;
        }
        if (frame.containsPoint((int)e.x(),(int)e.y())) {
            drag=e.isLeftMouse() ? Gesture.SELECT : e.isMiddleMouse() ? Gesture.TURN
                    : e.isRightMouse() ? Gesture.INSPECT : Gesture.IDLE;
            if (drag != Gesture.IDLE) {
                startX=e.x();startY=e.y();travel=0;
                return true;
            }
        }
        return super.mouseClicked(e,twice);
    }

    @Override public boolean mouseDragged(MouseButtonEvent e,double dx,double dy) {
        if (drag == Gesture.IDLE) return super.mouseDragged(e,dx,dy);
        if (!drag.accepts(e)) return true;
        if (drag == Gesture.SCRUB) {
            seek((e.x()-railLeft())/(railRight()-railLeft()));
        } else {
            travel+=Math.abs(dx)+Math.abs(dy);
            yaw=(float)((yaw+dx*.78)%360);
            pitch=(float)Math.clamp(pitch+dy*.67,-80,86);
        }
        return true;
    }

    @Override public boolean mouseReleased(MouseButtonEvent e) {
        if (drag == Gesture.IDLE) return super.mouseReleased(e);
        if (!drag.accepts(e)) return true;
        var old=drag;
        drag=Gesture.IDLE;
        if (old == Gesture.SCRUB) {
            seek((e.x()-railLeft())/(railRight()-railLeft()));
        } else if (old != Gesture.TURN && travel<3 && Math.hypot(e.x()-startX,e.y()-startY)<3) {
            tapped(BenchProjection.at(frame,yaw,pitch,fit()*zoom),startX,startY,old == Gesture.INSPECT);
        }
        return true;
    }

    @Override public boolean mouseScrolled(double px,double py,double sx,double sy) {
        if (!frame.containsPoint((int)px,(int)py)) return super.mouseScrolled(px,py,sx,sy);
        zoomGoal=(float)Math.clamp(zoomGoal*Math.exp(.13*sy),.55,2.85);
        return true;
    }

    @Override public boolean keyPressed(KeyEvent key) {
        int k=key.key();
        if (!playback() && k!=InputConstants.KEY_HOME && k!=InputConstants.KEY_UP && k!=InputConstants.KEY_DOWN)
            return super.keyPressed(key);
        if (k>=InputConstants.KEY_1 && k<InputConstants.KEY_1+steps()) { step(k-InputConstants.KEY_1); return true; }
        switch (k) {
            case InputConstants.KEY_R -> again();
            case InputConstants.KEY_HOME -> home(homeYaw,homePitch);
            case InputConstants.KEY_SPACE -> { if (!key.repeat()) toggle(); }
            case InputConstants.KEY_LEFT -> step(Math.max(0,step()-1));
            case InputConstants.KEY_RIGHT -> step(Math.min(steps()-1,step()+1));
            case InputConstants.KEY_UP -> zoomGoal=Math.min(2.85F,zoomGoal*1.16F);
            case InputConstants.KEY_DOWN -> zoomGoal=Math.max(.55F,zoomGoal/1.16F);
            default -> { return super.keyPressed(key); }
        }
        return true;
    }

    private final class Tool extends Button.Plain {
        private final BooleanSupplier selected;
        private final Supplier<Component> label;

        Tool(int left,int top,int w,int h,Supplier<Component> label,Runnable action,BooleanSupplier selected) {
            super(left,top,w,h,label.get(),ignored -> action.run(),DEFAULT_NARRATION);
            this.selected=selected;
            this.label=label;
        }

        @Override protected void extractContents(GuiGraphicsExtractor g) {
            var name=label.get();
            if (!name.equals(getMessage())) setMessage(name);
            boolean on=selected.getAsBoolean(), over=isHovered()||isFocused();
            int l=getX(), t=getY(), w=getWidth(),h=getHeight();
            g.fill(l,t,l+w,t+h,over && active?0xFF345761:on?RAISED:PANEL);
            if (on) g.fill(l,t,l+2,t+h,accent);
            if (over && active) g.outline(l,t,w,h,RIM);
            String shown=font.plainSubstrByWidth(name.getString(),w-4);
            g.text(font,shown,l+(w-font.width(shown))/2,t+(h-8)/2,!active?RIM:on?accent:over?INK:STEEL,false);
            if (isHovered() && !shown.equals(name.getString())) g.setTooltipForNextFrame(font,name,g.mouseX(),g.mouseY());
        }
    }
}
