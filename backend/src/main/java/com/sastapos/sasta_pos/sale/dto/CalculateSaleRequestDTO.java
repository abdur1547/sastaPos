package com.sastapos.sasta_pos.sale.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.sastapos.sasta_pos.product.dto.StrictRequestDTO;
import com.sastapos.sasta_pos.sale.SaleType;
import com.sastapos.sasta_pos.sale.TaxPricingMode;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Schema(description = "Request body for POST /api/sales/calculate (live checkout preview)")
public class CalculateSaleRequestDTO extends StrictRequestDTO {

    @JsonAlias("sale_type")
    @Schema(description = "DEBIT or CREDIT (default DEBIT)", example = "DEBIT")
    private SaleType saleType = SaleType.DEBIT;

    @JsonAlias("customer_id")
    @Schema(description = "Active customer of caller's store; optional for calculate")
    private UUID customerId;

    @JsonAlias("tax_pricing_mode")
    @Schema(description = "TAX_INCLUSIVE (default: shelf prices include tax) or TAX_EXCLUSIVE", example = "TAX_INCLUSIVE")
    private TaxPricingMode taxPricingMode = TaxPricingMode.TAX_INCLUSIVE;

    @DecimalMin("0.00")
    @Digits(integer = 16, fraction = 2)
    @Schema(description = "Invoice-level trade discount; defaults to 0.00", example = "500.00")
    private BigDecimal discount = BigDecimal.ZERO;

    @NotEmpty
    @Valid
    @JsonAlias("sale_items")
    private List<@NotNull CalculateSaleItemRequestDTO> saleItems;

}

