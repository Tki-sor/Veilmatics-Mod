package io.github.tki_sor.veilmatics.simulation;

/// One receipt: installed heads, spindles actually paid for, and draw die.
/// The low bits survive the same short-sized port display as the face map.
public final class WireRun {
    private WireRun() {}

    public static int program(int sockets, int lanes, boolean strip) {
        int spinning = 0;
        for (int left = sockets; left != 0 && lanes-- > 0; left &= left - 1)
            spinning |= Integer.lowestOneBit(left);
        return sockets | spinning << 6 | (strip ? 4096 : 0);
    }

    public static int payoff(int sockets, int active) { return sockets & 63 | (sockets & active & 63) << 6 | 12288; }
    public static boolean payingOff(int program) { return (program & 8192) != 0; }

    public static int heads(int program) { return program & 63; }
    public static int active(int program) { return program >> 6 & 63; }
    public static boolean strip(int program) { return (program & 4096) != 0; }
}
