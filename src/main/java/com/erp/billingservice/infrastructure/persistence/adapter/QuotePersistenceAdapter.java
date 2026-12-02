package com.erp.billingservice.infrastructure.persistence.adapter;

import com.erp.billingservice.domain.model.Quote;
import com.erp.billingservice.domain.model.QuoteStatus;
import com.erp.billingservice.domain.port.QuoteRepositoryPort;
import com.erp.billingservice.infrastructure.persistence.entity.QuoteEntity;
import com.erp.billingservice.infrastructure.persistence.mapper.QuoteEntityMapper;
import com.erp.billingservice.infrastructure.persistence.repository.SpringDataQuoteRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Component
public class QuotePersistenceAdapter implements QuoteRepositoryPort {

    private static final int MAX_PAGE_SIZE = 100;

    private final SpringDataQuoteRepository repository;

    public QuotePersistenceAdapter(SpringDataQuoteRepository repository) {
        this.repository = repository;
    }

    @Override
    public Quote save(Quote quote) {
        QuoteEntity entity = QuoteEntityMapper.toEntity(quote);
        QuoteEntity saved = repository.save(entity);
        return QuoteEntityMapper.toDomain(saved);
    }

    @Override
    public Optional<Quote> findById(UUID quoteId) {
        return repository.findById(quoteId).map(QuoteEntityMapper::toDomain);
    }

    @Override
    public Optional<Quote> findByWorkOrderId(UUID workOrderId) {
        return repository.findByWorkOrderId(workOrderId).map(QuoteEntityMapper::toDomain);
    }

    @Override
    public List<Quote> findByBranchId(UUID branchId, QuoteStatus status) {
        List<QuoteEntity> entities = (status != null)
                ? repository.findByBranchIdAndStatus(branchId, status.name())
                : repository.findByBranchId(branchId);
        return entities.stream().map(QuoteEntityMapper::toDomain).toList();
    }

    @Override
    public List<Quote> findByBranchId(UUID branchId, QuoteStatus status, int page, int size) {
        Pageable pageable = createPageable(page, size);
        Page<QuoteEntity> result = (status != null)
                ? repository.findByBranchIdAndStatus(branchId, status.name(), pageable)
                : repository.findByBranchId(branchId, pageable);
        return result.getContent().stream().map(QuoteEntityMapper::toDomain).toList();
    }

    @Override
    public List<Quote> findAll() {
        return findAll(null, 0, MAX_PAGE_SIZE);
    }

    @Override
    public List<Quote> findAll(QuoteStatus status, int page, int size) {
        Pageable pageable = createPageable(page, size);
        Page<QuoteEntity> result = (status != null)
                ? repository.findByStatus(status.name(), pageable)
                : repository.findAll(pageable);
        return result.getContent().stream().map(QuoteEntityMapper::toDomain).toList();
    }

    private Pageable createPageable(int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), MAX_PAGE_SIZE);
        return PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt"));
    }
}
