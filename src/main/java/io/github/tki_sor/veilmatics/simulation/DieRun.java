package io.github.tki_sor.veilmatics.simulation;

/// A recorded order, not a throughput promise. First withdrawal is tick zero.
/// In-world trace: a mixed tray, two turns over three ordinary belts, two
/// sets of look-ahead, one die table and a separate offcut bin. We withheld
/// glass, then filled the offcut bin. Only the 14 successful withdrawals and
/// four paid strokes are needed to replay the shelf and the nine pockets.
/// This record is display-only. It never drives a server or touches stock.
public record DieRun(float tick) {
    public static final int TICKS = 540;
    private static final int GLASS_HOLD = 74, REFILL = 120, BIN_HOLD = 260, RELEASE = 320;
    private static final int STEP = 8, TRIP = 3 * STEP;
    private static final int CU = 0, GLASS = 1, PLATE = 2, IRON = 3;
    private static final int[] CUT = {200, 240, 411, 522};
    private static final int[] OPENING = {3, 12, 0};
    private static final int[] GOAL = {13, 17, 4};
    private static final int[] GROSS = {16, 8, 4};

    private record Part(int start, int kind, int pocket) {}
    private static final Part[] PARTS = {
            new Part(0, CU, 0), new Part(10, PLATE, 4), new Part(20, CU, 2),
            new Part(30, PLATE, 4), new Part(40, CU, 0), new Part(50, CU, 2),
            new Part(REFILL, GLASS, 1), new Part(130, GLASS, 1),
            new Part(RELEASE, PLATE, 1), new Part(330, CU, 0), new Part(340, CU, 2),
            new Part(434, IRON, 0), new Part(444, CU, 1), new Part(454, IRON, 2)
    };

    public static int opening(int line) { return OPENING[line]; }
    public static int goal(int line) { return GOAL[line]; }
    public static int gross(int line) { return GROSS[line]; }
    public static int extra(int line) { return gross(line) - (goal(line) - opening(line)); }
    public static DieRun at(double phase) { return new DieRun((float) (Math.clamp(phase, 0, 1) * TICKS)); }
    public static double fractionAt(int chapter) {
        int start = switch (chapter) {
            case 0 -> 0;
            case 1 -> RELEASE;
            case 2 -> 431;
            case 3 -> GLASS_HOLD;
            case 4 -> BIN_HOLD;
            default -> throw new IllegalArgumentException("Unknown chapter");
        };
        return (start + .01) / TICKS;
    }
    public static double fractionAfter(int fault) { return ((fault == 3 ? REFILL : RELEASE) + .01) / TICKS; }

    public int row() { return tick < RELEASE ? 0 : tick < 431 ? 1 : 2; }
    public int target() { return goal(row()); }
    public int here() { return shelf(row()); }
    public int fault() {
        if (tick >= GLASS_HOLD && tick < REFILL) return 3;
        if (tick >= BIN_HOLD && tick < RELEASE) return 4;
        return -1;
    }

    public int shelf(int line) {
        if (tick >= CUT[line + 1]) return goal(line);
        return opening(line) + (line == 0 && tick >= CUT[0] ? 8 : 0);
    }

    public int over(int line) { return tick >= CUT[line + 1] ? extra(line) : 0; }

    public int lane(int section) {
        for (Part part : PARTS) {
            float age = tick - part.start;
            if (age >= section * STEP && age < (section + 1) * STEP) return part.kind;
        }
        return -1;
    }

    public float along(int section) {
        for (Part part : PARTS) {
            float age = tick - part.start;
            if (age >= section * STEP && age < (section + 1) * STEP) return age / TRIP;
        }
        return 0;
    }

    public int stock(int pocket) {
        int count = 0;
        for (Part part : PARTS)
            if (part.pocket == pocket && tick >= part.start + TRIP) count++;
        for (int cut : CUT)
            if (tick >= cut && (pocket < 3 || pocket == 4 && cut <= CUT[1])) count--;
        return count;
    }

    public int part(int pocket) {
        if (pocket == 4) return PLATE;
        return switch (row()) {
            case 0 -> pocket == 1 ? GLASS : CU;
            case 1 -> pocket == 1 ? PLATE : CU;
            default -> pocket == 1 ? CU : IRON;
        };
    }

    public int charge() {
        for (int cut : CUT) if (tick < cut) return Math.max(0, 4 - (int) Math.ceil((cut - tick) / 10));
        return 0;
    }

    public float pull() {
        float reach = 0;
        for (Part part : PARTS) {
            float age = tick - part.start;
            if (age >= 0 && age < STEP) reach = 1F - Math.abs(age / (STEP / 2F) - 1F);
        }
        return reach;
    }

    public float ram() {
        float height = 0F;
        for (int cut : CUT) height = Math.max(height, 1F - Math.abs(cut - tick) / 6F);
        return height;
    }
}
