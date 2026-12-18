package com.koonage.servicerequests.request;

import java.time.Instant;
import java.util.UUID;

import com.koonage.servicerequests.category.Category;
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
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "service_requests")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ServiceRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 150)
    private String title;

    @Column(nullable = false, length = 5000)
    private String description;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Priority priority;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RequestStatus status;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "customer_id", nullable = false, updatable = false)
    private User customer;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assignee_id")
    private User assignee;

    /** Optimistic lock: concurrent modifications fail instead of silently overwriting each other. */
    @Version
    @Column(nullable = false)
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    public ServiceRequest(String title, String description, Category category, Priority priority, User customer) {
        this.title = title;
        this.description = description;
        this.category = category;
        this.priority = priority;
        this.customer = customer;
        this.status = RequestStatus.OPEN;
    }

    /**
     * Applies a status transition, enforcing the state machine. {@code resolvedAt} is set on entering RESOLVED and
     * cleared when a resolved request is reopened; the original resolution remains in the status history.
     */
    public void changeStatus(RequestStatus next, Instant now) {
        if (!status.canTransitionTo(next)) {
            throw new InvalidStatusTransitionException(status, next);
        }
        if (next == RequestStatus.RESOLVED) {
            resolvedAt = now;
        }
        else if (status == RequestStatus.RESOLVED && next == RequestStatus.IN_PROGRESS) {
            resolvedAt = null;
        }
        status = next;
    }

    /** Sets the assignee; the caller validates that the assignee is an active administrator. */
    public void assignTo(User administrator) {
        if (!administrator.isActiveAdmin()) {
            throw new IllegalArgumentException("Only active administrators can be assigned");
        }
        this.assignee = administrator;
    }

    public boolean isOwnedBy(UUID userId) {
        return customer.getId().equals(userId);
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }
}
