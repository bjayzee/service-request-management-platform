package com.koonage.servicerequests.request;

import static com.koonage.servicerequests.request.RequestStatus.ASSIGNED;
import static com.koonage.servicerequests.request.RequestStatus.CANCELLED;
import static com.koonage.servicerequests.request.RequestStatus.CLOSED;
import static com.koonage.servicerequests.request.RequestStatus.IN_PROGRESS;
import static com.koonage.servicerequests.request.RequestStatus.ON_HOLD;
import static com.koonage.servicerequests.request.RequestStatus.OPEN;
import static com.koonage.servicerequests.request.RequestStatus.RESOLVED;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class RequestStatusTest {

    /** The transition table from the specification, written out independently of the implementation. */
    private static final Map<RequestStatus, Set<RequestStatus>> SPEC = Map.of(
            OPEN, Set.of(ASSIGNED, CANCELLED),
            ASSIGNED, Set.of(IN_PROGRESS, CANCELLED),
            IN_PROGRESS, Set.of(ON_HOLD, RESOLVED),
            ON_HOLD, Set.of(IN_PROGRESS),
            RESOLVED, Set.of(IN_PROGRESS, CLOSED),
            CLOSED, Set.of(),
            CANCELLED, Set.of());

    static Stream<Arguments> everyPair() {
        return Arrays.stream(RequestStatus.values())
                .flatMap(from -> Arrays.stream(RequestStatus.values()).map(to -> Arguments.of(from, to)));
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @MethodSource("everyPair")
    void transitionIsAllowedExactlyWhenTheSpecificationAllowsIt(RequestStatus from, RequestStatus to) {
        assertThat(from.canTransitionTo(to)).isEqualTo(SPEC.get(from).contains(to));
    }

    @Test
    void onlyClosedAndCancelledAreTerminal() {
        assertThat(EnumSet.allOf(RequestStatus.class).stream().filter(RequestStatus::isTerminal))
                .containsExactlyInAnyOrder(CLOSED, CANCELLED);
    }

    @Test
    void dashboardGroupsAreDisjointAndCoverEveryStatus() {
        Set<RequestStatus> union = EnumSet.noneOf(RequestStatus.class);
        union.addAll(RequestStatus.PENDING);
        union.addAll(RequestStatus.RESOLVED_GROUP);
        union.addAll(RequestStatus.CANCELLED_GROUP);
        assertThat(union).containsExactlyInAnyOrder(RequestStatus.values());
        assertThat(RequestStatus.PENDING.size() + RequestStatus.RESOLVED_GROUP.size()
                + RequestStatus.CANCELLED_GROUP.size()).isEqualTo(RequestStatus.values().length);
    }
}
