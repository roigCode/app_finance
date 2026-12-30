package com.xroig.finance.categorization.domain;

import com.xroig.finance.shared.domain.TextNormalizer;

import java.util.Collection;

/**
 * Domain service for the categorization matching rule, shared by the recategorization
 * use case and the import. A list of patterns matches a description when <b>any</b>
 * non-blank pattern is contained in it, comparing without case or accents
 * ({@link TextNormalizer}).
 */
public final class PatternMatcher {

    private PatternMatcher() {
    }

    public static boolean matches(Collection<String> patterns, String description) {
        if (description == null) {
            return false;
        }
        String normalized = TextNormalizer.normalize(description);
        return patterns.stream()
                .map(TextNormalizer::normalize)
                .filter(p -> !p.isBlank())
                .anyMatch(normalized::contains);
    }
}
