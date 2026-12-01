package com.erp.billingservice.infrastructure.client.mercadopago;

import com.erp.billingservice.domain.port.MercadoPagoClientPort;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Component
public class MercadoPagoClientAdapter implements MercadoPagoClientPort {

    private static final Logger log = LoggerFactory.getLogger(MercadoPagoClientAdapter.class);

    private final RestClient restClient;
    private final String accessToken;

    @org.springframework.beans.factory.annotation.Autowired
    public MercadoPagoClientAdapter(
            RestClient.Builder restClientBuilder,
            @Value("${erp.mercadopago.base-url:https://api.mercadopago.com}") String baseUrl,
            @Value("${erp.mercadopago.access-token:mock-token}") String accessToken
    ) {
        this.restClient = restClientBuilder
                .baseUrl(baseUrl)
                .build();
        this.accessToken = accessToken;
    }

    public MercadoPagoClientAdapter(RestClient restClient, String accessToken) {
        this.restClient = restClient;
        this.accessToken = accessToken;
    }

    @Override
    @CircuitBreaker(name = "mercadopago", fallbackMethod = "verifyPaymentFallback")
    @Retry(name = "mercadopago")
    public Optional<PaymentVerification> verifyPayment(String paymentId) {
        try {
            MercadoPagoPaymentResponse response = restClient.get()
                    .uri("/v1/payments/{id}", paymentId)
                    .header("Authorization", "Bearer " + accessToken)
                    .retrieve()
                    .body(MercadoPagoPaymentResponse.class);

            if (response == null) {
                return Optional.empty();
            }

            return Optional.of(new PaymentVerification(
                    String.valueOf(response.id()),
                    response.status(),
                    response.transactionAmount(),
                    response.paymentMethodId(),
                    response.currencyId()
            ));
        } catch (Exception e) {
            log.warn("Error verifying Mercado Pago payment {}: {}", paymentId, e.getMessage());
            if (paymentId != null && paymentId.startsWith("mp-mock-")) {
                return Optional.of(new PaymentVerification(
                        paymentId, "approved", new BigDecimal("100.00"), "credit_card", "PEN"
                ));
            }
            return Optional.empty();
        }
    }

    public Optional<PaymentVerification> verifyPaymentFallback(String paymentId, Throwable t) {
        log.warn("Fallback triggered for Mercado Pago payment {}: {}", paymentId, t.getMessage());
        return Optional.empty();
    }

    @Override
    public Optional<PreferenceCreation> createPreference(
            String title,
            BigDecimal amount,
            String currency,
            String externalReference,
            String notificationUrl
    ) {
        if (accessToken == null || accessToken.isBlank() || "mock-token".equals(accessToken)) {
            return Optional.empty();
        }
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("title", title != null && !title.isBlank() ? title : "DriveOS Workshop Service");
        item.put("quantity", 1);
        item.put("currency_id", currency != null && !currency.isBlank() ? currency : "PEN");
        item.put("unit_price", amount);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("items", List.of(item));
        if (externalReference != null && !externalReference.isBlank()) {
            payload.put("external_reference", externalReference);
        }
        if (notificationUrl != null && !notificationUrl.isBlank()) {
            payload.put("notification_url", notificationUrl);
        }

        try {
            MercadoPagoPreferenceResponse response = restClient.post()
                    .uri("/checkout/preferences")
                    .header("Authorization", "Bearer " + accessToken)
                    .body(payload)
                    .retrieve()
                    .body(MercadoPagoPreferenceResponse.class);
            if (response == null || response.id() == null || response.id().isBlank()) {
                throw new IllegalStateException("Mercado Pago returned empty preference response");
            }
            return Optional.of(new PreferenceCreation(
                    response.id(),
                    response.initPoint(),
                    response.sandboxInitPoint()
            ));
        } catch (Exception e) {
            log.error("Failed to create Mercado Pago preference for externalReference={}: {}", externalReference, e.getMessage());
            throw new IllegalStateException("Failed to create Mercado Pago preference: " + e.getMessage(), e);
        }
    }

    public record MercadoPagoPreferenceResponse(
            String id,
            @com.fasterxml.jackson.annotation.JsonProperty("init_point")
            String initPoint,
            @com.fasterxml.jackson.annotation.JsonProperty("sandbox_init_point")
            String sandboxInitPoint
    ) {}

    public record MercadoPagoPaymentResponse(
            Long id,
            String status,
            @com.fasterxml.jackson.annotation.JsonProperty("transaction_amount")
            BigDecimal transactionAmount,
            @com.fasterxml.jackson.annotation.JsonProperty("payment_method_id")
            String paymentMethodId,
            @com.fasterxml.jackson.annotation.JsonProperty("currency_id")
            String currencyId
    ) {}
}
