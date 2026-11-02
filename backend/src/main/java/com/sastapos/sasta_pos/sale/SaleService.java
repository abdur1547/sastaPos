package com.sastapos.sasta_pos.sale;

import com.sastapos.sasta_pos.business_setting.BusinessSetting;
import com.sastapos.sasta_pos.customer.Customer;
import com.sastapos.sasta_pos.customer.CustomerService;
import com.sastapos.sasta_pos.events.BeforeDeleteStore;
import com.sastapos.sasta_pos.events.BeforeDeleteUser;
import com.sastapos.sasta_pos.fbr.FbrActionCommand;
import com.sastapos.sasta_pos.fbr.FbrActionCommandRepository;
import com.sastapos.sasta_pos.fbr.FbrDocument;
import com.sastapos.sasta_pos.fbr.FbrDocumentRepository;
import com.sastapos.sasta_pos.fbr.FbrDocumentService;
import com.sastapos.sasta_pos.fbr.FbrDocumentState;
import com.sastapos.sasta_pos.fbr.FbrReservationStatus;
import com.sastapos.sasta_pos.ledger_entry.LedgerEntry;
import com.sastapos.sasta_pos.ledger_entry.LedgerEntryMapper;
import com.sastapos.sasta_pos.ledger_entry.LedgerEntryService;
import com.sastapos.sasta_pos.payment.Payment;
import com.sastapos.sasta_pos.payment.PaymentMethod;
import com.sastapos.sasta_pos.product.Product;
import com.sastapos.sasta_pos.product.ProductService;
import com.sastapos.sasta_pos.product.dto.PageResponse;
import com.sastapos.sasta_pos.product.TaxClassification;
import com.sastapos.sasta_pos.vendor.TaxRegistrationStatus;
import com.sastapos.sasta_pos.sale.dto.CalculateSaleItemRequestDTO;
import com.sastapos.sasta_pos.sale.dto.CalculateSaleLineResponseDTO;
import com.sastapos.sasta_pos.sale.dto.CalculateSaleRequestDTO;
import com.sastapos.sasta_pos.sale.dto.CalculateSaleResponseDTO;
import com.sastapos.sasta_pos.sale.dto.CreateSaleRequestDTO;
import com.sastapos.sasta_pos.sale.dto.SaleDTO;
import com.sastapos.sasta_pos.sale.dto.SaleItemRequestDTO;
import com.sastapos.sasta_pos.sale.dto.SaleSummaryDTO;
import com.sastapos.sasta_pos.sale.dto.SalePaymentRequestDTO;
import com.sastapos.sasta_pos.sale.dto.UpdateSaleRequestDTO;
import com.sastapos.sasta_pos.sale.dto.VoidSaleRequestDTO;
import com.sastapos.sasta_pos.sale.dto.VoidSaleResponse;
import com.sastapos.sasta_pos.sale_item.SaleItem;
import com.sastapos.sasta_pos.stock_movement.StockMovement;
import com.sastapos.sasta_pos.stock_movement.StockMovementService;
import com.sastapos.sasta_pos.store.Store;
import com.sastapos.sasta_pos.store.StoreRepository;
import com.sastapos.sasta_pos.user.User;
import com.sastapos.sasta_pos.user.UserRepository;
import com.sastapos.sasta_pos.user.UserRole;
import com.sastapos.sasta_pos.util.BadRequestException;
import com.sastapos.sasta_pos.util.ConflictException;
import com.sastapos.sasta_pos.util.ForbiddenException;
import com.sastapos.sasta_pos.util.NotFoundException;
import com.sastapos.sasta_pos.util.ReferencedException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import com.sastapos.sasta_pos.sale.SaleCalculator.Line;
import com.sastapos.sasta_pos.sale.SaleCalculator.Totals;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sales (use cases 5-5c). Every operation is scoped to the authenticated user's store; foreign
 * sales look like 404s. Completing a sale is all-or-nothing: invoice number, stock, payments,
 * ledger and customer balance are written in one transaction. Locks are always taken in the order
 * sale, customer, store settings, products (by id) so concurrent requests cannot deadlock.
 */
@Service
@RequiredArgsConstructor
public class SaleService {

    static final int MAX_PAGE_SIZE = 100;
    private static final Map<String, String> SORTABLE_FIELDS = Map.of(
            "soldAt", "soldAt",
            "totalAmount", "totalAmount",
            "remaining", "remaining",
            "invoiceNumber", "invoiceNumber");

    private final SaleRepository saleRepository;
    private final UserRepository userRepository;
    private final StoreRepository storeRepository;
    private final CustomerService customerService;
    private final ProductService productService;
    private final StockMovementService stockMovementService;
    private final LedgerEntryService ledgerEntryService;
    private final LedgerEntryMapper ledgerEntryMapper;
    private final SaleMapper saleMapper;
    private final SaleSummaryQuery saleSummaryQuery;
    private final EntityManager entityManager;
    private final FbrDocumentRepository fbrDocumentRepository;
    private final FbrActionCommandRepository fbrActionCommandRepository;
    private final FbrDocumentService fbrDocumentService;
    private final com.sastapos.sasta_pos.tax_ledger.TaxLedgerService taxLedgerService;

    @Transactional(readOnly = true)
    public PageResponse<SaleDTO> findAll(final User user, final SaleFilter filter, final int page,
            final int size, final String sortBy, final String sortDir) {
        final UUID storeId = requireStoreId(user);
        validateFilter(filter);
        if (page < 0) {
            throw new BadRequestException("page must be >= 0");
        }
        if (size < 1) {
            throw new BadRequestException("size must be >= 1");
        }
        final String sortField = SORTABLE_FIELDS.get(sortBy);
        if (sortField == null) {
            throw new BadRequestException("sortBy must be one of " + SORTABLE_FIELDS.keySet().stream().sorted().toList());
        }
        final Sort.Direction direction = switch (sortDir.toLowerCase(Locale.ROOT)) {
            case "asc" -> Sort.Direction.ASC;
            case "desc" -> Sort.Direction.DESC;
            default -> throw new BadRequestException("sortDir must be 'asc' or 'desc'");
        };
        final PageRequest pageable = PageRequest.of(page, Math.min(size, MAX_PAGE_SIZE),
                Sort.by(direction, sortField).and(Sort.by(direction, "id")));
        final Page<SaleDTO> result = saleRepository.findAll(SaleSpecifications.forStore(storeId, filter), pageable)
                .map(saleMapper::toDTO);
        return PageResponse.of(result);
    }

    /** Register totals for the same filters as {@link #findAll}; drafts are never included. */
    @Transactional(readOnly = true)
    public SaleSummaryDTO summarize(final User user, final SaleFilter filter) {
        final UUID storeId = requireStoreId(user);
        validateFilter(filter);
        return saleSummaryQuery.summarize(storeId, filter);
    }

    private void validateFilter(final SaleFilter filter) {
        if (filter.from() != null && filter.to() != null && filter.from().isAfter(filter.to())) {
            throw new BadRequestException("from must be <= to");
        }
        validateRange(filter.minTotalAmount(), filter.maxTotalAmount());
    }

    @Transactional(readOnly = true)
    public SaleDTO get(final User user, final UUID id) {
        return saleMapper.toDTO(saleRepository.findByIdAndStoreId(id, requireStoreId(user))
                .orElseThrow(() -> new NotFoundException("Sale not found")));
    }

    @Transactional
    public SaleDTO create(final User user, final CreateSaleRequestDTO request) {
        final Store store = requireStore(user);
        final SaleStatus target = requireTargetStatus(request, SaleStatus.COMPLETED);
        final Sale sale = new Sale();
        sale.setStatus(target);
        sale.setSoldAt(LocalDateTime.now(ZoneOffset.UTC));
        sale.setInvoiceNumber(draftInvoiceNumber());
        sale.setUser(userRepository.getReferenceById(user.getId()));
        sale.setStore(store);
        applyRequest(sale, store, request, target);
        return saleMapper.toDTO(sale);
    }

    /** Full replace of a draft, optionally finalising it; completed sales are immutable. */
    @Transactional
    public SaleDTO update(final User user, final UUID id, final CreateSaleRequestDTO request) {
        final Store store = requireStore(user);
        final Sale sale = saleRepository.findByIdAndStoreIdForUpdate(id, store.getId())
                .orElseThrow(() -> new NotFoundException("Sale not found"));
        requireNotVoided(sale);
        if (sale.getStatus() == SaleStatus.COMPLETED) {
            throw new ConflictException("A COMPLETED sale is financially immutable: void it "
                    + "(POST /api/sales/{id}/void) and create a new sale instead, or PATCH its "
                    + "description and payment references");
        }
        final SaleStatus target = requireTargetStatus(request, SaleStatus.IN_PROGRESS);
        if (target == SaleStatus.COMPLETED) {
            sale.setSoldAt(LocalDateTime.now(ZoneOffset.UTC));
        }
        applyRequest(sale, store, request, target);
        return saleMapper.toDTO(sale);
    }

    /** Non-financial edit: sale description and payment reference/description only. */
    @Transactional
    public SaleDTO patch(final User user, final UUID id, final UpdateSaleRequestDTO request) {
        final Sale sale = saleRepository.findByIdAndStoreIdForUpdate(id, requireStoreId(user))
                .orElseThrow(() -> new NotFoundException("Sale not found"));
        requireNotVoided(sale);
        if (request.hasFinancialChange()) {
            throw new ConflictException("Items, discount, customer, sale type, status and payment "
                    + "amount/method cannot be edited: void the sale and create a new one instead");
        }
        if (request.getDescription() != null) {
            sale.setDescription(trimToNull(request.getDescription()));
        }
        if (request.getPayments() != null) {
            final Map<UUID, Payment> byId = sale.getPayments().stream()
                    .collect(Collectors.toMap(Payment::getId, p -> p));
            final Set<UUID> seen = new HashSet<>();
            for (final UpdateSaleRequestDTO.PaymentMetadataDTO change : request.getPayments()) {
                if (!seen.add(change.getId())) {
                    throw new BadRequestException("Duplicate payment id " + change.getId());
                }
                final Payment payment = byId.get(change.getId());
                if (payment == null) {
                    throw new NotFoundException("Payment not found: " + change.getId());
                }
                if (change.getReferenceNumber() != null) {
                    payment.setReferenceNumber(trimToNull(change.getReferenceNumber()));
                }
                if (change.getDescription() != null) {
                    payment.setDescription(trimToNull(change.getDescription()));
                }
            }
        }
        saleRepository.saveAndFlush(sale);
        return saleMapper.toDTO(sale);
    }

    /**
     * Soft-delete: marks the sale VOIDED and, for a completed sale, appends reversing stock
     * movements and ledger entries. Original rows are never edited or removed.
     */
    @Transactional
    public VoidSaleResponse voidSale(final User user, final UUID id, final VoidSaleRequestDTO request) {
        final Store store = requireStore(user);
        final Sale sale = saleRepository.findByIdAndStoreIdForUpdate(id, store.getId())
                .orElseThrow(() -> new NotFoundException("Sale not found"));
        requireVoidPermission(user, sale, store);
        if (sale.getStatus() == SaleStatus.VOIDED) {
            throw new ConflictException("Sale is already voided");
        }
        final String reason = request.getVoidReason().trim();
        if (reason.isEmpty()) {
            throw new BadRequestException("voidReason must not be blank");
        }

        // FBR Void/Reversal Gate (UC 14e, UC 5b, Plan 6.6)
        final Optional<FbrDocument> fbrDocOpt = fbrDocumentRepository.findSaleDocument(store.getId(), sale.getId());
        if (fbrDocOpt.isPresent()) {
            final FbrDocument fbrDoc = fbrDocOpt.get();
            if (fbrDoc.getState() == FbrDocumentState.SENDING || fbrDoc.getState() == FbrDocumentState.OUTCOME_UNKNOWN) {
                throw new ConflictException("Sale FBR submission is in " + fbrDoc.getState()
                        + " state. Must be resolved/reconciled before voiding.");
            }
            if (fbrDoc.getState() == FbrDocumentState.ACCEPTED) {
                if (request.getReservationId() == null) {
                    throw new ConflictException("Sale has an accepted FBR invoice (" + fbrDoc.getFbrInvoiceId()
                            + "). An online void reservation (VOID_PREPARE) is required to generate a fiscal reversal.");
                }
                final FbrActionCommand reservation = fbrActionCommandRepository.findByReservationIdAndStoreId(
                                request.getReservationId(), store.getId())
                        .orElseThrow(() -> new NotFoundException("Invalid void reservation ID: " + request.getReservationId()));
                if (reservation.getDocument() == null || !reservation.getDocument().getId().equals(fbrDoc.getId())) {
                    throw new ConflictException("Void reservation does not match this sale's FBR invoice");
                }
                if (reservation.getReservationStatus() != FbrReservationStatus.ACTIVE) {
                    throw new ConflictException("Void reservation is not ACTIVE (status: " + reservation.getReservationStatus() + ")");
                }
                if (reservation.getReservedDocumentVersion() != null
                        && !reservation.getReservedDocumentVersion().equals(fbrDoc.getStateVersion())) {
                    throw new ConflictException("Void reservation document version is stale");
                }
                reservation.setReservationStatus(FbrReservationStatus.CONSUMED);
                reservation.setProcessedAt(OffsetDateTime.now());
                fbrActionCommandRepository.save(reservation);

                // Generate verified, separately linked FBR reversal document (Debit/Credit Note)
                fbrDocumentService.createReversalDocument(sale, fbrDoc, reason, user, request.getBusinessOperationId());
            } else if (fbrDoc.getState() != FbrDocumentState.CANCELLED_BEFORE_SEND
                    && fbrDoc.getState() != FbrDocumentState.NOT_REGISTERED
                    && fbrDoc.getState() != FbrDocumentState.REPORTING_OFF
                    && fbrDoc.getState() != FbrDocumentState.EVIDENCE_ONLY) {
                // Document is unaccepted (READY, PAUSED, FAILED_NOT_SENT, REJECTED, NEEDS_ATTENTION)
                if (request.getReservationId() != null) {
                    fbrActionCommandRepository.findByReservationIdAndStoreId(request.getReservationId(), store.getId())
                            .ifPresent(res -> {
                                res.setReservationStatus(FbrReservationStatus.CONSUMED);
                                res.setProcessedAt(OffsetDateTime.now());
                                fbrActionCommandRepository.save(res);
                            });
                }
                fbrDocumentService.cancelUnacceptedDocument(fbrDoc, reason);
            }
        }

        final List<StockMovement> movements = new ArrayList<>();
        final List<LedgerEntry> entries = new ArrayList<>();
        if (sale.getStatus() == SaleStatus.COMPLETED) {
            reverseSideEffects(sale, store, reason, movements, entries);
        }

        sale.setStatus(SaleStatus.VOIDED);
        sale.setVoidReason(reason);
        sale.setVoidedAt(OffsetDateTime.now());
        sale.setVoidedBy(userRepository.getReferenceById(user.getId()));
        saleRepository.saveAndFlush(sale);
        return new VoidSaleResponse(saleMapper.toDTO(sale), movements.stream().map(saleMapper::toMovementDTO).toList(),
                entries.stream().map(ledgerEntryMapper::toDTO).toList());
    }

    private void reverseSideEffects(final Sale sale, final Store store, final String reason,
            final List<StockMovement> movements, final List<LedgerEntry> entries) {
        final Customer customer = sale.getCustomer() == null ? null
                : customerService.lockForUpdate(sale.getCustomer().getId(), store.getId());
        final List<UUID> productIds = sale.getSaleItems().stream()
                .map(i -> i.getProduct().getId()).distinct().toList();
        final Map<UUID, Product> products = productService.lockAll(productIds, store.getId()).stream()
                .collect(Collectors.toMap(Product::getId, p -> p));
        for (final SaleItem item : sale.getSaleItems()) {
            movements.add(stockMovementService.recordVoidReturn(store, products.get(item.getProduct().getId()),
                    item.getQuantity(), sale, item, reason));
        }
        if (customer != null) {
            customerService.adjustBalance(customer, sale.getRemaining().negate());
            entries.addAll(ledgerEntryService.recordSaleReversal(customer, sale, reason));
        }
        taxLedgerService.recordSaleVoidReversal(sale, store, reason);
    }

    // ---------- create / replace core ----------

    private SaleStatus requireTargetStatus(final CreateSaleRequestDTO request, final SaleStatus fallback) {
        final SaleStatus status = request.getSaleStatus() == null ? fallback : request.getSaleStatus();
        if (status == SaleStatus.VOIDED) {
            throw new BadRequestException("saleStatus must be COMPLETED or IN_PROGRESS; use "
                    + "POST /api/sales/{id}/void to void a sale");
        }
        return status;
    }

    private void applyRequest(final Sale sale, final Store store, final CreateSaleRequestDTO request,
            final SaleStatus target) {
        final boolean completing = target == SaleStatus.COMPLETED;
        final List<SaleItemRequestDTO> itemRequests = request.getSaleItems();
        final List<SalePaymentRequestDTO> paymentRequests =
                request.getPayments() == null ? List.of() : request.getPayments();

        if (request.getTotalItems() != itemRequests.size()) {
            throw new BadRequestException("totalItems (" + request.getTotalItems()
                    + ") must equal the number of saleItems (" + itemRequests.size() + ")");
        }
        final Set<UUID> productIds = new HashSet<>();
        for (final SaleItemRequestDTO item : itemRequests) {
            if (!productIds.add(item.getProductId())) {
                throw new BadRequestException("Product " + item.getProductId()
                        + " appears more than once; each product may only be listed once per sale");
            }
        }
        if (request.getSaleType() == SaleType.CREDIT && request.getCustomerId() == null) {
            throw new BadRequestException("customerId is required for a CREDIT sale");
        }

        final Customer customer = request.getCustomerId() == null ? null
                : customerService.findActiveForSale(request.getCustomerId(), store.getId(), completing);
        final BusinessSetting settings = store.getStoreSettings();
        if (completing) {
            entityManager.refresh(settings, LockModeType.PESSIMISTIC_WRITE);
        }
        final Map<UUID, Product> products = productService.findActiveForSale(productIds, store.getId(), completing);
        final Totals totals = SaleCalculator.computeTotals(request, itemRequests, paymentRequests, products, store, customer);
        SaleCalculator.validateAgainstClient(request, totals, completing);
        if (completing) {
            SaleCalculator.requireStock(totals.lines());
        }

        sale.setSaleType(request.getSaleType());
        sale.setCustomer(customer);
        sale.setCurrencyCode(store.getCurrencyCode());
        sale.setDescription(trimToNull(request.getDescription()));
        sale.setStatus(target);
        applyTotals(sale, totals, store, customer);

        sale.getSaleItems().clear();
        sale.getPayments().clear();
        saleRepository.flush();
        totals.lines().forEach(line -> sale.getSaleItems().add(newItem(sale, line)));
        paymentRequests.forEach(p -> sale.getPayments().add(newPayment(sale, p)));
        if (completing) {
            sale.setInvoiceNumber(settings.getInvoicePrefix() + settings.getNextInvoiceNumber());
            settings.setNextInvoiceNumber(settings.getNextInvoiceNumber() + 1);
        }
        saleRepository.saveAndFlush(sale);
        if (completing) {
            commitSideEffects(sale, store, customer, totals);
        }
    }

    private static void applyTotals(final Sale sale, final Totals totals, final Store store, final Customer customer) {
        sale.setSubtotal(totals.subtotal());
        sale.setDiscountAmount(totals.discount());
        sale.setTaxableAmount(totals.taxable());
        sale.setTaxAmount(totals.salesTax());
        sale.setFurtherTaxAmount(totals.furtherTax());
        sale.setExtraTaxAmount(totals.extraTax());
        sale.setFedAmount(totals.fed());
        sale.setSalesTaxWithheldAmount(totals.salesTaxWithheld());
        sale.setIncomeTaxWithheldAmount(totals.incomeTaxWithheld());
        sale.setTotalAmount(totals.total());
        sale.setNetPayableAmount(totals.netPayable());
        sale.setTaxPricingMode(totals.taxPricingMode());
        sale.setTotalPaid(totals.paid());
        sale.setRemaining(totals.netPayable().subtract(totals.paid()));

        sale.setStoreRegistrationStatusSnapshot(
                store != null && store.getSalesTaxRegistrationStatus() != null
                        ? store.getSalesTaxRegistrationStatus()
                        : TaxRegistrationStatus.UNREGISTERED);
        sale.setStoreStrnSnapshot(store != null ? store.getStrn() : null);

        sale.setCustomerRegistrationStatusSnapshot(
                customer != null && customer.getSalesTaxRegistrationStatus() != null
                        ? customer.getSalesTaxRegistrationStatus()
                        : TaxRegistrationStatus.UNREGISTERED);
        sale.setCustomerStrnSnapshot(customer != null ? customer.getStrn() : null);
        sale.setCustomerNtnCnicSnapshot(customer != null ? (customer.getNtn() != null ? customer.getNtn() : customer.getCnic()) : null);
    }

    private static SaleItem newItem(final Sale sale, final Line line) {
        final SaleItem item = new SaleItem();
        item.setSale(sale);
        item.setProduct(line.product());
        item.setProductName(line.product().getName());
        item.setSku(line.product().getSku());
        item.setPctCode(line.product().getPctCode());
        final String uomDescription = (line.product().getUnitsOfMeasure() != null)
                ? (line.product().getUnitsOfMeasure().getFbrUomDescription() != null
                    ? line.product().getUnitsOfMeasure().getFbrUomDescription()
                    : line.product().getUnitsOfMeasure().getName())
                : null;
        item.setUoM(uomDescription);
        item.setFbrQuantity(line.fbrQuantity());
        item.setQuantity(line.quantity());
        item.setUnitPrice(line.unitPrice());
        item.setTaxMode(line.taxPricingMode() == TaxPricingMode.TAX_INCLUSIVE ? "INCLUSIVE" : "EXCLUSIVE");
        item.setTaxBasis(line.taxBasis());
        item.setRetailPrice(line.retailPrice());
        item.setTaxBase(line.taxBase());
        item.setDiscountAmount(line.discountAmount());
        item.setTaxRate(line.salesTaxRate());
        item.setTaxableAmount(line.taxableAmount());
        item.setSalesTaxRate(line.salesTaxRate());
        item.setSalesTaxAmount(line.salesTaxAmount());
        item.setFurtherTaxRate(line.furtherTaxRate());
        item.setFurtherTaxAmount(line.furtherTaxAmount());
        item.setExtraTaxRate(line.extraTaxRate());
        item.setExtraTaxAmount(line.extraTaxAmount());
        item.setFedRate(line.fedRate());
        item.setFedAmount(line.fedAmount());
        item.setSalesTaxWithheldRate(line.salesTaxWithheldRate());
        item.setSalesTaxWithheldAmount(line.salesTaxWithheldAmount());
        item.setIncomeTaxWithheldRate(line.incomeTaxWithheldRate());
        item.setIncomeTaxWithheldAmount(line.incomeTaxWithheldAmount());
        item.setTotalTaxAmount(line.totalTaxAmount());
        item.setLineTotal(line.lineTotal());
        item.setTaxClassification(line.product().getTaxClassification() != null
                ? line.product().getTaxClassification()
                : TaxClassification.STANDARD_RATED);
        item.setSroScheduleNo(line.product().getSroScheduleNo());
        item.setTaxDetails(line.taxDetailsJson());
        return item;
    }

    @Transactional(readOnly = true)
    public CalculateSaleResponseDTO calculate(final User user, final CalculateSaleRequestDTO request) {
        final Store store = requireStore(user);
        final Set<UUID> productIds = new HashSet<>();
        for (final CalculateSaleItemRequestDTO item : request.getSaleItems()) {
            if (!productIds.add(item.getProductId())) {
                throw new BadRequestException("Product " + item.getProductId()
                        + " appears more than once; each product may only be listed once per sale");
            }
        }
        final Customer customer = request.getCustomerId() == null ? null
                : customerService.findActiveForSale(request.getCustomerId(), store.getId(), false);
        final Map<UUID, Product> products = productService.findActiveForSale(productIds, store.getId(), false);
        final Totals totals = SaleCalculator.calculate(request.getTaxPricingMode(), request.getDiscount(),
                request.getSaleItems(), products, store, customer);

        final CalculateSaleResponseDTO response = new CalculateSaleResponseDTO();
        response.setTaxPricingMode(totals.taxPricingMode());
        response.setSubtotal(totals.subtotal());
        response.setDiscountAmount(totals.discount());
        response.setTaxableAmount(totals.taxable());
        response.setTaxAmount(totals.salesTax());
        response.setFurtherTaxAmount(totals.furtherTax());
        response.setExtraTaxAmount(totals.extraTax());
        response.setFedAmount(totals.fed());
        response.setSalesTaxWithheldAmount(totals.salesTaxWithheld());
        response.setIncomeTaxWithheldAmount(totals.incomeTaxWithheld());
        response.setTotalAmount(totals.total());
        response.setNetPayableAmount(totals.netPayable());
        response.setCustomerRegistrationStatus(totals.customerRegistrationStatus());
        response.setFurtherTaxApplies(totals.furtherTaxApplies());

        final List<CalculateSaleLineResponseDTO> lines = new ArrayList<>();
        for (final Line line : totals.lines()) {
            final CalculateSaleLineResponseDTO lineDto = new CalculateSaleLineResponseDTO();
            lineDto.setProductId(line.product().getId());
            lineDto.setProductName(line.product().getName());
            lineDto.setPctCode(line.product().getPctCode());
            lineDto.setQuantity(line.quantity());
            lineDto.setUnitPrice(line.unitPrice());
            lineDto.setDiscountAmount(line.discountAmount());
            lineDto.setTaxableAmount(line.taxableAmount());
            lineDto.setTaxBasis(line.taxBasis());
            lineDto.setRetailPrice(line.retailPrice());
            lineDto.setTaxBase(line.taxBase());
            lineDto.setSalesTaxRate(line.salesTaxRate());
            lineDto.setSalesTaxAmount(line.salesTaxAmount());
            lineDto.setFurtherTaxRate(line.furtherTaxRate());
            lineDto.setFurtherTaxAmount(line.furtherTaxAmount());
            lineDto.setExtraTaxRate(line.extraTaxRate());
            lineDto.setExtraTaxAmount(line.extraTaxAmount());
            lineDto.setFedRate(line.fedRate());
            lineDto.setFedAmount(line.fedAmount());
            lineDto.setSalesTaxWithheldRate(line.salesTaxWithheldRate());
            lineDto.setSalesTaxWithheldAmount(line.salesTaxWithheldAmount());
            lineDto.setIncomeTaxWithheldRate(line.incomeTaxWithheldRate());
            lineDto.setIncomeTaxWithheldAmount(line.incomeTaxWithheldAmount());
            lineDto.setTotalTaxAmount(line.totalTaxAmount());
            lineDto.setLineTotal(line.lineTotal());
            lines.add(lineDto);
        }
        response.setLines(lines);
        return response;
    }

    private static Payment newPayment(final Sale sale, final SalePaymentRequestDTO request) {
        final Payment payment = new Payment();
        payment.setSale(sale);
        payment.setAmount(request.getAmount().setScale(2, RoundingMode.HALF_UP));
        payment.setMethod(request.getMethod() == null ? PaymentMethod.CASH : request.getMethod());
        payment.setReferenceNumber(trimToNull(request.getReferenceNumber()));
        payment.setDescription(trimToNull(request.getDescription()));
        return payment;
    }

    private void commitSideEffects(final Sale sale, final Store store, final Customer customer,
            final Totals totals) {
        for (int i = 0; i < totals.lines().size(); i++) {
            final Line line = totals.lines().get(i);
            stockMovementService.recordSale(store, line.product(), line.quantity(), sale,
                    sale.getSaleItems().get(i));
        }
        if (customer != null) {
            customerService.adjustBalance(customer, sale.getRemaining());
            ledgerEntryService.recordSale(customer, sale);
        }
        taxLedgerService.recordSale(sale, customer, totals);
        saleRepository.flush();
    }

    private void requireVoidPermission(final User user, final Sale sale, final Store store) {
        if (user.getRole() == UserRole.OWNER) {
            return;
        }
        final ZoneId zone = ZoneId.of(store.getTimezone());
        final boolean ownSaleToday = user.getRole() == UserRole.CASHIER && sale.getUser() != null
                && sale.getUser().getId().equals(user.getId())
                && sale.getSoldAt().atOffset(ZoneOffset.UTC).atZoneSameInstant(zone).toLocalDate()
                        .equals(LocalDateTime.now(zone).toLocalDate());
        if (!ownSaleToday) {
            throw new ForbiddenException("Only the store owner, or the cashier who made the sale on the "
                    + "same day, can void a sale");
        }
    }

    private void requireNotVoided(final Sale sale) {
        if (sale.getStatus() == SaleStatus.VOIDED) {
            throw new ConflictException("A VOIDED sale is read-only");
        }
    }

    private static String draftInvoiceNumber() {
        return "DRAFT-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
    }

    private static String trimToNull(final String value) {
        if (value == null) {
            return null;
        }
        final String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private UUID requireStoreId(final User user) {
        if (user.getStore() == null) {
            throw new NotFoundException("You don't have a store yet");
        }
        return user.getStore().getId();
    }

    private Store requireStore(final User user) {
        return storeRepository.findById(requireStoreId(user))
                .orElseThrow(() -> new NotFoundException("You don't have a store yet"));
    }

    private static void validateRange(final BigDecimal min, final BigDecimal max) {
        if (min != null && min.signum() < 0) {
            throw new BadRequestException("minTotalAmount must be >= 0");
        }
        if (max != null && max.signum() < 0) {
            throw new BadRequestException("maxTotalAmount must be >= 0");
        }
        if (min != null && max != null && min.compareTo(max) > 0) {
            throw new BadRequestException("minTotalAmount must be <= maxTotalAmount");
        }
    }

    @EventListener(BeforeDeleteUser.class)
    public void on(final BeforeDeleteUser event) {
        final ReferencedException referencedException = new ReferencedException();
        final Sale userSale = saleRepository.findFirstByUserId(event.getId());
        if (userSale != null) {
            referencedException.setKey("user.sale.user.referenced");
            referencedException.addParam(userSale.getId());
            throw referencedException;
        }
    }

    @EventListener(BeforeDeleteStore.class)
    public void on(final BeforeDeleteStore event) {
        final ReferencedException referencedException = new ReferencedException();
        final Sale storeSale = saleRepository.findFirstByStoreId(event.getId());
        if (storeSale != null) {
            referencedException.setKey("store.sale.store.referenced");
            referencedException.addParam(storeSale.getId());
            throw referencedException;
        }
    }

}
