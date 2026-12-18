package com.koonage.servicerequests.request;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

public interface ServiceRequestRepository
        extends JpaRepository<ServiceRequest, UUID>, JpaSpecificationExecutor<ServiceRequest> {

    /** Ownership-scoped lookup used for customers. */
    Optional<ServiceRequest> findByIdAndCustomerId(UUID id, UUID customerId);

    boolean existsByIdAndCustomerId(UUID id, UUID customerId);

    long countByAssigneeIdAndStatusIn(UUID assigneeId, Collection<RequestStatus> statuses);

    /** Customer search: always restricted to the customer's own requests, whatever filters are supplied. */
    default Page<ServiceRequest> searchOwnedBy(UUID customerId, RequestSearchCriteria criteria, Pageable pageable) {
        return findAll(ServiceRequestSpecifications.ownedBy(customerId)
                .and(ServiceRequestSpecifications.matching(criteria)), pageable);
    }

    /** Administrator search across all requests. */
    default Page<ServiceRequest> searchAll(RequestSearchCriteria criteria, Pageable pageable) {
        return findAll(ServiceRequestSpecifications.matching(criteria), pageable);
    }

    @Query("select r.status as status, count(r) as total from ServiceRequest r group by r.status")
    List<StatusCount> countByStatus();

    @Query("select r.priority as priority, count(r) as total from ServiceRequest r group by r.priority")
    List<PriorityCount> countByPriority();

    @Query("""
            select c.id as categoryId, c.name as categoryName, count(r) as total
            from ServiceRequest r join r.category c
            group by c.id, c.name
            order by c.name""")
    List<CategoryCount> countByCategory();

    interface StatusCount {
        RequestStatus getStatus();

        long getTotal();
    }

    interface PriorityCount {
        Priority getPriority();

        long getTotal();
    }

    interface CategoryCount {
        Long getCategoryId();

        String getCategoryName();

        long getTotal();
    }
}
