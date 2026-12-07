import React, { useState, useEffect } from "react";
import axios from "axios";
import { Upload, CheckCircle, AlertTriangle, FileText, ShieldCheck } from "lucide-react";

const API_BASE = "http://localhost:8080/api/invoices";

export default function App() {
  const [invoices, setInvoices] = useState([]);
  const [selected, setSelected] = useState(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");

  useEffect(() => {
    fetchInvoices();
  }, []);

  const fetchInvoices = async () => {
    const res = await axios.get(API_BASE);
    setInvoices(res.data);
    if (res.data.length > 0 && !selected) setSelected(res.data[0]);
  };

  const handleUpload = async (e) => {
    const file = e.target.files[0];
    if (!file) return;

    setLoading(true);
    setError("");
    const formData = new FormData();
    formData.append("file", file);

    try {
      const res = await axios.post(`${API_BASE}/upload`, formData);
      setSelected(res.data);
      fetchInvoices();
    } catch (err) {
  console.error(err);
  setError(err.response?.data || err.message || "Error extracting invoice.");
}
finally {
      setLoading(false);
    }
  };

const handleApprove = async (invoiceOrId) => {
  const id = typeof invoiceOrId === "object" ? invoiceOrId.id : invoiceOrId;
  const res = await axios.put(`${API_BASE}/${id}/approve`);
  setSelected(res.data);
  fetchInvoices();
};


  return (
    <div style={{ fontFamily: "system-ui, sans-serif", maxWidth: "1200px", margin: "0 auto", padding: "20px" }}>
      <header style={{ display: "flex", justifyContent: "space-between", alignItems: "center", borderBottom: "1px solid #ddd", paddingBottom: "15px" }}>
        <div>
          <h1 style={{ margin: 0, fontSize: "22px" }}>Council Invoice Guard</h1>
          <p style={{ margin: 0, color: "#666", fontSize: "14px" }}>AI Extraction & Duplicate Prevention Portal</p>
        </div>
        <label style={{ background: "#2563eb", color: "#fff", padding: "10px 16px", borderRadius: "6px", cursor: "pointer", display: "flex", alignItems: "center", gap: "8px" }}>
          <Upload size={18} />
          {loading ? "Analyzing Invoice..." : "Upload PDF / Scan"}
          <input type="file" accept=".pdf,image/*" onChange={handleUpload} hidden disabled={loading} />
        </label>
      </header>

      {error && <div style={{ background: "#fee2e2", color: "#b91c1c", padding: "10px", marginTop: "15px", borderRadius: "6px" }}>{error}</div>}

      <div style={{ display: "grid", gridTemplateColumns: "320px 1fr", gap: "20px", marginTop: "20px" }}>
        {/* Left Sidebar: Recent Invoices */}
        <div style={{ border: "1px solid #e5e7eb", borderRadius: "8px", padding: "12px", background: "#f9fafb" }}>
          <h3 style={{ marginTop: 0, fontSize: "15px" }}>Processed Queue ({invoices.length})</h3>
          {invoices.map((inv) => (
            <div
              key={inv.id}
              onClick={() => setSelected(inv)}
              style={{
                padding: "10px",
                marginBottom: "8px",
                borderRadius: "6px",
                cursor: "pointer",
                background: selected?.id === inv.id ? "#eff6ff" : "#fff",
                border: selected?.id === inv.id ? "1px solid #3b82f6" : "1px solid #e5e7eb",
              }}
            >
              <div style={{ fontWeight: "600", fontSize: "14px" }}>{inv.vendorName || "Unknown Vendor"}</div>
              <div style={{ fontSize: "12px", color: "#555" }}>#{inv.invoiceNumber || "N/A"} • {inv.currency} {inv.totalAmount}</div>
              <span style={{
                display: "inline-block",
                marginTop: "5px",
                fontSize: "11px",
                padding: "2px 6px",
                borderRadius: "4px",
                background: inv.status === "SAFE_TO_APPROVE" || inv.status === "APPROVED" ? "#dcfce7" : "#fef3c7",
                color: inv.status === "SAFE_TO_APPROVE" || inv.status === "APPROVED" ? "#166534" : "#92400e",
              }}>
                {inv.status.replaceAll("_", " ")}
              </span>
            </div>
          ))}
        </div>

        {/* Right Panel: Extracted Details & Trust Audit */}
        {selected ? (
          <div style={{ border: "1px solid #e5e7eb", borderRadius: "8px", padding: "20px" }}>
            {/* Trust Banner */}
            <div style={{
              padding: "15px",
              borderRadius: "8px",
              marginBottom: "20px",
              background: selected.status === "NEEDS_REVIEW" ? "#fffbeb" : "#f0fdf4",
              border: `1px solid ${selected.status === "NEEDS_REVIEW" ? "#f59e0b" : "#22c55e"}`,
            }}>
              <div style={{ display: "flex", alignItems: "center", gap: "10px", fontWeight: "bold", fontSize: "16px" }}>
                {selected.status === "NEEDS_REVIEW" ? (
                  <><AlertTriangle color="#d97706" /> Human Review Required</>
                ) : (
                  <><ShieldCheck color="#16a34a" /> {selected.status === "APPROVED" ? "Approved for Payment" : "Safe to Approve"}</>
                )}
              </div>

              {selected.riskFlags && (
                <ul style={{ margin: "10px 0 0 20px", color: "#92400e", fontSize: "14px" }}>
                  {selected.riskFlags.split(" | ").map((flag, idx) => (
                    <li key={idx}>{flag}</li>
                  ))}
                </ul>
              )}
            </div>

            {/* Key Fields Grid */}
            <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr 1fr", gap: "15px", marginBottom: "20px" }}>
              <div><small style={{ color: "#666" }}>Vendor</small><div style={{ fontWeight: "600" }}>{selected.vendorName || "—"}</div></div>
              <div><small style={{ color: "#666" }}>Invoice #</small><div style={{ fontWeight: "600" }}>{selected.invoiceNumber || "—"}</div></div>
              <div><small style={{ color: "#666" }}>PO Number</small><div style={{ fontWeight: "600" }}>{selected.poNumber || "Missing"}</div></div>
              <div><small style={{ color: "#666" }}>Invoice Date</small><div>{selected.invoiceDate || "—"}</div></div>
              <div><small style={{ color: "#666" }}>Due Date</small><div>{selected.dueDate || "—"}</div></div>
              <div><small style={{ color: "#666" }}>AI Confidence</small><div>{Math.round((selected.aiConfidence || 0) * 100)}%</div></div>
            </div>

            {/* Line Items Table */}
            <h4>Line Items</h4>
            <table style={{ width: "100%", borderCollapse: "collapse", marginBottom: "20px", fontSize: "14px" }}>
              <thead>
                <tr style={{ background: "#f3f4f6", textAlign: "left" }}>
                  <th style={{ padding: "8px" }}>Description</th>
                  <th style={{ padding: "8px" }}>Qty</th>
                  <th style={{ padding: "8px" }}>Unit Price</th>
                  <th style={{ padding: "8px" }}>Total</th>
                </tr>
              </thead>
              <tbody>
                {selected.lineItems?.map((item, i) => (
                  <tr key={i} style={{ borderBottom: "1px solid #eee" }}>
                    <td style={{ padding: "8px" }}>{item.description}</td>
                    <td style={{ padding: "8px" }}>{item.quantity}</td>
                    <td style={{ padding: "8px" }}>{item.unitPrice}</td>
                    <td style={{ padding: "8px" }}>{item.lineTotal}</td>
                  </tr>
                ))}
              </tbody>
            </table>

            {/* Totals & Action */}
            <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", borderTop: "1px solid #eee", paddingTop: "15px" }}>
              <div>
                <span style={{ marginRight: "20px" }}>Subtotal: <b>{selected.subtotal}</b></span>
                <span style={{ marginRight: "20px" }}>Tax: <b>{selected.taxAmount}</b></span>
                <span style={{ fontSize: "18px" }}>Total: <b>{selected.currency} {selected.totalAmount}</b></span>
              </div>
              {selected.status !== "APPROVED" && (
                <button
                  onClick={() => handleApprove(selected.id)}
                  style={{ background: "#16a34a", color: "#fff", border: "none", padding: "10px 20px", borderRadius: "6px", cursor: "pointer", fontWeight: "600" }}
                >
                  Approve for Payment
                </button>
              )}
            </div>
          </div>
        ) : (
          <div style={{ textAlign: "center", padding: "60px", color: "#888", border: "1px dashed #ccc", borderRadius: "8px" }}>
            <FileText size={40} style={{ marginBottom: "10px" }} />
            <p>Upload an invoice PDF or image to begin verification.</p>
          </div>
        )}
      </div>
    </div>
  );
}
