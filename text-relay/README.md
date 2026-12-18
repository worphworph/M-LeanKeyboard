# M-Keyboard Relay — protocol 0.1

Independent free-plan Worker replacing the retired audio service. No Workers AI,
audio, speech recognition, browser changes, or automatic submission.

- Two independent random 256-bit hex credentials per installation: device secret
  and controller secret. The device ID is SHA-256(device secret). The controller
  hash is SHA-256(controller secret). Neither secret is bundled into the APK,
  source code, plugin package or server logs.
- Android retains the device secret securely; the controller secret is provisioned
  once to a private ChatGPT integration (pairing UI and integration not yet built).
  Use authenticated HTTPS. No CORS or generic browser endpoints.
- POST JSON to /v1/{deviceId}/{action}, Authorization: Bearer <appropriate secret>.
  Device opens a random editor-generation session with {session, controllerHash},
  then polls with {session} while the explicitly activated, non-sensitive editor
  remains focused. The client must cancel on any focus/lifecycle change and must
  never create an active session for passwords or protected inputs.
- Controller status returns ready/busy and the active session; send
  {session, messageId, text} with a unique random ID, preserving all characters.
  Only one message can be pending; sends to stale sessions are refused.
- Device poll returns the pending message. Before inserting, check the exact
  active editor generation again; call commitText only once per message ID.
  Do not call an editor action, Enter, Send, or Search automatically. Ack with
  {session, messageId, result:"inserted"|"rejected"}; repeat acknowledgements are
  safe. Client must remember attempted IDs until closing that session and never
  retry an ambiguous commit. Controller status with {messageId} reports actual
  acknowledgement, not merely accepted delivery.
- Session expires after 30 min or 20 seconds without device heartbeat. Poll
  every 3–5 seconds only while armed. Pending message TTL 90 seconds, and after
  acknowledgement only delivery receipt IDs survive (session TTL). Object alarm
  erases expired records; close discards all session data. SQLite Durable Object
  is supported on Workers Free; shared free request/storage limits still apply.
- No logging of payloads, no stored transcript history. Storage is transient,
  not an end-to-end encrypted store. Body is capped at 64 KiB UTF-8 text.
- Test: `node --test text-relay/test/*.test.mjs`. Mock object tests are not a
  Shield or live Cloudflare acceptance test.
