package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.*;
import static io.github.tki_sor.veilmatics.client.jei.ThermalPlate.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.ThermalBench.*;

import io.github.tki_sor.veilmatics.client.LadleStroke;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.client.process.Transmission;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.Thermopile;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/// A slow exploded view of one atomic transfer, not a promise of continuous
/// cauldron production. One lever, two independent recipients and a cold
/// branch. Only the committed shares can be handed to a generator bench.
final class LadlePlate extends ProcessPlate {
    private static final int LEFT = 0, RIGHT = 1, TAP = 2;
    private static final int A = 136, B = 178;
    private int moving;

    LadlePlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("thermal.line"),text("thermal.mixed")),new Track(9,110,96));
        preview().cycleTicks(80,now());
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        retained(builder, recipe.kept().get(0), 6,24,text("thermal.vessel"));
        ProcessLayout.liquid(builder, recipe.liquids().getFirst(), bucket, "pot", 27,26,10,12)
                .addRichTooltipCallback(ProcessLayout.hint(text("thermal.vessel")));
        retained(builder, recipe.kept().get(1), 45,24,text("thermal.pour"));
        retained(builder, recipe.kept().get(2), 70,24,text("thermal.hot_only"));
        ProcessLayout.liquid(builder, recipe.liquids().getLast(), bucket, "pour", 95,26,10,12)
                .addRichTooltipCallback(ProcessLayout.hint(text("thermal.share")));
    }

    private Pour line() {
        return new Pour(preview().setting(LEFT,625), preview().setting(RIGHT,250),
                upgraded(), preview().setting(TAP,1) == 1);
    }

    void seed(int left, int right) {
        preview().settingAt(LEFT, Math.clamp(left,0,POT));
        preview().settingAt(RIGHT, Math.clamp(right,0,POT));
        preview().settingAt(TAP, 1);
        selectUpgrade(false);
    }

    private void reset() {
        long time = now();
        var p = preview();
        boolean play = !p.paused();
        p.cycleTicks(80,time);
        p.seek(0,time);
        if (play) p.togglePause(time);
        if (!line().open()) p.load(0,time);
    }

    @Override void selectUpgrade(boolean mixed) {
        super.selectUpgrade(mixed);
        reset();
    }

    @Override int keyAt(double x, double y) {
        if (inside(x,y,3,43,41,55)) return TAP;
        if (inside(x,y,116,103,40,17)) return LEFT;
        return inside(x,y,158,103,40,17) ? RIGHT : -1;
    }

    @Override void pressKey(int key) {
        var p = line();
        if (key == TAP) {
            preview().settingAt(TAP,p.filled()?0:1);
            reset();
        } else {
            int amount = key == LEFT ? p.left()+p.leftShare() : p.right()+p.rightShare();
            MachineBook.open(Machine.THERMAL.recipeId("junction"), page -> {
                if (page instanceof ThermalPlate rig) rig.seed(COLD, amount, 0, Thermopile.RATED_W);
            });
        }
    }

    @Override boolean regulator(double x, double y) {
        return inside(x,y,116,21,82,57);
    }

    @Override void beginAdjust(double x, double y) {
        moving = x < 157 ? LEFT : RIGHT;
        adjust(x,y);
    }

    @Override void adjust(double x, double y) {
        int mb = Math.clamp((int)Math.round((70-y)/4),0,8) * POT / 8;
        if (preview().setting(moving, moving==LEFT?625:250) == mb) return;
        preview().settingAt(moving, mb);
        reset();
    }

    @Override Component inspectionLabel(double phase) {
        return Component.literal(Math.round(phase * 100) + "%");
    }

    @Override Component stage(double phase) {
        return text(phase < .27 ? "thermal.lift" : phase < .61 ? "thermal.tip" : "thermal.feed");
    }

    @Override void describeMode(ITooltipBuilder tip, boolean mixed, Ratings ratings) {
        tip.add(text(mixed ? "thermal.hot_only" : "thermal.share"));
    }

    private static String cause(Pour p) {
        if (!p.filled()) return "thermal.no_pot";
        if (p.waterBranch()) return "thermal.has_water";
        return "thermal.no_room";
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        var p = line();
        if (keyAt(x,y) == TAP) tip.add(text("thermal.tap"));
        else if (keyAt(x,y) >= 0) {
            int amount = keyAt(x,y)==LEFT ? p.left()+p.leftShare() : p.right()+p.rightShare();
            tip.add(text("thermal.handoff", EngineeringUnits.volume(amount)));
        } else if (regulator(x,y)) {
            boolean first = x < 157;
            int initial = first ? p.left() : p.right();
            int share = first ? p.leftShare() : p.rightShare();
            tip.add(text("thermal.recipient", EngineeringUnits.volume(initial), EngineeringUnits.volume(share),
                         EngineeringUnits.volume(initial+share)));
            tip.add(text("thermal.handles"));
        } else {
            tip.add(text("thermal.room", EngineeringUnits.volume(p.room())));
            if (p.open()) tip.add(text("thermal.slow"));
            else tip.add(text("thermal.unblock"));
        }
    }

    static void bed(GuiGraphicsExtractor g) {
        for (int x : new int[] {6,45,70}) rim(g,x,24,16,16);
        rim(g,27,26,10,12);
        rim(g,95,26,10,12);
        glassFrame(g,A-7,38,32);
        glassFrame(g,B-7,38,32);
        g.fill(5,78,91,81,STEEL);
        g.fill(6,81,90,82,OIL);
        g.fill(50,67,82,79,OIL);
        for (int i=0;i<4;i++) {
            int u=51+i*3;
            g.fill(u,75-i*4,u+4,78-i*4,BRASS);
            g.fill(130-u,75-i*4,134-u,78-i*4,BRASS);
        }
        g.fill(65,44,69,78,STEEL);
        g.fill(64,66,70,72,BRASS);
        g.fill(46,53,88,57,EDGE);
        g.fill(46,53,88,54,BRASS);
        g.fill(88,51,92,78,BRASS);
        g.fill(88,51,92,53,GOLD);
        g.fill(112,21,113,119,STEEL);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var p = line();
        float t = p.open()?frame.phase():0;
        // The same trunnion curve drives the cup on the actual casting.
        var stroke = LadleStroke.at(Math.clamp(t*1.3f,0,1));
        int metal = overKey(TAP) ? PAPER : SILVER;
        g.fill(10,48,39,75,OIL);
        g.fill(9,49,40,53,metal);
        g.fill(11,53,38,73,STEEL);
        g.fill(14,51,35,71,OIL);
        g.fill(11,73,16,78,STEEL);
        g.fill(33,73,38,78,STEEL);
        float filled = p.filled() ? 1-Math.clamp(t*7,0,1) : 0;
        if (filled > 0) {
            int top = 71-(int)Math.ceil(19*filled);
            g.fill(14,top,35,71,RUST);
            g.fill(14,top,34,top+1,GOLD);
        }
        g.fill(13,55,14,71,metal);
        pad(g,4,85,40,text(p.filled() ? "thermal.full" : "thermal.empty"),overKey(TAP),p.filled()?GOLD:SILVER);
        // Keep a visible channel between the pot and the cup.
        g.fill(37,49,54,53,OIL);
        g.fill(38,49,53,50,BRASS);
        if (t>0 && t<.14f) g.fill(38,50,53,52,GOLD);
        tip(g,stroke);
        if (p.waterBranch()) {
            g.fill(108,58,113,82,OIL);
            g.fill(109,60,112,81,WATER);
            g.fill(106,56,115,60,STEEL);
            g.fill(107,56,114,58,WATER);
        }
        if (p.open()) ProcessArt.text(g, text("thermal.pot"), 77, 90, 60, GOLD);
        else ProcessArt.text(g, text(cause(p)),77,90,60,RED);

        float travel = Math.clamp((t-.34f)/.58f,0,1);
        var charge = Transmission.Charge.through(travel,B-94,32);
        charge.across(g,94,82,A-94,0,true);
        if (p.rightShare()>0) charge.across(g,A,82,B-A,A-94,true);
        else Transmission.Charge.EMPTY.across(g,A,82,B-A,0,true);
        Transmission.collar(g,98,82);
        if (p.waterBranch()) {
            Transmission.joint(g,110,82);
            g.fill(108,80,113,85,WATER);
        }
        int left = p.leftShare(), right = p.rightShare();
        float moved = Math.clamp((t-.61f)/.31f,0,1) * POT;
        int a = Math.clamp((int)moved - (p.leftFirst()?0:right), 0,left);
        int b = Math.clamp((int)moved - (p.leftFirst()?left:0), 0,right);
        receiver(g,A,p.left(),a,left,overKey(LEFT));
        receiver(g,B,p.right(),b,right,overKey(RIGHT));
        rail(g,9,110,96,t,p.open()?GOLD:RED);
    }

    private static void receiver(GuiGraphicsExtractor g,int x,int before,int delivered,int share,boolean hover) {
        int mb = before + delivered;
        vessel(g,x-7,38,32,mb,POT,before,true);
        ProcessArt.text(g,Component.literal(EngineeringUnits.volume(mb)),x,23,39,PAPER);
        g.fill(x-3,75,x+4,83,OIL);
        g.fill(x-2,75,x+3,82,delivered>0 && delivered<share ? GOLD : STEEL);
        Transmission.joint(g,x,82);
        ProcessArt.text(g,Component.literal("+"+EngineeringUnits.volume(share)),x,91,39,share>0?GOLD:SILVER);
        pad(g,x-19,104,38,text("thermal.test"),hover,MINT);
    }

    private static void tip(GuiGraphicsExtractor g,LadleStroke stroke) {
        float turn = -stroke.angle();
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(67,56);
        pose.rotate(turn);
        g.fill(-15,-5,14,5,OIL);
        g.fill(-13,4,12,8,OIL);
        g.fill(-14,-4,13,5,EDGE);
        g.fill(-12,5,11,7,BRASS);
        g.fill(-11,-5,11,4,OIL);
        g.fill(-15,-6,-11,-3,BRASS);
        g.fill(11,-6,19,-3,BRASS);
        g.fill(11,-6,19,-5,GOLD);
        // Horizontal free surface in the inclined bowl (2D slice through
        // the same near/far endpoints as the three-dimensional ladle).
        if (stroke.nearY()>-1) {
            float extent = (stroke.farZ()+2.15f)/4.3f;
            for (int i=0;i<22;i++) {
                float f=(i+.5f)/22;
                if (f>extent) break;
                float y = stroke.nearY() + (stroke.farY()-stroke.nearY()) * f/extent;
                int top = 4-(int)Math.ceil((1+y)*6);
                if (top >= 4) continue;
                g.fill(10-i,top,11-i,4,RUST);
                g.fill(10-i,top,11-i,top+1,GOLD);
            }
        }
        pose.popMatrix();
        g.fill(64,58,70,64,STEEL);
        g.fill(65,59,69,62,BRASS);
        g.fill(66,59,68,61,PAPER);
        g.fill(81,73,100,77,EDGE);
        g.fill(84,77,98,80,BRASS);
        g.fill(87,80,95,86,STEEL);
        if (stroke.stream()>0) {
            int x = 67+Math.round((float)(18*Math.cos(turn)+5*Math.sin(turn)));
            int y = 56+Math.round((float)(18*Math.sin(turn)-5*Math.cos(turn)));
            int w = Math.ceilDiv((int)(stroke.stream()*4),2);
            if (w>0) g.fill(x-w,y,x+w,75,RUST);
            g.fill(x,y,x+1,75,GOLD);
            g.fill(84,74,98,75,GOLD);
        }
    }
}
