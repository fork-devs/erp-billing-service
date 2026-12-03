package com.erp.billingservice.application.service;

import com.erp.billingservice.application.usecase.ManageQuoteUseCase;
import com.erp.billingservice.domain.exception.DomainValidationException;
import com.erp.billingservice.domain.model.Quote;
import com.erp.billingservice.domain.model.QuoteStatus;
import com.erp.billingservice.domain.port.MercadoPagoClientPort;
import com.erp.billingservice.infrastructure.persistence.repository.SpringDataPaymentIntentRepository;
import com.erp.billingservice.infrastructure.persistence.rls.TenantContextHolder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.UUID;

@Service
public class MercadoPagoPreferenceService {

    private static final String DEFAULT_CURRENCY = "PEN";
    private static final String DEFAULT_VOUCHER_TYPE = "RECEIPT";
    private static final String DEFAULT_DOC_TYPE = "DNI";
    private static final String DEFAULT_DOC_NUMBER = "00000000";
    private static final String DEFAULT_CUSTOMER_NAME = "Customer";

    private final ManageQuoteUseCase manageQuoteUseCase;
    private final MercadoPagoClientPort mercadoPagoClient;
    private final SpringDataPaymentIntentRepository paymentIntentRepository;

    @Autowired
    public MercadoPagoPreferenceService(
            @Autowired(required = false) ManageQuoteUseCase manageQuoteUseCase,
            @Autowired(required = false) MercadoPagoClientPort mercadoPagoClient,
            @Autowired(required = false) SpringDataPaymentIntentRepository paymentIntentRepository
    ) {
        this.manageQuoteUseCase = manageQuoteUseCase;
        this.mercadoPagoClient = mercadoPagoClient;
        this.paymentIntentRepository = paymentIntentRepository;
    }

    public PreferenceResult createPreference(CreatePreferenceCommand command) {
        BigDecimal amount = command.fallbackAmount();
        if (command.quoteId() != null && manageQuoteUseCase != null) {
            Quote quote = manageQuoteUseCase.getQuote(command.quoteId());
            if (quote.getStatus() != QuoteStatus.APPROVED) {
                throw new DomainValidationException("Quote must be APPROVED before creating Mercado Pago preference");
            }
            amount = quote.getTotalAmount();
        }
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new DomainValidationException("Preference amount must be greater than zero");
        }

        String externalReference = command.externalReference();
        String preferenceId = command.defaultPreferenceId();
        String initPoint = "https://www.mercadopago.com.pe/checkout/v1/redirect?pref_id=" + preferenceId;
        String sandboxInitPoint = "https://sandbox.mercadopago.com.pe/checkout/v1/redirect?pref_id=" + preferenceId;

        if (mercadoPagoClient != null) {
            String title = command.description() != null && !command.description().isBlank()
                    ? command.description()
                    : "DriveOS Quote " + externalReference;
            var created = mercadoPagoClient.createPreference(title, amount, DEFAULT_CURRENCY, externalReference, null);
            if (created.isPresent()) {
                preferenceId = created.get().preferenceId();
                if (created.get().initPoint() != null) {
                    initPoint = created.get().initPoint();
                }
                if (created.get().sandboxInitPoint() != null) {
                    sandboxInitPoint = created.get().sandboxInitPoint();
                }
            }
        }

        UUID tenantId = TenantContextHolder.getTenantId();
        if (command.quoteId() != null && paymentIntentRepository != null && tenantId != null) {
            paymentIntentRepository.upsertPending(
                    tenantId,
                    command.quoteId(),
                    preferenceId,
                    externalReference,
                    amount,
                    DEFAULT_CURRENCY,
                    nonBlankOrDefault(command.voucherType(), DEFAULT_VOUCHER_TYPE),
                    nonBlankOrDefault(command.customerDocumentType(), DEFAULT_DOC_TYPE),
                    nonBlankOrDefault(command.customerDocumentNumber(), DEFAULT_DOC_NUMBER),
                    nonBlankOrDefault(command.customerName(), DEFAULT_CUSTOMER_NAME)
            );
        }

        return new PreferenceResult(
                preferenceId,
                initPoint,
                sandboxInitPoint,
                amount,
                DEFAULT_CURRENCY,
                externalReference
        );
    }

    private String nonBlankOrDefault(String value, String fallback) {
        return (value != null && !value.isBlank()) ? value : fallback;
    }

    public record CreatePreferenceCommand(
            UUID quoteId,
            String externalReference,
            String defaultPreferenceId,
            String description,
            BigDecimal fallbackAmount,
            String voucherType,
            String customerDocumentType,
            String customerDocumentNumber,
            String customerName
    ) {
    }

    public record PreferenceResult(
            String preferenceId,
            String initPoint,
            String sandboxInitPoint,
            BigDecimal amount,
            String currency,
            String externalReference
    ) {
    }
}
