package com.sastapos.sasta_pos.product.dto;

import com.sastapos.sasta_pos.store.RowStatus;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;


@Getter
@Setter
public class ProductDTO {

    private UUID id;
    private String name;
    private String sku;
    private String barCode;
    private String pctCode;
    private String description;
    private BigDecimal unitPrice;
    private BigDecimal stockQuantity;
    private RowStatus status;
    private com.sastapos.sasta_pos.product.TaxBasis taxBasis;
    private BigDecimal retailPrice;
    private com.sastapos.sasta_pos.product.TaxClassification taxClassification;
    private BigDecimal salesTaxRate;
    private String sroScheduleNo;
    private String sroItemSerialNo;
    private Boolean fedApplicable;
    private BigDecimal fedRate;
    private com.sastapos.sasta_pos.product.FedCalculationType fedCalculationType;
    private UUID unitOfMeasureId;
    private UUID storeId;
    private OffsetDateTime createdAt;
    private OffsetDateTime lastUpdated;

}
