package com.xroig.finance.categorization.infrastructure.persistence;

import com.xroig.finance.PostgresTestBase;
import com.xroig.finance.categories.domain.CategoryId;
import com.xroig.finance.categorization.application.CategoryRuleView;
import com.xroig.finance.categorization.domain.CategoryRule;
import com.xroig.finance.accounts.infrastructure.persistence.AccountJpaEntity;
import com.xroig.finance.categories.infrastructure.persistence.CategoryJpaEntity;
import com.xroig.finance.accounts.infrastructure.persistence.AccountJpaRepository;
import com.xroig.finance.categories.infrastructure.persistence.CategoryJpaRepository;
import com.xroig.finance.shared.domain.TransactionType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Adapter test (Level 2) against real PostgreSQL: the {@link CategoryRulePersistenceAdapter}
 * round-trip through {@link CategoryRuleJpaMapper} (the pure aggregate survives, target
 * category by id), the {@code existsByCategory} guard, and the read-side {@link
 * CategoryRuleQueryAdapter} assembling the nested category in {@link CategoryRuleView}.
 */
@Import({CategoryRulePersistenceAdapter.class, CategoryRuleJpaMapper.class, CategoryRuleQueryAdapter.class})
class CategoryRulePersistenceAdapterTest extends PostgresTestBase {

    @Autowired private CategoryRulePersistenceAdapter adapter;
    @Autowired private CategoryRuleQueryAdapter queries;
    @Autowired private TestEntityManager em;
    @Autowired private AccountJpaRepository accountRepository;
    @Autowired private CategoryJpaRepository categoryRepository;

    @Test
    void save_roundTripsThroughTheMapper() {
        CategoryId cat = new CategoryId(category("Supermercado", null).getId());

        CategoryRule saved = adapter.save(CategoryRule.create(List.of("lidl", "mercadona"), cat));

        assertThat(saved.id()).isNotNull();
        assertThat(adapter.findById(saved.id())).hasValueSatisfying(r -> {
            assertThat(r.patterns()).containsExactly("lidl", "mercadona");
            assertThat(r.categoryId()).isEqualTo(cat);
        });
    }

    @Test
    void save_existingRule_updatesInPlace() {
        CategoryId first = new CategoryId(category("Supermercado", null).getId());
        CategoryId second = new CategoryId(category("Nómina", null).getId());
        CategoryRule saved = adapter.save(CategoryRule.create(List.of("viejo"), first));

        saved.changeTo(List.of("nuevo"), second);
        CategoryRule reSaved = adapter.save(saved);

        assertThat(reSaved.id()).isEqualTo(saved.id());
        assertThat(adapter.findById(saved.id())).hasValueSatisfying(r -> {
            assertThat(r.patterns()).containsExactly("nuevo");
            assertThat(r.categoryId()).isEqualTo(second);
        });
    }

    @Test
    void delete_removesTheRow_andExistsByCategoryReflectsIt() {
        CategoryJpaEntity cat = category("Supermercado", null);
        CategoryId catId = new CategoryId(cat.getId());
        CategoryRule saved = adapter.save(CategoryRule.create(List.of("lidl"), catId));

        assertThat(adapter.existsByCategory(catId)).isTrue();
        assertThat(adapter.existsByCategory(new CategoryId(cat.getId() + 999))).isFalse();

        adapter.deleteById(saved.id());

        assertThat(adapter.findById(saved.id())).isEmpty();
        assertThat(adapter.existsByCategory(catId)).isFalse();
    }

    @Test
    void queryAdapter_assemblesNestedAccountBoundCategory() {
        AccountJpaEntity account = account("Corriente");
        CategoryJpaEntity cat = category("Supermercado", account);
        CategoryRule saved = adapter.save(CategoryRule.create(List.of("lidl"), new CategoryId(cat.getId())));

        assertThat(queries.findById(saved.id())).hasValueSatisfying(v -> {
            assertThat(v.patterns()).containsExactly("lidl");
            assertThat(v.category().id()).isEqualTo(cat.getId());
            assertThat(v.category().name()).isEqualTo("Supermercado");
            assertThat(v.category().type()).isEqualTo(TransactionType.EXPENSE);
            assertThat(v.category().account().id()).isEqualTo(account.getId());
            assertThat(v.category().account().name()).isEqualTo("Corriente");
        });
    }

    @Test
    void queryAdapter_findAll_listsTheRules() {
        CategoryId cat = new CategoryId(category("Supermercado", null).getId());
        adapter.save(CategoryRule.create(List.of("lidl"), cat));

        assertThat(queries.findAll()).extracting(CategoryRuleView::patterns).contains(List.of("lidl"));
    }

    @Test
    void save_keepsHundredsOfPatterns_wellBeyondTheOldColumnLimit() {
        CategoryId cat = new CategoryId(category("Supermercado", null).getId());
        List<String> many = IntStream.range(0, 300).mapToObj(i -> "comercio " + i).toList();

        CategoryRule saved = adapter.save(CategoryRule.create(many, cat));
        flushAndClear();

        assertThat(adapter.findById(saved.id()).orElseThrow().patterns()).isEqualTo(many);
    }

    @Test
    void save_removingAndAddingPatterns_replacesTheRows() {
        CategoryId cat = new CategoryId(category("Supermercado", null).getId());
        CategoryRule saved = adapter.save(CategoryRule.create(List.of("consum", "lidl", "spar"), cat));
        flushAndClear();

        saved.changeTo(List.of("lidl", "aldi"), cat);
        adapter.save(saved);
        flushAndClear();

        assertThat(adapter.findById(saved.id()).orElseThrow().patterns()).containsExactly("lidl", "aldi");
    }

    @Test
    void queryAdapter_findAll_isOrderedByAge_evenAfterEditingTheOldestRule() {
        CategoryId cat = new CategoryId(category("Supermercado", null).getId());
        CategoryRule oldest = adapter.save(CategoryRule.create(List.of("lidl"), cat));
        CategoryRule newest = adapter.save(CategoryRule.create(List.of("consum"), cat));
        flushAndClear();
        CategoryId other = new CategoryId(category("Hogar", null).getId());
        oldest.changeTo(List.of("lidl", "aldi"), other);
        adapter.save(oldest);
        flushAndClear();

        assertThat(queries.findAll()).extracting(CategoryRuleView::id)
                .containsExactly(oldest.id().value(), newest.id().value());
    }

    private void flushAndClear() {
        em.flush();
        em.clear();
    }

    private AccountJpaEntity account(String name) {
        AccountJpaEntity a = new AccountJpaEntity();
        a.setName(name);
        a.setType("Banco");
        a.setInitialBalance(BigDecimal.ZERO);
        return accountRepository.save(a);
    }

    private CategoryJpaEntity category(String name, AccountJpaEntity account) {
        CategoryJpaEntity c = new CategoryJpaEntity();
        c.setName(name);
        c.setType(TransactionType.EXPENSE);
        c.setColor("#000000");
        c.setAccount(account);
        return categoryRepository.save(c);
    }
}
