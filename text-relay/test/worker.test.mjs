import { test } from "node:test";
import assert from "node:assert/strict";
import worker, { RelaySession, sha256 } from "../src/worker.mjs";
const d="a".repeat(64), c="b".repeat(64), wrong="c".repeat(64);
const id="sample-message-00001", session="editor-session-00001", other="editor-session-00002";
async function setup() {
  const data = new Map();
  let alarm = null;
  const storage = {
    async get(k) { return structuredClone(data.get(k)); },
    async put(k,v) { data.set(k,structuredClone(v)); },
    async delete(k) { data.delete(k); },
    async setAlarm(v) { alarm=v; }, async deleteAlarm(){alarm=null;}
  };
  const obj=new RelaySession({storage});
  const clipboardData=new Map();
  const clipboardObj=new RelaySession({storage:{async get(k){return structuredClone(clipboardData.get(k))},async put(k,v){clipboardData.set(k,structuredClone(v))},async delete(k){clipboardData.delete(k)},async setAlarm(){},async deleteAlarm(){}}});
  const deviceId=await sha256(d), controllerHash=await sha256(c);
  const env={RELAY:{idFromName:x=>x,get:(name)=>({fetch:(url,init)=>(name.endsWith(":clipboard")?clipboardObj:obj).fetch(new Request(url,init))})}};
  const request=async(action,token,body={})=>{
    const r=await worker.fetch(new Request("https://example.test/v1/"+deviceId+"/"+action,{method:"POST",headers:{"Authorization":"Bearer "+token,"Content-Type":"application/json"},body:JSON.stringify(body)}),env);
    return {code:r.status,body:await r.json()};
  };
  const open=()=>request("open",d,{session,controllerHash});
  const send=(text="Zażółć gęślą jaźń. Hello!\nSecond line.")=>request("send",c,{session,messageId:id,text});
  return {data,obj,storage,request,open,send,controllerHash,clipboardData,clipboardObj,alarm:()=>alarm};
}
test("reject send when no editor is active; reject device impersonation",async()=>{
  const t=await setup(); assert.equal((await t.send()).code,409); assert.equal((await t.request("open",wrong,{session,controllerHash:t.controllerHash})).code,401); assert.equal(t.data.size,0);
});
test("PL/EN multiline delivery, status and acknowledgement, no stored text",async()=>{
  const t=await setup(); await t.open(); const text="Zażółć gęślą jaźń. Hello!\nSecond line.";
  assert.equal((await t.send(text)).code,202);
  assert.deepEqual((await t.request("poll",d,{session})).body.message,{id,text});
  assert.equal((await t.request("status",c,{messageId:id})).body.state,"pending");
  assert.equal((await t.request("ack",d,{session,messageId:id,result:"inserted"})).body.state,"inserted");
  assert.equal((await t.request("status",c,{messageId:id})).body.state,"inserted");
  assert.equal((await t.request("poll",d,{session})).body.message,null);
  assert.ok(!JSON.stringify([...t.data]).includes(text));
});
test("wrong controller cannot send or inspect active editor",async()=>{
  const t=await setup(); await t.open();
  assert.equal((await t.request("send",wrong,{session,messageId:id,text:"intrusion"})).code,401);
  assert.equal((await t.request("status",wrong)).code,401);
  assert.equal((await t.request("poll",c,{session})).code,401);
});
test("duplicate and concurrent send does not create a second pending text",async()=>{
  const t=await setup(); await t.open();
  const a=await Promise.all([t.send("one"), t.send("one"),t.request("send",c,{session,messageId:"another-message-002",text:"two"})]);
  assert.deepEqual(a.map(x=>x.code).sort(),[200,202,409]);
  await t.request("ack",d,{session,messageId:id,result:"inserted"});
  assert.equal((await t.send("one")).body.state,"inserted");
  assert.equal((await t.request("poll",d,{session})).body.message,null);
});
test("focus change and close invalidate old message and editor generation",async()=>{
  const t=await setup(); await t.open(); await t.send();
  await t.request("open",d,{session:other,controllerHash:t.controllerHash});
  assert.equal((await t.send()).code,409);
  assert.equal((await t.request("poll",d,{session})).code,409);
  assert.equal((await t.request("poll",d,{session:other})).body.message,null);
  await t.request("close",d,{session:other});
  assert.equal(t.data.size,0); assert.equal(t.alarm(),null);
});
test("presence expiry removes undelivered text",async()=>{
  const t=await setup(); await t.open(); await t.send();
  const s=t.data.get("session"); s.presentUntil=Date.now()-1; t.data.set("session",s);
  await t.obj.alarm(); assert.equal(t.data.size,0); assert.equal((await t.send()).code,409);
});
test("expired message is removed while editor remains active",async()=>{
  const t=await setup(); await t.open(); await t.send();
  const s=t.data.get("session"); s.pending.expiresAt=Date.now()-1; t.data.set("session",s);
  await t.obj.alarm(); assert.equal((await t.request("status",c,{messageId:id})).body.state,"expired");
  assert.equal((await t.request("poll",d,{session})).body.message,null);
});
test("reject oversize and blank text, preserve exact Unicode",async()=>{
  const t=await setup(); await t.open(); assert.equal((await t.send(" ")).code,400);
  assert.equal((await t.send("ą".repeat(33000))).code,400); assert.equal((await t.send("🟢\nzażółć")).code,202);
});

test("clipboard lane separate from editor, explicit receipt detail and expiry", async()=>{
 const t=await setup();
 assert.equal((await t.request("clipboard/status",c)).body.error,"clipboard_offline");
 await t.request("clipboard/open",d,{session,controllerHash:t.controllerHash});
 assert.equal((await t.request("status",c)).body.error,"no_active_editor");
 await t.open(); await t.send("EDITOR");
 const text=JSON.stringify({op:"write",text:"CLIP"});
 assert.equal((await t.request("clipboard/send",c,{session,messageId:id,text})).code,202);
 assert.equal((await t.request("clipboard/poll",d,{session})).body.message.text,text);
 assert.equal((await t.request("poll",d,{session})).body.message.text,"EDITOR");
 assert.equal((await t.request("clipboard/status",wrong)).code,401);
 assert.equal((await t.request("clipboard/ack",d,{session,messageId:id,result:"inserted",detail:{copied:true}})).code,200);
 assert.deepEqual((await t.request("clipboard/status",c,{messageId:id})).body.detail,{copied:true});
 assert.equal((await t.request("clipboard/send",c,{session,messageId:id,text})).body.state,"inserted");
 const saved=t.clipboardData.get("session");saved.detail.expiresAt=Date.now()-1;t.clipboardData.set("session",saved);
 await t.clipboardObj.alarm();assert.equal((await t.request("clipboard/status",c,{messageId:id})).body.detail,undefined);
 assert.equal((await t.request("clipboard/close",d,{session})).code,200);
 assert.equal((await t.request("status",c)).body.state,"busy");
});


test("clipboard status without message id works before first receipt and after expiry", async()=>{
 const t=await setup();
 await t.request("clipboard/open",d,{session,controllerHash:t.controllerHash});
 assert.equal((await t.request("clipboard/status",c,{})).body.state,"ready");
 assert.equal((await t.request("clipboard/send",c,{session,messageId:id,text:"test"})).code,202);
 assert.equal((await t.request("clipboard/status",c,{})).body.state,"busy");
 await t.request("clipboard/ack",d,{session,messageId:id,result:"inserted",detail:{copied:true}});
 assert.equal((await t.request("clipboard/status",c,{})).body.state,"ready");
 const saved=t.clipboardData.get("session");saved.detail.expiresAt=Date.now()-1;t.clipboardData.set("session",saved);
 await t.clipboardObj.alarm();
 assert.deepEqual((await t.request("clipboard/status",c,{})).body,{state:"ready",session});
});
