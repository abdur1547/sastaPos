package com.sastapos.sasta_pos.sale;

import com.sastapos.sasta_pos.sale.dto.SaleDTO;
import com.sastapos.sasta_pos.sale.dto.SaleStockMovementDTO;
import com.sastapos.sasta_pos.stock_movement.StockMovement;
import org.springframework.stereotype.Component;

@Component
public class SaleMapper {

    public SaleDTO toDTO(final Sale sale) {
        final SaleDTO dto = new SaleDTO();
        dto.setId(sale.getId());
        dto.setInvoiceNumber(sale.getInvoiceNumber());
        dto.setSaleType(sale.getSaleType());
        dto.setSaleStatus(sale.getStatus());
        dto.setSubtotal(sale.getSubtotal());
        dto.setDiscountAmount(sale.getDiscountAmount());
        dto.setTaxableAmount(sale.getTaxableAmount());
        dto.setTaxAmount(sale.getTaxAmount());
        dto.setFurtherTaxAmount(sale.getFurtherTaxAmount());
        dto.setExtraTaxAmount(sale.getExtraTaxAmount());
        dto.setFedAmount(sale.getFedAmount());
        dto.setSalesTaxWithheldAmount(sale.getSalesTaxWithheldAmount());
        dto.setIncomeTaxWithheldAmount(sale.getIncomeTaxWithheldAmount());
        dto.setTotalAmount(sale.getTotalAmount());
        dto.setNetPayableAmount(sale.getNetPayableAmount());
        dto.setTaxPricingMode(sale.getTaxPricingMode());
        dto.setCurrencyCode(sale.getCurrencyCode());
        dto.setSoldAt(sale.getSoldAt());
        dto.setTotalPaid(sale.getTotalPaid());
        dto.setRemaining(sale.getRemaining());
        dto.setDescription(sale.getDescription());
        dto.setVoidReason(sale.getVoidReason());
        dto.setVoidedAt(sale.getVoidedAt());
        dto.setVoidedBy(sale.getVoidedBy() == null ? null : sale.getVoidedBy().getId());
        if (sale.getCustomer() != null) {
            final SaleDTO.SaleCustomerDTO customer = new SaleDTO.SaleCustomerDTO();
            customer.setId(sale.getCustomer().getId());
            customer.setName(sale.getCustomer().getName());
            customer.setAccountBalance(sale.getCustomer().getAccountBalance());
            dto.setCustomer(customer);
        }
        dto.setUserId(sale.getUser() == null ? null : sale.getUser().getId());
        dto.setStoreId(sale.getStore() == null ? null : sale.getStore().getId());
        dto.setSaleItems(sale.getSaleItems().stream().map(item -> {
            final SaleDTO.SaleItemDTO i = new SaleDTO.SaleItemDTO();
            i.setId(item.getId());
            i.setProductId(item.getProduct() == null ? null : item.getProduct().getId());
            i.setProductName(item.getProductName());
            i.setSku(item.getSku());
            i.setPctCode(item.getPctCode());
            i.setUoM(item.getUoM());
            i.setFbrQuantity(item.getFbrQuantity());
            i.setQuantity(item.getQuantity());
            i.setUnitPrice(item.getUnitPrice());
            i.setTaxMode(item.getTaxMode());
            i.setTaxBasis(item.getTaxBasis());
            i.setRetailPrice(item.getRetailPrice());
            i.setTaxBase(item.getTaxBase());
            i.setDiscountAmount(item.getDiscountAmount());
            i.setTaxRate(item.getTaxRate());
            i.setTaxableAmount(item.getTaxableAmount());
            i.setSalesTaxRate(item.getSalesTaxRate());
            i.setSalesTaxAmount(item.getSalesTaxAmount());
            i.setFurtherTaxRate(item.getFurtherTaxRate());
            i.setFurtherTaxAmount(item.getFurtherTaxAmount());
            i.setExtraTaxRate(item.getExtraTaxRate());
            i.setExtraTaxAmount(item.getExtraTaxAmount());
            i.setFedRate(item.getFedRate());
            i.setFedAmount(item.getFedAmount());
            i.setSalesTaxWithheldRate(item.getSalesTaxWithheldRate());
            i.setSalesTaxWithheldAmount(item.getSalesTaxWithheldAmount());
            i.setIncomeTaxWithheldRate(item.getIncomeTaxWithheldRate());
            i.setIncomeTaxWithheldAmount(item.getIncomeTaxWithheldAmount());
            i.setTotalTaxAmount(item.getTotalTaxAmount());
            i.setLineTotal(item.getLineTotal());
            i.setTaxClassification(item.getTaxClassification());
            i.setSroScheduleNo(item.getSroScheduleNo());
            i.setTaxDetails(item.getTaxDetails());
            return i;
        }).toList());
        dto.setPayments(sale.getPayments().stream().map(payment -> {
            final SaleDTO.SalePaymentDTO p = new SaleDTO.SalePaymentDTO();
            p.setId(payment.getId());
            p.setAmount(payment.getAmount());
            p.setMethod(payment.getMethod());
            p.setReferenceNumber(payment.getReferenceNumber());
            p.setDescription(payment.getDescription());
            return p;
        }).toList());
        dto.setCreatedAt(sale.getDateCreated());
        dto.setLastUpdated(sale.getLastUpdated());
        return dto;
    }

    public SaleStockMovementDTO toMovementDTO(final StockMovement movement) {
        final SaleStockMovementDTO dto = new SaleStockMovementDTO();
        dto.setId(movement.getId());
        dto.setType(movement.getType());
        dto.setQuantity(movement.getQuantity());
        dto.setQuantityBefore(movement.getQuantityBefore());
        dto.setQuantityAfter(movement.getQuantityAfter());
        dto.setDescription(movement.getDescription());
        dto.setProductId(movement.getProduct().getId());
        dto.setSaleId(movement.getSale() == null ? null : movement.getSale().getId());
        dto.setSaleItemId(movement.getSaleItem() == null ? null : movement.getSaleItem().getId());
        dto.setCreatedAt(movement.getDateCreated());
        return dto;
    }
}
