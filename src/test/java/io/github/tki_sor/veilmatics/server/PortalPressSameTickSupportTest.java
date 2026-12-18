package io.github.tki_sor.veilmatics.server;

import java.util.List;
import net.minecraft.core.BlockPos;

public final class PortalPressSameTickSupportTest {
    public static void main(String[] args){
        var stroke=new PortalPressCycle();
        int[] charged={0};
        var realDrive=new PortalPressCycle.Drive(){
            @Override public boolean connected(){return true;}
            @Override public boolean buy(long cohort,int joules){charged[0]+=joules;return true;}
        };
        var tool=PressDieWork.FLAT;
        require(stroke.begin(31,List.of(new PortalPressCycle.Die(BlockPos.ZERO,tool,tool.workJ(3)))),"real one-die receipt");
        stroke.tick(51,true,true,(from,to)->true,realDrive);
        stroke.tick(52,true,true,(from,to)->true,realDrive);
        var paid=stroke.pose();int initial=charged[0];
        require(paid.phase()==PortalPressCycle.Phase.MOVING&&paid.elapsed()==1&&initial>0,"A genuine paid first tick was just recorded");
        require(stroke.holdChanged(52)&&stroke.phase()==PortalPressCycle.Phase.CHANGED,"Same-tick support change is reported immediately");
        require(!stroke.holdChanged(52)&&stroke.pose().elapsed()==paid.elapsed()
            &&stroke.pose().workAfter()==paid.workAfter()&&stroke.pose().token()==paid.token(),"No second sample or new charge on detachment");
        stroke.tick(52,true,true,(from,to)->true,realDrive);
        require(stroke.pose().elapsed()==1&&charged[0]==initial,"Even a same-tick repair cannot run the next already paid slice early");
        stroke.tick(80,true,true,(from,to)->true,realDrive);
        require(stroke.phase()==PortalPressCycle.Phase.MOVING&&stroke.pose().elapsed()==2&&charged[0]==initial,
            "Repair resumes the old paid slice without charging it twice");
        System.out.println("PORTAL_SAME_TICK_SUPPORT edit_immediate=true no_extra_step=true no_repurchase=true");
    }
    private static void require(boolean pass,String what){if(!pass)throw new AssertionError(what);}
}
