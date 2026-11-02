package com.sastapos.sasta_pos.sale.dto;

import com.sastapos.sasta_pos.product.dto.StrictRequestDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class VoidSaleRequestDTO extends StrictRequestDTO {

    @NotBlank
    @Size(max = 1000)
    @Schema(description = "Durable explanation of the void", example = "Wrong item scanned, corrected in INV-42")
    private String voidReason;

    @Schema(description = "Online void reservation ID from VOID_PREPARE action command (required if sale has an accepted FBR invoice)", example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
    private UUID reservationId;

    @Schema(description = "Business operation ID for atomic synchronization tracking", example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
    private UUID businessOperationId;

}
