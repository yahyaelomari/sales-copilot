-- 'simple' keeps words as they are: no stemming, because the corpus mixes English and French and exact IDs matter most.
ALTER TABLE vector_store
    ADD COLUMN content_tsv tsvector GENERATED ALWAYS AS (to_tsvector('simple', coalesce(content, ''))) STORED;

CREATE INDEX vector_store_content_tsv_idx ON vector_store USING gin (content_tsv);
