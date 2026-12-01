package com.erp.billingservice.infrastructure.client.payment;

import com.erp.billingservice.application.usecase.ManageQuoteUseCase;
import com.erp.billingservice.domain.exception.DomainValidationException;
import com.erp.billingservice.domain.model.Quote;
import com.erp.billingservice.domain.model.QuoteStatus;
import com.erp.billingservice.domain.port.MercadoPagoClientPort;
import com.erp.billingservice.domain.port.PaymentSessionStrategy;
import com.erp.billingservice.infrastructure.persistence.entity.PaymentIntentJpaEntity;
import com.erp.billingservice.infrastructure.persistence.repository.SpringDataPaymentIntentRepository;
import com.erp.billingservice.infrastructure.persistence.rls.TenantContextHolder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Component
public class MercadoPagoPaymentSessionStrategy implements PaymentSessionStrategy {

    @Autowired(required = false)
    private ManageQuoteUseCase manageQuoteUseCase;

    @Autowired(required = false)
    private MercadoPagoClientPort mercadoPagoClient;

    @Autowired(required = false)
    private SpringDataPaymentIntentRepository paymentIntentRepository;

    @Override
    public String provider() {
        return "MERCADOPAGO";
    }

    @Override
    public PaymentSessionResult createSession(UUID sessionId, UUID quoteId, UUID invoiceId) {
        BigDecimal amount = new BigDecimal("225.00");
        if (quoteId != null && manageQuoteUseCase != null) {
            Quote quote = manageQuoteUseCase.getQuote(quoteId);
            if (quote.getStatus() != QuoteStatus.APPROVED) {
                throw new DomainValidationException("Quote must be APPROVED before creating Mercado Pago session");
            }
            amount = quote.getTotalAmount();
        }

        String extRef = quoteId != null ? quoteId.toString() : (invoiceId != null ? invoiceId.toString() : sessionId.toString());
        String preferenceId = "pref-" + sessionId;
        String checkoutUrl = "https://www.mercadopago.com.pe/checkout/v1/redirect?pref_id=" + preferenceId;

        if (mercadoPagoClient != null) {
            var created = mercadoPagoClient.createPreference("DriveOS Quote " + extRef, amount, "PEN", extRef, null);
            if (created.isPresent()) {
                preferenceId = created.get().preferenceId();
                if (created.get().initPoint() != null) {
                    checkoutUrl = created.get().initPoint();
                }
            }
        }

        if (quoteId != null && paymentIntentRepository != null && TenantContextHolder.getTenantId() != null) {
            Instant now = Instant.now();
            paymentIntentRepository.save(new PaymentIntentJpaEntity(
                    UUID.randomUUID(),
                    TenantContextHolder.getTenantId(),
                    quoteId,
                    preferenceId,
                    extRef,
                    amount,
                    "PEN",
                    "PENDING",
                    "BOLETA",
                    "DNI",
                    "00000000",
                    "Customer",
                    now,
                    now
            ));
        }

        return new PaymentSessionResult(
                sessionId,
                provider(),
                quoteId,
                invoiceId,
                "PENDING",
                checkoutUrl,
                Instant.now()
        );
    }
}
