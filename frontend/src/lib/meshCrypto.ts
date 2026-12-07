export type PaymentInstruction = {
  senderVpa: string;
  receiverVpa: string;
  amount: number;
  nonce: string;
  signedAt: number;
  pinHash?: string;
};

function b64ToBytes(b64: string): Uint8Array {
  const bin = atob(b64);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
  return out;
}
function bytesToB64(bytes: Uint8Array): string {
  let bin = "";
  for (let i = 0; i < bytes.length; i++) bin += String.fromCharCode(bytes[i]);
  return btoa(bin);
}
async function sha256Hex(text: string): Promise<string> {
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(text));
  return Array.from(new Uint8Array(digest)).map(b => b.toString(16).padStart(2, "0")).join("");
}

export async function importServerPublicKey(spkiBase64: string): Promise<CryptoKey> {
  return crypto.subtle.importKey(
    "spki",
    b64ToBytes(spkiBase64).buffer as ArrayBuffer,
    { name: "RSA-OAEP", hash: "SHA-256" },
    false,
    ["encrypt"]
  );
}

// Must match backend CryptoService format:
// [256 bytes RSA-encrypted AES key][12 bytes IV][AES-GCM ciphertext+tag]
export async function encryptPayload(payload: PaymentInstruction, serverPublicKeySpkiB64: string): Promise<{ ciphertext: string; packetHash: string }> {
  const pub = await importServerPublicKey(serverPublicKeySpkiB64);
  const plaintext = new TextEncoder().encode(JSON.stringify(payload));

  const aesKey = await crypto.subtle.generateKey({ name: "AES-GCM", length: 256 }, true, ["encrypt"]);
  const rawAes = new Uint8Array(await crypto.subtle.exportKey("raw", aesKey));
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const aesCipher = new Uint8Array(await crypto.subtle.encrypt({ name: "AES-GCM", iv, tagLength: 128 }, aesKey, plaintext));
  const encryptedAesKey = new Uint8Array(await crypto.subtle.encrypt({ name: "RSA-OAEP" }, pub, rawAes));

  const packed = new Uint8Array(encryptedAesKey.length + iv.length + aesCipher.length);
  packed.set(encryptedAesKey, 0);
  packed.set(iv, encryptedAesKey.length);
  packed.set(aesCipher, encryptedAesKey.length + iv.length);

  const ciphertext = bytesToB64(packed);
  const packetHash = await sha256Hex(ciphertext);
  return { ciphertext, packetHash };
}
