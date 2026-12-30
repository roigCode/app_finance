package com.xroig.finance.categorization.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * Spring Data repository over {@link CategoryRuleJpaEntity}; an implementation detail of
 * the categorization adapters and the categories delete-guard.
 */
public interface CategoryRuleJpaRepository extends JpaRepository<CategoryRuleJpaEntity, Long> {

    /** Oldest first: the order that decides which rule wins when several match. */
    List<CategoryRuleJpaEntity> findAllByOrderByIdAsc();

    boolean existsByCategoryId(Long categoryId);
}
