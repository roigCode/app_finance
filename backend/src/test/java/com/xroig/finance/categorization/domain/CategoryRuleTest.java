package com.xroig.finance.categorization.domain;

import com.xroig.finance.categories.domain.CategoryId;
import com.xroig.finance.shared.domain.ValidationException;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Pure-domain tests for the {@link CategoryRule} aggregate: the pattern-list invariants
 * (trimmed, at least one, no duplicates, bounded length each), identity rules and the
 * matching behaviour delegated to {@link PatternMatcher}.
 */
class CategoryRuleTest {

    private final CategoryId target = new CategoryId(10L);

    @Test
    void create_trimsEachPatternAndKeepsTheOrder() {
        CategoryRule rule = CategoryRule.create(List.of("  lidl", "mercadona  "), target);
        assertThat(rule.patterns()).containsExactly("lidl", "mercadona");
        assertThat(rule.id()).isNull();
        assertThat(rule.categoryId()).isEqualTo(target);
    }

    @Test
    void create_ignoresBlankPatterns() {
        CategoryRule rule = CategoryRule.create(Arrays.asList("lidl", "  ", null), target);
        assertThat(rule.patterns()).containsExactly("lidl");
    }

    @Test
    void create_ignoresDuplicates_caseAndAccentInsensitive_keepingTheFirst() {
        CategoryRule rule = CategoryRule.create(List.of("Nómina", "lidl", "NOMINA", "lidl"), target);
        assertThat(rule.patterns()).containsExactly("Nómina", "lidl");
    }

    @Test
    void create_withoutAnyUsablePattern_isRejected() {
        assertThatThrownBy(() -> CategoryRule.create(List.of("   "), target))
                .isInstanceOf(ValidationException.class)
                .hasMessage("La regla necesita al menos una palabra");
        assertThatThrownBy(() -> CategoryRule.create(List.of(), target))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> CategoryRule.create(null, target))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    void create_limitsTheLengthOfEachPattern_notOfTheList() {
        String longest = "a".repeat(255);
        assertThat(CategoryRule.create(List.of(longest, "b".repeat(255)), target).patterns()).hasSize(2);
        assertThatThrownBy(() -> CategoryRule.create(List.of(longest + "a"), target))
                .isInstanceOf(ValidationException.class)
                .hasMessage("Cada palabra de la regla puede tener como máximo 255 caracteres");
    }

    @Test
    void changeTo_replacesPatternsAndCategory() {
        CategoryRule rule = CategoryRule.rehydrate(new CategoryRuleId(1L), List.of("viejo"), target);
        rule.changeTo(List.of("  nuevo  "), new CategoryId(20L));
        assertThat(rule.patterns()).containsExactly("nuevo");
        assertThat(rule.categoryId()).isEqualTo(new CategoryId(20L));
    }

    @Test
    void rehydrate_requiresIdentity() {
        assertThatThrownBy(() -> CategoryRule.rehydrate(null, List.of("lidl"), target))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void categoryRuleId_rejectsNull() {
        assertThatThrownBy(() -> new CategoryRuleId(null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void matches_anyPattern() {
        CategoryRule rule = CategoryRule.create(List.of("nomina", "lidl"), target);
        assertThat(rule.matches("Nómina de junio")).isTrue();
        assertThat(rule.matches("LIDL")).isTrue();
        assertThat(rule.matches("Pago farmacia")).isFalse();
    }
}
