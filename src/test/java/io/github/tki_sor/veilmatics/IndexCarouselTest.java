package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.*;
import static io.github.tki_sor.veilmatics.simulation.IndexCarousel.*;

/// Exercise the real transition function, not a precomputed animation loop.
public final class IndexCarouselTest {
    static class Rig implements IndexCarousel.IO {
        int base=8, chips=4, output, energy;boolean blocked;int budget=9999;
        public boolean feed(int recipe,boolean insert){
            if(insert){if(chips==0)return false;chips--;return true;}
            if(base<2)return false;base-=2;return true;
        }
        public boolean acceptsOutput(int route){return !blocked;}
        public boolean deliver(int route){if(blocked)return false;output+=route==CELLS?2:8;return true;}
        public int power(int wanted){int j=Math.min(wanted,budget);energy+=j;return j;}
    }
    public static void main(String[] args){
        check(visualTurns(3,2,0,.5f)==3);
        check(visualTurns(3,1,1,.5f)>3 && visualTurns(3,1,1,.5f)<3.5f);
        check(visualTurns(3,1,1,1)==3.5f);
        check(visualTurns(3,1,0,1)==3.5f); // saved halfway, no stale wall clock
        check(visualTurns(0,0,2,0)==3.5f); // actual movement across wrap
        check(visualTurns(0,0,2,.75f)>3.5f && visualTurns(0,0,2,.75f)<4);
        check(visualTurns(0,0,2,1)==0);
        for(int recipe:new int[]{CELLS,CABLE}){
            var rig=new Rig();rig.chips=0;var q=new IndexCarousel();check(q.select(recipe));
            for(int t=0;t<120;t++)q.step(rig);
            check(rig.base==4&&rig.chips==0&&rig.output==0&&rig.energy==2*STAGE_J);
            check(!q.select(recipe==CELLS?CABLE:CELLS));rig.chips=4;rig.budget=61;
            rig.blocked=true;
            for(int t=0;t<1000;t++)q.step(rig);
            int e=rig.energy;for(int t=0;t<200;t++)q.step(rig);
            check(rig.output==0&&rig.energy==e&&q.pieces[q.at(3)]==PRODUCT);
            check(q.work[q.at(3)]==0); // blocked before the first paid fork stroke
            // Simulate rehydration from the same fields that the machine saves.
            var next=new IndexCarousel();next.recipe=q.recipe;next.offset=q.offset;next.turn=q.turn;
            System.arraycopy(q.pieces,0,next.pieces,0,4);System.arraycopy(q.work,0,next.work,0,4);
            rig.blocked=false; rig.budget=0;
            for(int t=0;t<20;t++)next.step(rig);
            rig.budget=47;
            for(int t=0;t<2000;t++)next.step(rig);
            check(rig.energy==4*Electrical.ASSEMBLY_J&&rig.output==(recipe==CELLS?8:32)&&rig.chips==0&&rig.base==0&&next.empty());
        }
        System.out.println("INDEX_CAROUSEL: four paid batches x two recipes, starvation, blocked unload, recovery, brownout: PASS");
    }
    private static void check(boolean ok){if(!ok)throw new AssertionError();}
}
