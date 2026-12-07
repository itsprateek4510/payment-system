import { useEffect, useState } from "react";
import { Link, useParams } from "react-router-dom";
import { confirmPayment, getPaymentStatus } from "../api/public";
import type { PaymentStatusResponse } from "../types/api";

export function PayPage() {
  const { paymentId = "" } = useParams();
  const [info, setInfo] = useState<PaymentStatusResponse | null>(null);
  const [senderVpa, setSenderVpa] = useState("alice@demo");
  const [loading, setLoading] = useState(true);
  const [paying, setPaying] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const [doneMsg, setDoneMsg] = useState<string | null>(null);

  async function load() {
    setErr(null);
    try {
      const s = await getPaymentStatus(paymentId);
      setInfo(s);
    } catch (e: any) {
      setErr(e?.message || "Could not load payment");
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => { load(); }, [paymentId]);

  const settled = (info?.status === "SETTLED") || (info?.message?.toLowerCase().includes("settled") ?? false);
  const expired = info?.message?.toLowerCase().includes("expired") ?? false;

  async function onPay(e: React.FormEvent) {
    e.preventDefault();
    if (!info) return;
    setErr(null); setPaying(true);
    try {
      const res = await confirmPayment({
        paymentId,
        senderVpa,
        amount: Number(info.amount),
        clientNonce: crypto.randomUUID(),
      });
      setDoneMsg(res.message || "Payment settled");
      setInfo(res);
    } catch (e: any) {
      setErr(e?.message || "Payment failed");
      await load();
    } finally {
      setPaying(false);
    }
  }

  return (
    <div className="card narrow pay-page">
      <div className="pay-badge">Secure pay link</div>
      <h1>Pay</h1>
      {loading && <p className="muted">Loading payment...</p>}
      {err && <div className="error">{err}</div>}
      {info && (
        <>
          <div className="pay-amount">
            <div className="muted">Amount</div>
            <div className="amount">{info.currency || "INR"} {String(info.amount ?? "-")}</div>
          </div>
          <div className="pay-details">
            <div><span className="label">To</span><strong>{info.receiverVpa}</strong></div>
            <div><span className="label">Payment ID</span><code className="small">{info.paymentId}</code></div>
            <div><span className="label">Status</span><span className={`pill ${settled ? "ok" : expired ? "bad" : "pending"}`}>{info.message || info.status || "PENDING"}</span></div>
          </div>

          {settled ? (
            <div className="success">
              <div className="success-title">Payment settled</div>
              <div className="muted">{doneMsg || info.message}</div>
              {info.settledAt && <div className="muted small">Settled at: {new Date(info.settledAt).toLocaleString()}</div>}
            </div>
          ) : expired ? (
            <div className="error">This payment request has expired. Ask the receiver to create a new QR.</div>
          ) : (
            <form onSubmit={onPay} className="form">
              <label>Your VPA (sender)
                <input value={senderVpa} onChange={e => setSenderVpa(e.target.value)} placeholder="alice@demo" />
              </label>
              <p className="muted small">Demo accounts: <code>alice@demo</code> (sender) pays <code>bob@demo</code> (receiver).</p>
              <button className="btn" disabled={paying || !senderVpa}>{paying ? "Processing..." : `Pay ${info.currency || "INR"} ${String(info.amount ?? "")}`}</button>
              <p className="muted small">For offline mesh demo: use <Link to="/mesh">Mesh Relay</Link> to create an encrypted packet and hop it device-to-device before bridge upload.</p>
            </form>
          )}
        </>
      )}
    </div>
  );
}
