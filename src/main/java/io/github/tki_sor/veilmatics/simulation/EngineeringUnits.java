package io.github.tki_sor.veilmatics.simulation;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;

/// SI notation for meters, workshop planning and process drawings.
public final class EngineeringUnits {
    private static final String[] PREFIX = {"", "k", "M", "G", "T", "P", "E", "Z", "Y", "R", "Q"};

    private EngineeringUnits() {}

    public static String power(double watts) {
        return scaled(watts, "W");
    }

    public static String energy(double joules) {
        return scaled(joules, "J");
    }

    public static String energy(BigInteger joules) {
        return magnitude(joules, "J");
    }

    public static String energy(long held, long capacity) {
        return energy(BigInteger.valueOf(held), BigInteger.valueOf(capacity));
    }

    public static String energy(BigInteger held, BigInteger capacity) {
        return pair(held, capacity, "J");
    }

    public static String power(long actual, long rated) {
        return pair(BigInteger.valueOf(actual), BigInteger.valueOf(rated), "W");
    }

    private static int group(BigInteger value) {
        return (value.abs().toString().length() - 1) / 3;
    }

    private static String magnitude(BigInteger value, String unit) {
        int scale = group(value);
        return decimal(value, scale) + (scale < PREFIX.length
                ? " " + PREFIX[scale] : "e" + (scale * 3) + " ") + unit;
    }

    private static String decimal(BigInteger value, int scale) {
        if (scale == 0 || value.signum() == 0) return value.toString();
        return new BigDecimal(value, scale * 3).setScale(3, RoundingMode.DOWN).stripTrailingZeros().toPlainString();
    }

    /// Use the same graduation on both sides of the dial. Do not round a
    /// tiny deposit to zero, or display a nearly finished project as done.
    private static String pair(BigInteger held, BigInteger capacity, String unit) {
        int scale = group(held.abs().max(capacity.abs()));
        String a = decimal(held, scale), b = decimal(capacity, scale);
        if (scale >= PREFIX.length || a.equals("0") && held.signum()!=0 || b.equals("0") && capacity.signum()!=0) {
            String first=magnitude(held, unit), last=magnitude(capacity, unit);
            return (first.equals(last) && held.compareTo(capacity)<0 ? "<" : "") + first + " / " + last;
        }
        if (a.equals(b) && !held.equals(capacity)) a = (held.compareTo(capacity)<0 ? "<" : ">") + a;
        return a + " / " + b + " " + PREFIX[scale] + unit;
    }

    /// Elapsed or remaining whole seconds; never pass large orders through a
    /// floating-point timestamp or wrap the timer at the first hour.
    public static String clock(BigInteger seconds) {
        if (seconds.signum()<=0) return "00:00";
        if (seconds.compareTo(BigInteger.valueOf(360_000))>=0)
            return magnitude(seconds.add(BigInteger.valueOf(3599)).divide(BigInteger.valueOf(3600)), "h");
        int n=seconds.intValueExact();
        return (n>=3600 ? two(n/3600)+":" : "") + two(n/60%60)+":"+two(n%60);
    }

    private static String two(int value) {
        return value<10 ? "0"+value : Integer.toString(value);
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
        if (Math.abs(value)>=1_000 && Double.isFinite(value)) {
            var unscaled = BigDecimal.valueOf(value).movePointRight(3*prefix).toBigInteger();
            return magnitude(unscaled,unit);
        }
        return number(value) + " " + PREFIX[prefix] + unit;
    }
}
