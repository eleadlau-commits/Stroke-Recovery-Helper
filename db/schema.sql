-- Personal database (SQLite, encrypted with SQLCipher; key in the Android Keystore / iOS Keychain). Draft v0.
-- The attempt log is append-only. Cards, stats and pairs are caches rebuilt from it.
PRAGMA user_version = 1;

CREATE TABLE person (
  id TEXT PRIMARY KEY, display_name TEXT,
  ui_lang TEXT NOT NULL CHECK (ui_lang IN ('yue','en')),
  cue_lang TEXT NOT NULL CHECK (cue_lang IN ('yue','en')),
  target_lang TEXT NOT NULL CHECK (target_lang IN ('yue','en')),   -- three separate language settings
  script TEXT NOT NULL DEFAULT 'trad' CHECK (script IN ('trad','simp')),
  one_handed INTEGER NOT NULL DEFAULT 1, mirror_layout INTEGER NOT NULL DEFAULT 0, neglect_mode INTEGER NOT NULL DEFAULT 0,
  session_minutes INTEGER NOT NULL DEFAULT 15,
  pre_stroke_use_yue REAL, pre_stroke_use_en REAL     -- share of daily use, set with the SLT
);

CREATE TABLE personal_concept (               -- the person's chosen words (concept ids come from the content pack)
  person_id TEXT NOT NULL REFERENCES person(id), concept_id TEXT NOT NULL,
  is_probe INTEGER NOT NULL DEFAULT 0,        -- untrained probe: never shown with feedback, only tested
  own_photo_path TEXT, PRIMARY KEY (person_id, concept_id)
);

CREATE TABLE card (                            -- concept x language x exercise
  id TEXT PRIMARY KEY, person_id TEXT NOT NULL REFERENCES person(id), concept_id TEXT NOT NULL,
  lang TEXT NOT NULL, exercise TEXT NOT NULL, support_stage TEXT NOT NULL DEFAULT 'ERRORLESS',
  fsrs_stability REAL, fsrs_difficulty REAL, due_at INTEGER, reps INTEGER NOT NULL DEFAULT 0, lapses INTEGER NOT NULL DEFAULT 0,
  UNIQUE (person_id, concept_id, lang, exercise)
);

CREATE TABLE session (
  id TEXT PRIMARY KEY, person_id TEXT NOT NULL REFERENCES person(id), started_at INTEGER NOT NULL, ended_at INTEGER,
  mode TEXT NOT NULL CHECK (mode IN ('home','supervised')), tired_pressed INTEGER NOT NULL DEFAULT 0, ended_by TEXT
);

CREATE TABLE attempt (
  id TEXT PRIMARY KEY,                         -- UUID
  card_id TEXT NOT NULL, session_id TEXT NOT NULL REFERENCES session(id), at INTEGER NOT NULL,
  target_concept TEXT NOT NULL, target_lang TEXT NOT NULL, response_lang TEXT,
  modality TEXT NOT NULL CHECK (modality IN ('SPEECH','READING','WRITING')),
  response_text TEXT, response_jyutping TEXT, selected_lexeme_id TEXT,
  source TEXT NOT NULL,                        -- TYPED / ASR / CARER / CANDIDATE / HANDWRITING; carer taps stay marked
  error_class TEXT NOT NULL, relation_kind TEXT, credit TEXT NOT NULL, evidence_score REAL, phon_sim REAL,
  cues_used INTEGER NOT NULL DEFAULT 0, latency_ms INTEGER, stage TEXT NOT NULL, rating TEXT,   -- rating NULL = practice only
  needs_confirmation INTEGER NOT NULL DEFAULT 0, is_probe INTEGER NOT NULL DEFAULT 0,
  content_pack_version TEXT NOT NULL, schema_version INTEGER NOT NULL, prev_hash TEXT, hash TEXT  -- hash chain, so an export can be verified
);

CREATE TABLE confused_pair (person_id TEXT, target_concept TEXT, produced_concept TEXT, count INTEGER NOT NULL DEFAULT 0, last_seen INTEGER,
  PRIMARY KEY (person_id, target_concept, produced_concept));
CREATE TABLE tag_stat (person_id TEXT, lang TEXT, tag TEXT, attempts INTEGER, correct INTEGER, updated_at INTEGER, PRIMARY KEY (person_id, lang, tag));
CREATE TABLE goal (id TEXT PRIMARY KEY, person_id TEXT, text TEXT, set_by TEXT, target_date INTEGER);
CREATE INDEX attempt_card ON attempt(card_id, at);
CREATE INDEX card_due ON card(person_id, due_at);
