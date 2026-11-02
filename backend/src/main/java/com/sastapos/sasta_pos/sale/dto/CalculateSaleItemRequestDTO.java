package com.sastapos.sasta_pos.sale.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.sastapos.sasta_pos.product.TaxBasis;
import com.sastapos.sasta_pos.product.dto.StrictRequestDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Schema(description = "Item line for /api/sales/calculate")
public class CalculateSaleItemRequestDTO extends StrictRequestDTO {

    @NotNull
    @JsonAlias("product_id")
    @Schema(description = "Product UUID", requiredMode = Schema.RequiredMode.REQUIRED)
    private UUID productId;

    @NotNull
    @DecimalMin(value = "0.00", inclusive = false)
    @Digits(integer = 16, fraction = 2)
    @Schema(description = "Commercial quantity sold", requiredMode = Schema.RequiredMode.REQUIRED, example = "10.00")
    private BigDecimal quantity;

    @DecimalMin("0.00")
    @Digits(integer = 16, fraction = 2)
    @JsonAlias("unit_price")
    @Schema(description = "Optional unit selling price; defaults to product default unitPrice", example = "1000.00")
    private BigDecimal unitPrice;

    @DecimalMin("0.00")
    @Digits(integer = 16, fraction = 2)
    @JsonAlias("line_discount")
    @Schema(description = "Optional line-level trade discount; defaults to 0.00", example = "0.00")
    private BigDecimal lineDiscount;

    @JsonAlias("tax_basis")
    @Schema(description = "TRANSACTION_VALUE or RETAIL_PRICE")
    private TaxBasis taxBasis;

    @DecimalMin("0.00")
    @Digits(integer = 16, fraction = 2)
    @JsonAlias("retail_price")
    @Schema(description = "Optional Printed Maximum Retail Price (MRP) for Third Schedule goods", example = "1000.00")
    private BigDecimal retailPrice;

}

