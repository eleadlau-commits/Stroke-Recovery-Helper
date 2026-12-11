# Optional online layer

The offline app is the ground truth and works fully without a connection. The online layer adds things a phone cannot do alone. It is **off by default**, switched on by the carer in Settings > Online features, and every patient screen that uses it has a small cloud mark.

## Rules
- Opt-in per feature, with an API key the carer pastes. The key is encrypted with a non-exportable Android Keystore key, kept in its own preferences file, and is **not** in the backup zip.
- One door: `srh.online.Gateway`. No key, feature off, or monthly cap reached means nothing is sent and the caller gets `Online.Disabled`. No connection gives `Online.Offline`. Neither blocks the patient: online tiles are hidden when not ready (`OnlineHub.ready`), and a screen that loses the connection mid-use shows one kind sentence and a way out.
- Names entered in the profile are replaced with "the person" before sending. Photos and voice recordings are never sent. Picture description sends only the picture's name.
- Every call is written to `online_audit.jsonl` (time, feature, model, size, first 80 characters, outcome) and shown in "What was sent".
- The model's answer is never the record. The judge only adds a note under the self-rating buttons for the carer; the offline classification stays.
- Patient text is passed as quoted data and the prompts say to ignore instructions inside it.
- Non-commercial use; calls are billed to the carer's own Anthropic account.

## Features in this PR
| Feature | Default model | Sends | Where |
|---|---|---|---|
| Conversation and role-play (6 scenes, 3 levels), scored 0-3 on meaning | `claude-sonnet-5-5` | what was typed or tapped, partner replies | Patient: Talk (People group, Together) |
| Picture description scored on meaning | `claude-haiku-5-5` | picture name + what was said | Patient: Describe |
| Semantic second opinion on answers the classifier cannot credit (circumlocution etc.) | `claude-haiku-5-5` | target word + the transcript | Carer note in Say it |
| Plain-language weekly summary | `claude-haiku-5-5` | the weekly lines already on the Progress page | Settings > Online features |

Fresh sentences, stories and questions: Settings > Online features > Fresh practice sentences. Every item is a draft; only items the carer taps "Use" on join the Read aloud list (Cantonese Jyutping is auto-suggested, so check it).

Input today is typed text (the carer can type for the patient) or one-tap choices the partner offers. Spoken input to the conversation needs a free-form recogniser; see below.

## Calls
Plain HTTPS POST to `/v1/messages` (`anthropic-version: 2023-06-01`), low effort, no sampling parameters, refusals reported as a failure. No SDK so the app stays small and the transport can be faked in tests (`:online:jvmTest`).

## Not built yet, and why
- **Cloud Cantonese speech recognition** needs a provider account (decision pending with E).
- Phone-to-phone sync is not an online feature: Carer > Backup has a sync folder (any Drive/OneDrive/local folder) with Save to / Restore from, no server.
