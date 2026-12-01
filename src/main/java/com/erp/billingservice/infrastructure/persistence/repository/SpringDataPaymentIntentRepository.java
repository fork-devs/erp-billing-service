package com.erp.billingservice.infrastructure.persistence.repository;

import com.erp.billingservice.infrastructure.persistence.entity.PaymentIntentJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface SpringDataPaymentIntentRepository extends JpaRepository<PaymentIntentJpaEntity, UUID> {
    Optional<PaymentIntentJpaEntity> findByExternalReference(String externalReference);
    Optional<PaymentIntentJpaEntity> findByPreferenceId(String preferenceId);

    default PaymentIntentJpaEntity upsertPending(
            UUID tenantId, UUID quoteId, String preferenceId, String externalReference,
            BigDecimal amount, String currency, String voucherType,
            String docType, String docNumber, String customerName) {
        Instant now = Instant.now();
        PaymentIntentJpaEntity entity = findByExternalReference(externalReference)
                .map(existing -> {
                    existing.setPreferenceId(preferenceId);
                    existing.setAmount(amount);
                    existing.setUpdatedAt(now);
                    return existing;
                })
                .orElseGet(() -> new PaymentIntentJpaEntity(
                        UUID.randomUUID(), tenantId, quoteId, preferenceId, externalReference,
                        amount, currency, "PENDING", voucherType, docType, docNumber, customerName, now, now));
        return save(entity);
    }
}
