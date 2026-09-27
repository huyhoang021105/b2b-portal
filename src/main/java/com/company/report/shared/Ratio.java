package com.company.report.shared;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;
import java.util.Optional;

/**
 * Ratio Value Object representing computed ratios/rates (e.g. error rate, reporting rate).
 * Prevents integer division pitfalls and handles zero-denominator safely.
 */
public record Ratio(BigDecimal value) {

    public static final int DEFAULT_SCALE = 4;

    public Ratio {
        Objects.requireNonNull(value, "Ratio value cannot be null");
        if (value.compareTo(BigDecimal.ZERO) < 0 || value.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("Ratio must be between 0 and 1, got: " + value);
        }
    }

    /**
     * Compute ratio = numerator / denominator. If denominator is 0 or null, returns empty Optional.
     */
    public static Optional<Ratio> from(Long numerator, Long denominator) {
        if (numerator == null || denominator == null || denominator == 0) {
            return Optional.empty();
        }
        BigDecimal num = BigDecimal.valueOf(numerator);
        BigDecimal den = BigDecimal.valueOf(denominator);
        BigDecimal res = num.divide(den, DEFAULT_SCALE, RoundingMode.HALF_UP);
        return Optional.of(new Ratio(res));
    }

    public BigDecimal asPercentage() {
        return value.multiply(BigDecimal.valueOf(100)).setScale(2, RoundingMode.HALF_UP);
    }
}

