package io.github.tki_sor.veilmatics.simulation;

/// Pitch and speed are independent of shaft height. Angles are measured about Z:
/// the bucket starts upright and inverts only when it rounds the head sprocket.
public record BucketCircuit(int height) {
    public static final int MAX_HEIGHT=32, PITCH=20, CAPACITY=4;
    public BucketCircuit {
        if (height < 2 || height > MAX_HEIGHT) throw new IllegalArgumentException("chain height");
    }
    public int buckets(){return height+1;}
    public int period(){return buckets()*PITCH;}
    public static int stepWork(int ascendingItems){
        return OverheadTravel.EMPTY_J/10+ascendingItems*(OverheadTravel.FULL_J-OverheadTravel.EMPTY_J)/CAPACITY/10;
    }
    /// Work until the first full bucket reaches an empty receiver. Other buckets
    /// are empty; continuous loading or a blocked receiver has a different duty.
    public int firstLoadWork(){
        int work=0;for(int t=0;t<top();t++)work+=stepWork(ascending(t,0)?CAPACITY:0);return work;
    }
    public int top(){return 10*height+5;}
    public int at(int travel,int i){return Math.floorMod(travel+i*PITCH,period());}
    public int atStation(int travel,int station){
        int offset=Math.floorMod(station-travel,period());
        return offset%PITCH==0?offset/PITCH:-1;
    }
    public boolean ascending(int travel,int index){return at(travel,index)<10*height;}
    public record Pose(float x,float y,float roll){}
    public Pose pose(float phase){
        double p=phase-period()*Math.floor(phase/period()), leg=10d*height, r=1/Math.PI;
        if(p<leg)return new Pose((float)(.5+r),(float)(.5+p/10),0);
        if(p<leg+10){double a=(p-leg)*Math.PI/10;
            return new Pose((float)(.5+r*Math.cos(a)),(float)(.5+height+r*Math.sin(a)),(float)Math.toDegrees(a));}
        if(p<2*leg+10)return new Pose((float)(.5-r),(float)(.5+height-(p-leg-10)/10),180);
        double a=(p-2*leg-10)*Math.PI/10+Math.PI;
        return new Pose((float)(.5+r*Math.cos(a)),(float)(.5+r*Math.sin(a)),(float)Math.toDegrees(a));
    }
}
