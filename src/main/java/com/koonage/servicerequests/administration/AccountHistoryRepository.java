package com.koonage.servicerequests.administration;

import java.util.List;
import java.util.UUID;

import org.springframework.data.repository.Repository;

/** Insert and read only. */
public interface AccountHistoryRepository extends Repository<AccountHistoryEntry, Long> {

    AccountHistoryEntry save(AccountHistoryEntry entry);

    List<AccountHistoryEntry> findByUserIdOrderByChangedAtAscIdAsc(UUID userId);
}
