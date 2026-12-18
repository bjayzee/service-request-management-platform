package com.koonage.servicerequests.request;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.hibernate.query.criteria.HibernateCriteriaBuilder;
import org.springframework.data.jpa.domain.Specification;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;

final class ServiceRequestSpecifications {

    private ServiceRequestSpecifications() {
    }

    static Specification<ServiceRequest> ownedBy(UUID customerId) {
        return (root, query, cb) -> cb.equal(root.get("customer").get("id"), customerId);
    }

    static Specification<ServiceRequest> matching(RequestSearchCriteria criteria) {
        List<Specification<ServiceRequest>> filters = new ArrayList<>();
        if (criteria.status() != null) {
            filters.add((root, query, cb) -> cb.equal(root.get("status"), criteria.status()));
        }
        if (criteria.categoryId() != null) {
            filters.add((root, query, cb) -> cb.equal(root.get("category").get("id"), criteria.categoryId()));
        }
        if (criteria.priority() != null) {
            filters.add((root, query, cb) -> cb.equal(root.get("priority"), criteria.priority()));
        }
        if (criteria.assigneeId() != null) {
            filters.add((root, query, cb) -> cb.equal(root.get("assignee").get("id"), criteria.assigneeId()));
        }
        if (criteria.createdFrom() != null) {
            filters.add((root, query, cb) -> cb.greaterThanOrEqualTo(root.get("createdAt"), criteria.createdFrom()));
        }
        if (criteria.createdTo() != null) {
            filters.add((root, query, cb) -> cb.lessThan(root.get("createdAt"), criteria.createdTo()));
        }
        if (criteria.keywords() != null && !criteria.keywords().isBlank()) {
            // sr_search_matches is a SQL function defined in the V1 migration; it is inlined by PostgreSQL so the
            // GIN full-text index on title and description is used. The keywords are bound as a parameter.
            filters.add((root, query, cb) -> cb.isTrue(cb.function("sr_search_matches", Boolean.class,
                    root.get("title"), root.get("description"), bound(cb, criteria.keywords().strip()))));
        }
        return Specification.allOf(filters);
    }

    private static Expression<String> bound(CriteriaBuilder cb, String value) {
        return cb instanceof HibernateCriteriaBuilder hibernate ? hibernate.value(value) : cb.literal(value);
    }
}
