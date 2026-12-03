package com.erp.billingservice.interfaces.rest.dto;

import com.erp.billingservice.domain.model.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class VoucherResponseTest {

    private final UUID tenantId = UUID.randomUUID();
    private final UUID workOrderId = UUID.randomUUID();
    private final UUID quoteId = UUID.randomUUID();

    private Invoice createInvoice(String document, InvoiceStatus status, BigDecimal unitPrice) {
        InvoiceLine line = new InvoiceLine(
                UUID.randomUUID(), tenantId, "SRV-01", "Service",
                BigDecimal.ONE, unitPrice, "TAXABLE_ONEROUS"
        );
        return new Invoice(
                UUID.randomUUID(),
                tenantId,
                workOrderId,
                quoteId,
                VoucherType.RECEIPT,
                new Series("B001"),
                new Correlative(15),
                document,
                "Test Customer",
                Currency.PEN,
                List.of(line),
                status,
                "https://pdf.url",
                "qr",
                null,
                Instant.now(),
                null
        );
    }

    @Test
    @DisplayName("Should handle null payments list as PENDING with full balance")
    void shouldHandleNullPayments() {
        Invoice invoice = createInvoice("12345678", InvoiceStatus.ACCEPTED, new BigDecimal("100.00"));

        VoucherResponse response = VoucherResponse.from(invoice, null);

        assertThat(response.status()).isEqualTo("PENDING");
        assertThat(response.totalPaid()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(response.balance()).isEqualByComparingTo(invoice.getTotalAmount());
        assertThat(response.payments()).isEmpty();
        assertThat(response.customerDocumentType()).isEqualTo("DNI");
        assertThat(response.fiscalNumber()).isEqualTo("B001-00000015");
    }

    @Test
    @DisplayName("Should detect RUC and compute PARTIALLY_PAID status")
    void shouldDetectRucAndPartialPayment() {
        Invoice rucInvoice = createInvoice("20123456789", InvoiceStatus.ACCEPTED, new BigDecimal("100.00"));
        Payment partial = new Payment(
                UUID.randomUUID(), tenantId, rucInvoice.getId(), "CASH",
                null, "k1", new BigDecimal("40.00"), Currency.PEN, PaymentStatus.CONFIRMED, Instant.now()
        );

        VoucherResponse rucResponse = VoucherResponse.from(rucInvoice, List.of(partial));
        assertThat(rucResponse.customerDocumentType()).isEqualTo("RUC");
        assertThat(rucResponse.status()).isEqualTo("PARTIALLY_PAID");
        assertThat(rucResponse.balance()).isEqualByComparingTo(rucInvoice.getTotalAmount().subtract(new BigDecimal("40.00")));
    }

    @Test
    @DisplayName("Should return CANCELED when invoice is VOIDED and PAID when fully paid")
    void shouldHandleVoidedAndPaidStates() {
        Invoice voided = createInvoice("12345678", InvoiceStatus.VOIDED, new BigDecimal("100.00"));
        assertThat(VoucherResponse.from(voided, List.of()).status()).isEqualTo("CANCELED");

        Invoice accepted = createInvoice("12345678", InvoiceStatus.ACCEPTED, new BigDecimal("100.00"));
        Payment full = new Payment(
                UUID.randomUUID(), tenantId, accepted.getId(), "CARD",
                null, "k2", accepted.getTotalAmount(), Currency.PEN, PaymentStatus.CONFIRMED, Instant.now()
        );
        VoucherResponse paidResponse = VoucherResponse.from(accepted, List.of(full));
        assertThat(paidResponse.status()).isEqualTo("PAID");
        assertThat(paidResponse.balance()).isEqualByComparingTo(BigDecimal.ZERO);
    }
}
