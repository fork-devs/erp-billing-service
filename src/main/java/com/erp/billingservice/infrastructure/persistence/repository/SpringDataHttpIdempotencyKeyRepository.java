package com.erp.billingservice.infrastructure.persistence.repository;

import com.erp.billingservice.infrastructure.persistence.entity.HttpIdempotencyKeyEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data repository for HTTP idempotency keys.
 */
public interface SpringDataHttpIdempotencyKeyRepository extends JpaRepository<HttpIdempotencyKeyEntity, UUID> {

    Optional<HttpIdempotencyKeyEntity> findByTenantIdAndRequestMethodAndRequestPathAndIdempotencyKey(
            UUID tenantId,
            String requestMethod,
            String requestPath,
            String idempotencyKey
    );
}
