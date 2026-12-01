package com.erp.billingservice.infrastructure.client.workorder;

import com.erp.billingservice.domain.port.WorkOrderClientPort;
import com.erp.billingservice.infrastructure.persistence.rls.TenantContextHolder;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Component
public class WorkOrderClientAdapter implements WorkOrderClientPort {

    private static final Logger log = LoggerFactory.getLogger(WorkOrderClientAdapter.class);

    private final RestClient restClient;

    @org.springframework.beans.factory.annotation.Autowired
    public WorkOrderClientAdapter(
            RestClient.Builder restClientBuilder,
            @Value("${erp.clients.work-order.url:http://erp-work-order-service:8088}") String baseUrl
    ) {
        this.restClient = restClientBuilder
                .baseUrl(baseUrl)
                .build();
    }

    public WorkOrderClientAdapter(RestClient restClient) {
        this.restClient = restClient;
    }

    @Override
    @CircuitBreaker(name = "workOrderClient", fallbackMethod = "getWorkOrderFallback")
    @Retry(name = "workOrderClient")
    public Optional<WorkOrderDetail> getWorkOrder(UUID workOrderId) {
        UUID tenantId = TenantContextHolder.getTenantId();
        try {
            RestClient.RequestHeadersSpec<?> spec = restClient.get()
                    .uri("/api/v1/work-orders/{id}", workOrderId)
                    .header("X-Tenant-ID", tenantId != null ? tenantId.toString() : "");
            String authHeader = resolveAuthorizationHeader();
            if (authHeader != null) {
                spec = spec.header(HttpHeaders.AUTHORIZATION, authHeader);
            }
            WorkOrderApiResponse response = spec.retrieve()
                    .body(WorkOrderApiResponse.class);

            if (response == null) {
                return Optional.empty();
            }

            List<WorkOrderItem> items = new ArrayList<>();
            if (response.items() != null) {
                for (WorkOrderItemApiResponse item : response.items()) {
                    items.add(new WorkOrderItem(
                            "PRODUCT",
                            "Spare part " + (item.sparePartId() != null ? item.sparePartId() : ""),
                            item.quantity() != null ? new BigDecimal(item.quantity()) : BigDecimal.ONE,
                            item.laborPrice() != null ? item.laborPrice() : BigDecimal.ZERO,
                            (item.laborPrice() != null && item.quantity() != null)
                                    ? item.laborPrice().multiply(new BigDecimal(item.quantity()))
                                    : BigDecimal.ZERO
                    ));
                }
            }
            if (response.tasks() != null) {
                for (WorkOrderTaskApiResponse task : response.tasks()) {
                    BigDecimal productsSum = BigDecimal.ZERO;
                    if (task.products() != null) {
                        for (TaskProductApiResponse p : task.products()) {
                            BigDecimal qty = p.quantity() != null ? new BigDecimal(p.quantity()) : BigDecimal.ONE;
                            BigDecimal unit = p.unitPrice() != null ? p.unitPrice() : BigDecimal.ZERO;
                            BigDecimal sub = p.totalAmount() != null ? p.totalAmount() : unit.multiply(qty);
                            productsSum = productsSum.add(sub);
                            items.add(new WorkOrderItem(
                                    "PRODUCT",
                                    "Repuesto " + (p.productId() != null ? p.productId() : ""),
                                    qty,
                                    unit,
                                    sub
                            ));
                        }
                    }
                    BigDecimal taskTotal = task.totalAmount() != null ? task.totalAmount() : BigDecimal.ZERO;
                    BigDecimal laborAmount = taskTotal.subtract(productsSum);
                    if (laborAmount.compareTo(BigDecimal.ZERO) > 0 || (task.products() == null || task.products().isEmpty())) {
                        BigDecimal unitLabor = laborAmount.compareTo(BigDecimal.ZERO) > 0 ? laborAmount : BigDecimal.ZERO;
                        items.add(new WorkOrderItem(
                                "SERVICE",
                                task.description() != null ? task.description() : "Servicio de taller",
                                BigDecimal.ONE,
                                unitLabor,
                                unitLabor
                        ));
                    }
                }
            }

            return Optional.of(new WorkOrderDetail(
                    response.orderId(),
                    response.number(),
                    response.status(),
                    response.branchId(),
                    response.customerId(),
                    "Customer " + response.customerId(),
                    "00000000",
                    items
            ));
        } catch (Exception e) {
            log.warn("Error calling work order service for order {}: {}", workOrderId, e.getMessage());
            return Optional.empty();
        }
    }

    private static String resolveAuthorizationHeader() {
        var attrs = RequestContextHolder.getRequestAttributes();
        if (attrs instanceof ServletRequestAttributes servletAttrs) {
            String header = servletAttrs.getRequest().getHeader(HttpHeaders.AUTHORIZATION);
            if (header != null && !header.isBlank()) {
                return header;
            }
        }
        return null;
    }

    @Override
    public List<UUID> listMyWorkOrderIds() {
        UUID tenantId = TenantContextHolder.getTenantId();
        try {
            RestClient.RequestHeadersSpec<?> spec = restClient.get()
                    .uri("/api/v1/work-orders/me")
                    .header("X-Tenant-ID", tenantId != null ? tenantId.toString() : "");
            String authHeader = resolveAuthorizationHeader();
            if (authHeader != null) {
                spec = spec.header(HttpHeaders.AUTHORIZATION, authHeader);
            }
            WorkOrderIdItem[] response = spec.retrieve().body(WorkOrderIdItem[].class);
            if (response == null) {
                return List.of();
            }
            List<UUID> ids = new ArrayList<>();
            for (WorkOrderIdItem item : response) {
                if (item != null && item.orderId() != null) {
                    ids.add(item.orderId());
                }
            }
            return ids;
        } catch (Exception ex) {
            log.warn("Failed to list customer work orders via /me: {}", ex.getMessage());
            return List.of();
        }
    }

    private record WorkOrderIdItem(UUID orderId) {}

    public Optional<WorkOrderDetail> getWorkOrderFallback(UUID workOrderId, Throwable t) {
        log.warn("Fallback triggered for getWorkOrder {}: {}", workOrderId, t.getMessage());
        return Optional.empty();
    }

    public record WorkOrderApiResponse(
            UUID orderId,
            String number,
            String status,
            UUID branchId,
            UUID customerId,
            List<WorkOrderItemApiResponse> items,
            List<WorkOrderTaskApiResponse> tasks
    ) {}

    public record WorkOrderItemApiResponse(
            UUID sparePartId,
            Integer quantity,
            BigDecimal laborPrice
    ) {}

    public record WorkOrderTaskApiResponse(
            UUID id,
            String description,
            BigDecimal totalAmount,
            List<TaskProductApiResponse> products
    ) {}

    public record TaskProductApiResponse(
            UUID productId,
            Integer quantity,
            BigDecimal unitPrice,
            BigDecimal totalAmount
    ) {}
}
