package com.koonage.servicerequests.history;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.koonage.servicerequests.request.event.RequestAssignmentChangedEvent;
import com.koonage.servicerequests.request.event.RequestStatusChangedEvent;
import com.koonage.servicerequests.user.UserRepository;

/**
 * Writes audit rows for request changes. Deliberately a plain synchronous {@link EventListener} that requires the
 * publisher's transaction: the history row is part of the same unit of work as the change it records. Do not make
 * this asynchronous or a {@code @TransactionalEventListener}.
 */
@Component
class HistoryRecorder {

    private final StatusHistoryRepository statusHistory;
    private final AssignmentHistoryRepository assignmentHistory;
    private final UserRepository users;

    HistoryRecorder(StatusHistoryRepository statusHistory, AssignmentHistoryRepository assignmentHistory,
            UserRepository users) {
        this.statusHistory = statusHistory;
        this.assignmentHistory = assignmentHistory;
        this.users = users;
    }

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void on(RequestStatusChangedEvent event) {
        statusHistory.save(new StatusHistoryEntry(event.requestId(), event.fromStatus(), event.toStatus(),
                users.getReferenceById(event.actorId()), event.comment(), event.occurredAt()));
    }

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void on(RequestAssignmentChangedEvent event) {
        assignmentHistory.save(new AssignmentHistoryEntry(event.requestId(),
                event.previousAssigneeId() == null ? null : users.getReferenceById(event.previousAssigneeId()),
                event.newAssigneeId() == null ? null : users.getReferenceById(event.newAssigneeId()),
                users.getReferenceById(event.actorId()), event.comment(), event.occurredAt()));
    }
}
