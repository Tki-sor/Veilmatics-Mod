package io.github.tki_sor.veilmatics.simulation;

import java.math.BigDecimal;
import java.math.RoundingMode;

/// SI notation for meters, workshop planning and process drawings.
public final class EngineeringUnits {
    private static final String[] PREFIX = {"", "k", "M", "G", "T", "P"};

    private EngineeringUnits() {}

    public static String power(double watts) {
        return scaled(watts, "W");
    }

    public static String energy(double joules) {
        return scaled(joules, "J");
    }

    public static String current(double amperes) {
        return scaled(amperes, "A");
    }

    public static String voltage(double volts) {
        return scaled(volts, "V");
    }

    public static String perMinute(double rate) {
        return number(rate) + "/min";
    }

    public static String duration(double seconds) {
        return number(seconds) + " s";
    }

    public static String volume(int milliBuckets) {
        return fluid(milliBuckets, "");
    }

    public static String flow(double milliBucketsPerSecond) {
        return fluid(milliBucketsPerSecond, "/s");
    }

    public static String flowPerMinute(double milliBucketsPerMinute) {
        return fluid(milliBucketsPerMinute, "/min");
    }

    private static String fluid(double amount, String suffix) {
        return (Math.abs(amount) < 1_000 ? number(amount) + " mB" : number(amount / 1_000) + " B") + suffix;
    }

    public static String number(double value) {
        if (!Double.isFinite(value)) return "‒";
        return BigDecimal.valueOf(value).setScale(3, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    private static String scaled(double value, String unit) {
        int prefix = 0;
        while (Math.abs(value) >= 1_000 && prefix < PREFIX.length - 1) {
            value /= 1_000;
            prefix++;
        }
        return number(value) + " " + PREFIX[prefix] + unit;
    }
}
