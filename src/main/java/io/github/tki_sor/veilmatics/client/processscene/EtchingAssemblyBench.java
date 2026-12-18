package io.github.tki_sor.veilmatics.client.processscene;

import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Mode;
import io.github.tki_sor.veilmatics.client.EtchingHallExhibit;
import io.github.tki_sor.veilmatics.server.EtchBuildExamples.Style;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/// Three-dimensional inspection reached from the usual JEI workbench button.
final class EtchingAssemblyBench extends BenchScreen {
    private static final String PREFIX="workbench.veilmatics.assembly.";
    private final EtchingHallExhibit[] exemplars;
    private final boolean laminate;
    private Mode mode=Mode.FORMED;
    private boolean water=true;
    private int specimen, layer;

    static boolean supports(String path) {
        return switch(path){
            case "electrolysis/hall_grains","electrolysis/hall_ingot","electrolysis/hall_laminated_boards"->true;
            default->false;
        };
    }

    EtchingAssemblyBench(Screen parent,String path) {
        super(parent,label("wet_etch"),-39,29,GREEN);
        laminate=path.endsWith("/hall_laminated_boards");
        exemplars=laminate ? new EtchingHallExhibit[]{new EtchingHallExhibit("etching_platen"),new EtchingHallExhibit("wet_side_press"),new EtchingHallExhibit("wet_staggered_press"),new EtchingHallExhibit("etching_diverter"),new EtchingHallExhibit("wet_circuit_selector")}
                :new EtchingHallExhibit[]{new EtchingHallExhibit(Style.LINE),new EtchingHallExhibit(Style.STACK),new EtchingHallExhibit(Style.BRIDGE)};
        layer=hall().highestLayer();
    }

    private static Component label(String key,Object... args){return Component.translatable(PREFIX+key,args);}
    private EtchingHallExhibit hall(){return exemplars[specimen];}
    private void select(int i){specimen=i;layer=hall().highestLayer();}
    private void section(int d){mode=Mode.SECTION;layer=Math.clamp(layer+d,hall().lowestLayer(),hall().highestLayer());}
    private static Component mode(Mode m){return label(m.name().toLowerCase(java.util.Locale.ROOT));}

    @Override void controls(){
        int left=split+1, w=dock-3, row=toolY(), step=Math.clamp((room()-52)/9,12,18);
        for(var m:Mode.values()){
            key(left,row+m.ordinal()*step,w,step-2,()->mode(m),()->mode=m,()->mode==m);
        }
        int y=row+4*step+3, half=w/2;
        key(left,y,half-1,step-2,()->label("down"),()->section(-1),()->false);
        key(left+half,y,w-half,step-2,()->label("up"),()->section(1),()->false);
        y+=step;
        String[] designs=laminate?new String[]{"press","side","staggered","fork","selector"}:new String[]{"line","stack","bridge"};
        for(int i=0;i<exemplars.length;i++){
            int n=i;var desc=label(designs[i]);
            boolean alongside=laminate&&n>0;
            int offset=alongside&&n%2==0?half:0;
            key(left+offset,y,alongside?(n%2==1?half-1:w-half):w,step-2,()->desc,()->select(n),()->specimen==n);
            if(!alongside||n%2==0)y+=step;
        }
        key(left,y,w,step-2,()->label(water?"hide_water":"show_water"),()->water=!water,()->water);
    }

    @Override double seconds(){return Electrical.workshopTicks(false)/(double)Electrical.TICKS_PER_SECOND;}
    @Override float fit(){return hall().fit(frame.width(),frame.height(),mode);}
    @Override BenchRenderer.Subject model(){
        var selected=hall();
        var view=mode;
        int cut=layer;
        boolean demonstrate=water;
        float tick=(float)((completedBatches%6+phase)*110);
        return c->{selected.stand().submit(c);selected.draw(c,tick,view,cut,demonstrate);};
    }
    @Override void details(GuiGraphicsExtractor g,BenchProjection lens){
        var current=hall();var form=current.structure();var footprint=form.bounds();
        chip(g,frame.left()+7,frame.top()+7,label("example"),RIM);
        if(!form.formed())chip(g,frame.left()+7,frame.top()+25,form.message(),RED);
        if(mode==Mode.SECTION)chip(g,frame.left()+7,frame.bottom()-22,label("layer",layer-current.lowestLayer()+1,footprint.y()),COPPER);
        var bottom=frame.bottom()-19;
        if(mode!=Mode.SECTION)chip(g,frame.left()+7,bottom,label("measure",footprint.x(),footprint.y(),footprint.z(),
                current.vesselCount(),current.guideSpans()),accent);
        if(form.formed()&&!laminate&&mode!=Mode.RAW){
            var budget=current.route();
            chip(g,frame.left()+7,bottom-18,
                    budget.stations()>0?label("route_budget",budget.stations(),budget.energy()):label("route_missing"),COPPER);
        }
        if(water&&mode!=Mode.RAW&&mode!=Mode.EXPLODED&&form.formed())
            pair(g,foot-44,label("sample_water"),EngineeringUnits.volume(current.displayedWater()),WATER);
    }
}
