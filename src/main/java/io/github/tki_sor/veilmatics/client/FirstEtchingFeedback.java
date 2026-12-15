package io.github.tki_sor.veilmatics.client;

/// 一次实交的短回执。初次同步只是建立基线，不当作刚完成的生产。
final class FirstEtchingFeedback {
    private static final int DISPLAY_TICKS=80;
    private int previous=-1;
    private boolean delivered;
    private int began;

    boolean observe(int etched,int tick) {
        boolean first=!delivered && previous==0 && etched>0;
        previous=etched;
        if (first) {
            delivered=true;
            began=tick;
        }
        return first;
    }

    boolean visible(int tick) {
        int age=tick-began;
        return delivered && age>=0 && age<DISPLAY_TICKS;
    }

    void reset() {
        previous=-1;
        delivered=false;
    }
}
