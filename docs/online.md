# Optional online layer

The offline app is the ground truth and works fully without a connection. The online layer adds things a phone cannot do alone. It is **off by default**, switched on by the carer in Settings > Online features, and every patient screen that uses it has a small cloud mark.

## Rules
- Opt-in per feature, with an API key the carer pastes. The key is encrypted with a non-exportable Android Keystore key, kept in its own preferences file, and is **not** in the backup zip.
- One door: `srh.online.Gateway`. No key, feature off, or monthly cap reached means nothing is sent and the caller gets `Online.Disabled`. No connection gives `Online.Offline`. Neither blocks the patient: online tiles are hidden when not ready (`OnlineHub.ready`), and a screen that loses the connection mid-use shows one kind sentence and a way out.
- Before sending, a filter (`Redactor`) replaces: names entered in the profile ("the person"), the carer's own custom words such as family names ("a personal word"), e-mail addresses, links, phone numbers, UK postcodes and street-style addresses in English and Hong Kong Chinese. **It is a filter, not a guarantee.** Whatever the patient says or types in a conversation (a relative's name, an address in an unusual form) can still be sent, and the Settings text says so. Photos and voice recordings are never sent to Claude. Picture description sends only the picture's name.
- The model's 0-3 "got across" score in conversation is the AI partner's own **estimate**. It is labelled that way, logged with `"estimate":true`, and the analytics reader ignores those lines, so it never enters accuracy figures.
- The Online settings and the API key are inside the carer area (behind the carer PIN when one is set). With Lock to Patient on and no PIN, these screens stay closed until a PIN is set.
- The Test button uses the model chosen for the first switched-on feature, counts toward the monthly limit, and is shown in "Calls per month: used N of cap". If a model rejects the `effort` setting the client retries once without it, so a model choice never breaks a call.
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

## Azure speech recognition (optional, separate switch)
Settings > Online features > "Azure speech recognition". The carer's own Azure Speech resource (Free F0 tier, region e.g. `eastasia`) transcribes spoken answers in **Say it** and **Read aloud**: Cantonese `zh-HK`, English `en-GB`. Phrases recording is not scored.
- **Voice clips leave the phone** when this is on. This is the one place audio is sent, and it cannot be filtered; the Settings text says so, and it is off until a key and region are saved and the switch is turned on. The key is Keystore-encrypted like the Claude key and excluded from backups.
- Azure only transcribes. The transcript goes through the same offline judge as before (Pronunciation Assessment is not used: zh-HK support is unconfirmed). Only Azure's best reading is passed on, so its alternatives cannot count as disagreeing decoding passes.
- Any failure (off, no connection, 401/429/5xx, budget used) falls back to the on-phone engine if present, else to the person's own rating. `FallbackScorer` does this in one place.
- Free tier is 5 h a month. The app counts seconds of audio sent per calendar month and stops at a carer-set budget (default 270 min), so it never runs into the quota. Counter and "clips sent" list (time and length, no text) are separate from the Claude call cap.
- Test button sends 1 s of silence.
- Code: `online/.../Azure.kt` (tested: `AzureTest`), `OnlineHub` (key, counter), `SpeechService` (cloud first, then offline).

## Natural voices (Azure neural text-to-speech, optional, separate switch)

Replaces the robotic espeak placeholder voice. Uses the same Azure Speech key and region as speech checking (carer types them in Online settings, behind the carer PIN).

- **What is sent:** only the written word or sentence, as SSML, to `https://<region>.tts.speech.microsoft.com/cognitiveservices/v1`. Never any recording or voice. Texts containing the profile names or one of the carer's own added words are never sent (the carer records those).
- **Voices:** Cantonese `zh-HK-HiuMaanNeural` (default), `zh-HK-WanLungNeural`, `zh-HK-HiuGaaiNeural`; English `en-GB-SoniaNeural` (default), `en-GB-RyanNeural`, `en-GB-LibbyNeural`. Speed 0, -10 (default), -20 or -30 % via a prosody tag.
- **On by default once an Azure key is saved**, and the library downloads by itself in the background (app start, key saved, switch turned on) on Wi-Fi only by default (carer switch to allow mobile data). About 900 clips a language, 16 kHz mono MP3 at 32 kbit/s, roughly 5 KB a clip: about 9 MB for both languages; the Settings screen shows the size before downloading; the carer does not have to tap Download.
- **Saved once, played offline:** each sound is stored as a 16 kHz MP3 in `filesDir/voices/`, named by a hash of voice, speed and text (`Tts.cacheKey`). "Download voices" fetches every library word and phrase, carer-approved sentences, and the fixed game texts, with a progress bar; anything else (composed game prompts) uses the phone voice, unless **Fetch missing voices during practice** is on (on by default since E found exercises still used the robot voice when nothing had been downloaded yet). Then it is fetched when first played: one deadline of 2 s, after which the phone voice speaks and the fetch carries on in the background to save the file. Only one fetch per text at a time, so repeat taps are never sent or billed twice. While a fetch is running, patient screens show the online mark (`CloudMark`), as design.md requires.
- **Playback order:** carer's own recording > saved natural voice > natural voice fetched now (if switched on) > phone's own voice > bundled espeak placeholder. In My words the carer can flag a word's natural voice per voice (a single character with two readings, such as 行 or 長, may get the wrong tone) and, separately, its robot placeholder voice.
- **Free tier:** F0 gives 500,000 billable characters a month; a Chinese character counts as two, and markup other than `speak`/`voice` (the prosody tag) counts too. Characters are counted **before** each request is sent and refunded only on a clear 4xx refusal, so a timeout after Azure made the audio is still counted. The app stops at 450,000 per calendar month in UTC (Azure resets on UTC) and plans downloads to fit. It is free only on the F0 tier: a paid tier charges for extra use, and the counter is per phone, so two phones on one key share one allowance (the Settings text says both); the whole download is roughly 90,000 characters per voice and speed (most of it the speed tag; "Normal" speed is about a third of that), so it fits in one month with room to try other voices.
- **Not in backups:** saved voices can be downloaded again; the key never leaves the phone.

- **Batching (free tier allows 20 requests a minute):** ~25 texts per request, separated by 1.2 s breaks (`TtsBatch`). The phone decodes the MP3 (`Mp3Decode`, MediaCodec), finds the pauses (`TtsBatch.split`, gap at least 650 ms) and cuts the MP3 at frame boundaries (`Mp3.cut`) into one file per text. If the number of pieces differs from the number of texts, that batch is fetched word by word instead. Requests are paced at 15 a minute, 429 waits a minute and retries. The library (about 1,700 clips, both languages) takes about 5 minutes instead of over an hour; Cantonese downloads first.
- **Speed is applied on the phone** (MediaPlayer playback speed, pitch kept), not with a prosody tag: voices are made once at normal speed, so speed changes need no new download and cost no characters.

## Calls
Plain HTTPS POST to `/v1/messages` (`anthropic-version: 2023-06-01`), low effort, no sampling parameters, refusals reported as a failure. No SDK so the app stays small and the transport can be faked in tests (`:online:jvmTest`).

## Not built yet, and why
- Phone-to-phone sync is not an online feature: Carer > Backup has a sync folder (any Drive/OneDrive/local folder) with Save to / Restore from, no server.
  - The sync file is encrypted (AES-256-GCM, key from a carer passphrase via PBKDF2, `SyncCrypto`); the passphrase is kept Keystore-encrypted on each phone. A 4-digit PIN is not used as the key. A wrong passphrase or a damaged file is rejected before anything changes. Plain "Save backup" files are not encrypted and the screen says so.
  - Restore merges, never wipes: settings, switched-off words/groups, favourites and custom words carry an edit time per item, and the newest edit of each wins (removals too, `SyncMerge`). Photos and voices are replaced only by newer ones. Practice logs merge without duplicates.
