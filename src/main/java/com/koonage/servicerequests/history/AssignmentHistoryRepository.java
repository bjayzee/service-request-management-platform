package com.koonage.servicerequests.history;

import java.util.List;
import java.util.UUID;

import org.springframework.data.repository.Repository;

/** Insert and read only: no update or delete operations are exposed. */
public interface AssignmentHistoryRepository extends Repository<AssignmentHistoryEntry, Long> {

    AssignmentHistoryEntry save(AssignmentHistoryEntry entry);

    List<AssignmentHistoryEntry> findByRequestIdOrderByAssignedAtAscIdAsc(UUID requestId);
}
