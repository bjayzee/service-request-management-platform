package com.koonage.servicerequests.history;

import java.util.List;
import java.util.UUID;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.koonage.servicerequests.common.security.CurrentUser;
import com.koonage.servicerequests.history.dto.AssignmentHistoryResponse;
import com.koonage.servicerequests.history.dto.StatusHistoryResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/api/v1/requests/{id}")
@Tag(name = "Service requests")
public class HistoryController {

    private final HistoryService historyService;

    public HistoryController(HistoryService historyService) {
        this.historyService = historyService;
    }

    @GetMapping("/history")
    @Operation(summary = "Get the status history of a request, oldest first (owner or ADMIN)")
    @ApiResponse(responseCode = "200", description = "Status history")
    @ApiResponse(responseCode = "404", description = "Not found, or owned by another customer")
    public List<StatusHistoryResponse> statusHistory(@PathVariable UUID id, Authentication authentication) {
        return historyService.statusHistory(CurrentUser.from(authentication), id);
    }

    @GetMapping("/assignment-history")
    @Operation(summary = "Get the assignment history of a request, oldest first (owner or ADMIN)")
    @ApiResponse(responseCode = "200", description = "Assignment history")
    @ApiResponse(responseCode = "404", description = "Not found, or owned by another customer")
    public List<AssignmentHistoryResponse> assignmentHistory(@PathVariable UUID id, Authentication authentication) {
        return historyService.assignmentHistory(CurrentUser.from(authentication), id);
    }
}
