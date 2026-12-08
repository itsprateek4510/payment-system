import { useEffect, useMemo, useState } from "react";
import { QRCodeSVG } from "qrcode.react";
import { useAuth } from "../auth/AuthContext";
import { createQr, listAccounts, listTransactions } from "../api/admin";
import { getPaymentStatus } from "../api/public";
import type { AccountResponse, QrPaymentResponse, TransactionResponse } from "../types/api";
import { Navigate } from "react-router-dom";

export function AdminDashboard() {
  const { auth } = useAuth();
  const [accounts, setAccounts] = useState<AccountResponse[]>([]);
  const [txs, setTxs] = useState<TransactionResponse[]>([]);
  const [receiverVpa, setReceiverVpa] = useState("bob@demo");
  const [amount, setAmount] = useState("100");
  const [note, setNote] = useState("Interview demo payment");
  const [qr, setQr] = useState<QrPaymentResponse | null>(null);
  const [statusMsg, setStatusMsg] = useState<string>("No QR created yet.");
  const [settled, setSettled] = useState(false);
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState<string | null>(null);

  const payerLink = useMemo(() => {
    if (!qr) return "";
    // make the QR payload usable on the phone: replace localhost with current host when opened via ngrok/public url
    try {
      const url = new URL(qr.qrPayload);
      if (url.hostname === "localhost" || url.hostname === "127.0.0.1") {
        url.protocol = window.location.protocol;
        url.host = window.location.host;
        return url.toString();
      }
      return qr.qrPayload;
    } catch {
      return qr.qrPayload;
    }
  }, [qr]);

  async function refreshData() {
    if (!auth) return;
    const [a, t] = await Promise.all([listAccounts(auth), listTransactions(auth)]);
    setAccounts(a);
    setTxs(t);
  }

  useEffect(() => { if (auth) refreshData().catch(() => {}); }, [auth]);

  useEffect(() => {
    if (!qr || settled) return;
    let cancelled = false;
    const tick = async () => {
      try {
        const s = await getPaymentStatus(qr.paymentId);
        if (cancelled) return;
        setStatusMsg(s.message || (s.status ?? "PENDING"));
        if (s.status === "SETTLED" || s.message?.toLowerCase().includes("settled")) {
          setSettled(true);
          await refreshData();
        }
      } catch { /* ignore polling errors */ }
    };
    tick();
    const id = setInterval(tick, 2000);
    return () => { cancelled = true; clearInterval(id); };
  }, [qr, settled, auth]);

  if (!auth) return <Navigate to="/login" replace />;

  async function onCreate(e: React.FormEvent) {
    e.preventDefault();
    setErr(null); setBusy(true); setSettled(false);
    try {
      const res = await createQr(auth!, { receiverVpa, amount: Number(amount), note: note || undefined });
      setQr(res);
      setStatusMsg("PENDING - waiting for payer to scan and confirm...");
      await refreshData();
    } catch (e: any) {
      setErr(e?.message || "Failed to create QR");
    } finally { setBusy(false); }
  }

  return (
    <div className="grid">
      <section className="card">
        <h1>Receiver dashboard</h1>
        <p className="muted">Create a QR. A real person scans it on their phone, confirms payment, and settlement updates here.</p>
        <form onSubmit={onCreate} className="form">
          <label>Receiver VPA<input value={receiverVpa} onChange={e => setReceiverVpa(e.target.value)} placeholder="bob@demo" /></label>
          <label>Amount (INR)<input type="number" min="1" step="0.01" value={amount} onChange={e => setAmount(e.target.value)} /></label>
          <label>Note<input value={note} onChange={e => setNote(e.target.value)} /></label>
          {err && <div className="error">{err}</div>}
          <button className="btn" disabled={busy}>{busy ? "Creating..." : "Create QR"}</button>
        </form>
      </section>

      <section className="card qr-card">
        <h2>QR code</h2>
        {qr ? (
          <>
            <div className="qr-wrap">
              <QRCodeSVG value={payerLink} size={220} includeMargin />
            </div>
            <div className="qr-meta">
              <div><span className="label">Payment ID</span><code>{qr.paymentId}</code></div>
              <div><span className="label">To</span><strong>{qr.receiverName}</strong> <span className="muted">({qr.receiverVpa})</span></div>
              <div><span className="label">Amount</span><strong>{qr.currency} {String(qr.amount)}</strong></div>
              <div><span className="label">Status</span><span className={`pill ${settled ? "ok" : "pending"}`}>{statusMsg}</span></div>
              <div><span className="label">Pay link</span><a className="link" href={payerLink} target="_blank" rel="noreferrer">{payerLink}</a></div>
            </div>
            <p className="muted small">For a real other phone: run backend with <code>APP_PUBLIC_BASE_URL=https://&lt;ngrok-url&gt;</code> and open this dashboard via that same URL.</p>
          </>
        ) : (
          <p className="muted">Create a QR to show it here.</p>
        )}
      </section>

      <section className="card">
        <div className="row-between"><h2>Accounts</h2><button className="btn secondary" onClick={() => refreshData()}>Refresh</button></div>
        <div className="table-wrap">
          <table>
            <thead><tr><th>VPA</th><th>Name</th><th>Balance</th><th>Status</th></tr></thead>
            <tbody>
              {accounts.map(a => (
                <tr key={a.id}><td><code>{a.vpa}</code></td><td>{a.holderName}</td><td>{a.currency} {String(a.balance)}</td><td><span className={`pill ${a.status === 'ACTIVE' ? 'ok' : 'bad'}`}>{a.status}</span></td></tr>
              ))}
              {accounts.length === 0 && <tr><td colSpan={4} className="muted">No accounts (is backend running + seeded?)</td></tr>}
            </tbody>
          </table>
        </div>
      </section>

      <section className="card">
        <h2>Recent transactions</h2>
        <div className="table-wrap">
          <table>
            <thead><tr><th>Time</th><th>Sender</th><th>Receiver</th><th>Amount</th><th>Status</th></tr></thead>
            <tbody>
              {txs.map(t => (
                <tr key={t.id}>
                  <td className="muted small">{t.settledAt ? new Date(t.settledAt).toLocaleString() : "-"}</td>
                  <td><code>{t.senderVpa}</code></td>
                  <td><code>{t.receiverVpa}</code></td>
                  <td>{t.currency} {String(t.amount)}</td>
                  <td><span className={`pill ${t.status === 'SETTLED' ? 'ok' : t.status === 'FAILED' ? 'bad' : 'pending'}`}>{t.status}</span></td>
                </tr>
              ))}
              {txs.length === 0 && <tr><td colSpan={5} className="muted">No transactions yet.</td></tr>}
            </tbody>
          </table>
        </div>
      </section>
    </div>
  );
}
