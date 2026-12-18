package com.koonage.servicerequests.category;

import java.util.List;

import org.springframework.data.repository.Repository;

/** Insert and read only. */
public interface CategoryHistoryRepository extends Repository<CategoryHistoryEntry, Long> {

    CategoryHistoryEntry save(CategoryHistoryEntry entry);

    List<CategoryHistoryEntry> findByCategoryIdOrderByChangedAtAscIdAsc(Long categoryId);
}
