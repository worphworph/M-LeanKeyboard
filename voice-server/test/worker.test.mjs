import test from "node:test";
import assert from "node:assert/strict";
import worker from "../src/worker.mjs";

const TOKEN = "test-token-only-not-for-production-123456789";
function wav(seconds = 1) {
  const n = Math.round(seconds * 32000), a = new Uint8Array(44 + n), d = new DataView(a.buffer);
  for (const [i, s] of [[0,"RIFF"], [8,"WAVE"], [12,"fmt "], [36,"data"]]) a.set(new TextEncoder().encode(s), i);
  d.setUint32(4, n+36, true); d.setUint32(16, 16, true); d.setUint16(20, 1, true);
  d.setUint16(22, 1, true); d.setUint32(24, 16000, true); d.setUint32(28, 32000, true);
  d.setUint16(32, 2, true); d.setUint16(34, 16, true); d.setUint32(40, n, true);
  return a;
}
const req = (body=wav(), headers={}) => new Request("https://example.com/v1/transcribe", {
  method:"POST", body, headers:{ "Content-Type":"audio/wav", Authorization:"Bearer "+TOKEN, "X-Segment-ID":"session-0", ...headers }
});
const env = (run=async()=>({text:"Zażółć gęślą jaźń. Hello world."})) => ({M_VOICE_TOKEN:TOKEN, AI:{run}});

test("health does not invoke AI", async()=> {
  const r=await worker.fetch(new Request("https://example.com/health"), {});
  assert.equal(r.status, 200);
});
test("valid WAV, no forced language or translation, preserved text and segment", async()=>{
  let calls=0;
  const r=await worker.fetch(req(),env(async(model,input)=>{
    calls++; assert.equal(model,"@cf/openai/whisper-large-v3-turbo");
    assert.equal(input.task,"transcribe"); assert.equal(input.language,undefined);
    assert.equal(input.vad_filter,true); assert.equal(Buffer.from(input.audio,"base64").length,32044);
    return {text:" Zażółć gęślą jaźń. Hello world. "};
  }));
  assert.equal(r.status,200); assert.equal(calls,1);
  const b=await r.json(); assert.equal(b.text,"Zażółć gęślą jaźń. Hello world."); assert.equal(b.segment_id,"session-0"); assert.equal(b.audio_seconds,1);
});
test("missing/incorrect token cannot consume AI quota",async()=>{
  for(const token of ["","Bearer wrong"]){
    const r=await worker.fetch(req(wav(),{Authorization:token}),env(()=>{throw Error("AI must not run")}));
    assert.equal(r.status,401);
  }
  assert.equal((await worker.fetch(req(),{})).status,401);
});
test("invalid MIME and malformed/truncated WAV are rejected",async()=>{
  assert.equal((await worker.fetch(req(wav(),{"Content-Type":"audio/mp4"}),env())).status,415);
  assert.equal((await worker.fetch(req(wav().slice(0,100)),env())).status,422);
  const a=wav();new DataView(a.buffer).setUint16(22,2,true);
  assert.equal((await worker.fetch(req(a),env())).status,422);
});
test("per-fragment limit, not user-session limit",async()=>{
  assert.equal((await worker.fetch(req(wav(31)),env())).status,413);
  assert.equal((await worker.fetch(req(wav(30)),env())).status,200);
});
test("segment identity is mandatory",async()=>{
  assert.equal((await worker.fetch(req(wav(),{"X-Segment-ID":""}),env())).status,400);
});
test("provider limits are recoverable, no silent fake transcript",async()=>{
  const r=await worker.fetch(req(),env(()=>{throw Error("429 Neuron quota exceeded")}));
  assert.equal(r.status,429);assert.equal((await r.json()).error,"provider_limit");
  assert.equal((await worker.fetch(req(),env(()=>{throw Error("network error")}))).status,503);
  assert.equal((await worker.fetch(req(),env(()=>({wrong:"result"})))).status,502);
});

test("provider codes distinguish quota, capacity and permission without leaking details",async()=>{
 for(const [code,status,error] of [[3036,429,"provider_limit"],[3040,503,"provider_busy"],[5035,403,"provider_access_denied"],[5004,502,"provider_request_rejected"]]){
  const r=await worker.fetch(req(),env(()=>{throw Error("AiError: "+code+": private details")}));
  const b=await r.json(); assert.equal(r.status,status);assert.equal(b.error,error);assert.equal(b.provider_code,code);assert.ok(!JSON.stringify(b).includes("private details"));
 }
});
