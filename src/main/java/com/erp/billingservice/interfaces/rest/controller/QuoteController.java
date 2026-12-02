package com.erp.billingservice.interfaces.rest.controller;

import com.erp.billingservice.application.usecase.CreateQuoteUseCase;
import com.erp.billingservice.application.usecase.ManageQuoteUseCase;
import com.erp.billingservice.domain.model.Quote;
import com.erp.billingservice.domain.model.QuoteStatus;
import com.erp.billingservice.interfaces.rest.dto.CreateQuoteRequest;
import com.erp.billingservice.interfaces.rest.dto.QuoteResponse;
import com.erp.billingservice.interfaces.rest.dto.UpdateQuoteDiscountRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/quotes")
@Validated
public class QuoteController {

    private final CreateQuoteUseCase createQuoteUseCase;
    private final ManageQuoteUseCase manageQuoteUseCase;

    public QuoteController(CreateQuoteUseCase createQuoteUseCase, ManageQuoteUseCase manageQuoteUseCase) {
        this.createQuoteUseCase = createQuoteUseCase;
        this.manageQuoteUseCase = manageQuoteUseCase;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('SUPERADMIN', 'WORKSHOP_ADMIN', 'ADMIN_TALLER', 'SERVICE_ADVISOR', 'ASESOR')")
    public ResponseEntity<QuoteResponse> createQuote(@Valid @RequestBody CreateQuoteRequest request) {
        CreateQuoteUseCase.CreateQuoteCommand command = new CreateQuoteUseCase.CreateQuoteCommand(
                request.workOrderId(),
                request.branchId(),
                request.discountPercentage(),
                request.notes()
        );
        Quote quote = createQuoteUseCase.createQuote(command);
        return ResponseEntity.status(HttpStatus.CREATED).body(QuoteResponse.from(quote));
    }

    @GetMapping("/me")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<List<QuoteResponse>> listMyQuotes(
            org.springframework.security.core.Authentication auth,
            @RequestParam(required = false) Instant updatedSince) {
        UUID userId = null;
        if (auth != null && auth.getName() != null) {
            try {
                userId = UUID.fromString(auth.getName());
            } catch (IllegalArgumentException ignored) {}
        }
        return ResponseEntity.ok(manageQuoteUseCase.listMyQuotes(userId).stream()
                .filter(q -> updatedSince == null || !lastUpdatedAt(q).isBefore(updatedSince))
                .map(QuoteResponse::from)
                .toList());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('SUPERADMIN', 'WORKSHOP_ADMIN', 'ADMIN_TALLER', 'SERVICE_ADVISOR', 'ASESOR', 'TECHNICIAN', 'MECANICO')")
    public ResponseEntity<QuoteResponse> getQuote(@PathVariable UUID id) {
        Quote quote = manageQuoteUseCase.getQuote(id);
        return ResponseEntity.ok()
                .eTag(computeETag(quote))
                .body(QuoteResponse.from(quote));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('SUPERADMIN', 'WORKSHOP_ADMIN', 'ADMIN_TALLER', 'SERVICE_ADVISOR', 'ASESOR', 'TECHNICIAN', 'MECANICO')")
    public ResponseEntity<List<QuoteResponse>> listQuotes(
            @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) QuoteStatus status,
            @RequestParam(required = false) Instant updatedSince,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size
    ) {
        int safeSize = Math.min(Math.max(1, size), 100);
        List<Quote> quotes = manageQuoteUseCase.listQuotes(branchId, status, Math.max(0, page), safeSize);
        return ResponseEntity.ok(quotes.stream()
                .filter(q -> updatedSince == null || !lastUpdatedAt(q).isBefore(updatedSince))
                .map(QuoteResponse::from).toList());
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('SUPERADMIN', 'WORKSHOP_ADMIN', 'ADMIN_TALLER', 'SERVICE_ADVISOR', 'ASESOR')")
    public ResponseEntity<QuoteResponse> updateDiscount(
            @PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody UpdateQuoteDiscountRequest request
    ) {
        if (ifMatch != null && !ifMatch.isBlank()) {
            Quote existing = manageQuoteUseCase.getQuote(id);
            if (!ifMatch.trim().equals(computeETag(existing))) {
                return ResponseEntity.status(HttpStatus.PRECONDITION_FAILED).build();
            }
        }
        Quote updated = manageQuoteUseCase.updateDiscount(id, request.discountPercentage(), request.notes());
        return ResponseEntity.ok()
                .eTag(computeETag(updated))
                .body(QuoteResponse.from(updated));
    }

    private static Instant lastUpdatedAt(Quote quote) {
        Instant latest = quote.getCreatedAt() != null ? quote.getCreatedAt() : Instant.EPOCH;
        if (quote.getApprovedAt() != null && quote.getApprovedAt().isAfter(latest)) {
            latest = quote.getApprovedAt();
        }
        if (quote.getCanceledAt() != null && quote.getCanceledAt().isAfter(latest)) {
            latest = quote.getCanceledAt();
        }
        return latest;
    }

    private static String computeETag(Quote quote) {
        int hash = Objects.hash(quote.getDiscountPercentage(), quote.getTotalAmount(), quote.getStatus());
        return "\"" + lastUpdatedAt(quote).toEpochMilli() + "-" + quote.getStatus().name() + "-" + hash + "\"";
    }

    @PutMapping("/{id}/sync")
    @PreAuthorize("hasAnyRole('SUPERADMIN', 'WORKSHOP_ADMIN', 'ADMIN_TALLER', 'SERVICE_ADVISOR', 'ASESOR')")
    public ResponseEntity<QuoteResponse> syncQuote(@PathVariable UUID id) {
        Quote synced = manageQuoteUseCase.syncQuote(id);
        return ResponseEntity.ok(QuoteResponse.from(synced));
    }

    @PostMapping("/{id}/approvals")
    @PreAuthorize("hasAnyRole('SUPERADMIN', 'WORKSHOP_ADMIN', 'ADMIN_TALLER', 'SERVICE_ADVISOR', 'ASESOR', 'CUSTOMER', 'CLIENTE')")
    public ResponseEntity<QuoteResponse> approveQuote(@PathVariable UUID id) {
        Quote approved = manageQuoteUseCase.approveQuote(id);
        return ResponseEntity.ok(QuoteResponse.from(approved));
    }

    @PostMapping("/{id}/cancellations")
    @PreAuthorize("hasAnyRole('SUPERADMIN', 'WORKSHOP_ADMIN', 'ADMIN_TALLER', 'SERVICE_ADVISOR', 'ASESOR', 'CUSTOMER', 'CLIENTE')")
    public ResponseEntity<QuoteResponse> cancelQuote(@PathVariable UUID id) {
        Quote canceled = manageQuoteUseCase.cancelQuote(id);
        return ResponseEntity.ok(QuoteResponse.from(canceled));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('SUPERADMIN', 'WORKSHOP_ADMIN', 'ADMIN_TALLER', 'SERVICE_ADVISOR', 'ASESOR')")
    public ResponseEntity<QuoteResponse> deleteQuote(@PathVariable UUID id) {
        Quote canceled = manageQuoteUseCase.cancelQuote(id);
        return ResponseEntity.ok(QuoteResponse.from(canceled));
    }
}
