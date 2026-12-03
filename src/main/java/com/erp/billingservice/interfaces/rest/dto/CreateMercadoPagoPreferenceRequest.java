package com.erp.billingservice.interfaces.rest.dto;

import jakarta.validation.constraints.Size;

import java.util.UUID;

public record CreateMercadoPagoPreferenceRequest(
        UUID quoteId,
        @Size(max = 255) String description,
        @Size(max = 30) String type,
        @Size(max = 20) String customerDocumentType,
        @Size(max = 20) String customerDocumentNumber,
        @Size(max = 255) String customerName
) {
}
