package com.erp.billingservice.interfaces.rest.controller;

import com.erp.billingservice.application.service.MercadoPagoPreferenceService;
import com.erp.billingservice.interfaces.rest.dto.CreateMercadoPagoPreferenceRequest;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/payments/mercadopago")
public class MercadoPagoPreferenceController {

    private static final BigDecimal FALLBACK_AMOUNT = new BigDecimal("225.00");

    private final MercadoPagoPreferenceService preferenceService;

    public MercadoPagoPreferenceController() {
        this(new MercadoPagoPreferenceService(null, null, null));
    }

    @Autowired
    public MercadoPagoPreferenceController(MercadoPagoPreferenceService preferenceService) {
        this.preferenceService = preferenceService;
    }

    @PostMapping("/preferences")
    @PreAuthorize("hasAnyRole('SUPERADMIN', 'WORKSHOP_ADMIN', 'ADMIN_TALLER', 'SERVICE_ADVISOR', 'ASESOR', 'CUSTOMER', 'CLIENTE')")
    public ResponseEntity<Map<String, Object>> createPreference(
            @Valid @RequestBody(required = false) CreateMercadoPagoPreferenceRequest request
    ) {
        UUID quoteId = request != null && request.quoteId() != null
                ? request.quoteId()
                : UUID.randomUUID();

        var result = preferenceService.createPreference(
                new MercadoPagoPreferenceService.CreatePreferenceCommand(
                        quoteId,
                        quoteId.toString(),
                        "pref-" + UUID.randomUUID(),
                        request != null ? request.description() : null,
                        FALLBACK_AMOUNT,
                        request != null ? request.type() : null,
                        request != null ? request.customerDocumentType() : null,
                        request != null ? request.customerDocumentNumber() : null,
                        request != null ? request.customerName() : null
                )
        );

        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "preferenceId", result.preferenceId(),
                "initPoint", result.initPoint(),
                "sandboxInitPoint", result.sandboxInitPoint(),
                "amount", result.amount(),
                "currency", result.currency(),
                "externalReference", result.externalReference()
        ));
    }
}
