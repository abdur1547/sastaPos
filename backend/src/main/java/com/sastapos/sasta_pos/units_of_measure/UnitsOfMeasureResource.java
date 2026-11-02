package com.sastapos.sasta_pos.units_of_measure;

import com.sastapos.sasta_pos.product.dto.PageResponse;
import com.sastapos.sasta_pos.units_of_measure.dto.CreateUnitsOfMeasureRequest;
import com.sastapos.sasta_pos.units_of_measure.dto.UnitsOfMeasureDTO;
import com.sastapos.sasta_pos.units_of_measure.dto.UpdateUnitsOfMeasureRequest;
import com.sastapos.sasta_pos.user.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.OffsetDateTime;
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
@RequestMapping(value = "/api/units-of-measure", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Units of measure", description = "Statutory FBR units of measure and wholesale packaging conversions (write: GLOBAL_ADMIN only)")
@SecurityRequirement(name = "bearerAuth")
public class UnitsOfMeasureResource {

    private final UnitsOfMeasureService unitsOfMeasureService;

    @GetMapping
    @Operation(summary = "List units of measure (search, statutory FBR filters, pagination, sorting)")
    public ResponseEntity<PageResponse<UnitsOfMeasureDTO>> getAllUnitsOfMeasure(
            @RequestParam(required = false) final String search,
            @RequestParam(required = false) final String name,
            @RequestParam(required = false) final String code,
            @RequestParam(required = false) final Boolean isActive,
            @RequestParam(required = false) final Boolean allowsFraction,
            @RequestParam(required = false) final Boolean isFbrStandard,
            @RequestParam(required = false) final String fbrUomCode,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) final OffsetDateTime createdFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) final OffsetDateTime createdTo,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) final OffsetDateTime updatedFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) final OffsetDateTime updatedTo,
            @RequestParam(defaultValue = "0") final int page,
            @RequestParam(defaultValue = "20") final int size,
            @RequestParam(defaultValue = "name") final String sortBy,
            @RequestParam(defaultValue = "asc") final String sortDir) {
        final UnitsOfMeasureService.UnitsOfMeasureFilter filter = new UnitsOfMeasureService.UnitsOfMeasureFilter(
                search, name, code, isActive, allowsFraction, isFbrStandard, fbrUomCode, createdFrom, createdTo, updatedFrom, updatedTo);
        return ResponseEntity.ok(unitsOfMeasureService.findAll(filter, page, size, sortBy, sortDir));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get unit of measure by ID")
    public ResponseEntity<UnitsOfMeasureDTO> getUnitOfMeasure(@PathVariable final UUID id) {
        return ResponseEntity.ok(unitsOfMeasureService.getById(id));
    }

    @PostMapping
    @ApiResponse(responseCode = "201")
    @Operation(summary = "Create a new unit of measure (statutory base or wholesale packaging; GLOBAL_ADMIN only)")
    public ResponseEntity<UnitsOfMeasureDTO> createUnitOfMeasure(
            @AuthenticationPrincipal final User user,
            @RequestBody @Valid final CreateUnitsOfMeasureRequest request) {
        return new ResponseEntity<>(unitsOfMeasureService.create(user, request), HttpStatus.CREATED);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "Update unit of measure properties (GLOBAL_ADMIN only)")
    public ResponseEntity<UnitsOfMeasureDTO> updateUnitOfMeasure(
            @AuthenticationPrincipal final User user,
            @PathVariable final UUID id,
            @RequestBody @Valid final UpdateUnitsOfMeasureRequest request) {
        return ResponseEntity.ok(unitsOfMeasureService.update(user, id, request));
    }

    @DeleteMapping("/{id}")
    @ApiResponse(responseCode = "204")
    @Operation(summary = "Delete unit of measure (wholesale packaging only, statutory base units locked; GLOBAL_ADMIN only)")
    public ResponseEntity<Void> deleteUnitOfMeasure(
            @AuthenticationPrincipal final User user,
            @PathVariable final UUID id) {
        unitsOfMeasureService.delete(user, id);
        return ResponseEntity.noContent().build();
    }

}
