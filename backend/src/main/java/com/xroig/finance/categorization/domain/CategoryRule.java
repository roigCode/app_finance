package com.xroig.finance.categorization.domain;

import com.xroig.finance.categories.domain.CategoryId;
import com.xroig.finance.shared.domain.TextNormalizer;
import com.xroig.finance.shared.domain.ValidationException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Category-rule aggregate root: a list of text patterns that auto-assigns a target category to
 * movements that arrive without one. Pure of any framework or persistence concern; the
 * target category is referenced by identity ({@link CategoryId}).
 *
 * <p>Invariants kept here: there is at least one pattern; each one is trimmed, non-blank and
 * at most {@value #MAX_PATTERN_LENGTH} characters long; and none is repeated (ignoring case
 * and accents, as the matching does). The number of patterns is unbounded. The matching behaviour ({@link #matches(String)}) is delegated to the {@link PatternMatcher}
 * domain service so the import and the recategorization match identically. Which category
 * the rule targets — its type, account scope and the fallback it pulls from — is resolved
 * by the application service, never by navigating objects.
 */
public class CategoryRule {

    static final int MAX_PATTERN_LENGTH = 255;

    private final CategoryRuleId id;
    private List<String> patterns;
    private CategoryId categoryId;

    private CategoryRule(CategoryRuleId id, List<String> patterns, CategoryId categoryId) {
        this.id = id;
        this.patterns = requirePatterns(patterns);
        this.categoryId = Objects.requireNonNull(categoryId, "categoryId");
    }

    /** Factory for a new rule (identity assigned on persist); cleans up the patterns. */
    public static CategoryRule create(List<String> patterns, CategoryId categoryId) {
        return new CategoryRule(null, patterns, categoryId);
    }

    /** Rebuilds a persisted rule (identity present), from the persistence adapter. */
    public static CategoryRule rehydrate(CategoryRuleId id, List<String> patterns, CategoryId categoryId) {
        if (id == null) {
            throw new IllegalArgumentException("Una regla rehidratada necesita identidad");
        }
        return new CategoryRule(id, patterns, categoryId);
    }

    /** Re-applies the editable fields (patterns + target category), re-checking the invariants. */
    public void changeTo(List<String> patterns, CategoryId categoryId) {
        this.patterns = requirePatterns(patterns);
        this.categoryId = Objects.requireNonNull(categoryId, "categoryId");
    }

    /** Whether any of this rule's patterns matches the given description (case/accent-insensitive). */
    public boolean matches(String description) {
        return PatternMatcher.matches(patterns, description);
    }

    public CategoryRuleId id() {
        return id;
    }

    public List<String> patterns() {
        return patterns;
    }

    public CategoryId categoryId() {
        return categoryId;
    }

    private static List<String> requirePatterns(List<String> patterns) {
        Map<String, String> unique = new LinkedHashMap<>();
        for (String pattern : patterns == null ? List.<String>of() : patterns) {
            String normalized = pattern == null ? "" : TextNormalizer.normalize(pattern);
            if (!normalized.isBlank()) {
                unique.putIfAbsent(normalized, requireLength(pattern.trim()));
            }
        }
        if (unique.isEmpty()) {
            throw new ValidationException("La regla necesita al menos una palabra");
        }
        return List.copyOf(unique.values());
    }

    private static String requireLength(String pattern) {
        if (pattern.length() > MAX_PATTERN_LENGTH) {
            throw new ValidationException("Cada palabra de la regla puede tener como máximo "
                    + MAX_PATTERN_LENGTH + " caracteres");
        }
        return pattern;
    }
}
