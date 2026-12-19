package io.github.tki_sor.veilmatics.simulation;

import java.util.Arrays;

/// Four persistent physical nests. An indexed table never compacts its list of
/// workpieces: a starving arm or blocked fork holds the same nest at the stop.
public final class IndexCarousel {
    public static final int EMPTY=0, PLATES=1, INSERT=2, PRODUCT=3, EJECTED=4;
    public static final int NO_JOB=0, CELLS=1, CABLE=2;
    // 4x eight-tick dwells + 4x two-tick index. The index drive is paid out
    // of its dwell; the table does not have a second hidden energy bill.
    public static final int STAGE_J=Electrical.ASSEMBLY_J/4, DWELL_TICKS=8, TURN_TICKS=2;
    public final int[] pieces=new int[4], work=new int[4];
    public int recipe, offset, turn;
    private int priority;
    public enum Status { IDLE, NEEDS_PRIMARY, NEEDS_INSERT, FULL, POWER, WORK, TURN }
    public interface IO {
        boolean feed(int route, boolean insert);
        /** No reservation is made until delivery; do not move a pallet into a full chute. */
        default boolean acceptsOutput(int route){return true;}
        boolean deliver(int route);
        int power(int wanted);
    }
    public boolean empty() {
        for(int n:pieces) if(n!=EMPTY && n!=EJECTED) return false;
        return true;
    }
    public boolean select(int r) {
        if(r!=CELLS && r!=CABLE || r!=recipe && (!empty()||turn!=0))return false;
        recipe=r; return true;
    }
    /// Interpolate only the last acknowledged physical step. Modulo wrapping
    /// from stop three to zero still interpolates ahead (3.5..4), not backwards.
    /// With no short-lived sample (disk load), use the saved mechanical stop.
    public static float visualTurns(int offset,int remaining,int step,float blend){
        if(step==0 || blend>=1)return offset+(TURN_TICKS-remaining)%TURN_TICKS/(float)TURN_TICKS;
        int start=remaining==0?(offset+3)&3:offset;
        float t=(step-1+Math.clamp(blend,0,1))/TURN_TICKS;
        return start+t*t*(3-2*t);
    }
    public int at(int station){return Math.floorMod(station-offset,4);}
    public Status step(IO io) {
        if(recipe==NO_JOB)return Status.IDLE;
        if(turn>0) {
            if(--turn==0) {
                offset=(offset+1)&3;
                Arrays.fill(work,0);
                for(int n=0;n<4;n++)if(pieces[n]==EJECTED)pieces[n]=EMPTY;
            }
            return Status.TURN;
        }
        int a=at(0), b=at(1), c=at(2), d=at(3);
        if(pieces[a]==EMPTY && io.feed(recipe,false))pieces[a]=PLATES;
        boolean missing=pieces[b]==PLATES && !io.feed(recipe,true);
        if(pieces[b]==PLATES && !missing)pieces[b]=INSERT;
        // An already committed item stays with its pallet through a save, and
        // a full receiving tray stops the Geneva wheel rather than losing it.
        boolean full=pieces[d]==PRODUCT && !io.acceptsOutput(recipe);
        if(!full && pieces[d]==PRODUCT && work[d]==STAGE_J) {
            if(io.deliver(recipe)) pieces[d]=EJECTED; else full=true;
        }
        int[] max=new int[4];int want=0;
        for(int s=0;s<4;s++) {
            int n=at(s),p=pieces[n];
            boolean live=s==0?p==PLATES:s==1?p==INSERT:s==2?p==INSERT:p==PRODUCT&&!full;
            if(live){max[n]=Math.min(STAGE_J/DWELL_TICKS,STAGE_J-work[n]);want+=max[n];}
        }
        int budget=want==0?0:Math.clamp(io.power(want),0,want);
        int paid=budget;
        // Round-robin under brownout; no phantom per-station power budget.
        for(int i=0;i<4 && budget>0;i++){
            int n=(priority+i)&3, j=Math.min(max[n],budget);work[n]+=j;budget-=j;
        }
        if(paid>0)priority=(priority+1)&3;
        if(pieces[c]==INSERT && work[c]==STAGE_J)pieces[c]=PRODUCT;
        if(!full && pieces[d]==PRODUCT && work[d]==STAGE_J) {
            if(io.deliver(recipe))pieces[d]=EJECTED; else full=true;
        }
        if(missing)return Status.NEEDS_INSERT;
        if(full)return Status.FULL;
        boolean active=false;
        for(int n=0;n<4;n++) if(pieces[n]!=EMPTY){
            active=true;
            if(work[n]<STAGE_J)return paid>0?Status.WORK:Status.POWER;
        }
        if(!active)return Status.NEEDS_PRIMARY;
        turn=TURN_TICKS;return Status.TURN;
    }
}
