package com.xroig.finance.categorization.infrastructure.web;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * Inbound web DTO for creating/editing a category rule. Bean validation rejects an empty
 * pattern list or a missing category with 400; an unknown category is a domain validation
 * (→ 400 via {@code DomainExceptionHandler}). The patterns are cleaned up (and their
 * length checked) by the aggregate.
 */
public record CategoryRuleRequest(@NotEmpty List<String> patterns, @NotNull Long categoryId) {
}
