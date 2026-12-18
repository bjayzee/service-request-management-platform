package com.koonage.servicerequests.history;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.Immutable;

import com.koonage.servicerequests.request.RequestStatus;
import com.koonage.servicerequests.user.User;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Append-only: immutable in Hibernate and protected by an UPDATE/DELETE trigger in the database. */
@Entity
@Immutable
@Table(name = "request_status_history")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StatusHistoryEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "request_id", nullable = false, updatable = false)
    private UUID requestId;

    @Enumerated(EnumType.STRING)
    @Column(name = "from_status", length = 20, updatable = false)
    private RequestStatus fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "to_status", nullable = false, length = 20, updatable = false)
    private RequestStatus toStatus;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "changed_by", nullable = false, updatable = false)
    private User changedBy;

    @Column(length = 1000, updatable = false)
    private String comment;

    @Column(name = "changed_at", nullable = false, updatable = false)
    private Instant changedAt;

    public StatusHistoryEntry(UUID requestId, RequestStatus fromStatus, RequestStatus toStatus, User changedBy,
            String comment, Instant changedAt) {
        this.requestId = requestId;
        this.fromStatus = fromStatus;
        this.toStatus = toStatus;
        this.changedBy = changedBy;
        this.comment = comment;
        this.changedAt = changedAt;
    }
}
