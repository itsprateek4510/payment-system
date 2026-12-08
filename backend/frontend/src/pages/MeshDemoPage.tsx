import { useEffect, useMemo, useState } from "react";
import { QRCodeSVG } from "qrcode.react";
import { useLocation } from "react-router-dom";
import { bridgeIngest, getServerKey } from "../api/public";
import { encryptPayload } from "../lib/meshCrypto";
import { loadPackets, savePackets, upsertPacket, type StoredPacket } from "../lib/packetStore";

const KEY_CACHE = "mesh_server_pubkey";

function b64urlEncode(s: string) {
  return btoa(unescape(encodeURIComponent(s))).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
}
function b64urlDecode(s: string) {
  const b64 = s.replace(/-/g, "+").replace(/_/g, "/") + "===".slice((s.length + 3) % 4);
  return decodeURIComponent(escape(atob(b64)));
}
function uid() { return "pkt-" + Math.random().toString(36).slice(2, 10) + Date.now().toString(36).slice(-4); }

export function MeshDemoPage() {
  const loc = useLocation();
  const [deviceName, setDeviceName] = useState(() => localStorage.getItem("mesh_device_name") || `phone-${Math.random().toString(36).slice(2, 6)}`);
  const [pubKey, setPubKey] = useState(() => localStorage.getItem(KEY_CACHE) || "");
  const [senderVpa, setSenderVpa] = useState("alice@demo");
  const [receiverVpa, setReceiverVpa] = useState("bob@demo");
  const [amount, setAmount] = useState("50");
  const [packets, setPackets] = useState<StoredPacket[]>(() => loadPackets());
  const [selected, setSelected] = useState<StoredPacket | null>(null);
  const [importText, setImportText] = useState("");
  const [busy, setBusy] = useState<string | null>(null);
  const [msg, setMsg] = useState<string | null>(null);
  const [err, setErr] = useState<string | null>(null);

  useEffect(() => { localStorage.setItem("mesh_device_name", deviceName); }, [deviceName]);

  // auto-import from URL: #/mesh?import=<b64url>
  useEffect(() => {
    const params = new URLSearchParams(loc.search);
    const imp = params.get("import");
    if (!imp) return;
    try {
      const raw = b64urlDecode(imp);
      const p = JSON.parse(raw) as StoredPacket;
      importPacketObj(p, "url");
      window.history.replaceState({}, "", "#/mesh");
    } catch (e: any) {
      setErr("Import failed: " + (e?.message || "invalid packet"));
    }
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [loc.search]);

  function persist(next: StoredPacket[]) { setPackets(next); savePackets(next); }

  async function fetchKey() {
    setErr(null); setBusy("key");
    try {
      const k = await getServerKey();
      localStorage.setItem(KEY_CACHE, k.publicKey);
      setPubKey(k.publicKey);
      setMsg("Server public key cached. You can now create packets offline.");
    } catch (e: any) { setErr(e?.message || "Failed to fetch key (need internet once)"); }
    finally { setBusy(null); }
  }

  async function createPacket(e: React.FormEvent) {
    e.preventDefault();
    setErr(null); setMsg(null);
    if (!pubKey) { setErr("Fetch server public key first (needs internet once)."); return; }
    setBusy("encrypt");
    try {
      const payload = { senderVpa, receiverVpa, amount: Number(amount), nonce: crypto.randomUUID(), signedAt: Date.now() };
      const { ciphertext, packetHash } = await encryptPayload(payload, pubKey);
      const p: StoredPacket = {
        packetId: uid(), ciphertext, packetHash,
        senderVpa, receiverVpa, amount: Number(amount),
        createdAt: Date.now(), hopCount: 0, hops: [deviceName],
        status: "PENDING",
      };
      const next = upsertPacket(p);
      setPackets(next);
      setSelected(p);
      setMsg("Encrypted packet created locally and saved to outbox. Show QR to another phone to hop it.");
    } catch (e: any) { setErr(e?.message || "Encrypt failed"); }
    finally { setBusy(null); }
  }

  function importPacketObj(incoming: StoredPacket, source: string) {
    if (!incoming?.ciphertext || !incoming?.packetHash) throw new Error("Invalid packet");
    const existing = loadPackets().find(p => p.packetHash === incoming.packetHash);
    const hops = Array.from(new Set([...(incoming.hops || []), deviceName]));
    const merged: StoredPacket = {
      ...incoming,
      packetId: incoming.packetId || uid(),
      hopCount: Math.max(incoming.hopCount || 0, (incoming.hops?.length || 1) - 1) + (existing ? 0 : 1),
      hops,
      status: existing?.status === "SETTLED" ? "SETTLED" : (incoming.status || "PENDING"),
      lastMessage: `Imported via ${source} on ${deviceName}`,
    };
    // if this device wasn't already in hops, count as a hop
    if (!incoming.hops?.includes(deviceName)) {
      merged.hopCount = (incoming.hopCount || 0) + 1;
      merged.hops = [...(incoming.hops || []), deviceName];
    } else {
      merged.hopCount = incoming.hopCount || 0;
      merged.hops = incoming.hops;
    }
    const next = upsertPacket(merged);
    setPackets(next);
    setSelected(merged);
    setMsg(`Packet imported on ${deviceName}. Hops: ${merged.hopCount}. ${navigator.onLine ? "You can upload it as bridge now." : "No internet detected - keep it and forward/upload when online."}`);
  }

  function onImportText() {
    setErr(null); setMsg(null);
    try {
      const raw = importText.trim();
      const obj = JSON.parse(raw) as StoredPacket;
      importPacketObj(obj, "paste");
      setImportText("");
    } catch (e: any) { setErr("Invalid packet JSON: " + (e?.message || "")); }
  }

  async function uploadAsBridge(p: StoredPacket) {
    setErr(null); setMsg(null); setBusy(p.packetHash);
    try {
      const res = await bridgeIngest({
        packetId: p.packetId,
        ciphertext: p.ciphertext,
        ttl: 10,
        createdAt: p.createdAt,
        hopCount: p.hopCount,
        bridgeNodeLabel: deviceName,
      });
      const updated: StoredPacket = {
        ...p,
        status: res.result,
        lastMessage: res.message,
        txId: res.transactionId ?? null,
      };
      const next = upsertPacket(updated);
      setPackets(next);
      setSelected(updated);
      setMsg(`Bridge upload result: ${res.result} - ${res.message}`);
    } catch (e: any) {
      const updated: StoredPacket = { ...p, status: "ERROR", lastMessage: e?.message || "Upload failed" };
      const next = upsertPacket(updated); setPackets(next); setSelected(updated);
      setErr(e?.message || "Upload failed (are you online?)");
    } finally { setBusy(null); }
  }

  function copyPacket(p: StoredPacket) {
    navigator.clipboard.writeText(JSON.stringify(p));
    setMsg("Packet JSON copied. Paste it on another device's Mesh page.");
  }

  function deletePacket(hash: string) {
    const next = loadPackets().filter(p => p.packetHash !== hash);
    persist(next);
    if (selected?.packetHash === hash) setSelected(null);
  }

  const shareUrl = useMemo(() => {
    if (!selected) return "";
    const payload = b64urlEncode(JSON.stringify(selected));
    // hash route keeps it SPA-friendly
    return `${window.location.origin}${window.location.pathname}#/mesh?import=${payload}`;
  }, [selected]);

  return (
    <div className="grid">
      <section className="card">
        <h1>Offline Mesh Relay</h1>
        <p className="muted">Real flow: create encrypted packet on this device (offline OK if key cached) → show QR/copy packet → another device imports it (hop) → any online device uploads as bridge → backend settles once.</p>

        <div className="form" style={{marginBottom: 8}}>
          <label>This device name (hop label)
            <input value={deviceName} onChange={e => setDeviceName(e.target.value)} />
          </label>
          <div className="row">
            <button className="btn secondary" type="button" onClick={fetchKey} disabled={busy==="key"}>{busy==="key"?"Fetching...":"Fetch/cache server public key"}</button>
            <span className={`pill ${pubKey ? "ok" : "pending"}`}>{pubKey ? "Key cached" : "Key not cached"}</span>
            <span className={`pill ${navigator.onLine ? "ok" : "pending"}`}>{navigator.onLine ? "Online" : "Offline"}</span>
          </div>
        </div>

        <hr style={{border:"none", borderTop:"1px solid #e9eef3", margin:"16px 0"}} />
        <h2>Create encrypted packet (sender)</h2>
        <form onSubmit={createPacket} className="form">
          <label>Sender VPA<input value={senderVpa} onChange={e=>setSenderVpa(e.target.value)} /></label>
          <label>Receiver VPA<input value={receiverVpa} onChange={e=>setReceiverVpa(e.target.value)} /></label>
          <label>Amount (INR)<input type="number" min="1" step="0.01" value={amount} onChange={e=>setAmount(e.target.value)} /></label>
          <button className="btn" disabled={busy==="encrypt"}>{busy==="encrypt"?"Encrypting locally...":"Create encrypted packet (offline-capable)"}</button>
        </form>
        {err && <div className="error" style={{marginTop:12}}>{err}</div>}
        {msg && <div className="success" style={{marginTop:12}}>{msg}</div>}
      </section>

      <section className="card">
        <h2>Transfer packet to another phone (hop)</h2>
        {selected ? (
          <>
            <p className="muted small">Open this page on another phone and scan/import this packet. That phone becomes the next hop/relay.</p>
            <div className="qr-wrap"><QRCodeSVG value={shareUrl} size={210} includeMargin /></div>
            <div className="qr-meta">
              <div><span className="label">Packet</span><code>{selected.packetId}</code></div>
              <div><span className="label">Hash</span><code className="small">{selected.packetHash.slice(0, 24)}...</code></div>
              <div><span className="label">Route</span><strong>{selected.amount} INR</strong> <span className="muted">{selected.senderVpa} → {selected.receiverVpa}</span></div>
              <div><span className="label">Hops</span><span>{selected.hopCount} ({selected.hops.join(" → ") || "-"})</span></div>
              <div><span className="label">Status</span><span className={`pill ${selected.status==="SETTLED"?"ok":selected.status==="PENDING"?"pending":"bad"}`}>{selected.status}</span></div>
            </div>
            <div className="row" style={{marginTop:14}}>
              <button className="btn secondary" onClick={() => copyPacket(selected)}>Copy packet JSON</button>
              <button className="btn" onClick={() => uploadAsBridge(selected)} disabled={busy===selected.packetHash}>{busy===selected.packetHash?"Uploading...":"Upload as bridge (settle)"}</button>
            </div>
            <p className="muted small" style={{marginTop:10}}>Share link (contains packet in URL): <a className="link" href={shareUrl}>{shareUrl.slice(0, 90)}...</a></p>
          </>
        ) : <p className="muted">Create or import a packet to see its QR and hop trail.</p>}

        <hr style={{border:"none", borderTop:"1px solid #e9eef3", margin:"16px 0"}} />
        <h2>Import packet (relay receives hop)</h2>
        <label>Paste packet JSON<textarea rows={5} value={importText} onChange={e=>setImportText(e.target.value)} placeholder='{"packetId":"...","ciphertext":"..."}' /></label>
        <div className="row" style={{marginTop:10}}><button className="btn secondary" onClick={onImportText}>Import packet</button></div>
      </section>

      <section className="card" style={{gridColumn: "1 / -1"}}>
        <div className="row-between"><h2>Local packet inbox (store-and-forward)</h2><span className="muted small">{packets.length} packet(s) on this device</span></div>
        <div className="table-wrap">
          <table>
            <thead><tr><th>Packet</th><th>Route</th><th>Amount</th><th>Hops</th><th>Status</th><th>Action</th></tr></thead>
            <tbody>
              {packets.map(p => (
                <tr key={p.packetHash} onClick={() => setSelected(p)} style={{cursor:"pointer", background: selected?.packetHash===p.packetHash?"#f7fbfa":undefined}}>
                  <td><code className="small">{p.packetId}</code><div className="muted small">{p.packetHash.slice(0,16)}...</div></td>
                  <td><code>{p.senderVpa}</code> → <code>{p.receiverVpa}</code></td>
                  <td>INR {p.amount}</td>
                  <td>{p.hopCount} <span className="muted small">({p.hops.join("→")})</span></td>
                  <td><span className={`pill ${p.status==="SETTLED"?"ok":p.status==="PENDING"?"pending":"bad"}`}>{p.status}</span><div className="muted small">{p.lastMessage || ""}</div></td>
                  <td className="row">
                    <button className="btn secondary" onClick={(e)=>{e.stopPropagation(); uploadAsBridge(p);}} disabled={busy===p.packetHash}>Upload</button>
                    <button className="link-btn" onClick={(e)=>{e.stopPropagation(); deletePacket(p.packetHash);}}>Delete</button>
                  </td>
                </tr>
              ))}
              {packets.length === 0 && <tr><td colSpan={6} className="muted">No packets yet. Create one as sender or import one as relay.</td></tr>}
            </tbody>
          </table>
        </div>
        <p className="muted small" style={{marginTop:10}}>Note: this is real encrypted packet transfer + real backend idempotent settlement. “Hop” happens when another device imports the packet (QR scan/copy-paste). Automatic radio mesh (Bluetooth/WiFi Direct) needs a native mobile app; this web app demonstrates the actual store-and-forward packet and bridge-settlement flow.</p>
      </section>
    </div>
  );
}
