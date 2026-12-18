package com.koonage.servicerequests.administration;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

public interface AdminInvitationRepository
        extends JpaRepository<AdminInvitation, UUID>, JpaSpecificationExecutor<AdminInvitation> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from AdminInvitation i where i.tokenHash = :tokenHash")
    Optional<AdminInvitation> findByTokenHashForUpdate(@Param("tokenHash") String tokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from AdminInvitation i where i.email = :email and i.acceptedAt is null and i.revokedAt is null")
    Optional<AdminInvitation> findOpenByEmailForUpdate(@Param("email") String email);

    static Specification<AdminInvitation> withStatus(InvitationStatus status, Instant now) {
        return (root, query, cb) -> switch (status) {
            case ACCEPTED -> cb.isNotNull(root.get("acceptedAt"));
            case REVOKED -> cb.isNotNull(root.get("revokedAt"));
            case PENDING -> cb.and(cb.isNull(root.get("acceptedAt")), cb.isNull(root.get("revokedAt")),
                    cb.greaterThan(root.get("expiresAt"), now));
            case EXPIRED -> cb.and(cb.isNull(root.get("acceptedAt")), cb.isNull(root.get("revokedAt")),
                    cb.lessThanOrEqualTo(root.get("expiresAt"), now));
        };
    }
}
