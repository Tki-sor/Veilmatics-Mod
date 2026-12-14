package io.github.tki_sor.veilmatics.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.CreditsAndAttributionScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.WinScreen;
import net.minecraft.client.gui.screens.packs.PackSelectionScreen;
import net.minecraft.client.gui.screens.packs.TransferableSelectionList;
import net.minecraft.client.gui.screens.telemetry.TelemetryInfoScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;

@EventBusSubscriber(modid="veilmatics",value=Dist.CLIENT)
public final class PeripheralSkin {
    private PeripheralSkin() {}

    public static boolean themed(Screen screen) {
        // The end poem renders its own portal instead of the menu backdrop.
        return screen.getClass()==CreditsAndAttributionScreen.class
                || screen.getClass()==TelemetryInfoScreen.class || screen.getClass()==WinScreen.class;
    }

    @SubscribeEvent
    public static void decorate(ScreenEvent.Render.Background event) {
        var s=event.getScreen();
        if (s.getClass()!=PackSelectionScreen.class && s.getClass()!=CreditsAndAttributionScreen.class
                && s.getClass()!=TelemetryInfoScreen.class) return;
        var g=event.getGuiGraphics();
        boolean skin=FrontierSkin.controls();
        if (s instanceof PackSelectionScreen) {
            // Original 200px columns leave their icon hit areas outside a 320px GUI.
            int width=Math.min(200,(s.width-26)/2);
            int gap=Math.min(15,(s.width-2*width-12)/2);
            int index=0;
            for (var child:s.children()) if (child instanceof TransferableSelectionList list) {
                int x=index++==0 ? s.width/2-gap-width : s.width/2+gap;
                if (list.getX()!=x || list.getWidth()!=width)
                    list.updateSizeAndPosition(width,list.getHeight(),x,list.getY());
                if (skin) {
                    int color=index==1 ? 0xff5ea9ab : 0xffcf9e65;
                    g.fill(x-1,list.getY()-2,x+width+1,list.getY()-1,color);
                    g.fill(x-1,list.getY(),x,list.getBottom(),color);
                }
            }
        }
        if (!skin) return;
        int middle=s.width/2;
        int span=Minecraft.getInstance().font.width(s.getTitle())/2+10;
        if (s instanceof CreditsAndAttributionScreen) {
            int top=s.height,bottom=0;
            for (var child:s.children()) if (child instanceof Button button && button.getWidth()==210) {
                top=Math.min(top,button.getY());
                bottom=Math.max(bottom,button.getBottom());
            }
            if (bottom>top) {
                g.fill(middle-119,top-10,middle+119,bottom+10,0xc9071a24);
                g.fill(middle-119,top-11,middle+119,top-10,0xffbe8e58);
                g.fill(middle-119,bottom+10,middle+119,bottom+11,0xff49968f);
            }
        }
        int y=s instanceof PackSelectionScreen ? 8 : s instanceof TelemetryInfoScreen ? 8 : 16;
        int reach=Math.min(70,middle-span-10);
        if (reach>4) {
            g.fill(middle-span-reach,y,middle-span,y+1,0xffae8556);
            g.fill(middle+span,y,middle+span+reach,y+1,0xffae8556);
        }
    }
}
