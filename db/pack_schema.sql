-- Content pack (read-only, shipped with the app, replaced wholesale on pack updates). Personal data lives in db/schema.sql, never here.
-- concept.id is the stable ASCII id used by personal_concept.concept_id and the attempt log.
CREATE TABLE pack_meta (pack_version TEXT NOT NULL, schema_version INTEGER NOT NULL, notes TEXT);
CREATE TABLE concept (
  id TEXT PRIMARY KEY, category TEXT NOT NULL, grp TEXT,           -- grp = finer semantic group (fruit, vegetable, furniture...)
  difficulty INTEGER NOT NULL CHECK (difficulty BETWEEN 1 AND 3),  -- 1 easiest. Heuristic: syllables + English frequency; replace with norms when available
  freq_rank INTEGER, emoji TEXT, picture TEXT,                     -- picture = path inside the pack, NULL if none yet
  sfa_function TEXT, sfa_location TEXT, sfa_property TEXT,         -- Semantic Feature Analysis cues (English)
  origin TEXT NOT NULL                                             -- core = original bank, ext = extension
);
CREATE TABLE lexeme (
  id TEXT PRIMARY KEY, concept_id TEXT NOT NULL REFERENCES concept(id), lang TEXT NOT NULL CHECK (lang IN ('yue','en')),
  word TEXT NOT NULL, written TEXT NOT NULL,                       -- yue: spoken form and written Traditional Chinese
  pron TEXT,                                                       -- yue: Jyutping with tone digits; en: ARPAbet phonemes
  audio TEXT, freq REAL,                                           -- yue: HKCanCor token count; en: Zipf frequency (wordfreq)
  pron_check TEXT                                                  -- yue: lib = agrees with ToJyutping, manual = differs (needs native check); en: cmudict|none
);
CREATE TABLE distractor (
  concept_id TEXT NOT NULL REFERENCES concept(id), distractor_id TEXT NOT NULL REFERENCES concept(id),
  kind TEXT NOT NULL CHECK (kind IN ('sem','pho_yue','pho_en','visual','unrelated')), rank INTEGER NOT NULL,
  PRIMARY KEY (concept_id, distractor_id, kind)
);
CREATE TABLE item_set (set_name TEXT NOT NULL, concept_id TEXT NOT NULL REFERENCES concept(id), pos INTEGER NOT NULL, PRIMARY KEY (set_name, concept_id));
CREATE INDEX lexeme_concept ON lexeme(concept_id, lang);
