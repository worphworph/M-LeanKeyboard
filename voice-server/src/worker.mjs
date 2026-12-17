import { Buffer } from "node:buffer";

const MODEL = "@cf/openai/whisper-large-v3-turbo";
const MAX_SECONDS = 30;
const SAMPLE_RATE = 16000;
const MAX_BYTES = 44 + MAX_SECONDS * SAMPLE_RATE * 2;

function response(status, body) {
  return Response.json(body, { status, headers: { "Cache-Control": "no-store" } });
}

async function authorized(request, env) {
  if (typeof env.M_VOICE_TOKEN !== "string" || env.M_VOICE_TOKEN.length < 32) return false;
  const token = request.headers.get("Authorization") || "";
  if (!token.startsWith("Bearer ") || token.length > 512) return false;
  const encoder = new TextEncoder();
  const [a, b] = await Promise.all([
    crypto.subtle.digest("SHA-256", encoder.encode(token.slice(7))),
    crypto.subtle.digest("SHA-256", encoder.encode(env.M_VOICE_TOKEN))
  ]);
  const x = new Uint8Array(a), y = new Uint8Array(b);
  let diff = 0;
  for (let i = 0; i < x.length; i++) diff |= x[i] ^ y[i];
  return diff === 0;
}

// Strict canonical WAV contract: PCM signed 16-bit mono at 16 kHz, no optional chunks.
// The Android recorder creates each independent fragment with its own WAV header.
function inspectWav(bytes) {
  if (bytes.byteLength < 46 || bytes.byteLength > MAX_BYTES) return null;
  const d = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  const tag = (off, text) => [...text].every((c, i) => bytes[off + i] === c.charCodeAt(0));
  if (!tag(0, "RIFF") || !tag(8, "WAVE") || !tag(12, "fmt ") || !tag(36, "data")) return null;
  const u16 = n => d.getUint16(n, true), u32 = n => d.getUint32(n, true);
  const size = u32(40);
  if (u32(4) !== bytes.byteLength - 8 || u32(16) !== 16 ||
      u16(20) !== 1 || u16(22) !== 1 || u32(24) !== SAMPLE_RATE ||
      u32(28) !== SAMPLE_RATE * 2 || u16(32) !== 2 || u16(34) !== 16 ||
      size !== bytes.byteLength - 44 || size % 2 !== 0) return null;
  return size / (SAMPLE_RATE * 2);
}

async function boundedBody(request) {
  if (!request.body) return null;
  const reader = request.body.getReader();
  const parts = [];
  let size = 0;
  try {
    for (;;) {
      const { done, value } = await reader.read();
      if (done) break;
      size += value.byteLength;
      if (size > MAX_BYTES) { await reader.cancel(); return null; }
      parts.push(value);
    }
  } finally { reader.releaseLock(); }
  const bytes = new Uint8Array(size);
  let offset = 0;
  for (const part of parts) { bytes.set(part, offset); offset += part.byteLength; }
  return bytes;
}

export default {
  async fetch(request, env) {
    const path = new URL(request.url).pathname;
    if (path === "/health" && request.method === "GET") {
      return response(200, { service: "m-voice-server", version: "0.1.1", model: MODEL });
    }
    if (path !== "/v1/transcribe") return response(404, { error: "not_found" });
    if (request.method !== "POST") return response(405, { error: "method_not_allowed" });
    if (!await authorized(request, env)) return response(401, { error: "unauthorized" });
    if (!env.AI) return response(503, { error: "ai_unavailable" });
    const type = (request.headers.get("Content-Type") || "").split(";")[0].trim().toLowerCase();
    if (type !== "audio/wav" && type !== "audio/x-wav") return response(415, { error: "wav_required" });
    const declared = Number(request.headers.get("Content-Length") || 0);
    if (declared > MAX_BYTES) return response(413, { error: "fragment_too_large" });
    let bytes;
    try { bytes = await boundedBody(request); } catch { return response(400, { error: "invalid_body" }); }
    if (!bytes) return response(413, { error: "fragment_too_large" });
    const seconds = inspectWav(bytes);
    if (seconds === null) return response(422, { error: "invalid_wav", format: "pcm16-mono-16000Hz", max_seconds: MAX_SECONDS });
    const id = request.headers.get("X-Segment-ID");
    if (!id || !/^[a-zA-Z0-9_-]{1,80}$/.test(id)) return response(400, { error: "segment_id_required" });
    const started = Date.now();
    try {
      // Do not force a language or request translation. No raw audio or text logging.
      const result = await env.AI.run(MODEL, {
        audio: Buffer.from(bytes).toString("base64"),
        task: "transcribe", vad_filter: true, condition_on_previous_text: false
      });
      if (typeof result?.text !== "string") return response(502, { error: "invalid_model_response", segment_id: id });
      return response(200, { segment_id: id, text: result.text.trim(), audio_seconds: seconds, elapsed_ms: Date.now() - started });
    } catch (err) {
      // Return only recognized numeric provider codes, not arbitrary exception text.
      const message = String(err?.message || "");
      const known = new Set([3003,3006,3007,3008,3023,3036,3040,3041,3042,5004,5005,5007,5016,5018,5019,5028,5035]);
      const candidates = [Number(err?.code), ...Array.from(message.matchAll(/\b\d{4}\b/g), m => Number(m[0]))];
      const code = candidates.find(n => known.has(n)) || null;
      const common = { segment_id: id, provider_code: code, elapsed_ms: Date.now() - started };
      if (code === 3036 || /quota|neuron/i.test(message)) return response(429, { error: "provider_limit", ...common });
      if (code === 3040 || /rate.limit|capacity|429/i.test(message)) return response(503, { error: "provider_busy", ...common });
      if ([3023,3041,5016,5018,5035].includes(code)) return response(403, { error: "provider_access_denied", ...common });
      if ([3003,3006,5004,5005,5007,3042,5019,5028].includes(code)) return response(502, { error: "provider_request_rejected", ...common });
      return response(503, { error: "transcription_unavailable", ...common });
    }
  }
};
