package io.github.tki_sor.veilmatics.simulation;
/// One exposed face in coarse gravel, or three in fractured rock, passes
/// the same measured amount per stroke. Walls and shared pipe faces pass none.
public final class ScreenFlow {
    public static final int FRACTURE=1,GRAVEL=3,PER_FACE=12,HAND_INTERVAL=10,PERIOD=20;
    public static final int EXAMPLE=5*GRAVEL*PER_FACE;
    private ScreenFlow(){}
}
