package io.github.tki_sor.veilmatics.simulation;

/// The winding takes the actual packed silhouette. Two masks cover the editable 7×7
/// mounting grid, including empty space. Louvres weigh twice as much as sailcloth.
public record SailPlan(long cloth,long louvers,long trim,int fault) {
    public SailPlan(long cloth,long louvers,int fault){this(cloth,louvers,0,fault);}
    public static final int R=3, WIDTH=7;
    private static final long CELLS=((1L<<49)-1)&~(1L<<24);
    public static final SailPlan EMPTY=new SailPlan(0,0,0);
    public SailPlan { cloth&=CELLS;louvers&=CELLS&~cloth;trim&=CELLS&~(cloth|louvers); }
    public static long bit(int x,int y){return Math.abs(x)<=R&&Math.abs(y)<=R?1L<<((y+R)*WIDTH+x+R):0L;}
    public long cells(){return cloth|louvers|trim;}
    public int moment(boolean horizontal){
        int value=0;
        for(long rest=cells();rest!=0;rest&=rest-1){
            int i=Long.numberOfTrailingZeros(rest),weight=(louvers&(1L<<i))!=0?2:1;
            value+=(horizontal?i%WIDTH-R:i/WIDTH-R)*weight;
        }
        return value;
    }
    public boolean balanced(){return fault==0&&(cloth|louvers)!=0&&Long.bitCount(cells())>=2&&moment(true)==0&&moment(false)==0;
    }
    public int watts(boolean storm){
        if(!balanced())return 0;
        int w=250*Long.bitCount(cloth)+400*Long.bitCount(louvers);
        return Math.min(8000,storm?w*3/2:w);
    }
    /// Furthest outer corner of a physical full-sized panel (in blocks).
    public double radius(){
        int squared=0;
        for(long rest=cells();rest!=0;rest&=rest-1){
            int i=Long.numberOfTrailingZeros(rest),x=2*Math.abs(i%WIDTH-R)+1,y=2*Math.abs(i/WIDTH-R)+1;
            squared=Math.max(squared,x*x+y*y);
        }
        return Math.sqrt(squared)*.5;
    }
    public static boolean swept(double radius,int x,int y){
        double dx=Math.max(0,Math.abs(x)-.5),dy=Math.max(0,Math.abs(y)-.5);
        return dx*dx+dy*dy<radius*radius-1e-6;
    }
}
