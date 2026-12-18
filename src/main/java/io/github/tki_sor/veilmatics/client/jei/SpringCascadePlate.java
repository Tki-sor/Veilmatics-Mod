package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;

import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.LunarSpring;
import java.util.List;
import mezz.jei.api.gui.builder.*;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.material.Fluids;

/// A sectional proof of the route and a real batch bill, not a claim about
/// per-minute output. Availability of captured moon energy sets the pace.
final class SpringCascadePlate extends ProcessPlate {
    private static final String ID="spring.";
    private static int amount(int n){return LunarSpring.BASE_MB+(n-1)*LunarSpring.EXTRA_MB;}
    static MachineRecipe card(int n){
        return MachineRecipes.card(MachineRecipe.Machine.LUNAR,n==1?"spring_single":"spring_cascade",
                ID+(n==1?"single":"cascade"),List.of(),
                List.of(stack(LEFT,LUNARIUM_ITEM.get(),1),stack(TOP,LUNAR_APERTURE_ITEM.get(),1),
                        stack(TOP,SPRING_LENS_ITEM.get(),1),stack(BOTTOM,SPRING_BOWL_ITEM.get(),n),
                        stack(FRONT,VESSEL_PORT_ITEM.get(),1)),
                List.of(),new ProcessStats(ProcessStats.Power.MOON,LunarSpring.DOSES,100,0),
                List.of(new MachineRecipe.Liquid(RecipeIngredientRole.OUTPUT,Fluids.WATER,amount(n))),
                text(ID+"dose",LunarSpring.DOSES),text(ID+"route",LunarSpring.MAX_BOWLS,LunarSpring.EXTRA_MB),text(ID+"blocked"));
    }
    private final int n;
    private final Component dose,water;
    SpringCascadePlate(MachineRecipe recipe){
        super(recipe,null,new Track(65,91,101));
        n=stages(recipe);
        dose=text(ID+"dose",LunarSpring.DOSES);
        water=text(ID+"result",amount(n));
    }
    private static int stages(MachineRecipe r){return r.id().getPath().endsWith("cascade")?LunarSpring.MAX_BOWLS:1;}
    private static int bowlX(int n,int i){return n==1?75:44+31*i;}
    private static int floor(int n,int i){return (n==1?59:54)+9*i;}

    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long bucket){
        String[] guide={"core","sky","gap","fall","blocked"};
        for(int i=0;i<guide.length;i++)
            ProcessIndicators.retained(b,r.kept().get(i),11+24*i,98,text(ID+guide[i]));
        ProcessLayout.liquid(b,r.liquids().getFirst(),bucket,"delivered_water",177,47,15,34)
                .addRichTooltipCallback(ProcessLayout.hint(text(ID+"result",amount(stages(r))),text(ID+"blocked")));
    }

    static void paint(GuiGraphicsExtractor g,MachineRecipe r){
        g.fill(0,0,204,122,INK);
        g.fill(4,20,200,91,0xff172a32);
        for(int x=11;x<199;x+=14)g.fill(x,44,x+1,88,0xff1b343d);
        var n=stages(r);
        int x0=bowlX(n,0);
        // A sectional moon aperture at left, one lens and a deliberate empty drop.
        g.fill(x0-12,33,x0+12,35,0xff6c7775);
        g.fill(x0-6,35,x0+6,37,0xff608998);
        g.fill(x0-9,37,x0+9,39,0xff956d4d);
        for(int i=0;i<n;i++){
            int x=bowlX(n,i),y=floor(n,i);
            g.fill(x-10,y+3,x-7,y+9,0xff344c57);g.fill(x+6,y+3,x+9,y+8,0xff344c57);
            g.fill(x-13,y-6,x-10,y+2,0xff857c6d);g.fill(x+10,y-6,x+13,y+2,0xff857c6d);
            g.fill(x-12,y+1,x+12,y+5,0xff506876);
            g.fill(x+10,y,x+17,y+2,0xff9b7657);
        }
        g.fill(174,44,195,83,0xff453f3e);
        g.fill(176,46,193,82,0xff20343d);
        g.fill(175,81,194,84,0xff827154);
        int x=bowlX(n,n-1),y=floor(n,n-1);
        g.fill(x+17,y,175,y+2,0xff506875);
    }

    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){
        float phase=f.phase();
        // Water is rendered downstream only after the illustrative lunar payment.
        float first=Math.clamp((phase-.16f)/.19f,0,1);
        if(first>0&&phase<.55f){
            int x=bowlX(n,0),lim=30+(int)(first*14);
            g.fill(x-1,lim,x+1,lim+2,0xff79b6bf);
        }
        for(int i=0;i<n;i++){
            float birth=.28f+.115f*i;
            float spread=Math.clamp((phase-birth)*6,0,1);
            int x=bowlX(n,i),y=floor(n,i);
            if(spread>0){
                int tip=x-9+(int)(18*spread);
                g.fill(x-9,y-2,tip,y+1,0xff397687);
                g.fill(x-9,y-2,tip,y-1,0xff799fa0);
                if(spread>.6f&&i+1<n&&phase<birth+.33f){
                    float a=Math.clamp((phase-birth-.10f)*6,0,1);
                    int dx=x+14+Math.round(a*16);
                    int dy=y+Math.round(a*a*9);
                    g.fill(dx,dy,dx+2,dy+2,0xff7db7c2);
                }
            }
        }
        if(phase>=.8f)g.fill(178,67,191,79,0xff397687);
        ProcessArt.text(g,dose,124,24,112,GOLD);
        ProcessArt.text(g,water,176,85,51,MINT);
        ProcessIndicators.rail(g,65,91,101,phase,MINT);
    }

    @Override Component inspectionLabel(double phase){
        return phase<.23?text(ID+"charge"):phase>.8?text(ID+"drain"):text(ID+"fall");
    }
    @Override Component stage(double phase){return inspectionLabel(phase);}
    @Override void describePosition(ITooltipBuilder t,double phase){
        t.add(text(ID+"dose",LunarSpring.DOSES));
        t.add(text(ID+"result",amount(n)));
    }
    @Override void describeProcess(ITooltipBuilder t,double x,double y){
        if(y<40){t.add(text(ID+"sky"));t.add(text(ID+"gap"));return;}
        if(x>=170){t.add(text(ID+"blocked"));t.add(text(ID+"result",amount(n)));return;}
        t.add(text(ID+"fall"));
        t.add(text(ID+"route",LunarSpring.MAX_BOWLS,LunarSpring.EXTRA_MB));
    }
}
