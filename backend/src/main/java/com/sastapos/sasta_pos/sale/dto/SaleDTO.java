package com.sastapos.sasta_pos.sale.dto;

import com.sastapos.sasta_pos.payment.PaymentMethod;
import com.sastapos.sasta_pos.sale.SaleStatus;
import com.sastapos.sasta_pos.sale.SaleType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;


@Getter
@Setter
@Schema(description = "A sale with its items, payments and (when attached) customer")
public class SaleDTO {

    private UUID id;
    @Schema(description = "Prefix + sequence number; drafts carry a temporary DRAFT-xxxx number that is "
            + "replaced when the sale is completed")
    private String invoiceNumber;
    private SaleType saleType;
    private SaleStatus saleStatus;
    private BigDecimal subtotal;
    private BigDecimal discountAmount;
    private BigDecimal taxableAmount;
    private BigDecimal taxAmount;
    private BigDecimal furtherTaxAmount;
    private BigDecimal extraTaxAmount;
    private BigDecimal fedAmount;
    private BigDecimal salesTaxWithheldAmount;
    private BigDecimal incomeTaxWithheldAmount;
    private BigDecimal totalAmount;
    private BigDecimal netPayableAmount;
    private com.sastapos.sasta_pos.sale.TaxPricingMode taxPricingMode;
    private String currencyCode;
    @Schema(description = "Store-local date/time of the sale (of completion for drafts)")
    private LocalDateTime soldAt;
    private BigDecimal totalPaid;
    @Schema(description = "totalAmount - totalPaid; owed by the customer for CREDIT sales")
    private BigDecimal remaining;
    private String description;
    private String voidReason;
    private OffsetDateTime voidedAt;
    private UUID voidedBy;
    private SaleCustomerDTO customer;
    private UUID userId;
    private UUID storeId;
    private List<SaleItemDTO> saleItems;
    private List<SalePaymentDTO> payments;
    private OffsetDateTime createdAt;
    private OffsetDateTime lastUpdated;

    @Getter
    @Setter
    @Schema(description = "Customer snapshot; accountBalance is the live balance (> 0: customer owes the store)")
    public static class SaleCustomerDTO {

        private UUID id;
        private String name;
        private BigDecimal accountBalance;

    }

    @Getter
    @Setter
    public static class SaleItemDTO {

        private UUID id;
        private UUID productId;
        @Schema(description = "Product name at the time of sale")
        private String productName;
        @Schema(description = "Product sku at the time of sale")
        private String sku;
        private String pctCode;
        private String uoM;
        private BigDecimal fbrQuantity;
        private BigDecimal quantity;
        private BigDecimal unitPrice;
        private String taxMode;
        private com.sastapos.sasta_pos.product.TaxBasis taxBasis;
        private BigDecimal retailPrice;
        private BigDecimal taxBase;
        private BigDecimal discountAmount;
        @Schema(description = "Sum of the product's tax category rates as a percentage, e.g. 18.0000 for 18%")
        private BigDecimal taxRate;
        private BigDecimal taxableAmount;
        private BigDecimal salesTaxRate;
        private BigDecimal salesTaxAmount;
        private BigDecimal furtherTaxRate;
        private BigDecimal furtherTaxAmount;
        private BigDecimal extraTaxRate;
        private BigDecimal extraTaxAmount;
        private BigDecimal fedRate;
        private BigDecimal fedAmount;
        private BigDecimal salesTaxWithheldRate;
        private BigDecimal salesTaxWithheldAmount;
        private BigDecimal incomeTaxWithheldRate;
        private BigDecimal incomeTaxWithheldAmount;
        private BigDecimal totalTaxAmount;
        private BigDecimal lineTotal;
        private com.sastapos.sasta_pos.product.TaxClassification taxClassification;
        private String sroScheduleNo;
        private String taxDetails;

    }

    @Getter
    @Setter
    public static class SalePaymentDTO {

        private UUID id;
        private BigDecimal amount;
        private PaymentMethod method;
        private String referenceNumber;
        private String description;

    }

}
