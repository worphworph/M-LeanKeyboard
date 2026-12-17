# M-Voice Server — 0.1.0 proof of concept

Independent Worker, no changes to M-LeanKeyboard Android code or TV Bridge. Uses Cloudflare-hosted Whisper Large v3 Turbo; no external paid API. Deploy ONLY after verifying the account is on Workers Free (10,000 shared neurons/day, 46.63/audio minute, approx. 214 min/day maximum before other AI usage). Do not upgrade plans or enable prepaid AI Gateway. The Free plan is the hard account-level spending barrier; this prototype has no independent account-usage meter or server-side deduplication.

Protocol: POST /v1/transcribe with Authorization: Bearer <private device token>, Content-Type: audio/wav, X-Segment-ID: <session-and-sequence>. Body: canonical 44-byte RIFF WAV header + signed PCM16 mono 16kHz, 30 seconds maximum per fragment. No forced language, task=transcribe, VAD enabled. Response includes segment_id, text, audio_seconds, elapsed_ms. 429/503 are retryable only on explicit client policy; never discard original audio. No automatic resend after ambiguous response, no duplicate text insertion. 30s is the per-request transport bound, not a dictation session limit. Future client must use AudioRecord, cut at silence when feasible, preserve frames exactly once, pause/resume without discarding, ordered local queue, and safe editor-generation handling. No audio/transcript persistence or logging by this Worker. Cloudflare model documents zero data retention. Device token must be entered privately, never in APK/source/logs.

Local verification: node --test voice-server/test/*.test.mjs (Node 22). Tests use a mock AI binding, do not validate real speech or actual quota. Real-account acceptance: unauthenticated denial; PL/EN/mixed reference audio at 10/30 s; 5–10 min session simulated by consecutive independent WAV files; compare reference text and measure median/p95 turnaround; verify Cloudflare dashboard neurons, free plan, and no audio/text retention. Do not change keyboard until remote validation succeeds.

Deploy manually via GitHub Actions after configuring repository secrets CLOUDFLARE_API_TOKEN (limited account Workers Scripts Edit and Workers AI access, plus account read as required), CLOUDFLARE_ACCOUNT_ID, M_VOICE_TOKEN (random at least 32 characters). No credentials in source. Use workflow dispatch only; select the explicit free-plan confirmation. Separate Worker name m-voice-server. No existing service is replaced.

Official docs:
https://developers.cloudflare.com/workers-ai/models/whisper-large-v3-turbo/
https://developers.cloudflare.com/workers-ai/platform/pricing/
https://developers.cloudflare.com/workers-ai/guides/tutorials/build-a-workers-ai-whisper-with-chunking/
