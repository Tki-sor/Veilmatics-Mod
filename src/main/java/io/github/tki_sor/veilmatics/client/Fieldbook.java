package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.tki_sor.veilmatics.server.FrontierOrders;
import io.github.tki_sor.veilmatics.server.FrontierOrders.Progress;
import io.github.tki_sor.veilmatics.server.FrontierSession;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

@EventBusSubscriber(modid="veilmatics",value=Dist.CLIENT)
public final class Fieldbook {
    private static final KeyMapping KEY=new KeyMapping("key.veilmatics.fieldbook",KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYBOARD,InputConstants.KEY_K,ClientEntry.TOGGLE.getCategory());
    private static final int MINT=0xff71efce,GOLD=0xffffbd7e,WHITE=0xffecf5ff,PALE=0xffaccbd9;
    private static final int END=FrontierOrders.GOALS.size();
    private static final int INDUSTRY=END+2;
    private static final int COMPLETE=INDUSTRY+FrontierOrders.INDUSTRY_GOALS.size();
    private static final int LOWER_PLAN=COMPLETE+2;
    private static volatile Progress snapshot;
    private static boolean started;

    private Fieldbook() {}

    @SubscribeEvent
    public static void register(RegisterKeyMappingsEvent event) { event.register(KEY); }

    @SubscribeEvent
    public static void observe(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount%10!=0) return;
        var server=player.level().getServer();
        if (FrontierSession.active(server) && server.isSingleplayerOwner(player.nameAndId()))
            snapshot=FrontierOrders.progress(player);
    }

    @SubscribeEvent
    public static void stopped(net.neoforged.neoforge.event.server.ServerStoppedEvent event) {
        snapshot=null;
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        started=false;
        snapshot=null;
    }

    private static boolean active(Minecraft mc) {
        return mc.player!=null && mc.level!=null && mc.level.dimension()==Level.OVERWORLD
                && FrontierSession.active(mc.getSingleplayerServer());
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc=Minecraft.getInstance();
        if (!started && active(mc)) {
            started=true;
            WorkshopMode.startBuilding();
        }
        while (KEY.consumeClick()) {
            var p=snapshot;
            if (p!=null && active(mc) && mc.gui.screen()==null) {
                WorkshopMode.interrupt(mc);
                mc.gui.setScreen(new Journal(p));
            }
        }
    }

    private static int cardWidth(int width) {
        return Math.min(width<490 ? 130 : 176,width-140);
    }

    static int left(int width) {
        var mc=Minecraft.getInstance();
        return snapshot!=null && active(mc) && !mc.gui.hud.isHidden() && mc.gui.screen()==null
                ? width-cardWidth(width)-5 : width;
    }

    static boolean contains(double x,double y) {
        int width=Minecraft.getInstance().getWindow().getGuiScaledWidth();
        return y>=30 && y<(width<490 ? 68 : 81) && x>=left(width) && x<width-5;
    }

    private static Component msg(String key) { return Component.translatable("frontier.veilmatics."+key); }
    private static String name(int i) { return msg(i+".0").getString(); }
    private static int current(Progress p) {
        int page=p.current();
        return page==END ? INDUSTRY+p.industrialStep() : page;
    }
    private static int first(int page) { return page>=INDUSTRY ? INDUSTRY : 0; }
    private static int end(int page) { return page>=INDUSTRY ? COMPLETE : END; }
    private static int amount(Progress p,int i) {
        return i>=INDUSTRY ? p.industry().get(i-INDUSTRY) : p.amounts().get(i);
    }
    private static int goal(int i) {
        return i>=INDUSTRY ? FrontierOrders.INDUSTRY_GOALS.get(i-INDUSTRY) : FrontierOrders.GOALS.get(i);
    }
    private static String count(Progress p,int i) {
        return i>=end(i) ? "✓" : amount(p,i)+" / "+goal(i);
    }
    private static String number(int page) {
        int start=first(page);
        return Math.min(page+1-start,end(page)-start)+"/"+(end(page)-start);
    }
    private static boolean done(Progress p,int i) {
        return amount(p,i)>=goal(i);
    }
    private static int taskAt(int page,int x,int y,int width,double mouseX,double mouseY) {
        if (mouseX<x || mouseY<y-4 || mouseY>=y+8) return -1;
        int start=first(page), total=end(page)-start;
        for (int j=0;j<total;j++) {
            if (mouseX<x+(j+1)*width/total) return start+j;
        }
        return -1;
    }
    private static void bar(GuiGraphicsExtractor g,Progress p,int page,int x,int y,int width,boolean journal) {
        int start=first(page), total=end(page)-start;
        int hover=journal ? taskAt(page,x,y,width,g.mouseX(),g.mouseY()) : -1;
        for (int j=0;j<total;j++) {
            int a=x+j*width/total,b=x+(j+1)*width/total-2;
            int i=start+j;
            boolean selected=page==i;
            int color=done(p,i) ? MINT : 0xff395468;
            int extra=journal && (selected || i==hover) ? 1 : 0;
            g.fill(a,y-extra,b,y+3+extra,selected ? GOLD : i==hover ? WHITE : color);
        }
        if (hover>=0) g.setTooltipForNextFrame(Component.literal(
                number(hover)+"  "+name(hover)+"  "+count(p,hover)),g.mouseX(),g.mouseY());
    }
    private static String hint(Progress p,int i,boolean compact) {
        if (compact && (i==1 || i==2 || i==7)) return site(p,i).toShortString().replace(", ",",");
        if (i==COMPLETE-1 && !done(p,i)) return msg("trial."+amount(p,i)).getString();
        if (i==11) {
            for (int next=12;next<END;next++) {
                if (!done(p,next)) return msg("ahead."+(next+1)).getString();
            }
        }
        return msg(i+".1").getString();
    }
    private static BlockPos site(Progress p,int i) {
        if (i==1 || i==INDUSTRY) return p.iron();
        if (i==2 || i==INDUSTRY+1) return p.copper();
        if (i==7 || i==INDUSTRY+2) return p.crystal();
        return p.camp();
    }

    @SubscribeEvent
    public static void hud(RenderHudEvent.Post event) {
        var mc=Minecraft.getInstance();
        var p=snapshot;
        if (p==null || !active(mc) || mc.gui.hud.isHidden() || mc.gui.screen()!=null) return;
        var g=event.getGuiGraphics();
        var f=mc.font;
        int i=current(p), w=cardWidth(g.guiWidth()),x=g.guiWidth()-w-5,y=30;
        g.nextStratum();
        boolean compact=g.guiWidth()<490;
        int bottom=y+(compact ? 38 : 51);
        g.fill(x,y,x+w,bottom,0xe10e2030);
        g.fill(x,y,x+2,bottom,GOLD);
        String key="["+f.plainSubstrByWidth(KEY.getTranslatedKeyMessage().getString(),32)+"]";
        if (!compact) key+=" "+msg(i>=INDUSTRY ? "industry" : "book").getString();
        int room=w-f.width(key)-15;
        String title=name(i), numbered=number(i)+"  "+title;
        g.text(f,f.width(numbered)<=room ? numbered : f.plainSubstrByWidth(title,room),x+6,y+5,MINT,false);
        g.text(f,key,x+w-6-f.width(key),y+5,PALE,false);
        String amount=count(p,i);
        g.text(f,f.plainSubstrByWidth(hint(p,i,compact),w-16-f.width(amount)),x+6,y+19,WHITE,false);
        g.text(f,amount,x+w-6-f.width(amount),y+19,GOLD,false);
        if (!compact) g.text(f,msg("site").getString()+"  "+site(p,i).toShortString(),x+6,y+32,PALE,false);
        bar(g,p,i,x+6,bottom-7,w-11,false);
    }

    private static final class Journal extends Screen {
        private final Progress p;
        private int page;
        private int x,y,w,h;

        Journal(Progress p) {
            super(Component.translatable("key.veilmatics.fieldbook"));
            this.p=p;
            page=current(p);
        }

        private int chapterPage() {
            return page>=INDUSTRY ? INDUSTRY+p.industrialStep() : p.current();
        }

        private void turn(int step) {
            int start=first(page), last=end(page);
            if (start==0 && p.current()==END) last++;
            if (start==INDUSTRY) last=chapterPage()==COMPLETE ? LOWER_PLAN+1 : COMPLETE-1;
            page=start+Math.floorMod(page-start+step,last-start+1);
        }

        private Component otherChapter() {
            return msg(page>=INDUSTRY ? "workshop" : "industry");
        }

        @Override public boolean mouseClicked(MouseButtonEvent event,boolean doubleClick) {
            if (event.isLeftMouse()) {
                int target=taskAt(page,x+10,y+26,w-20,event.x(),event.y());
                if (target>=0) {
                    page=target;
                    return true;
                }
            }
            return super.mouseClicked(event,doubleClick);
        }

        @Override protected void init() {
            w=Math.min(width-12,420);
            h=Math.min(height-8,248);
            x=(width-w)/2;
            y=(height-h)/2;
            int bottom=y+h-26;
            addRenderableWidget(Button.builder(Component.literal("<"),b->turn(-1)).bounds(x+8,bottom,34,19).build());
            addRenderableWidget(Button.builder(Component.literal(">"),b->turn(1)).bounds(x+45,bottom,34,19).build());
            addRenderableWidget(Button.builder(msg("now"),b->page=chapterPage()).bounds(x+83,bottom,66,19).build());
            addRenderableWidget(Button.builder(otherChapter(),b->{
                page=page>=INDUSTRY ? p.current() : INDUSTRY+p.industrialStep();
                b.setMessage(otherChapter());
            }).bounds(x+153,bottom,Math.min(100,w-237),19).build());
            addRenderableWidget(Button.builder(msg("close"),b->onClose()).bounds(x+w-80,bottom,72,19).build());
        }

        private String direction(String dir,int blocks) {
            return Component.translatable("hud.veilmatics."+dir).getString()+" "+Math.abs(blocks);
        }

        private String pageLabel() {
            if (page==END) return p.current()==END ? msg("options").getString() : "";
            if (page==COMPLETE) return msg("layout.next").getString();
            if (page==END+1 || page>COMPLETE) return msg(page+".1").getString();
            if (page==COMPLETE-1 && !done(p,page)) return hint(p,page,false)+"  "+count(p,page);
            return count(p,page);
        }

        @Override public void extractRenderState(GuiGraphicsExtractor g) {
            g.fill(x,y,x+w,y+h,0xfc102232);
            g.fill(x,y,x+w,y+2,MINT);
            g.text(font,page>=INDUSTRY ? msg("industry") : title,x+11,y+10,GOLD,false);
            String progress=pageLabel();
            g.text(font,progress,x+w-11-font.width(progress),y+10,MINT,false);
            int line=y+26;
            bar(g,p,page,x+10,line,w-20,true);
            String heading=page==END && p.current()<END ? msg("loop_preview").getString() : name(page);
            if (page<end(page)) heading=number(page)+"    "+heading;
            g.text(font,heading,x+11,y+38,WHITE,false);
            line=y+53;
            for (int n=2;n<=3;n++) {
                var body=Component.translatable("frontier.veilmatics."+page+"."+n,
                        ClientEntry.TOGGLE.getTranslatedKeyMessage(),ClientEntry.MODE.getTranslatedKeyMessage(),
                        minecraft.options.keyUse.getTranslatedKeyMessage());
                for (var row:font.split(body,w-22)) {
                    g.text(font,row,x+11,line,n==2?WHITE:PALE,false);
                    line+=10;
                }
                line+=3;
            }
            if (page>=LOWER_PLAN) {
                FieldbookLayout.draw(g,page-LOWER_PLAN,x+w/2-143,y+h-126);
                super.extractRenderState(g);
                return;
            }
            line=y+h-90;
            int diagram=x+w-169;
            g.fill(x+7,line-5,x+w-7,line-4,0xff375665);
            g.fill(diagram-6,line,diagram-5,line+53,0xff375665);
            FieldbookDiagrams.draw(g,page,diagram,line);
            var target=site(p,page);
            var here=minecraft.player.blockPosition();
            int dx=target.getX()-here.getX(),dz=target.getZ()-here.getZ();
            String route=(dx==0?"":direction(dx>0?"east":"west",dx))
                    +(dz==0?"":"   "+direction(dz>0?"south":"north",dz));
            if (route.isEmpty()) route="✓";
            int available=diagram-18-x;
            g.text(font,font.plainSubstrByWidth(route,available),x+11,line+1,GOLD,false);
            String[] labels={"site","home","here"};
            BlockPos[] points={target,p.camp(),here};
            for (int i=0;i<3;i++) {
                var coords=points[i].toShortString();
                String label=msg(labels[i]).getString();
                if (font.width(label)+font.width(coords)+6>available) coords=coords.replace(", ",",");
                int color=i==0 ? MINT : PALE;
                g.text(font,label,x+11,line+16+i*13,color,false);
                g.text(font,coords,diagram-10-font.width(coords),line+16+i*13,color,false);
            }
            super.extractRenderState(g);
        }
    }
}
