# M-Keyboard Relay — protocol 0.2.1
Independent Cloudflare Workers Free relay. Two separate lanes and Durable Objects per device: editor and clipboard. Neither depends on an OpenAI Site; any authenticated controller can use this API.
- Two random 256-bit device/controller secrets; device ID = SHA-256(device secret), controller hash = SHA-256(controller secret). HTTPS with bearer authentication. Do not store actual credentials in Git.
- POST JSON /v1/{deviceId}/{action} (editor) or /v1/{deviceId}/clipboard/{action} (clipboard). Device authenticates open/poll/ack/close; controller authenticates status/send. Existing editor protocol unchanged.
- Device opens {session,controllerHash} and polls {session}. Controller status returns session, ready/busy; send {session,messageId,text}. Unique ID, one pending message, exact session, no automatic replay of uncertain writes.
- Editor sends literal text, compatible non-sensitive editor only. No Enter/submit. Clipboard text is a JSON envelope: {op:"write",text,remember:true|false}; client verifies system clipboard readback. History operations: history_list; history_get {id,offset}; history_pin {id,pinned}; history_edit {id,text}; history_delete {id}. IDs are SHA-256 of entry text. Explicit access only.
- Device ACK {session,messageId,result:"inserted"|"rejected"|"uncertain",detail?}. Detail permitted only on clipboard lane, <=24 KiB serialized, latest result only, TTL 90s; do not log contents. Controller status {messageId} reports receipt/detail. Fetch history_get in chunks by next offset (UTF-16).
- Session 30 min or 20s without presence; Android polls editor every 2.2s when active, clipboard every 7.5s when enabled (about 11,520 polls/day if uninterrupted). Pending TTL 90s. Up to 512 receipts per session; expiry/close erases data. Shared free limits apply. Transient storage is not E2E encryption; local history excluded from Android backup.
- Test: node --test text-relay/test/*.test.mjs. Production deployment and live smoke results in PROJECT_STATE.md. Android device acceptance separate.

0.2.1 fixes clipboard status without message ID when no receipt detail exists. Regression covers fresh/idle, busy, and expired detail.
