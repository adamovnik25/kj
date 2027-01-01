package me.axoauction;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.OptionalDouble;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pure price parsing and formatting. */
public final class Money {
    private static final Pattern PRICE = Pattern.compile("(\\d{1,15}(?:\\.\\d{1,6})?|\\.\\d{1,6})([kmbt]?)");
    private static final String SUFFIXES = "kmbt";

    private Money() {}

    /** Accepts 1000, 10k, 1.5m, 2b. Rejects negatives, zero, NaN, Infinity and exponents. */
    public static OptionalDouble parse(String input) {
        if (input == null) return OptionalDouble.empty();
        Matcher m = PRICE.matcher(input.trim().toLowerCase(Locale.ROOT).replace(",", "").replace("$", ""));
        if (!m.matches()) return OptionalDouble.empty();
        BigDecimal value = new BigDecimal(m.group(1));
        if (!m.group(2).isEmpty()) value = value.movePointRight(3 * (SUFFIXES.indexOf(m.group(2)) + 1));
        double result = round(value.doubleValue());
        return Double.isFinite(result) && result > 0 ? OptionalDouble.of(result) : OptionalDouble.empty();
    }

    public static double round(double v) {
        return BigDecimal.valueOf(v).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    public static String compact(double v) {
        BigDecimal value = BigDecimal.valueOf(v);
        int tier = 0;
        while (tier < 4 && value.abs().compareTo(BigDecimal.valueOf(1000)) >= 0) {
            value = value.movePointLeft(3);
            tier++;
        }
        String number = value.setScale(2, RoundingMode.DOWN).stripTrailingZeros().toPlainString();
        return tier == 0 ? number : number + "KMBT".charAt(tier - 1);
    }
}
