package com.smartdocs.invoice.service;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.smartdocs.invoice.model.Invoice;
import com.smartdocs.invoice.model.LineItem;
import com.smartdocs.invoice.repository.InvoiceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.util.UriComponentsBuilder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
@Service
@RequiredArgsConstructor
public class InvoiceService {

    private final InvoiceRepository invoiceRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${gemini.api.key}")
    private String geminiApiKey;

    public Invoice processInvoice(MultipartFile file) throws Exception {
        String base64File = Base64.getEncoder().encodeToString(file.getBytes());
        String mimeType = file.getContentType() != null ? file.getContentType() : "application/pdf";

        String prompt = """
            Extract invoice details from this document into strict JSON. Do not include markdown formatting like ```json.
            Use this exact schema:
            {
              "vendorName": "string or null",
              "invoiceNumber": "string or null",
              "invoiceDate": "YYYY-MM-DD or null",
              "dueDate": "YYYY-MM-DD or null",
              "poNumber": "string or null",
              "subtotal": 0.00,
              "taxAmount": 0.00,
              "totalAmount": 0.00,
              "currency": "INR or USD or GBP",
              "aiConfidence": 0.95,
              "lineItems": [
                {"description": "string", "quantity": 1, "unitPrice": 0.00, "lineTotal": 0.00}
              ]
            }
            If the scan is blurry, handwritten, or fields are unclear, lower the aiConfidence score accordingly (0.0 to 1.0).
            """;

        // Build Gemini Request
        String host = "generativelanguage" + "." + "googleapis" + "." + "com";
        String url = "https://" + host
                + "/v1beta/models/gemini-3.5-flash:generateContent"
                + "?key=" + geminiApiKey.trim();




        Map<String, Object> inlineData = Map.of("mime_type", mimeType, "data", base64File);
        Map<String, Object> part1 = Map.of("text", prompt);
        Map<String, Object> part2 = Map.of("inline_data", inlineData);
        Map<String, Object> content = Map.of("parts", List.of(part1, part2));
        Map<String, Object> body = Map.of("contents", List.of(content));

        RestTemplate restTemplate = new RestTemplate();
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        ResponseEntity<String> response = restTemplate.postForEntity(url, new HttpEntity<>(body, headers), String.class);
        JsonNode root = objectMapper.readTree(response.getBody());
        String aiText = root.path("candidates").get(0).path("content").path("parts").get(0).path("text").asText();
        
        // Clean markdown if AI added any
        aiText = aiText.replace("```json", "").replace("```", "").trim();
        JsonNode extracted = objectMapper.readTree(aiText);

        Invoice invoice = new Invoice();
        invoice.setFileName(file.getOriginalFilename());
        invoice.setVendorName(getTextOrNull(extracted, "vendorName"));
        invoice.setInvoiceNumber(getTextOrNull(extracted, "invoiceNumber"));
        invoice.setPoNumber(getTextOrNull(extracted, "poNumber"));
        invoice.setCurrency(extracted.path("currency").asText("USD"));
        invoice.setAiConfidence(extracted.path("aiConfidence").asDouble(0.5));

        if (getTextOrNull(extracted, "invoiceDate") != null) {
            invoice.setInvoiceDate(LocalDate.parse(extracted.get("invoiceDate").asText()));
        }
        if (getTextOrNull(extracted, "dueDate") != null) {
            invoice.setDueDate(LocalDate.parse(extracted.get("dueDate").asText()));
        }

        invoice.setSubtotal(BigDecimal.valueOf(extracted.path("subtotal").asDouble(0.0)));
        invoice.setTaxAmount(BigDecimal.valueOf(extracted.path("taxAmount").asDouble(0.0)));
        invoice.setTotalAmount(BigDecimal.valueOf(extracted.path("totalAmount").asDouble(0.0)));

        List<LineItem> items = new ArrayList<>();
        BigDecimal calculatedLineSum = BigDecimal.ZERO;

        if (extracted.has("lineItems") && extracted.get("lineItems").isArray()) {
            for (JsonNode itemNode : extracted.get("lineItems")) {
                LineItem item = new LineItem();
                item.setDescription(itemNode.path("description").asText("Item"));
                item.setQuantity(BigDecimal.valueOf(itemNode.path("quantity").asDouble(1.0)));
                item.setUnitPrice(BigDecimal.valueOf(itemNode.path("unitPrice").asDouble(0.0)));
                item.setLineTotal(BigDecimal.valueOf(itemNode.path("lineTotal").asDouble(0.0)));
                item.setInvoice(invoice);
                items.add(item);
                calculatedLineSum = calculatedLineSum.add(item.getLineTotal());
            }
        }
        invoice.setLineItems(items);

        // --- TRUST & VALIDATION ENGINE ---
        List<String> flags = new ArrayList<>();

        // 1. Duplicate Check (Solves "paid twice last month")
        if (invoice.getVendorName() != null && invoice.getInvoiceNumber() != null) {
            if (invoiceRepository.existsByVendorNameIgnoreCaseAndInvoiceNumberIgnoreCase(
                    invoice.getVendorName(), invoice.getInvoiceNumber())) {
                flags.add("CRITICAL: Duplicate invoice number found for this vendor!");
            }
        } else {
            flags.add("MISSING DATA: Vendor name or Invoice number could not be read.");
        }

        // 2. Potential Duplicate Amount Check
        if (invoice.getVendorName() != null && invoice.getTotalAmount().compareTo(BigDecimal.ZERO) > 0) {
            if (invoiceRepository.existsByVendorNameIgnoreCaseAndTotalAmount(
                    invoice.getVendorName(), invoice.getTotalAmount())) {
                flags.add("WARNING: Another invoice from this vendor has the exact same total amount.");
            }
        }

        // 3. Math Check (Line items + Tax vs Total)
        if (!items.isEmpty()) {
            BigDecimal expectedTotal = calculatedLineSum.add(invoice.getTaxAmount());
            if (expectedTotal.subtract(invoice.getTotalAmount()).abs().compareTo(new BigDecimal("1.00")) > 0) {
                flags.add("MATH MISMATCH: Line items + Tax (" + expectedTotal + ") != Invoice Total (" + invoice.getTotalAmount() + ")");
            }
        }

        // 4. Confidence & Missing PO Check
        if (invoice.getAiConfidence() < 0.85) {
            flags.add("LOW CONFIDENCE (" + (int)(invoice.getAiConfidence() * 100) + "%): Scan quality poor or ambiguous text.");
        }
        if (invoice.getPoNumber() == null) {
            flags.add("MISSING PO: No Purchase Order number found for council budget matching.");
        }
        if (invoice.getInvoiceDate() != null) {
            if (invoice.getInvoiceDate().isAfter(LocalDate.now())) {
                flags.add("DATE ANOMALY: Invoice date is in the future (" + invoice.getInvoiceDate() + ").");
            } else if (invoice.getInvoiceDate().isBefore(LocalDate.now().minusDays(90))) {
                flags.add("STALE INVOICE: Invoice is older than 90 days (" + invoice.getInvoiceDate() + ").");
            }
        }


        invoice.setRiskFlags(String.join(" | ", flags));
        invoice.setStatus(flags.isEmpty() ? "SAFE_TO_APPROVE" : "NEEDS_REVIEW");

        return invoiceRepository.save(invoice);
    }

    private String getTextOrNull(JsonNode node, String field) {
        return (node.has(field) && !node.get(field).isNull() && !node.get(field).asText().isBlank())
                ? node.get(field).asText() : null;
    }
}
