package com.koonage.servicerequests.history;

import java.util.List;
import java.util.UUID;

import org.springframework.data.repository.Repository;

/** Insert and read only: no update or delete operations are exposed. */
public interface StatusHistoryRepository extends Repository<StatusHistoryEntry, Long> {

    StatusHistoryEntry save(StatusHistoryEntry entry);

    List<StatusHistoryEntry> findByRequestIdOrderByChangedAtAscIdAsc(UUID requestId);
}
