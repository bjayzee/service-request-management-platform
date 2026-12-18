package com.koonage.servicerequests.request;

import com.koonage.servicerequests.common.error.ConflictException;

public class InvalidStatusTransitionException extends ConflictException {

    public InvalidStatusTransitionException(RequestStatus from, RequestStatus to) {
        super("Cannot change status from " + from + " to " + to + ". Allowed next statuses: "
                + (from.allowedNext().isEmpty() ? "none (terminal status)" : from.allowedNext()) + ".");
    }
}
