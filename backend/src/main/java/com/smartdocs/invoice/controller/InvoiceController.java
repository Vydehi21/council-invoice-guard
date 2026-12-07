package com.smartdocs.invoice.controller;

import com.smartdocs.invoice.model.Invoice;
import com.smartdocs.invoice.repository.InvoiceRepository;
import com.smartdocs.invoice.service.InvoiceService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/invoices")
@CrossOrigin(origins = "*", allowedHeaders = "*", methods = {RequestMethod.GET, RequestMethod.POST, RequestMethod.PUT, RequestMethod.DELETE, RequestMethod.OPTIONS})
@RequiredArgsConstructor
public class InvoiceController {


    private final InvoiceService invoiceService;
    private final InvoiceRepository invoiceRepository;

    @PostMapping("/upload")
    public ResponseEntity<?> uploadInvoice(@RequestParam("file") MultipartFile file) {
        try {
            return ResponseEntity.ok(invoiceService.processInvoice(file));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Failed to process invoice: " + e.getMessage());
        }
    }

    @GetMapping
    public List<Invoice> getAllInvoices() {
        return invoiceRepository.findAllByOrderByCreatedAtDesc();
    }

    @PutMapping("/{id}/approve")
    public ResponseEntity<Invoice> approveInvoice(@PathVariable Long id) {
        return invoiceRepository.findById(id).map(inv -> {
            inv.setStatus("APPROVED");
            return ResponseEntity.ok(invoiceRepository.save(inv));
        }).orElse(ResponseEntity.notFound().build());
    }
    
    @PutMapping("/{id}")
    public ResponseEntity<Invoice> updateInvoice(@PathVariable Long id, @RequestBody Invoice updated) {
        return invoiceRepository.findById(id).map(inv -> {
            inv.setVendorName(updated.getVendorName());
            inv.setInvoiceNumber(updated.getInvoiceNumber());
            inv.setPoNumber(updated.getPoNumber());
            inv.setTotalAmount(updated.getTotalAmount());
            return ResponseEntity.ok(invoiceRepository.save(inv));
        }).orElse(ResponseEntity.notFound().build());
    }

}
