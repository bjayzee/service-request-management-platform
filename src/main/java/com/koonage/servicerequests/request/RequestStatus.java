package com.koonage.servicerequests.request;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/** Service request lifecycle and its allowed transitions (the state machine of section 4.2). */
public enum RequestStatus {
    OPEN,
    ASSIGNED,
    IN_PROGRESS,
    ON_HOLD,
    RESOLVED,
    CLOSED,
    CANCELLED;

    private static final Map<RequestStatus, Set<RequestStatus>> TRANSITIONS = new EnumMap<>(RequestStatus.class);

    static {
        TRANSITIONS.put(OPEN, EnumSet.of(ASSIGNED, CANCELLED));
        TRANSITIONS.put(ASSIGNED, EnumSet.of(IN_PROGRESS, CANCELLED));
        TRANSITIONS.put(IN_PROGRESS, EnumSet.of(ON_HOLD, RESOLVED));
        TRANSITIONS.put(ON_HOLD, EnumSet.of(IN_PROGRESS));
        TRANSITIONS.put(RESOLVED, EnumSet.of(IN_PROGRESS, CLOSED));
        TRANSITIONS.put(CLOSED, EnumSet.noneOf(RequestStatus.class));
        TRANSITIONS.put(CANCELLED, EnumSet.noneOf(RequestStatus.class));
    }

    /** Dashboard groups: mutually exclusive and together covering every status. */
    public static final Set<RequestStatus> PENDING = Collections.unmodifiableSet(
            EnumSet.of(OPEN, ASSIGNED, IN_PROGRESS, ON_HOLD));
    public static final Set<RequestStatus> RESOLVED_GROUP = Collections.unmodifiableSet(EnumSet.of(RESOLVED, CLOSED));
    /** Statuses in which a request is assigned and still needs work from its assignee. */
    public static final Set<RequestStatus> ASSIGNED_WORK = Collections.unmodifiableSet(
            EnumSet.of(ASSIGNED, IN_PROGRESS, ON_HOLD, RESOLVED));
    public static final Set<RequestStatus> CANCELLED_GROUP = Collections.unmodifiableSet(EnumSet.of(CANCELLED));

    public boolean canTransitionTo(RequestStatus next) {
        return TRANSITIONS.get(this).contains(next);
    }

    public Set<RequestStatus> allowedNext() {
        return Collections.unmodifiableSet(TRANSITIONS.get(this));
    }

    public boolean isTerminal() {
        return TRANSITIONS.get(this).isEmpty();
    }
}
