package com.koonage.servicerequests.category;

import java.time.Instant;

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

/** Append-only audit of category changes (immutable here; a database trigger rejects updates and deletes). */
@Entity
@Immutable
@Table(name = "category_history")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CategoryHistoryEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "category_id", nullable = false, updatable = false)
    private Long categoryId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private CategoryAction action;

    @Column(name = "from_value", length = 100, updatable = false)
    private String fromValue;

    @Column(name = "to_value", length = 100, updatable = false)
    private String toValue;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "changed_by", nullable = false, updatable = false)
    private User changedBy;

    @Column(length = 1000, updatable = false)
    private String comment;

    @Column(name = "changed_at", nullable = false, updatable = false)
    private Instant changedAt;

    public CategoryHistoryEntry(Long categoryId, CategoryAction action, String fromValue, String toValue,
            User changedBy, String comment, Instant changedAt) {
        this.categoryId = categoryId;
        this.action = action;
        this.fromValue = fromValue;
        this.toValue = toValue;
        this.changedBy = changedBy;
        this.comment = comment;
        this.changedAt = changedAt;
    }
}
