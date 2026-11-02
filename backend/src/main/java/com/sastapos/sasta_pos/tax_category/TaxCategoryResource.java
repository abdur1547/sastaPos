package com.sastapos.sasta_pos.tax_category;

import com.sastapos.sasta_pos.tax_category.dto.CreateTaxCategoryRequest;
import com.sastapos.sasta_pos.tax_category.dto.TaxCategoryDTO;
import com.sastapos.sasta_pos.tax_category.dto.UpdateTaxCategoryRequest;
import com.sastapos.sasta_pos.user.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping(value = "/api/tax-categories", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Tax Categories", description = "Statutory tax categories reference catalog (write: GLOBAL_ADMIN only)")
@SecurityRequirement(name = "bearerAuth")
public class TaxCategoryResource {

    private final TaxCategoryService taxCategoryService;

    @GetMapping
    @Operation(summary = "List statutory tax categories (read-only for store owners and cashiers)")
    public ResponseEntity<List<TaxCategoryDTO>> getAllTaxCategories(
            @RequestParam(required = false, defaultValue = "true") final Boolean isActive) {
        return ResponseEntity.ok(taxCategoryService.findAll(isActive));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get tax category by ID")
    public ResponseEntity<TaxCategoryDTO> getTaxCategory(@PathVariable final UUID id) {
        return ResponseEntity.ok(taxCategoryService.getById(id));
    }

    @PostMapping
    @ApiResponse(responseCode = "201")
    @Operation(summary = "Create a statutory tax category (GLOBAL_ADMIN only)")
    public ResponseEntity<TaxCategoryDTO> createTaxCategory(
            @AuthenticationPrincipal final User user,
            @RequestBody @Valid final CreateTaxCategoryRequest request) {
        return new ResponseEntity<>(taxCategoryService.create(user, request), HttpStatus.CREATED);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "Update tax category properties (GLOBAL_ADMIN only)")
    public ResponseEntity<TaxCategoryDTO> updateTaxCategory(
            @AuthenticationPrincipal final User user,
            @PathVariable final UUID id,
            @RequestBody @Valid final UpdateTaxCategoryRequest request) {
        return ResponseEntity.ok(taxCategoryService.update(user, id, request));
    }

    @DeleteMapping("/{id}")
    @ApiResponse(responseCode = "204")
    @Operation(summary = "Delete tax category (GLOBAL_ADMIN only)")
    public ResponseEntity<Void> deleteTaxCategory(
            @AuthenticationPrincipal final User user,
            @PathVariable final UUID id) {
        taxCategoryService.delete(user, id);
        return ResponseEntity.noContent().build();
    }

}

