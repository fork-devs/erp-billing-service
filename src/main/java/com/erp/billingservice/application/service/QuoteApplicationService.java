package com.erp.billingservice.application.service;

import com.erp.billingservice.application.usecase.CreateQuoteUseCase;
import com.erp.billingservice.application.usecase.ManageQuoteUseCase;
import com.erp.billingservice.domain.event.QuoteApprovedEvent;
import com.erp.billingservice.domain.event.QuoteCanceledEvent;
import com.erp.billingservice.domain.event.QuoteCreatedEvent;
import com.erp.billingservice.domain.exception.DomainValidationException;
import com.erp.billingservice.domain.exception.QuoteConflictException;
import com.erp.billingservice.domain.exception.QuoteNotFoundException;
import com.erp.billingservice.domain.exception.TenantContextMissingException;
import com.erp.billingservice.domain.model.Quote;
import com.erp.billingservice.domain.model.QuoteItem;
import com.erp.billingservice.domain.model.QuoteItemType;
import com.erp.billingservice.domain.model.QuoteStatus;
import com.erp.billingservice.domain.port.OutboxRepositoryPort;
import com.erp.billingservice.domain.port.QuoteRepositoryPort;
import com.erp.billingservice.domain.port.WorkOrderClientPort;
import com.erp.billingservice.infrastructure.persistence.rls.TenantContextHolder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

@Service
public class QuoteApplicationService implements CreateQuoteUseCase, ManageQuoteUseCase {

    private static final Logger log = LoggerFactory.getLogger(QuoteApplicationService.class);

    private final QuoteRepositoryPort quoteRepository;
    private final WorkOrderClientPort workOrderClient;
    private final OutboxRepositoryPort outboxRepository;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate writeTransactionTemplate;
    private final TransactionTemplate readTransactionTemplate;

    public QuoteApplicationService(
            QuoteRepositoryPort quoteRepository,
            WorkOrderClientPort workOrderClient,
            OutboxRepositoryPort outboxRepository,
            ObjectMapper objectMapper
    ) {
        this(quoteRepository, workOrderClient, outboxRepository, objectMapper, null);
    }

    @Autowired
    public QuoteApplicationService(
            QuoteRepositoryPort quoteRepository,
            WorkOrderClientPort workOrderClient,
            OutboxRepositoryPort outboxRepository,
            ObjectMapper objectMapper,
            PlatformTransactionManager transactionManager
    ) {
        this.quoteRepository = quoteRepository;
        this.workOrderClient = workOrderClient;
        this.outboxRepository = outboxRepository;
        this.objectMapper = objectMapper;
        if (transactionManager != null) {
            this.writeTransactionTemplate = new TransactionTemplate(transactionManager);
            TransactionTemplate readTemplate = new TransactionTemplate(transactionManager);
            readTemplate.setReadOnly(true);
            this.readTransactionTemplate = readTemplate;
        } else {
            this.writeTransactionTemplate = null;
            this.readTransactionTemplate = null;
        }
    }

    @Override
    public Quote createQuote(CreateQuoteCommand command) {
        UUID tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null) {
            throw new TenantContextMissingException("Tenant context is required to create a quote");
        }

        executeInReadTransaction(() -> {
            Optional<Quote> existing = quoteRepository.findByWorkOrderId(command.workOrderId());
            if (existing.isPresent() && existing.get().getStatus() != QuoteStatus.CANCELED) {
                throw new QuoteConflictException("Work order " + command.workOrderId() + " already has an associated quote");
            }
            return null;
        });

        WorkOrderClientPort.WorkOrderDetail workOrder = workOrderClient.getWorkOrder(command.workOrderId())
                .orElseThrow(() -> new QuoteNotFoundException("Work order not found with ID: " + command.workOrderId()));

        if ("CANCELLED".equalsIgnoreCase(workOrder.status())
                || "CANCELED".equalsIgnoreCase(workOrder.status())
                || "REJECTED".equalsIgnoreCase(workOrder.status())) {
            throw new DomainValidationException("Cannot generate quote for work order in terminal status: " + workOrder.status());
        }

        List<QuoteItem> quoteItems = mapWorkOrderItems(tenantId, null, workOrder.items());

        return executeInWriteTransaction(() -> {
            Quote quote = Quote.create(
                    tenantId,
                    command.workOrderId(),
                    command.branchId(),
                    command.discountPercentage(),
                    command.notes(),
                    quoteItems
            );

            Quote saved = quoteRepository.save(quote);

            QuoteCreatedEvent event = QuoteCreatedEvent.of(
                    saved.getTenantId(),
                    saved.getId(),
                    saved.getWorkOrderId(),
                    saved.getBranchId(),
                    saved.getSubtotalAmount(),
                    saved.getDiscountPercentage(),
                    saved.getTotalAmount()
            );
            saveOutboxEvent(saved.getTenantId(), saved.getId(), event.eventId(), "QuoteCreated", event);

            return saved;
        });
    }

    @Override
    @Transactional(readOnly = true)
    public Quote getQuote(UUID quoteId) {
        return quoteRepository.findById(quoteId)
                .orElseThrow(() -> new QuoteNotFoundException(quoteId));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Quote> listQuotes(UUID branchId, QuoteStatus status) {
        return listQuotes(branchId, status, 0, 100);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Quote> listQuotes(UUID branchId, QuoteStatus status, int page, int size) {
        if (branchId == null) {
            return quoteRepository.findAll(status, page, size);
        }
        return quoteRepository.findByBranchId(branchId, status, page, size);
    }

    @Override
    public List<Quote> listMyQuotes(UUID userId) {
        if (userId == null) {
            return List.of();
        }
        java.util.Set<UUID> myOrderIds = java.util.Set.copyOf(workOrderClient.listMyWorkOrderIds());
        List<Quote> quotes = executeInReadTransaction(quoteRepository::findAll);
        return quotes.stream()
                .filter(q -> myOrderIds.contains(q.getWorkOrderId())
                        || workOrderClient.getWorkOrder(q.getWorkOrderId())
                                .map(wo -> userId.equals(wo.customerId()))
                                .orElse(false))
                .toList();
    }

    @Override
    public Quote syncQuote(UUID quoteId) {
        Quote quote = executeInReadTransaction(() -> getQuote(quoteId));
        WorkOrderClientPort.WorkOrderDetail workOrder = workOrderClient.getWorkOrder(quote.getWorkOrderId())
                .orElseThrow(() -> new QuoteNotFoundException("Work order not found with ID: " + quote.getWorkOrderId()));
        List<QuoteItem> refreshedItems = mapWorkOrderItems(quote.getTenantId(), quote.getId(), workOrder.items());
        return executeInWriteTransaction(() -> {
            Quote current = getQuote(quoteId);
            current.syncItems(refreshedItems);
            return quoteRepository.save(current);
        });
    }

    private List<QuoteItem> mapWorkOrderItems(UUID tenantId, UUID quoteId, List<WorkOrderClientPort.WorkOrderItem> items) {
        List<QuoteItem> mapped = new ArrayList<>();
        if (items == null) {
            return mapped;
        }
        for (WorkOrderClientPort.WorkOrderItem item : items) {
            QuoteItemType type;
            try {
                type = QuoteItemType.valueOf(item.type().toUpperCase());
            } catch (Exception e) {
                type = QuoteItemType.SERVICE;
            }
            mapped.add(new QuoteItem(
                    UUID.randomUUID(),
                    tenantId,
                    quoteId,
                    type,
                    item.description() != null ? item.description() : "Item",
                    item.quantity() != null ? item.quantity() : BigDecimal.ONE,
                    item.unitPrice() != null ? item.unitPrice() : BigDecimal.ZERO,
                    item.subtotal()
            ));
        }
        return mapped;
    }

    private <T> T executeInWriteTransaction(Supplier<T> action) {
        if (writeTransactionTemplate == null) {
            return action.get();
        }
        return writeTransactionTemplate.execute(status -> action.get());
    }

    private <T> T executeInReadTransaction(Supplier<T> action) {
        if (readTransactionTemplate == null) {
            return action.get();
        }
        return readTransactionTemplate.execute(status -> action.get());
    }

    @Override
    @Transactional
    public Quote updateDiscount(UUID quoteId, BigDecimal discountPercentage, String notes) {
        Quote quote = getQuote(quoteId);
        quote.updateDiscount(discountPercentage, notes);
        return quoteRepository.save(quote);
    }

    @Override
    @Transactional
    public Quote approveQuote(UUID quoteId) {
        Quote quote = getQuote(quoteId);
        quote.approve();
        Quote saved = quoteRepository.save(quote);

        QuoteApprovedEvent event = QuoteApprovedEvent.of(
                saved.getTenantId(),
                saved.getId(),
                saved.getWorkOrderId(),
                saved.getBranchId(),
                saved.getTotalAmount()
        );
        saveOutboxEvent(saved.getTenantId(), saved.getId(), event.eventId(), "QuoteApproved", event);

        return saved;
    }

    @Override
    @Transactional
    public Quote cancelQuote(UUID quoteId) {
        Quote quote = getQuote(quoteId);
        quote.cancel();
        Quote saved = quoteRepository.save(quote);

        QuoteCanceledEvent event = QuoteCanceledEvent.of(
                saved.getTenantId(),
                saved.getId(),
                saved.getWorkOrderId(),
                saved.getBranchId()
        );
        saveOutboxEvent(saved.getTenantId(), saved.getId(), event.eventId(), "QuoteCanceled", event);

        return saved;
    }

    private void saveOutboxEvent(UUID tenantId, UUID aggregateId, UUID eventId, String eventType, Object payload) {
        try {
            String json = objectMapper.writeValueAsString(payload);
            outboxRepository.save(tenantId, aggregateId, eventId, eventType, json);
        } catch (Exception e) {
            log.error("Failed to serialize outbox event {}: {}", eventType, e.getMessage(), e);
            throw new RuntimeException("Error persisting outbox event", e);
        }
    }
}
