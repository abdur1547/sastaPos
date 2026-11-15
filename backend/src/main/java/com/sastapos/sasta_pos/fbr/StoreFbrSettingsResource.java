package com.sastapos.sasta_pos.fbr;

import com.sastapos.sasta_pos.user.User;
import com.sastapos.sasta_pos.util.ForbiddenException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(value = "/api/store", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Store FBR Settings", description = "Manage store FBR Digital Invoicing preferences, readiness, and resumable onboarding")
@SecurityRequirement(name = "bearerAuth")
@RequiredArgsConstructor
public class StoreFbrSettingsResource {

    private final StoreFbrSettingsService settingsService;

    @GetMapping("/fbr-settings")
    @Operation(summary = "Get current store FBR settings and onboarding state")
    @ApiResponse(responseCode = "200", description = "Settings retrieved successfully")
    @ApiResponse(responseCode = "403", description = "User has no associated store")
    public ResponseEntity<StoreFbrSettingsDTO> getFbrSettings(@AuthenticationPrincipal final User user) {
        if (user.getStore() == null) {
            throw new ForbiddenException("Authenticated user has no associated store");
        }
        final StoreFbrSettings settings = settingsService.getOrCreateSettings(user.getStore().getId());
        return ResponseEntity.ok(StoreFbrSettingsDTO.from(settings));
    }

    @PatchMapping("/fbr-settings")
    @Operation(summary = "Update store FBR settings (OWNER only)")
    @ApiResponse(responseCode = "200", description = "Settings updated successfully")
    @ApiResponse(responseCode = "403", description = "User not authorized or has no store")
    @ApiResponse(responseCode = "409", description = "Optimistic locking conflict (expectedVersion mismatch)")
    public ResponseEntity<StoreFbrSettingsDTO> updateFbrSettings(
            @AuthenticationPrincipal final User user,
            @Valid @RequestBody final UpdateStoreFbrSettingsRequest request) {
        return ResponseEntity.ok(settingsService.updateSettings(user, request));
    }

    @PostMapping("/fbr-credentials")
    @Operation(summary = "Bind encrypted FBR bearer token in backend vault (OWNER only)")
    @ApiResponse(responseCode = "200", description = "Credential securely bound in vault")
    @ApiResponse(responseCode = "400", description = "Invalid request or token")
    @ApiResponse(responseCode = "403", description = "User not authorized or has no store")
    public ResponseEntity<FbrCredentialBindingDTO> bindCredential(
            @AuthenticationPrincipal final User user,
            @Valid @RequestBody final BindFbrCredentialRequest request) {
        return ResponseEntity.ok(settingsService.bindCredential(user, request));
    }

    @GetMapping("/fbr-readiness")
    @Operation(summary = "Get safe store FBR readiness evaluation and actionable onboarding checklist")
    @ApiResponse(responseCode = "200", description = "Readiness evaluated successfully")
    @ApiResponse(responseCode = "403", description = "User has no associated store")
    public ResponseEntity<FbrReadinessDTO> getFbrReadiness(@AuthenticationPrincipal final User user) {
        if (user.getStore() == null) {
            throw new ForbiddenException("Authenticated user has no associated store");
        }
        return ResponseEntity.ok(settingsService.getReadiness(user.getStore().getId()));
    }

}

