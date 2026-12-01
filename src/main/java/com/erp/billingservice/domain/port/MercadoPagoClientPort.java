package com.erp.billingservice.domain.port;

import java.math.BigDecimal;
import java.util.Optional;

public interface MercadoPagoClientPort {
    Optional<PaymentVerification> verifyPayment(String paymentId);

    default Optional<PreferenceCreation> createPreference(
            String title,
            BigDecimal amount,
            String currency,
            String externalReference,
            String notificationUrl
    ) {
        return Optional.empty();
    }

    record PaymentVerification(
            String paymentId,
            String status,
            BigDecimal transactionAmount,
            String paymentMethodId,
            String currencyId
    ) {}

    record PreferenceCreation(
            String preferenceId,
            String initPoint,
            String sandboxInitPoint
    ) {}
}
