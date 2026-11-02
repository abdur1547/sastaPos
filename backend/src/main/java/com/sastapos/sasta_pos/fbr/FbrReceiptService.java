package com.sastapos.sasta_pos.fbr;

import com.sastapos.sasta_pos.sale.Sale;
import com.sastapos.sasta_pos.sale.SaleRepository;
import com.sastapos.sasta_pos.store.Store;
import com.sastapos.sasta_pos.store.StoreRepository;
import com.sastapos.sasta_pos.util.NotFoundException;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Generates official and provisional receipt addenda containing the FBR registration number,
 * fiscal status, and compliant QR code representation for thermal printing (58mm/80mm).
 * Implements UC 14e, Section 7, and Section 9 of the FBR integration plan.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class FbrReceiptService {

    private final SaleRepository saleRepository;
    private final StoreRepository storeRepository;
    private final FbrDocumentRepository documentRepository;

    @Transactional(readOnly = true)
    public FbrReceiptAddendumDTO generateReceiptAddendum(final UUID storeId, final UUID saleId) {
        final Store store = storeRepository.findById(storeId)
                .orElseThrow(() -> new NotFoundException("Store not found: " + storeId));
        final Sale sale = saleRepository.findByIdAndStoreId(saleId, storeId)
                .orElseThrow(() -> new NotFoundException("Sale not found: " + saleId));

        final Optional<FbrDocument> docOpt = documentRepository.findSaleDocument(storeId, saleId);

        final String posStrn = store.getStrn() != null && !store.getStrn().isBlank()
                ? store.getStrn() : (sale.getStoreStrnSnapshot() != null ? sale.getStoreStrnSnapshot() : "N/A");
        final String sellerNtn = store.getNtn() != null && !store.getNtn().isBlank() ? store.getNtn() : "N/A";
        final BigDecimal totalAmount = sale.getTotalAmount() != null ? sale.getTotalAmount() : BigDecimal.ZERO;
        final BigDecimal taxAmount = sale.getTaxAmount() != null ? sale.getTaxAmount() : BigDecimal.ZERO;

        final boolean hasDoc = docOpt.isPresent();
        final FbrDocument doc = docOpt.orElse(null);
        final boolean isAccepted = hasDoc && doc.getState() == FbrDocumentState.ACCEPTED;
        final boolean isSandbox = hasDoc && "SANDBOX".equalsIgnoreCase(doc.getEnvironment());

        final String fbrInvoiceId;
        final String fbrStatus;
        final boolean isProvisional;
        final String dated;
        final String qrCodeData;
        final List<String> addendumLines = new ArrayList<>();

        addendumLines.add("--------------------------------");

        if (isAccepted) {
            fbrInvoiceId = doc.getFbrInvoiceId();
            fbrStatus = "ACCEPTED";
            isProvisional = false;
            dated = doc.getFbrDatedRaw() != null && !doc.getFbrDatedRaw().isBlank()
                    ? doc.getFbrDatedRaw()
                    : (doc.getAcceptedAt() != null
                    ? doc.getAcceptedAt().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
                    : sale.getSoldAt().toString());

            qrCodeData = String.format("FBR_INV:%s|STRN:%s|DATE:%s|TOTAL:%.2f|TAX:%.2f",
                    fbrInvoiceId, posStrn, dated, totalAmount, taxAmount);

            addendumLines.add("  OFFICIAL FBR FISCAL INVOICE  ");
            if (isSandbox) {
                addendumLines.add("     [SANDBOX TEST INVOICE]     ");
            }
            addendumLines.add("FBR Inv #: " + fbrInvoiceId);
            addendumLines.add("POS STRN: " + posStrn);
            addendumLines.add("Dated: " + dated);
            addendumLines.add("QR: " + qrCodeData);
        } else {
            fbrInvoiceId = null;
            fbrStatus = hasDoc ? doc.getState().name() : "PROVISIONAL_OFFLINE";
            isProvisional = true;
            dated = sale.getSoldAt().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);

            qrCodeData = String.format("PROVISIONAL_FBR|INV:%s|STRN:%s|DATE:%s|TOTAL:%.2f|TAX:%.2f|STATUS:%s",
                    sale.getInvoiceNumber(), posStrn, dated, totalAmount, taxAmount, fbrStatus);

            addendumLines.add("*** PROVISIONAL FISCAL INVOICE ***");
            addendumLines.add("Status: Awaiting FBR Sync / Acceptance");
            addendumLines.add("Local Inv: " + sale.getInvoiceNumber());
            addendumLines.add("POS STRN: " + posStrn);
            addendumLines.add("Dated: " + dated);
            addendumLines.add("QR: " + qrCodeData);
        }

        addendumLines.add("--------------------------------");

        return new FbrReceiptAddendumDTO(
                sale.getId(),
                sale.getInvoiceNumber(),
                fbrInvoiceId,
                fbrStatus,
                isProvisional,
                isSandbox,
                posStrn,
                sellerNtn,
                qrCodeData,
                dated,
                totalAmount,
                taxAmount,
                addendumLines
        );
    }

}

