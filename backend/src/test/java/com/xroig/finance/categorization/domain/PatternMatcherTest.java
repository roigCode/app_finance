package com.xroig.finance.categorization.domain;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pure-logic tests for the {@link PatternMatcher} domain service: case/accent-insensitive
 * substring matching over a list of patterns, ignoring blank ones.
 */
class PatternMatcherTest {

    @Test
    void matches_isCaseAndAccentInsensitive() {
        assertThat(PatternMatcher.matches(List.of("nomina"), "Nómina de junio")).isTrue();
    }

    @Test
    void matches_anyOfThePatterns() {
        List<String> patterns = List.of("consum", "lidl", "spar");
        assertThat(PatternMatcher.matches(patterns, "Pago en SPAR centro")).isTrue();
        assertThat(PatternMatcher.matches(patterns, "compra LIDL")).isTrue();
    }

    @Test
    void matches_returnsFalseWhenNoPatternIsContained() {
        assertThat(PatternMatcher.matches(List.of("lidl"), "Mercadona")).isFalse();
    }

    @Test
    void matches_nullDescriptionIsFalse() {
        assertThat(PatternMatcher.matches(List.of("lidl"), null)).isFalse();
    }

    @Test
    void matches_ignoresBlankPatterns() {
        assertThat(PatternMatcher.matches(List.of("lidl", " "), "cualquier cosa")).isFalse();
    }
}
