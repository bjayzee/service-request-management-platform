package com.koonage.servicerequests.category;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.koonage.servicerequests.common.security.CurrentUser;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/categories")
@Tag(name = "Categories", description = "Request categories (reference data)")
public class CategoryController {

    private final CategoryService categoryService;

    public CategoryController(CategoryService categoryService) {
        this.categoryService = categoryService;
    }

    @GetMapping
    @Operation(summary = "List active request categories",
            description = "Administrators can list inactive categories too with GET /api/v1/admin/categories.")
    public List<CategoryResponse> list() {
        return categoryService.listActive();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a request category (ADMIN)",
            description = "The category is active immediately and can be used for new requests. Names are "
                    + "trimmed and must be unique regardless of case.")
    @ApiResponse(responseCode = "201", description = "Category created")
    @ApiResponse(responseCode = "409", description = "A category with this name already exists")
    public AdminCategoryResponse create(@Valid @RequestBody CategoryNameRequest body,
            Authentication authentication) {
        return categoryService.create(CurrentUser.from(authentication), body);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "Rename a request category (ADMIN)",
            description = "The new name is shown on existing requests too. Changing only the letter case is allowed.")
    @ApiResponse(responseCode = "200", description = "Category renamed")
    @ApiResponse(responseCode = "404", description = "Category not found")
    @ApiResponse(responseCode = "409", description = "Another category already has this name")
    public AdminCategoryResponse rename(@PathVariable Long id, @Valid @RequestBody CategoryNameRequest body,
            Authentication authentication) {
        return categoryService.rename(CurrentUser.from(authentication), id, body);
    }

    @PatchMapping("/{id}/active")
    @Operation(summary = "Deactivate or reactivate a request category (ADMIN)",
            description = "An inactive category is hidden from GET /api/v1/categories and cannot be used for new "
                    + "requests. Existing requests keep it and can still be filtered by it. Setting the current "
                    + "state is a no-op.")
    @ApiResponse(responseCode = "200", description = "State changed (or already set)")
    @ApiResponse(responseCode = "404", description = "Category not found")
    public AdminCategoryResponse changeActive(@PathVariable Long id, @Valid @RequestBody CategoryActiveRequest body,
            Authentication authentication) {
        return categoryService.changeActive(CurrentUser.from(authentication), id, body);
    }
}
