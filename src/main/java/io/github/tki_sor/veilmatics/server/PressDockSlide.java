package io.github.tki_sor.veilmatics.server;

/// A single already-paid horizontal movement. Real track, power, and cargo
/// ownership stay with the caller. The caller samples at most one tick of
/// travel at a time so unloaded or skipped ticks never complete a handoff.
public final class PressDockSlide {
    public static final int UNIT=256;
    private static final int MAX_TICKS=1200;

    /// Persist real elapsed movement, never the surrounding world's clock.
    /// Restoring from disk holds this exact point until the route is checked.
    public record State(int ticks,int elapsed) {}

    /// One immutable interpolation segment, stable until a stop, restart,
    /// clock gap or finish. A held pose has equal endpoints and zero duration.
    public record Pose(int prevQ,int nowQ,long at,int duration) {
        public double progress(double now) {
            if(duration<=0 || prevQ==nowQ)return nowQ/(double)UNIT;
            double t=Math.clamp((now-at)/duration,0,1);
            return (prevQ+(nowQ-prevQ)*t)/UNIT;
        }
    }

    private int ticks,elapsed;
    private long sampledAt;
    private boolean running;
    private Pose pose=new Pose(UNIT,UNIT,0,0);

    /// Only start after the entire real movement has been paid for. A second
    /// request cannot restart a segment that still owns the piece.
    public boolean begin(long now,int ticks) {
        if(ticks<1 || ticks>MAX_TICKS || !done())return false;
        this.ticks=ticks;elapsed=0;sampledAt=now;running=true;
        pose=new Pose(0,UNIT,now,ticks);
        return true;
    }

    /// Call every loaded tick before choosing another step or handing off.
    /// The interval ending at this tick belongs to the preceding decision.
    /// Disallowing movement now freezes at this point, without buying again.
    public void tick(long now,boolean allow) {
        if(done())return;
        boolean next=sampledAt<Long.MAX_VALUE && now==sampledAt+1;
        if(running && next)elapsed++;
        if(done()){
            running=false;sampledAt=now;pose=new Pose(UNIT,UNIT,now,0);return;
        }
        // Duplicate samples do not move twice. Rebasing after a gap discards
        // the unobserved wall-clock interval, retaining all purchased travel.
        boolean rebase=now!=sampledAt && !next;
        if(allow!=running || rebase){
            int q=progressQ();
            pose=allow?new Pose(q,UNIT,now,ticks-elapsed):new Pose(q,q,now,0);
        }
        sampledAt=now;running=allow;
    }

    public boolean done(){return elapsed>=ticks;}
    public Pose pose(){return pose;}
    public State state(){return new State(ticks,elapsed);}
    public int progressQ(){return ticks==0?UNIT:(elapsed*UNIT+ticks/2)/ticks;}

    /// Call when a persisted carriage is read, or with a zero state only
    /// after the caller has independently released its route/cargo.
    public void restore(State state,long now) {
        ticks=Math.clamp(state.ticks,0,MAX_TICKS);
        elapsed=Math.clamp(state.elapsed,0,ticks);
        running=false;sampledAt=now;
        int q=progressQ();pose=new Pose(q,q,now,0);
    }
}
