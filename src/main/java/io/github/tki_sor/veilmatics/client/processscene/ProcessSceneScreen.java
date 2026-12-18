package io.github.tki_sor.veilmatics.client.processscene;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.CrystalBank;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;

public final class ProcessSceneScreen extends BenchScreen {
    private static final String CELL = "electrolysis/etching", STEAM = "steam_power/boil_bucket";
    private static final String[] BATH_STEPS={"feed","etch","split","ship"};
    private static final String[] BOILER_STEPS={"fire","boil","turn","send"};
    private final boolean steam;
    private boolean upgraded;
    private int loadPercent;
    private int layer=1;

    public static boolean supports(Identifier recipe) {
        if (recipe == null || !Veilmatics.MOD_ID.equals(recipe.getNamespace())) return false;
        if(PaperFloorScreen.supports(recipe.getPath())||ClayFloorScreen.supports(recipe.getPath())||EtchingAssemblyBench.supports(recipe.getPath()))return true;
        return switch (recipe.getPath()) {
            case CELL, STEAM, KelpSceneScreen.OCEAN, KelpSceneScreen.INLAND, RailJunctionScreen.ID -> true;
            default -> false;
        };
    }

    public static void open(Screen parent,Identifier recipe) { open(parent,recipe,false); }
    public static void open(Screen parent,Identifier recipe,boolean upgraded) { open(parent,recipe,upgraded,100); }
    public static void open(Screen parent,Identifier recipe,boolean upgraded,int loadPercent) {
        open(parent,recipe,upgraded,loadPercent,0);
    }
    public static void open(Screen parent,Identifier recipe,boolean upgraded,int loadPercent,int supplies) {
        open(parent,recipe,upgraded,loadPercent,supplies,-1);
    }
    public static void open(Screen parent,Identifier recipe,boolean upgraded,int loadPercent,int supplies,int focusStep) {
        if (!supports(recipe)) return;
        if(RailJunctionScreen.ID.equals(recipe.getPath())){
            Minecraft.getInstance().gui.setScreen(new RailJunctionScreen(parent));
            return;
        }
        if(recipe.getPath().startsWith("forestry/kelp_")){
            Minecraft.getInstance().gui.setScreen(new KelpSceneScreen(parent,KelpSceneScreen.INLAND.equals(recipe.getPath())));
            return;
        }
        if(PaperFloorScreen.supports(recipe.getPath())){Minecraft.getInstance().gui.setScreen(new PaperFloorScreen(parent,recipe.getPath()));return;}
        if(ClayFloorScreen.supports(recipe.getPath())){
            Minecraft.getInstance().gui.setScreen(new ClayFloorScreen(parent,recipe.getPath()));
            return;
        }
        if(EtchingAssemblyBench.supports(recipe.getPath())){
            Minecraft.getInstance().gui.setScreen(new EtchingAssemblyBench(parent,recipe.getPath()));
            return;
        }
        Minecraft.getInstance().gui.setScreen(new ProcessSceneScreen(parent,STEAM.equals(recipe.getPath()),upgraded,loadPercent,focusStep));
    }

    public static void openCircuit(Screen parent, int count, boolean boosted, boolean condense) {
        if (CrystalBank.Setup.fits(count,boosted))
            Minecraft.getInstance().gui.setScreen(new BankScreen(parent,count,boosted,condense));
    }

    public static boolean isCircuit(Screen screen) { return screen instanceof BankScreen; }

    public static boolean updateCircuit(Screen screen, int count, boolean boosted, boolean condense) {
        return screen instanceof BankScreen bank && bank.apply(count, boosted, condense);
    }

    private ProcessSceneScreen(Screen parent,boolean steam,boolean upgraded,int loadPercent,int focusStep) {
        super(parent,word(steam?"boiler":"cell"),steam?-23:27,steam?20:26,steam?COPPER:GREEN);
        this.steam=steam;
        this.upgraded=upgraded;
        this.loadPercent=steam?Math.clamp(loadPercent,0,100):loadPercent>0?100:0;
        if (this.loadPercent>0 && focusStep>=0 && focusStep<4) step(focusStep);
    }

    private int work() { return steam?Electrical.STEAM_BATCH_J:Electrical.ELECTROLYSIS_J; }
    private double power() {
        if (loadPercent==0) return 0;
        return steam ? Electrical.STEAM_W*loadPercent/100.0 : Electrical.watts(work(),Electrical.workshopTicks(upgraded));
    }
    @Override double seconds() { return power()==0?0:work()/power(); }
    @Override float fit() {
        float factor=layer==2?.82F:1;
        return Math.min(frame.width()/3.63F,frame.height()/2.96F)*factor;
    }
    @Override BenchRenderer.Subject model() {
        return new Cutaway(steam,upgraded,loadPercent,layer,phase);
    }

    @Override void controls() {
        head(5,46,"explode",() -> layer=2,() -> layer==2);
        head(54,41,"core",() -> layer=1,() -> layer==1);
        head(98,36,"case",() -> layer=0,() -> layer==0);
        head(137,38,"circuit",() -> openCircuit(this, !steam && upgraded ? 2 : 3, !steam && upgraded, steam && upgraded),() -> false);
        int height=rowHeight();
        for(int i=0;i<4;i++) {
            int at=i;
            key(split+1,toolY()+i*height,dock-3,height-2,
                    () -> word((steam?BOILER_STEPS:BATH_STEPS)[at]),() -> step(at),() -> loadPercent>0 && step()==at);
        }
        keyRow(foot-68,steam?new String[]{"vent","loop"}:new String[]{"normal","fast"},
                i -> upgraded=i==1,() -> upgraded?1:0);
        if (steam) {
            for(int i=0;i<=4;i++) {
                int level=i*25, left=split+i*dock/5,right=split+(i+1)*dock/5;
                key(left,foot-49,right-left-1,16,() -> net.minecraft.network.chat.Component.literal(""+level),
                        () -> load(level),() -> level==loadPercent);
            }
        } else {
            keyRow(foot-49,new String[]{"flow","blocked"},i -> load(i==0?100:0),() -> loadPercent==0?1:0);
        }
    }

    private int rowHeight() { return Math.clamp((room()-80)/4,17,32); }

    private void load(int value) {
        if (loadPercent==value) return;
        if (loadPercent==0 || value==0) { phase=0;playing=true; }
        loadPercent=value;
    }

    @Override void step(int at) {
        if (loadPercent>0) super.step(at);
    }

    @Override void tapped(BenchProjection lens,double px,double py,boolean alternate) {
        if (alternate) { layer=(layer+1)%3;return; }
        int at=-1;
        double closest=Double.POSITIVE_INFINITY;
        for (int i=0;i<4;i++) {
            var target=part(lens,i);
            double gap=Math.hypot(px-target.x(),py-target.y());
            if (gap<closest && gap<lens.scale()*.58) { at=i;closest=gap; }
        }
        if (at!=-1) step(at);
    }

    private BenchProjection.Point part(BenchProjection lens,int i) {
        return steam ? switch(i) {
            case 0 -> lens.project(-.64,-.36,.62);
            case 1 -> lens.project(-.64,.4,0);
            case 2 -> lens.project(.687,.056,.4);
            default -> lens.project(.687,.056,-.42);
        } : switch(i) {
            case 0 -> lens.project(-1.1,.11,.16);
            case 1 -> lens.project(0,.41,0);
            case 2 -> lens.project(.19,-.22,.27);
            default -> lens.project(1.06,-.04,.21);
        };
    }

    @Override void details(GuiGraphicsExtractor g,BenchProjection lens) {
        int first=toolY()+4*rowHeight();
        int top=first+Math.max(1,(foot-68-first-36)/2);
        pair(g,top,word("power"),EngineeringUnits.power(power()),accent);
        pair(g,top+12,word("energy"),EngineeringUnits.energy(loadPercent==0?0:work()),INK);
        int water=steam ? (upgraded?0:ProcessWater.STEAM_MB) : ProcessWater.ELECTROLYSIS_MB;
        pair(g,top+24,word(steam && upgraded?"return":"water"),
                EngineeringUnits.volume(loadPercent==0?0:water),WATER);
        if (loadPercent==0) {
            chip(g,frame.left()+7,frame.top()+8,word(steam?"idle":"jam"),RED);
        } else {
            int i=step();
            for (int j=0;j<4;j++) {
                int py=toolY()+rowHeight()*j+(rowHeight()-2)/2;
                int color=j<i?accent:j==i?INK:RIM;
                g.fill(split+5,py-1,split+8,py+2,color);
                if (j==i) {
                    int right=split+1+(int)((phase*4-i)*(dock-3));
                    g.fill(split+1,py+rowHeight()/2-2,right,py+rowHeight()/2-1,accent);
                }
            }
            if (!playing) {
                var target=part(lens,i);
                int tx=target.left(),ty=target.top();
                if (tx>frame.left()+10 && tx<frame.right()-10 && ty>frame.top()+10 && ty<frame.bottom()-10) {
                    for (int s : new int[]{-1,1}) {
                        g.fill(tx+7*s,ty-2,tx+7*s+1,ty+3,INK);
                        g.fill(tx-2,ty+7*s,tx+3,ty+7*s+1,INK);
                    }
                    g.fill(tx-1,ty-1,tx+2,ty+2,accent);
                }
            }
        }
        if (steam && upgraded) chip(g,frame.left()+7,frame.bottom()-21,word("primer",EngineeringUnits.volume(ProcessWater.STEAM_MB)),WATER);
    }
}
