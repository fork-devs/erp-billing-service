package com.erp.billingservice.infrastructure.client.payment;

import com.erp.billingservice.application.service.MercadoPagoPreferenceService;
import com.erp.billingservice.domain.port.PaymentSessionStrategy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Component
public class MercadoPagoPaymentSessionStrategy implements PaymentSessionStrategy {

    private static final BigDecimal FALLBACK_AMOUNT = new BigDecimal("225.00");

    private final MercadoPagoPreferenceService preferenceService;

    public MercadoPagoPaymentSessionStrategy() {
        this(new MercadoPagoPreferenceService(null, null, null));
    }

    @Autowired
    public MercadoPagoPaymentSessionStrategy(MercadoPagoPreferenceService preferenceService) {
        this.preferenceService = preferenceService;
    }

    @Override
    public String provider() {
        return "MERCADOPAGO";
    }

    @Override
    public PaymentSessionResult createSession(UUID sessionId, UUID quoteId, UUID invoiceId) {
        String extRef = quoteId != null ? quoteId.toString()
                : (invoiceId != null ? invoiceId.toString() : sessionId.toString());

        var result = preferenceService.createPreference(
                new MercadoPagoPreferenceService.CreatePreferenceCommand(
                        quoteId,
                        extRef,
                        "pref-" + sessionId,
                        "DriveOS Quote " + extRef,
                        FALLBACK_AMOUNT,
                        "BOLETA",
                        null,
                        null,
                        null
                )
        );

        return new PaymentSessionResult(
                sessionId,
                provider(),
                quoteId,
                invoiceId,
                "PENDING",
                result.initPoint(),
                Instant.now()
        );
    }
}
