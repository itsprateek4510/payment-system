export type StoredPacket = {
  packetId: string;
  ciphertext: string;
  packetHash: string;
  senderVpa: string;
  receiverVpa: string;
  amount: number;
  createdAt: number;
  hopCount: number;
  hops: string[]; // labels of devices that carried it
  status: "PENDING" | "UPLOADING" | "SETTLED" | "DUPLICATE_DROPPED" | "INVALID" | "REJECTED" | "ERROR";
  lastMessage?: string;
  txId?: string | null;
};

const KEY = "mesh_packets_v1";

export function loadPackets(): StoredPacket[] {
  try { return JSON.parse(localStorage.getItem(KEY) || "[]"); } catch { return []; }
}
export function savePackets(packets: StoredPacket[]) {
  localStorage.setItem(KEY, JSON.stringify(packets));
}
export function upsertPacket(p: StoredPacket) {
  const all = loadPackets();
  const i = all.findIndex(x => x.packetHash === p.packetHash);
  if (i >= 0) all[i] = { ...all[i], ...p }; else all.unshift(p);
  savePackets(all);
  return all;
}
export function removePacket(packetHash: string) {
  savePackets(loadPackets().filter(p => p.packetHash !== packetHash));
}
export function getPacket(packetHash: string) {
  return loadPackets().find(p => p.packetHash === packetHash);
}
