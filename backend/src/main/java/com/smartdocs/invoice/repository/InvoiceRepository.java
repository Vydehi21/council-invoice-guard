package com.smartdocs.invoice.repository;

import com.smartdocs.invoice.model.Invoice;
import org.springframework.data.jpa.repository.JpaRepository;
import java.math.BigDecimal;
import java.util.List;

public interface InvoiceRepository extends JpaRepository<Invoice, Long> {
    boolean existsByVendorNameIgnoreCaseAndInvoiceNumberIgnoreCase(String vendorName, String invoiceNumber);
    boolean existsByVendorNameIgnoreCaseAndTotalAmount(String vendorName, BigDecimal totalAmount);
    List<Invoice> findAllByOrderByCreatedAtDesc();
}
