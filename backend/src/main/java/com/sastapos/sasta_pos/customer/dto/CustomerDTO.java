package com.sastapos.sasta_pos.customer.dto;

import com.sastapos.sasta_pos.store.RowStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;


@Getter
@Setter
public class CustomerDTO {

    private UUID id;
    private String name;
    private String phoneNumber;
    private String ntn;
    private String strn;
    private String cnic;
    private com.sastapos.sasta_pos.vendor.TaxRegistrationStatus salesTaxRegistrationStatus;
    private com.sastapos.sasta_pos.customer.BuyerType buyerType;
    private Boolean isWithholdingAgent;
    private com.sastapos.sasta_pos.customer.AtlStatus atlStatus;
    private String provinceCode;
    private String address;

    @Schema(description = "> 0: customer owes the store; < 0: store owes the customer; 0: settled")
    private BigDecimal accountBalance;

    private RowStatus status;
    private UUID storeId;
    private OffsetDateTime createdAt;
    private OffsetDateTime lastUpdated;

}
