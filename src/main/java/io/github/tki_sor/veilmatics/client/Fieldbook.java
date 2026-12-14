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
    private static String count(Progress p,int i) {
        return i==END ? "✓" : p.amounts().get(i)+" / "+FrontierOrders.GOALS.get(i);
    }
    private static BlockPos site(Progress p,int i) {
        return switch (i) {
            case 1 -> p.iron();
            case 2 -> p.copper();
            case 7 -> p.crystal();
            default -> p.camp();
        };
    }

    @SubscribeEvent
    public static void hud(RenderHudEvent.Post event) {
        var mc=Minecraft.getInstance();
        var p=snapshot;
        if (p==null || !active(mc) || mc.gui.hud.isHidden() || mc.gui.screen()!=null) return;
        var g=event.getGuiGraphics();
        var f=mc.font;
        int i=p.current(), w=cardWidth(g.guiWidth()),x=g.guiWidth()-w-5,y=30;
        g.nextStratum();
        boolean compact=g.guiWidth()<490;
        int bottom=y+(compact ? 38 : 51);
        g.fill(x,y,x+w,bottom,0xe10e2030);
        g.fill(x,y,x+2,bottom,GOLD);
        String key="["+f.plainSubstrByWidth(KEY.getTranslatedKeyMessage().getString(),32)+"] "+msg("book").getString();
        g.text(f,f.plainSubstrByWidth((Math.min(i+1,END))+"/"+END+"  "+name(i),w-f.width(key)-15),x+6,y+5,MINT,false);
        g.text(f,key,x+w-6-f.width(key),y+5,PALE,false);
        String amount=count(p,i);
        boolean mine=i==1 || i==2 || i==7;
        String hint=compact && mine ? site(p,i).toShortString() : msg(i+".1").getString();
        g.text(f,f.plainSubstrByWidth(hint,w-16-f.width(amount)),x+6,y+19,WHITE,false);
        g.text(f,amount,x+w-6-f.width(amount),y+19,GOLD,false);
        if (!compact) g.text(f,msg("site").getString()+"  "+site(p,i).toShortString(),x+6,y+32,PALE,false);
        for (int j=0;j<END;j++) {
            g.fill(x+6+j*(w-11)/END,bottom-7,x+4+(j+1)*(w-11)/END,bottom-4,
                    p.amounts().get(j)>=FrontierOrders.GOALS.get(j) ? MINT : j==i ? GOLD : 0xff395468);
        }
    }

    private static final class Journal extends Screen {
        private final Progress p;
        private int page;
        private int x,y,w,h;

        Journal(Progress p) {
            super(Component.translatable("key.veilmatics.fieldbook"));
            this.p=p;
            page=p.current();
        }

        @Override protected void init() {
            w=Math.min(width-12,420);
            h=Math.min(height-8,248);
            x=(width-w)/2;
            y=(height-h)/2;
            int bottom=y+h-26;
            addRenderableWidget(Button.builder(Component.literal("<"),b->page=(page+END)%(END+1)).bounds(x+8,bottom,34,19).build());
            addRenderableWidget(Button.builder(Component.literal(">"),b->page=(page+1)%(END+1)).bounds(x+45,bottom,34,19).build());
            addRenderableWidget(Button.builder(msg("now"),b->page=p.current()).bounds(x+83,bottom,84,19).build());
            addRenderableWidget(Button.builder(msg("close"),b->onClose()).bounds(x+w-80,bottom,72,19).build());
        }

        private String direction(String dir,int blocks) {
            return Component.translatable("hud.veilmatics."+dir).getString()+" "+Math.abs(blocks);
        }

        @Override public void extractRenderState(GuiGraphicsExtractor g) {
            g.fill(x,y,x+w,y+h,0xfc102232);
            g.fill(x,y,x+w,y+2,MINT);
            g.text(font,title,x+11,y+10,GOLD,false);
            String progress=count(p,page);
            g.text(font,progress,x+w-11-font.width(progress),y+10,MINT,false);
            int line=y+26;
            for (int j=0;j<END;j++) {
                int a=x+10+j*(w-20)/END,b=x+8+(j+1)*(w-20)/END;
                g.fill(a,line,b,line+3,p.amounts().get(j)>=FrontierOrders.GOALS.get(j)?MINT:0xff395468);
                if (j==page) g.fill(a,line-1,b,line+4,GOLD);
            }
            g.text(font,(page==END?"":(page+1)+" / "+END+"    ")+name(page),x+11,y+38,WHITE,false);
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
