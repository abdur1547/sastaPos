package com.sastapos.sasta_pos.store.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;


@Getter
@Setter
public class CreateStoreRequest {

    @NotBlank
    @Size(max = 255)
    private String name;

    @Size(max = 255)
    @Schema(
        description = "National Tax Number; optional because a store need not be registered with FBR",
        example = "1234567-8",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    private String ntn;

    @Size(max = 1000)
    @Schema(
        description = "Physical address of the store",
        example = "123 Main Street, Islamabad",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    private String address;

    @Size(max = 10)
    @Schema(
        description = "Currency code of the store",
        example = "PKR",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    private String currencyCode;

    @Size(max = 100)
    @Schema(
        description = "IANA timezone identifier",
        example = "Asia/Karachi",
        defaultValue = "Asia/Karachi",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    private String timezone;

    @Schema(
        description = "Sales tax registration status (REGISTERED requires non-blank STRN)",
        example = "UNREGISTERED",
        defaultValue = "UNREGISTERED",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    private com.sastapos.sasta_pos.vendor.TaxRegistrationStatus salesTaxRegistrationStatus = com.sastapos.sasta_pos.vendor.TaxRegistrationStatus.UNREGISTERED;

    @Size(max = 255)
    @Schema(
        description = "Sales Tax Registration Number (mandatory if salesTaxRegistrationStatus is REGISTERED)",
        example = "1234567-8",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    private String strn;

    @Schema(
        description = "Taxpayer category (INDIVIDUAL | AOP | COMPANY)",
        example = "INDIVIDUAL",
        defaultValue = "INDIVIDUAL",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    private com.sastapos.sasta_pos.store.TaxpayerCategory taxpayerCategory = com.sastapos.sasta_pos.store.TaxpayerCategory.INDIVIDUAL;

    @Size(max = 10)
    @Schema(
        description = "Seller 2-letter province code (PB, SD, KP, BA, ICT)",
        example = "PB",
        defaultValue = "PB",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    private String sellerProvinceCode = "PB";

    @Schema(
        description = "Whether the store is designated as a withholding agent under 11th Schedule / Section 153",
        example = "false",
        defaultValue = "false",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    private Boolean isWithholdingAgent = false;

}
