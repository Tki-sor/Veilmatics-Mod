package io.github.tki_sor.veilmatics.simulation;

import java.util.Arrays;

/// Assign a single stack type to each occupied crafting square. An oak
/// plank used for "any planks" may need to be displaced by birch when a
/// later square specifically needs oak. Never split a square across types.
/// A partial match is a diagnostic only, not authority to withdraw stock.
public final class PickMatrix {
    private PickMatrix() {}

    public static int[] match(int[][] choices, int[] stacks) {
        int n = choices.length;
        if (n > 9) throw new IllegalArgumentException("Not a crafting grid");
        int[] selected = new int[n];
        Arrays.fill(selected, -1);
        int[] assigned = new int[stacks.length];
        int[] seen = new int[stacks.length];
        for (int slot = 0; slot < n; slot++)
            if (choices[slot] != null) seat(slot, slot + 1, choices, stacks, assigned, seen, selected);
        return selected;
    }

    private static boolean seat(int slot, int step, int[][] choices, int[] stacks,
                                int[] assigned, int[] seen, int[] selected) {
        for (int kind : choices[slot]) {
            if (stacks[kind] <= 0 || seen[kind] == step) continue;
            seen[kind] = step;
            if (assigned[kind] < stacks[kind]) {
                assigned[kind]++;
                selected[slot] = kind;
                return true;
            }
            // Retargeting an older square keeps this kind's occupancy fixed.
            for (int previous = 0; previous < selected.length; previous++) {
                if (selected[previous] == kind
                        && seat(previous, step, choices, stacks, assigned, seen, selected)) {
                    selected[slot] = kind;
                    return true;
                }
            }
        }
        return false;
    }
}
