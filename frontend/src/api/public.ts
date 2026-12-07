import { api } from "./client";
import type { BridgeIngestResponse, PaymentStatusResponse } from "../types/api";

export function getPaymentStatus(paymentId: string) {
  return api<PaymentStatusResponse>(`/api/public/payments/${encodeURIComponent(paymentId)}`);
}

export function confirmPayment(body: { paymentId: string; senderVpa: string; amount: number; clientNonce: string }) {
  return api<PaymentStatusResponse>("/api/public/payments/confirm", {
    method: "POST",
    body: JSON.stringify(body),
  });
}

export function getServerKey() {
  return api<{ publicKey: string; algorithm: string; hybridScheme: string }>("/api/public/server-key");
}

export function bridgeIngest(body: { packetId: string; ciphertext: string; ttl: number; createdAt: number; hopCount?: number; bridgeNodeLabel?: string }) {
  const bridgeKey = (import.meta.env.VITE_BRIDGE_INGEST_KEY as string | undefined) || "";
  return api<BridgeIngestResponse>("/api/public/bridge/ingest", {
    method: "POST",
    headers: bridgeKey ? { "X-Bridge-Key": bridgeKey } : undefined,
    body: JSON.stringify(body),
  });
}
