export type AccountStatus = "ACTIVE" | "FROZEN";
export type PaymentRequestStatus = "PENDING" | "SETTLED" | "EXPIRED" | "CANCELLED";
export type TxStatus = "RECEIVED" | "VALIDATED" | "SETTLED" | "REJECTED" | "FAILED";

export interface AccountResponse {
  id: string;
  vpa: string;
  holderName: string;
  balance: number | string;
  currency: string;
  status: AccountStatus;
}

export interface QrPaymentResponse {
  paymentId: string;
  receiverVpa: string;
  receiverName: string;
  amount: number | string;
  currency: string;
  note?: string;
  qrPayload: string;
  expiresAt: string;
}

export interface PaymentStatusResponse {
  paymentId: string;
  packetHash?: string | null;
  senderVpa?: string | null;
  receiverVpa?: string | null;
  amount?: number | string | null;
  currency?: string | null;
  status?: TxStatus | null;
  message?: string | null;
  settledAt?: string | null;
}

export interface TransactionResponse {
  id: string;
  packetHash: string;
  senderVpa?: string | null;
  receiverVpa?: string | null;
  amount: number | string;
  currency: string;
  status: TxStatus;
  signedAt?: string | null;
  settledAt?: string | null;
  failureReason?: string | null;
}

export interface BridgeIngestResponse {
  packetId: string;
  packetHash: string;
  result: "SETTLED" | "DUPLICATE_DROPPED" | "INVALID" | "REJECTED";
  duplicate: boolean;
  message: string;
  transactionId?: string | null;
  settledAt?: string | null;
}

export interface ApiError {
  timestamp?: string;
  status?: number;
  error?: string;
  message?: string;
  path?: string;
}
