package com.koonage.servicerequests.category;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/api/v1/admin/categories")
@Tag(name = "Administration")
public class AdminCategoryController {

    private final CategoryService categoryService;

    public AdminCategoryController(CategoryService categoryService) {
        this.categoryService = categoryService;
    }

    @GetMapping
    @Operation(summary = "List all categories, including inactive ones (ADMIN)")
    public List<AdminCategoryResponse> list() {
        return categoryService.listAll();
    }

    @GetMapping("/{id}/history")
    @Operation(summary = "Change history of a category, oldest first (ADMIN)",
            description = "Creation, renames, deactivation and reactivation, with who made each change. Categories "
                    + "seeded by the initial migration have no CREATED entry.")
    @ApiResponse(responseCode = "200", description = "Category history")
    @ApiResponse(responseCode = "404", description = "Category not found")
    public List<CategoryHistoryResponse> history(@PathVariable Long id) {
        return categoryService.history(id);
    }
}
