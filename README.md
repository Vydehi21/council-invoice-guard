# The Invoice That Almost Got Paid: Peddi Vydehi

## The problem, in my words
A city council's accounts payable team manually retypes hundreds of supplier PDFs and scanned invoices every week. Because suppliers use inconsistent layouts and many scans are blurry or incomplete, human data-entry errors slip through—and last month, the same invoice was paid twice.

The council needs a lightweight web application that uses AI to extract structured invoice fields (vendor, invoice number, dates, PO number, line items, and totals) and automatically audits every upload so a clerk immediately knows **what is safe to approve** versus **what requires human review** before payment is released.

## Questions I asked (and the answers), and questions I'd still ask
*(No live Q&A responses were received prior to submission, so the questions below reflect what I would confirm with the council's finance lead during discovery)*:

1. **Duplicate Definition:** Does a duplicate mean an identical `(Vendor + Invoice Number)`, or can a supplier legally reuse an invoice number across different financial years or corrected credit/debit notes?
2. **PO Matching & Thresholds:** Is a Purchase Order (`PO #`) mandatory for every invoice, or are small expenses (e.g., under ₹10,000 / $500) exempt from PO matching?
3. **Approval Authority & Overrides:** When an invoice is flagged as `NEEDS REVIEW` (e.g., duplicate warning or math mismatch), should the system hard-block payment or allow a senior clerk to override it with a mandatory audit reason?
4. **ERP / Payment Integration:** Should approved invoices export as a CSV/JSON batch file or push directly via API into the council's existing accounting ledger?
5. **Data Retention & Privacy:** Since council invoices contain vendor bank details and tax IDs (GST/PAN), must document processing stay within a specific cloud region or private VPC?

## Assumptions I made
* **Soft-Gate Human-in-the-Loop Override:** Rather than hard-blocking flagged invoices (which can stall legitimate corrected invoices), the system flags risky invoices with a prominent **`Human Review Required`** banner and detailed reasons, requiring explicit clerk review before clicking **Approve for Payment**.
* **Multi-Tier Duplicate Detection:** Both `(Vendor + Invoice Number)` and `(Vendor + Total Amount)` are checked against historical MySQL records to catch potential double-billing even when minor OCR variations occur.
* **Math Tolerance & Date Rules:** Line-item sums plus tax are reconciled against the extracted total within a `1.00` unit rounding tolerance; invoices dated in the future or older than 90 days are flagged for review.
* **Mandatory PO Policy:** Municipal supplier invoices are assumed to require a Purchase Order number (`PO #`) for budget tracking; missing PO numbers automatically route the invoice to `NEEDS REVIEW`.
* **Multi-Format & Multi-Currency Inputs:** Suppliers submit both digital PDFs and degraded image scans (`JPG`/`PNG`) across multiple currencies (`INR`, `EUR`, `USD`, `GBP`).

## What I built and how to run it

### Tech Stack
* **Frontend:** React (Vite), Axios, Lucide Icons
* **Backend:** Java, Spring Boot (Spring Web, Spring Data JPA), RestTemplate, Jackson
* **Database:** MySQL (`smartdocs_invoices`)
* **AI Extraction:** Google Gemini Multimodal API (`gemini-3.5-flash-lite`) for native PDF and image vision parsing

### Key Features
1. **Multimodal AI Extraction:** Reads digital PDFs and scanned images directly into a strict JSON schema (`vendorName`, `invoiceNumber`, `poNumber`, `invoiceDate`, `dueDate`, `subtotal`, `taxAmount`, `totalAmount`, `currency`, `aiConfidence`, and `lineItems`).
2. **Automated Trust & Risk Engine:**
   * **Duplicate Detection:** Checks historical MySQL records for duplicate `(vendorName + invoiceNumber)` and matching `(vendorName + totalAmount)`.
   * **Math Reconciliation:** Verifies `SUM(lineItems) + taxAmount == totalAmount`.
   * **Date, Completeness & Confidence Audit:** Flags future dates, stale invoices (>90 days), missing vendor/invoice identifiers, missing PO numbers, or AI confidence below `85%`.
3. **Clerk Review & Correction Workflow:** Clerks can inspect warnings, edit extracted fields if needed, and explicitly approve verified invoices (`APPROVED`).

### Local Setup Instructions
1. **Database Setup (MySQL):**
   ```sql
   CREATE DATABASE smartdocs_invoices;
   ```
   *(Spring Boot JPA `ddl-auto=update` automatically creates the `invoices` and `invoice_line_items` tables on startup.)*
2. **Backend Setup (Spring Boot):**
   * Set your environment variables:
     ```bash
     export GEMINI_API_KEY=your_api_key_here
     export DB_USERNAME=root
     export DB_PASSWORD=your_mysql_password
     ```
   * Run: `./mvnw spring-boot:run` (starts on `http://localhost:8080`).
3. **Frontend Setup (React):**
   * Navigate to `frontend/`, run `npm install`, then `npm run dev` (starts on `http://localhost:5173`).

## How I checked it works
I tested the application across **6 distinct scenarios** spanning clean digital PDFs, duplicate uploads, math overcharges, multi-column VAT tables, stale/missing-PO bills, and a degraded Indian corporate payment voucher:

| # | Test Document | Extracted Key Fields | System Decision | What the Tool Got Wrong & How I Checked It |
| :--- | :--- | :--- | :--- | :--- |
| **1** | `Hyderabad Municipal Supplies` & `Secunderabad Civic Infrastructure` (Clean digital PDFs, INR) | Vendor, Inv `#HMS-2026-104` / `#SCI-2026-412`, PO `#PO-2026-889` / `#PO-2026-995`, Line items, Subtotal + 18% GST = Total | **SAFE TO APPROVE** | **Checked:** Extracted fields, GST math (`27,000 + 4,860 = 31,860`), and PO numbers matched the source PDFs 100% with zero false alarms. |
| **2** | `Secunderabad Civic Infrastructure` & `Examplewebshop.com` (Re-uploaded exact same files) | Same Vendor, Invoice `#`, and Total Amount | **NEEDS REVIEW** (`CRITICAL: Duplicate invoice number found!`) | **Checked:** Backend queried MySQL and immediately flagged both exact-invoice-number and matching-amount warnings, even when prior copies were already marked `APPROVED`. |
| **3** | `Deccan Electrical Works` (Math overcharge PDF, `#DEW-774`) | Item `10,000` + GST `1,800`, Billed Total `INR 12,800` | **NEEDS REVIEW** (`MATH MISMATCH: 11800.00 != 12800.00`) | **Checked:** Caught the ₹1,000 supplier overcharge automatically and routed the invoice for human inspection. |
| **4** | `Examplewebshop.com` (OCR invoice image, EUR, multi-column VAT table) | Vendor: `Examplewebshop.com`, Inv #: `18800000`, PO: `100000734`, Date: `2018-12-21`, Total: `EUR 62.95` (98% conf.) | **NEEDS REVIEW** (`MATH MISMATCH: 73.88 != 62.95`) | **What it got wrong:** Because the table displayed both *Net* (`52.02`) and *Gross/Incl. VAT* (`62.95`) columns, the LLM extracted the gross line totals (`44.84 + 14.16 + 3.95 = 62.95`), causing the tax check (`62.95 + 10.93`) to flag a mismatch. Verified manually against the source table. |
| **5** | `Metro Brands Limited` (Low-res, pixelated payment voucher scan, INR) | Run 1: `AFZAL MITRA` (`#3500038434`)<br>Run 2: `AFZAL MEHRA` (`#3500030434`, PO: Missing) | Run 1: **SAFE TO APPROVE**<br>Run 2: **NEEDS REVIEW** (`MISSING PO`) | **What it got wrong:** Heavy pixelation caused the AI to misread `ALNAZ METHA` and map Voucher No. (`5000038384`) as Invoice `#`. Across two runs, a 2-digit OCR shift (`84` vs `04`) bypassed exact-string duplicate detection—proving the need for fuzzy matching, though `MISSING PO` caught Run 2. |
| **6** | `Charminar Office Services` (`#COS-309`, Date `2026-07-15`, No PO) | Vendor: `Charminar Office Services`, Inv #: `COS-309`, Total: `INR 4,500` | **NEEDS REVIEW** (`MISSING PO` + `STALE INVOICE > 90 days`) | **Checked:** Verified both missing-PO and >90-day stale-date rules triggered simultaneously. |

### Known Limits
* **Exact-Match Duplicate Sensitivity:** As observed in Test 5, a 1–2 character OCR discrepancy on blurry scans bypasses exact `vendorName + invoiceNumber` matching.
* **Inclusive vs. Exclusive Tax Columns:** Tables displaying both pre-tax and post-tax line totals can cause the LLM to extract the gross column, producing a false-positive math warning.
* **Rate Limits / High-Demand Spikes on Free API Tier:** Heavier vision models occasionally return `503 Unavailable` during peak demand; `gemini-3.5-flash-lite` was selected for faster latency and higher availability.

## How I used AI tools
* **Code Scaffolding & Architecture:** Used an AI coding assistant to scaffold the Spring Boot REST API, JPA entities, MySQL schema, and React clerk dashboard.
* **Debugging & Iteration:** Used AI assistance to resolve Spring Boot 4 Jackson package updates (`tools.jackson.databind`), CORS preflight handling, and Gemini REST API configuration.
* **Verification & Control:** Manually verified every generated endpoint, inspected Hibernate SQL logs, checked every extracted number against the 6 test documents, and identified the multi-column VAT and low-res fuzzy-duplicate edge cases documented above.

## What I'd do next with more time
1. **Fuzzy Duplicate Matching:** Add Levenshtein similarity matching on `(Vendor Name + Invoice Number)` alongside `(Total Amount + Invoice Date ± 3 days)` so minor OCR typos on degraded scans still trigger duplicate alerts.
2. **Side-by-Side Document Viewer & Inline Editing UI:** Display the uploaded PDF/image next to the extracted fields so clerks can visually compare and edit misread fields directly in React before saving.
3. **Mandatory Override Audit Trail:** Require clerks to log a written justification (with timestamp and clerk ID) whenever approving an invoice flagged with `CRITICAL` warnings.
4. **Prompt Hardening for Tax Columns:** Explicitly instruct the extraction prompt to extract *pre-tax (net)* line amounts whenever both net and VAT-inclusive columns are present.

## Demo: https://drive.google.com/file/d/1ZilstD_vcl64itL9XKkjCn93QeSxwtE2/view?usp=sharing
