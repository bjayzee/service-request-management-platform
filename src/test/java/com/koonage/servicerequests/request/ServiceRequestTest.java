package com.koonage.servicerequests.request;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.Test;

import com.koonage.servicerequests.support.TestEntities;
import com.koonage.servicerequests.user.Role;

class ServiceRequestTest {

    private final ServiceRequest request = TestEntities.request(TestEntities.user(Role.CUSTOMER));

    @Test
    void newRequestIsOpenAndUnassigned() {
        assertThat(request.getStatus()).isEqualTo(RequestStatus.OPEN);
        assertThat(request.getAssignee()).isNull();
        assertThat(request.getResolvedAt()).isNull();
    }

    @Test
    void resolvedAtIsSetOnResolveClearedOnReopenAndKeptOnClose() {
        request.assignTo(TestEntities.user(Role.ADMIN));
        request.changeStatus(RequestStatus.ASSIGNED, Instant.parse("2026-12-01T10:00:00Z"));
        request.changeStatus(RequestStatus.IN_PROGRESS, Instant.parse("2026-12-01T11:00:00Z"));

        Instant resolved = Instant.parse("2026-12-02T09:00:00Z");
        request.changeStatus(RequestStatus.RESOLVED, resolved);
        assertThat(request.getResolvedAt()).isEqualTo(resolved);

        request.changeStatus(RequestStatus.IN_PROGRESS, Instant.parse("2026-12-03T09:00:00Z"));
        assertThat(request.getResolvedAt()).isNull();

        Instant resolvedAgain = Instant.parse("2026-12-04T09:00:00Z");
        request.changeStatus(RequestStatus.RESOLVED, resolvedAgain);
        request.changeStatus(RequestStatus.CLOSED, Instant.parse("2026-12-05T09:00:00Z"));
        assertThat(request.getResolvedAt()).isEqualTo(resolvedAgain);
    }

    @Test
    void forbiddenTransitionIsRejectedAndStatusUnchanged() {
        assertThatThrownBy(() -> request.changeStatus(RequestStatus.RESOLVED, Instant.now()))
                .isInstanceOf(InvalidStatusTransitionException.class)
                .hasMessageContaining("OPEN to RESOLVED");
        assertThat(request.getStatus()).isEqualTo(RequestStatus.OPEN);
    }

    @Test
    void onlyActiveAdministratorsCanBeAssigned() {
        assertThatThrownBy(() -> request.assignTo(TestEntities.user(Role.CUSTOMER)))
                .isInstanceOf(IllegalArgumentException.class);
        var inactiveAdmin = TestEntities.user(Role.ADMIN);
        inactiveAdmin.deactivate();
        assertThatThrownBy(() -> request.assignTo(inactiveAdmin)).isInstanceOf(IllegalArgumentException.class);
    }
}
