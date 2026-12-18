package com.koonage.servicerequests.administration;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.Immutable;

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

/** Append-only audit of administrative account changes (immutable here; a database trigger rejects updates). */
@Entity
@Immutable
@Table(name = "user_account_history")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AccountHistoryEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30, updatable = false)
    private AccountAction action;

    @Column(name = "from_value", length = 20, updatable = false)
    private String fromValue;

    @Column(name = "to_value", length = 20, updatable = false)
    private String toValue;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "changed_by", nullable = false, updatable = false)
    private User changedBy;

    @Column(length = 1000, updatable = false)
    private String comment;

    @Column(name = "changed_at", nullable = false, updatable = false)
    private Instant changedAt;

    public AccountHistoryEntry(UUID userId, AccountAction action, String fromValue, String toValue, User changedBy,
            String comment, Instant changedAt) {
        this.userId = userId;
        this.action = action;
        this.fromValue = fromValue;
        this.toValue = toValue;
        this.changedBy = changedBy;
        this.comment = comment;
        this.changedAt = changedAt;
    }
}
