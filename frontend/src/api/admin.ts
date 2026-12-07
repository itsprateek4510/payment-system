import { api } from "./client";
import type { AccountResponse, QrPaymentResponse, TransactionResponse } from "../types/api";

export type Auth = { username: string; password: string };

export function listAccounts(auth: Auth) {
  return api<AccountResponse[]>("/api/admin/accounts", { auth });
}

export function listTransactions(auth: Auth) {
  return api<TransactionResponse[]>("/api/admin/transactions", { auth });
}

export function createQr(auth: Auth, body: { receiverVpa: string; amount: number; note?: string }) {
  return api<QrPaymentResponse>("/api/admin/payments/qr", {
    method: "POST",
    auth,
    body: JSON.stringify(body),
  });
}

export function encryptMeshPayload(auth: Auth, body: {
  senderVpa: string; receiverVpa: string; amount: number; nonce: string; signedAt: number; pinHash?: string;
}) {
  return api<{ ciphertext: string; packetHash: string }>("/api/admin/bridge/encrypt", {
    method: "POST",
    auth,
    body: JSON.stringify(body),
  });
}
