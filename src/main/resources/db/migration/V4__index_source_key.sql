-- Finding a chunk's neighbours and re-ingesting a source both look chunks up by this key.
CREATE INDEX vector_store_source_key_idx ON vector_store ((metadata->>'source_key'));
