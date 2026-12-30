package com.xroig.finance.imports.domain;

import com.xroig.finance.shared.domain.TransactionType;

import java.util.List;

/**
 * Outbound port: the auto-categorization rules the import applies to rows without an
 * explicit category column. Each rule carries its target category's type and scope so
 * the use case can filter by the row's type/account before matching the patterns.
 * Bridged to the categorization context.
 */
public interface RuleDirectory {

    List<ImportRule> all();

    /** A rule as the import sees it: the patterns and the target category's id/type/scope. */
    record ImportRule(List<String> patterns, long categoryId, TransactionType categoryType, Long categoryAccountId) {
    }
}
