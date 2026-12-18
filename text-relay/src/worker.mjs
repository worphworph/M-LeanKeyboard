const HEX64 = /^[a-f0-9]{64}$/;
const ID = /^[a-zA-Z0-9_-]{16,80}$/;
const SESSION_MS = 30 * 60_000;
const PRESENCE_MS = 20_000;
const MESSAGE_MS = 90_000;
const DETAIL_MS = 90_000;
const MAX_DETAIL_BYTES = 24 * 1024;
const MAX_TEXT_BYTES = 64 * 1024;
const MAX_BODY_BYTES = MAX_TEXT_BYTES * 6 + 2048;
const DEVICE = new Set(["open", "poll", "ack", "close"]);
const CONTROLLER = new Set(["send", "status"]);
const encoder = new TextEncoder();

const reply = (status, body) => Response.json(body, {
  status, headers: { "Cache-Control": "no-store", "X-Content-Type-Options": "nosniff" }
});
export async function sha256(value) {
  return Array.from(new Uint8Array(await crypto.subtle.digest("SHA-256", encoder.encode(value))), b => b.toString(16).padStart(2, "0")).join("");
}
function equal(a, b) {
  if (typeof a !== "string" || typeof b !== "string" || a.length !== b.length) return false;
  let different = 0;
  for (let i = 0; i < a.length; i++) different |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return different === 0;
}
async function readBody(request) {
  if (!request.body) return {};
  if ((request.headers.get("Content-Type") || "").split(";")[0].trim() !== "application/json") throw new Error("json_required");
  const reader = request.body.getReader();
  const chunks = []; let size = 0;
  try {
    for (;;) {
      const { value, done } = await reader.read();
      if (done) break;
      size += value.length;
      if (size > MAX_BODY_BYTES) { await reader.cancel(); throw new Error("body_too_large"); }
      chunks.push(value);
    }
  } finally { reader.releaseLock(); }
  const bytes = new Uint8Array(size); let offset = 0;
  for (const chunk of chunks) { bytes.set(chunk, offset); offset += chunk.length; }
  const data = JSON.parse(new TextDecoder("utf-8", { fatal: true }).decode(bytes));
  if (!data || typeof data !== "object" || Array.isArray(data)) throw new Error("invalid_json");
  return data;
}
export default {
  async fetch(request, env) {
    const path = new URL(request.url).pathname;
    if (path === "/health" && request.method === "GET") return reply(200, { service:"m-keyboard-relay", version:"0.2.1", audio:false });
    const match = /^\/v1\/([a-f0-9]{64})\/(?:(clipboard)\/)?(open|poll|ack|close|send|status)$/.exec(path);
    if (!match) return reply(404, { error:"not_found" });
    if (request.method !== "POST") return reply(405, { error:"method_not_allowed" });
    const [, deviceId, lane, action] = match;
    const auth = /^Bearer ([a-f0-9]{64})$/.exec(request.headers.get("Authorization") || "");
    if (!auth) return reply(401, { error:"unauthorized" });
    const hash = await sha256(auth[1]);
    if (DEVICE.has(action) && !equal(hash, deviceId)) return reply(401, { error:"unauthorized" });
    let data;
    try { data = await readBody(request); }
    catch (error) { return reply(error.message === "body_too_large" ? 413 : 400, {error:"invalid_body"}); }
    // Do not forward caller-provided internal headers. No plaintext credentials reach storage.
    const stub = env.RELAY.get(env.RELAY.idFromName(lane === "clipboard" ? deviceId + ":clipboard" : deviceId));
    return stub.fetch("https://internal/" + action, { method:"POST", headers:{"Content-Type":"application/json","X-Relay-Hash":hash,"X-Relay-Lane":lane || "editor"}, body:JSON.stringify(data) });
  }
};

export class RelaySession {
  constructor(state) { this.storage = state.storage; this.tail = Promise.resolve(); }
  serial(fn) {
    const next = this.tail.then(fn, fn);
    this.tail = next.catch(() => {});
    return next;
  }
  fetch(request) { return this.serial(() => this.handle(request)); }
  alarm() { return this.serial(async () => { const now = Date.now(); const s = await this.load(now); if (s) await this.save(s); }); }
  async load(now) {
    const s = await this.storage.get("session");
    if (!s) return null;
    if (s.expiresAt <= now || s.presentUntil <= now) {
      await this.storage.delete("session");
      await this.storage.deleteAlarm();
      return null;
    }
    if (s.detail && s.detail.expiresAt <= now) { delete s.detail; await this.save(s); }
    if (s.pending && s.pending.expiresAt <= now) {
      s.receipts.push({ id:s.pending.id, state:"expired" });
      s.pending = null;
      await this.save(s);
    }
    return s;
  }
  async save(s) {
    await this.storage.put("session", s);
    await this.storage.setAlarm(Math.min(s.expiresAt, s.presentUntil, s.pending?.expiresAt ?? Infinity, s.detail?.expiresAt ?? Infinity));
  }
  async clear() { await this.storage.delete("session"); await this.storage.deleteAlarm(); }
  async handle(request) {
    const action = new URL(request.url).pathname.slice(1);
    if (!DEVICE.has(action) && !CONTROLLER.has(action)) return reply(404, { error:"not_found" });
    const clipboard = request.headers.get("X-Relay-Lane") === "clipboard";
    const hash = request.headers.get("X-Relay-Hash");
    if (!HEX64.test(hash || "")) return reply(401, {error:"unauthorized"});
    const data = await request.json();
    const now = Date.now();
    let s = await this.load(now);
    if (action === "open") {
      if (!ID.test(data.session || "") || !HEX64.test(data.controllerHash || "")) return reply(400, {error:"invalid_session"});
      if (s?.session === data.session) {
        if (!equal(s.controllerHash, data.controllerHash)) return reply(409, {error:"session_conflict"});
        s.presentUntil = now + PRESENCE_MS;
      } else {
        s = { session:data.session, controllerHash:data.controllerHash, expiresAt:now+SESSION_MS, presentUntil:now+PRESENCE_MS, pending:null, receipts:[] };
      }
      await this.save(s);
      return reply(200, {state:"ready", session:s.session, expiresAt:s.expiresAt});
    }
    if (CONTROLLER.has(action)) {
      if (!s) return reply(409, {error:clipboard?"clipboard_offline":"no_active_editor"});
      if (!equal(s.controllerHash, hash)) return reply(401, {error:"unauthorized"});
    } else {
      if (!s || data.session !== s.session) return reply(409, {error:"stale_session"});
    }
    if (action === "status") {
      if (data.messageId != null && !ID.test(data.messageId)) return reply(400, {error:"invalid_message_id"});
      const state = data.messageId == null ? (s.pending ? "busy" : "ready")
        : s.pending?.id === data.messageId ? "pending"
          : s.receipts.find(r => r.id === data.messageId)?.state || "unknown";
      return reply(200, {state, session:s.session, ...(clipboard && s.detail && data.messageId != null && s.detail.id === data.messageId ? {detail:s.detail.value} : {})});
    }
    if (action === "send") {
      if (data.session !== s.session) return reply(409, {error:"stale_session"});
      if (!ID.test(data.messageId || "") || typeof data.text !== "string" || !data.text.trim() || encoder.encode(data.text).length > MAX_TEXT_BYTES) return reply(400, {error:"invalid_message"});
      const found = s.receipts.find(r => r.id === data.messageId);
      if (found) return reply(200, {state:found.state, messageId:found.id});
      if (s.pending) {
        if (s.pending.id === data.messageId && s.pending.text === data.text) return reply(200, {state:"pending", messageId:data.messageId});
        return reply(409, {error:"message_pending"});
      }
      // Bounded receipt history; new activation resets it. Never silently evict old IDs.
      if (s.receipts.length >= 512) return reply(409, {error:"session_receipts_full"});
      s.pending = {id:data.messageId, text:data.text, expiresAt:now+MESSAGE_MS};
      await this.save(s);
      return reply(202, {state:"pending", messageId:data.messageId});
    }
    if (action === "poll") {
      s.presentUntil=now+PRESENCE_MS;
      await this.save(s);
      return reply(200, {session:s.session, message:s.pending ? {id:s.pending.id,text:s.pending.text} : null});
    }
    if (action === "ack") {
      if (!ID.test(data.messageId || "") || !["inserted","rejected","uncertain"].includes(data.result)) return reply(400, {error:"invalid_ack"});
      const found=s.receipts.find(r=>r.id===data.messageId);
      if (found) return reply(200, {state:found.state});
      if (s.pending?.id !== data.messageId) return reply(409, {error:"unknown_message"});
      if (data.detail !== undefined) {
        if(!clipboard || typeof data.detail !== "object" || data.detail === null || Array.isArray(data.detail) || encoder.encode(JSON.stringify(data.detail)).length > MAX_DETAIL_BYTES) return reply(400,{error:"invalid_detail"});
        s.detail={id:data.messageId,value:data.detail,expiresAt:now+DETAIL_MS};
      } else delete s.detail;
      s.receipts.push({id:data.messageId,state:data.result});
      s.pending=null; s.presentUntil=now+PRESENCE_MS;
      await this.save(s);
      return reply(200, {state:data.result});
    }
    if (action === "close") { await this.clear(); return reply(200, {state:"closed"}); }
    return reply(404, {error:"not_found"});
  }
}
