package com.erp.billingservice.interfaces.rest.dto;

import com.erp.billingservice.domain.model.Invoice;
import com.erp.billingservice.domain.model.InvoiceStatus;
import com.erp.billingservice.domain.model.Payment;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public record VoucherResponse(
        UUID id,
        UUID quoteId,
        String type,
        String customerDocumentType,
        String customerDocumentNumber,
        String customerName,
        BigDecimal totalAmount,
        String status,
        String externalInvoiceId,
        String series,
        String correlative,
        String fiscalNumber,
        String pdfUrl,
        List<PaymentItem> payments,
        BigDecimal totalPaid,
        BigDecimal balance
) {
    public record PaymentItem(
            UUID id,
            BigDecimal amount,
            String method,
            Instant paidAt
    ) {
    }

    public static VoucherResponse from(Invoice invoice, List<Payment> paymentsList) {
        Objects.requireNonNull(invoice, "invoice must not be null");
        List<Payment> safePayments = paymentsList != null ? paymentsList : List.of();

        BigDecimal totalPaid = safePayments.stream()
                .map(Payment::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal balance = invoice.getTotalAmount().subtract(totalPaid);
        if (balance.compareTo(BigDecimal.ZERO) < 0) {
            balance = BigDecimal.ZERO;
        }

        String status;
        if (invoice.getSunatStatus() == InvoiceStatus.VOIDED) {
            status = "CANCELED";
        } else if (totalPaid.compareTo(invoice.getTotalAmount()) >= 0 && invoice.getTotalAmount().compareTo(BigDecimal.ZERO) > 0) {
            status = "PAID";
        } else if (totalPaid.compareTo(BigDecimal.ZERO) > 0) {
            status = "PARTIALLY_PAID";
        } else {
            status = "PENDING";
        }

        String correlativeStr = String.format("%08d", invoice.getCorrelative().getValue());
        String seriesStr = invoice.getSeries().getValue();
        String fiscalNumber = seriesStr + "-" + correlativeStr;

        String docType = resolveDocumentType(invoice.getCustomerDocument());

        List<PaymentItem> paymentItems = safePayments.stream()
                .map(p -> new PaymentItem(
                        p.getId(),
                        p.getAmount(),
                        p.getProvider(),
                        p.getCreatedAt()
                ))
                .toList();

        return new VoucherResponse(
                invoice.getId(),
                invoice.getQuoteId(),
                invoice.getVoucherType().name(),
                docType,
                invoice.getCustomerDocument(),
                invoice.getCustomerName(),
                invoice.getTotalAmount(),
                status,
                invoice.getId().toString(),
                seriesStr,
                correlativeStr,
                fiscalNumber,
                invoice.getPdfUrl(),
                paymentItems,
                totalPaid,
                balance
        );
    }

    private static String resolveDocumentType(String document) {
        if (document == null) {
            return "DOC";
        }
        String trimmed = document.trim();
        if (trimmed.length() == 11) {
            return "RUC";
        }
        if (trimmed.length() == 8) {
            return "DNI";
        }
        return "DOC";
    }
}
