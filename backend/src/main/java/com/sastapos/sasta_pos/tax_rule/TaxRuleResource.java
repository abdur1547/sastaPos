package com.sastapos.sasta_pos.tax_rule;

import com.sastapos.sasta_pos.tax_rule.dto.CreateTaxRuleRequest;
import com.sastapos.sasta_pos.tax_rule.dto.TaxRuleDTO;
import com.sastapos.sasta_pos.tax_rule.dto.UpdateTaxRuleRequest;
import com.sastapos.sasta_pos.user.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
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
@RequestMapping(value = "/api/tax-rules", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Tax Rules", description = "Versioned statutory tax rules and calculation rates engine (write: GLOBAL_ADMIN only)")
@SecurityRequirement(name = "bearerAuth")
public class TaxRuleResource {

    private final TaxRuleService taxRuleService;

    @GetMapping("/current")
    @Operation(summary = "Get currently active statutory tax rules and rates (read-only for store staff)")
    public ResponseEntity<List<TaxRuleDTO>> getCurrentTaxRules() {
        return ResponseEntity.ok(taxRuleService.getCurrentRules());
    }

    @GetMapping
    @Operation(summary = "Get statutory tax rules, optionally effective as of a historical date")
    public ResponseEntity<List<TaxRuleDTO>> getTaxRules(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) final LocalDate asOf) {
        return ResponseEntity.ok(taxRuleService.getRules(asOf));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get statutory tax rule by ID")
    public ResponseEntity<TaxRuleDTO> getTaxRule(@PathVariable final UUID id) {
        return ResponseEntity.ok(taxRuleService.getById(id));
    }

    @PostMapping
    @ApiResponse(responseCode = "201")
    @Operation(summary = "Create or version a statutory tax rule (GLOBAL_ADMIN only)")
    public ResponseEntity<TaxRuleDTO> createTaxRule(
            @AuthenticationPrincipal final User user,
            @RequestBody @Valid final CreateTaxRuleRequest request) {
        return new ResponseEntity<>(taxRuleService.create(user, request), HttpStatus.CREATED);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "Update statutory tax rule properties or effective date range (GLOBAL_ADMIN only)")
    public ResponseEntity<TaxRuleDTO> updateTaxRule(
            @AuthenticationPrincipal final User user,
            @PathVariable final UUID id,
            @RequestBody @Valid final UpdateTaxRuleRequest request) {
        return ResponseEntity.ok(taxRuleService.update(user, id, request));
    }

    @DeleteMapping("/{id}")
    @ApiResponse(responseCode = "204")
    @Operation(summary = "Delete statutory tax rule (GLOBAL_ADMIN only)")
    public ResponseEntity<Void> deleteTaxRule(
            @AuthenticationPrincipal final User user,
            @PathVariable final UUID id) {
        taxRuleService.delete(user, id);
        return ResponseEntity.noContent().build();
    }

}

