package com.koonage.servicerequests.dashboard;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/api/v1/admin/dashboard")
@Tag(name = "Administration")
public class DashboardController {

    private final DashboardService dashboardService;

    public DashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping
    @Operation(summary = "Dashboard aggregates (ADMIN)",
            description = "Total requests, counts by status, priority and category, and pending (OPEN, ASSIGNED, "
                    + "IN_PROGRESS, ON_HOLD), resolved (RESOLVED, CLOSED) and cancelled totals.")
    public DashboardResponse dashboard() {
        return dashboardService.dashboard();
    }
}
