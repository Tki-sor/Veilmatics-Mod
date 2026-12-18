package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.CrankTravel;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.Comparator;
import java.util.function.BooleanSupplier;
import java.util.function.IntUnaryOperator;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/// One physical crank and slide take one synchronized step. A weak input can
/// accumulate actual work at the drive, but must never move, debit or finish
/// one of the enrolled dies on its own. The cabinet owns the real workpieces
/// and preserves the same cohort while the stroke is held or reconnected.
public final class PressCrossbarDrive {
    public static final int TOOTH_J=CrankTravel.TOOTH_J;
    public static final int WINDOW=PowerWindow.TICKS;
    public static final int MAX_STEP_J=4*PowerWindow.LINE_J;
    private static final int TEETH_PER_WINDOW=5;
    public static final double WHEEL_RADIUS=.58, WHEEL_OUTWARD=.325, WHEEL_HALF_THICK=.115;
    private static final int WHEEL_ARCS=16;

    /// Exterior joint on the actual drive end of the beam.
    public record Shaft(BlockPos fitting,Direction outward) {
        public Shaft{fitting=fitting.immutable();}
    }
    /// Only the controller's real exposed electrical terminal; no shared
    /// block coordinates are implicitly considered a line.
    public record Grid(BlockPos inlet,Direction outward) {
        public Grid{inlet=inlet.immutable();}
    }
    public enum State { IDLE, LOCKED, DISCONNECTED, WAIT_WINDOW, CHARGING, STARVED, STALE, READY }
    public record Payment(State state,int shaftJ,int gridJ) {
        public boolean advance(){return state==State.READY;}
        public int workJ(){return shaftJ+gridJ;}
    }
    private static Payment state(State state){return new Payment(state,0,0);}

    /// Timestamp the visible flywheel only when the physical line sells
    /// real teeth. A previously accepted impulse can settle, but idle,
    /// locked and purely electrical operation never advances it.
    public record Rotor(int program,long measuredAt,long settledAt){
        public float angle(double now){
            if(measuredAt<0)return 0;
            return CrankTravel.angle(program,(float)Math.max(0,Math.min(now,settledAt)-measuredAt));
        }
    }
    private long cohort,lastAttempt=Long.MIN_VALUE,rotorAt=-1;
    private int needed,shaftHeld,gridHeld,flywheel,rotorProgram;
    private long boughtShaft,boughtGrid,issued,abandoned;
    private @Nullable Shaft sweptShaft;
    private @Nullable PressFlywheelProfile sweptProfile;
    private VoxelPlant.@Nullable Snapshot sweptBody;
    private PlantEnvelope.@Nullable Plan sweptWheel;

    public static int strokeJ(int span,PressDieWork... active){
        int sum=0;
        for(var die:active)sum=Math.addExact(sum,die.workJ(span));
        return sum;
    }
    public int creditJ(){return shaftHeld+gridHeld;}
    public int flywheelJ(){return flywheel;}
    public Rotor rotor(){
        int travel=rotorProgram>>>4;
        return new Rotor(rotorProgram,rotorAt,rotorAt<0?-1:rotorAt+(travel==1?2:4));
    }
    public long actualShaftJ(){return boughtShaft;}
    public long actualGridJ(){return boughtGrid;}
    public long issuedJ(){return issued;}
    public long abandonedJ(){return abandoned;}

    public static String wheelId(Shaft shaft){return "portal_wheel_"+shaft.fitting().asLong();}

    /// Checked only for a selected, fitted shaft in the surveyed Bridge.
    /// A set of thin discs follows the true rotating radius and axial width;
    /// the far corners and the floor under the flywheel remain buildable.
    public static List<PlantEnvelope.Span> wheelSweep(Shaft shaft){
        return wheelSweep(shaft,PressFlywheelProfile.STANDARD);
    }

    public static List<PlantEnvelope.Span> wheelSweep(Shaft shaft,PressFlywheelProfile profile){
        var out=shaft.outward();
        if(!out.getAxis().isHorizontal())return List.of();
        var seat=shaft.fitting();
        double x=seat.getX()+.5+profile.outward()*out.getStepX();
        double y=seat.getY()+.5;
        double z=seat.getZ()+.5+profile.outward()*out.getStepZ();
        var result=new ArrayList<PlantEnvelope.Span>(WHEEL_ARCS);
        var id=wheelId(shaft);
        var own=Set.of(seat);
        boolean axisX=out.getAxis()==Direction.Axis.X;
        for(int i=0;i<WHEEL_ARCS;i++){
            double lo=profile.radius()*(2.*i/WHEEL_ARCS-1);
            double hi=profile.radius()*(2.*(i+1)/WHEEL_ARCS-1);
            double nearest=lo>0?lo:hi<0?-hi:0;
            double depth=Math.sqrt(profile.radius()*profile.radius()-nearest*nearest);
            double w=axisX?profile.halfThickness():depth,d=axisX?depth:profile.halfThickness();
            result.add(new PlantEnvelope.Span(id,PlantEnvelope.Kind.MOTION,
                new AABB(x-w,y+lo,z-d,x+w,y+hi,z+d),own));
        }
        return List.copyOf(result);
    }

    /// Called on the actual mechanically connected side before the press
    /// moves or buys work. A spare fitting or idle electrical-only layout
    /// does not tie up the surrounding aisle. Use the same formed snapshot
    /// until the layout changes; recheck only the rotating disc, never the
    /// whole machine's bounding box or its independently buildable corners.
    public PlantEnvelope.@Nullable Conflict wheelInterference(ServerLevel level,VoxelPlant.Snapshot body,
                                                               @Nullable Shaft shaft){
        return wheelInterference(level,body,shaft,PressFlywheelProfile.STANDARD);
    }

    public PlantEnvelope.@Nullable Conflict wheelInterference(ServerLevel level,VoxelPlant.Snapshot body,
                     @Nullable Shaft shaft,PressFlywheelProfile profile){
        if(shaft==null||!shaft.outward().getAxis().isHorizontal()){
            sweptShaft=null;sweptProfile=null;sweptBody=null;sweptWheel=null;
            return null;
        }
        var plan=sweptWheel;
        if(plan==null||sweptBody!=body||!shaft.equals(sweptShaft)||sweptProfile!=profile){
            var spans=wheelSweep(shaft,profile);
            plan=PlantEnvelope.plan(body,spans,List.of());
            sweptShaft=shaft;sweptProfile=profile;sweptBody=body;sweptWheel=plan;
        }
        return plan.checkActive(level,wheelId(shaft));
    }

    /// Already bought motion depends on physical continuity, not an empty
    /// boiler having fuel for the following stroke. Pure probes never bill.
    public static boolean coupled(ServerLevel l,@Nullable Shaft shaft,@Nullable Grid grid){
        return shaft!=null&&MechanicalPressBlock.shopCoupled(l,shaft.fitting,shaft.outward)
            ||grid!=null&&PowerCableBlock.connectedSupply(l,grid.inlet,grid.outward);
    }

    /// Only fittings belonging to the current real Bridge enter this choice.
    /// Once a stroke is committed, preserve that physical side even if its
    /// network goes dry. Replacing the fitting with air cannot select a new
    /// visual shaft halfway through a live press cycle.
    public static @Nullable Shaft select(ServerLevel l,List<Shaft> bridges,@Nullable Shaft previous,boolean retain){
        return choose(bridges,previous,retain,s->{
            var state=PowerCableBlock.loaded(l,s.fitting());
            return state!=null&&state.getBlock() instanceof PressHallEccentricBlock
                &&state.getValue(PressHallEccentricBlock.FACING)==s.outward();
        },s->MechanicalPressBlock.shopCoupled(l,s.fitting(),s.outward()),
          s->MechanicalPressBlock.gearFeed(l,s.fitting(),s.outward(),1,MechanicalPressBlock.DriveIntent.PREVIEW)
               ==MechanicalPressBlock.Drive.CRANK_READY);
    }
    /// A drawing may contain a new eccentric while its power hardware is
    /// already installed outside the plant. Survey that real network without
    /// requiring the fitting to be placed, billing it, or counting empty ports.
    static @Nullable Shaft constructionWheel(ServerLevel level,List<Shaft> ports,@Nullable Shaft previous,boolean locked){
        // The C press has one real fitted flywheel even when the external
        // power has not been connected. The proposed survey already tells
        // us which end fittings will actually be there.
        if(locked&&previous!=null)return ports.contains(previous)?previous:null;
        // An electrically powered stroke without an installed wheel keeps
        // running without one. Still reserve a real proposed fitting's
        // next idle wheel so a drawing cannot store it through a pipe.
        return choose(ports,previous,false,p->true,p->coupled(level,p,null),
            p->MechanicalPressBlock.gearFeed(level,p.fitting(),p.outward(),1,MechanicalPressBlock.DriveIntent.PREVIEW)
                ==MechanicalPressBlock.Drive.CRANK_READY);
    }
    static @Nullable Shaft choose(List<Shaft> bridges,@Nullable Shaft previous,boolean retain,
                                  Predicate<Shaft> placed,Predicate<Shaft> coupled,Predicate<Shaft> ready){
        if(retain&&previous!=null)return bridges.contains(previous)&&placed.test(previous)?previous:null;
        var order=Comparator.comparingLong((Shaft p)->p.fitting().asLong()).thenComparingInt(p->p.outward().ordinal());
        @Nullable Shaft winner=null;int best=-1;
        for(var side:bridges){
            if(!placed.test(side))continue;
            int rank=coupled.test(side)?(ready.test(side)?2:1):0;
            if(rank>best||rank==best&&(side.equals(previous)
                    ||(winner!=null&&!winner.equals(previous)&&order.compare(side,winner)<0))){
                winner=side;best=rank;
            }
        }
        return winner;
    }

    public Payment request(ServerLevel l,long active,int stepJ,@Nullable Shaft shaft,@Nullable Grid grid,boolean enabled){
        return request(l.getGameTime(),active,stepJ,enabled,()->coupled(l,shaft,grid),
            teeth->shaft==null?0:MechanicalPressBlock.shopTeeth(l,shaft.fitting,shaft.outward,teeth),
            joules->grid==null?0:PowerCableBlock.transfer(l,grid.inlet,grid.outward,joules,
                Math.min(stepJ,PowerWindow.LINE_J),true));
    }

    /// Inputs return only actual work: a count of accepted 200J teeth from
    /// the first input and accepted joules from the second. They are each
    /// touched at most once per window and only for a selected, clear batch.
    Payment request(long now,long active,int stepJ,boolean enabled,BooleanSupplier coupled,
                    IntUnaryOperator paidTeeth,IntUnaryOperator paidGrid){
        if(stepJ<=0)return state(State.IDLE);
        if(stepJ>MAX_STEP_J)throw new IllegalArgumentException("Crossbar step exceeds its physical drive budget");
        if(creditJ()!=0&&(needed!=stepJ||cohort!=active))return state(State.STALE);
        if(!enabled)return state(State.LOCKED);
        if(lastAttempt!=Long.MIN_VALUE&&now>=lastAttempt&&now-lastAttempt<WINDOW)return state(State.WAIT_WINDOW);
        if(!coupled.getAsBoolean())return state(State.DISCONNECTED);
        cohort=active;needed=stepJ;lastAttempt=now;
        int remaining=stepJ-creditJ()-flywheel;
        int bought=0;
        if(remaining>0){
            // A physical tooth cannot be fractional. Its at-most-199J
            // excess winds the same flywheel, not a phantom second step.
            int teeth=Math.min(TEETH_PER_WINDOW,(remaining+TOOTH_J-1)/TOOTH_J);
            int sold=Math.clamp(paidTeeth.applyAsInt(teeth),0,teeth);
            if(sold>0){rotorProgram=CrankTravel.advance(rotorProgram,sold,false);rotorAt=now;}
            int take=TOOTH_J*sold;
            shaftHeld+=take;boughtShaft=plus(boughtShaft,take);bought+=take;remaining-=take;
        }
        if(remaining>0){
            int ask=Math.min(remaining,PowerWindow.LINE_J);
            int take=Math.clamp(paidGrid.applyAsInt(ask),0,ask);
            gridHeld+=take;boughtGrid=plus(boughtGrid,take);bought+=take;remaining-=take;
        }
        if(remaining>0)return state(bought>0?State.CHARGING:State.STARVED);

        int useGrid=Math.min(gridHeld,stepJ);
        int useShaft=stepJ-useGrid;
        flywheel+=shaftHeld-useShaft;
        gridHeld-=useGrid;
        shaftHeld=needed=0;
        issued=plus(issued,stepJ);
        return new Payment(State.READY,useShaft,useGrid);
    }

    /// Only after the owner explicitly recovers its old workpieces. Ordinary
    /// stop/rebuild does not abandon partial work or charge the same step anew.
    public boolean abandon(long active){
        if(active!=cohort||creditJ()==0)return false;
        abandoned=plus(abandoned,creditJ());
        needed=shaftHeld=gridHeld=0;
        return true;
    }

    private static long plus(long a,int b){return a>Long.MAX_VALUE-b?Long.MAX_VALUE:a+b;}

    public void save(ValueOutput out){
        out.putLong("crossbar_cohort",cohort);out.putLong("last_crossbar_window",lastAttempt);
        out.putInt("crossbar_step_j",needed);out.putInt("paid_shaft_j",shaftHeld);
        out.putInt("paid_grid_j",gridHeld);out.putInt("flywheel_tail_j",flywheel);
        out.putLong("total_shaft_j",boughtShaft);out.putLong("total_grid_j",boughtGrid);
        out.putLong("issued_work_j",issued);out.putLong("abandoned_work_j",abandoned);
        out.putInt("shaft_rotor",rotorProgram);out.putLong("shaft_rotor_at",rotorAt);
    }
    public void load(ValueInput in){
        cohort=in.getLongOr("crossbar_cohort",0);lastAttempt=in.getLongOr("last_crossbar_window",Long.MIN_VALUE);
        needed=Math.clamp(in.getIntOr("crossbar_step_j",0),0,MAX_STEP_J);
        shaftHeld=Math.clamp(in.getIntOr("paid_shaft_j",0),0,needed);
        gridHeld=Math.clamp(in.getIntOr("paid_grid_j",0),0,needed-shaftHeld);
        flywheel=Math.clamp(in.getIntOr("flywheel_tail_j",0),0,TOOTH_J-1);
        boughtShaft=Math.max(0,in.getLongOr("total_shaft_j",0));boughtGrid=Math.max(0,in.getLongOr("total_grid_j",0));
        issued=Math.max(0,in.getLongOr("issued_work_j",0));abandoned=Math.max(0,in.getLongOr("abandoned_work_j",0));
        int saved=in.getIntOr("shaft_rotor",0);
        int position=Math.clamp(saved&15,0,CrankTravel.TEETH-1);
        int travel=Math.clamp(saved>>>4,0,TEETH_PER_WINDOW);
        rotorProgram=position|travel<<4;rotorAt=Math.max(-1,in.getLongOr("shaft_rotor_at",-1));
    }
}
