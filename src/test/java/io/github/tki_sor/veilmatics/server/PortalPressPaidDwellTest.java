package io.github.tki_sor.veilmatics.server;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;

public final class PortalPressPaidDwellTest {
    private record Span(double from,double to){}
    public static void main(String[] args){
        var checked=new ArrayList<Span>();
        PortalPressCycle.Guard actual=(a,b)->{checked.add(new Span(a,b));return true;};
        require(PortalPressCycle.clearPaidSlice(actual,.53,.64)&&checked.equals(List.of(new Span(.53,.64))),
            "A returning sweep must retain its physical branch.");
        checked.clear();
        require(PortalPressCycle.clearPaidSlice(actual,.35,.81)&&checked.equals(List.of(new Span(.35,.5),new Span(.5,.81))),
            "Neither endpoint alone covers the actual lower dead center.");
        require(!PortalPressCycle.clearPaidSlice((a,b)->a<.5,.35,.81),
            "An obstruction on the distinct upward path still stops the step.");

        for(int span:new int[]{2,3,4,6,16}){
            for(int step=0;step<=512;step++){
                double p=step/512d,y=PortalPressMotion.slideBottom(0,span,PortalPressMotion.displacement(span,p));
                double dy=PortalPressMotion.pinY(span+1,span,p)-y-PortalPressMotion.SHOE_PIN;
                require(Math.abs(Math.hypot(dy,PortalPressMotion.pinZ(span,p))-PortalPressMotion.rodLength(span))<1e-10,
                    "Linkage ends remain on the actual fixed rod at each pose.");
                if(step==256)require(Math.abs(y-PortalPressMotion.CONTACT_BOTTOM)<1e-10,"Both mold tips reach the same bed.");
            }
        }

        var paid=new int[1];var power=new boolean[]{true};
        var drive=new PortalPressCycle.Drive(){
            @Override public boolean connected(){return power[0];}
            @Override public boolean buy(long token,int need){if(!power[0])return false;paid[0]+=need;return true;}
        };
        var stroke=new PortalPressCycle();
        require(stroke.begin(1,3,List.of(new PortalPressCycle.Die(BlockPos.ZERO,PressDieWork.FLAT,4200),
            new PortalPressCycle.Die(BlockPos.ZERO.east(2),PressDieWork.CROWN,7400))),"Real mixed costs");
        int ticks=0;
        while(!stroke.reachedBottom()&&ticks<80)stroke.tick(++ticks,true,true,(a,b)->true,drive);
        require(stroke.reachedBottom()&&!stroke.safeTop()&&paid[0]==11600&&stroke.pose().progress(ticks)==.5,
            "Exactly the full lot is paid at real formation, not half the product price.");
        power[0]=false;
        for(int i=0;i<8;i++)stroke.tick(++ticks,true,true,(a,b)->true,drive);
        require(stroke.phase()==PortalPressCycle.Phase.STARVED&&stroke.pose().progress(ticks)==.5&&paid[0]==11600,
            "A genuinely disconnected return holds material and phase.");
        power[0]=true;
        for(int i=0;i<PortalPressCycle.WINDOW;i++)stroke.tick(++ticks,true,true,(a,b)->true,drive);
        require(stroke.safeTop()&&stroke.pose().progress(ticks)==1&&paid[0]==11600,"Physical return must not buy the same action twice.");
        System.out.println("PORTAL_CRANK_PAID_BOTTOM PASS closed_rods=true distinct_branches=true work_j="+paid[0]+" safe_top=true");
    }
    private static void require(boolean pass,String what){if(!pass)throw new AssertionError(what);}
}
