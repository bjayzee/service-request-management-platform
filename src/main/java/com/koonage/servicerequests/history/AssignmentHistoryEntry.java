package com.koonage.servicerequests.history;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.Immutable;

import com.koonage.servicerequests.user.User;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
@Table(name = "request_assignment_history")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AssignmentHistoryEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "request_id", nullable = false, updatable = false)
    private UUID requestId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "previous_assignee_id", updatable = false)
    private User previousAssignee;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "new_assignee_id", updatable = false)
    private User newAssignee;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "assigned_by", nullable = false, updatable = false)
    private User assignedBy;

    @Column(length = 1000, updatable = false)
    private String comment;

    @Column(name = "assigned_at", nullable = false, updatable = false)
    private Instant assignedAt;

    public AssignmentHistoryEntry(UUID requestId, User previousAssignee, User newAssignee, User assignedBy,
            String comment, Instant assignedAt) {
        this.requestId = requestId;
        this.previousAssignee = previousAssignee;
        this.newAssignee = newAssignee;
        this.assignedBy = assignedBy;
        this.comment = comment;
        this.assignedAt = assignedAt;
    }
}
