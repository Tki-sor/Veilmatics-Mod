package io.github.tki_sor.veilmatics.server;

/// Stable action feedback used on the survey rail and the offending cell.
public enum ModuleIssue {
    CLEAR, RANGE, STOCK, OBSTRUCTED, CROSSED, SUPPORT, SPLIT, UNKNOWN,
    EMPTY, SIZE, UNLOADED, PROTECTED, CHANGED, REFUSED, EXPIRED, OPTICAL;

    public String title() {
        return "module.veilmatics.issue." + name().toLowerCase(java.util.Locale.ROOT);
    }
}
