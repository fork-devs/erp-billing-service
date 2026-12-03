package com.erp.billingservice.infrastructure.persistence.repository;

import com.erp.billingservice.infrastructure.persistence.entity.QuoteEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SpringDataQuoteRepository extends JpaRepository<QuoteEntity, UUID> {

    @Override
    @EntityGraph(attributePaths = "items")
    Optional<QuoteEntity> findById(UUID id);

    @EntityGraph(attributePaths = "items")
    Optional<QuoteEntity> findByWorkOrderId(UUID workOrderId);

    @EntityGraph(attributePaths = "items")
    List<QuoteEntity> findByBranchId(UUID branchId);

    @EntityGraph(attributePaths = "items")
    List<QuoteEntity> findByBranchIdAndStatus(UUID branchId, String status);

    @Override
    @EntityGraph(attributePaths = "items")
    Page<QuoteEntity> findAll(Pageable pageable);

    @EntityGraph(attributePaths = "items")
    Page<QuoteEntity> findByStatus(String status, Pageable pageable);

    @EntityGraph(attributePaths = "items")
    Page<QuoteEntity> findByBranchId(UUID branchId, Pageable pageable);

    @EntityGraph(attributePaths = "items")
    Page<QuoteEntity> findByBranchIdAndStatus(UUID branchId, String status, Pageable pageable);
}
