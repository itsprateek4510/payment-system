import { useState } from "react";
import { useNavigate } from "react-router-dom";
import { useAuth } from "../auth/AuthContext";
import { listAccounts } from "../api/admin";

export function LoginPage() {
  const { login } = useAuth();
  const nav = useNavigate();
  const [username, setUsername] = useState("demo");
  const [password, setPassword] = useState("demo123");
  const [err, setErr] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  async function onSubmit(e: React.FormEvent) {
    e.preventDefault();
    setErr(null); setLoading(true);
    try {
      await listAccounts({ username, password }); // verify creds
      login({ username, password });
      nav("/");
    } catch (e: any) {
      setErr(e?.message || "Login failed");
    } finally { setLoading(false); }
  }

  return (
    <div className="card narrow">
      <h1>Admin login</h1>
      <p className="muted">Used for creating QR and viewing balances/transactions. Payer page is public.</p>
      <form onSubmit={onSubmit} className="form">
        <label>Username<input value={username} onChange={e => setUsername(e.target.value)} /></label>
        <label>Password<input type="password" value={password} onChange={e => setPassword(e.target.value)} /></label>
        {err && <div className="error">{err}</div>}
        <button className="btn" disabled={loading}>{loading ? "Checking..." : "Login"}</button>
      </form>
      <p className="muted small">Default demo: <code>demo / demo123</code> (from backend config).</p>
    </div>
  );
}
