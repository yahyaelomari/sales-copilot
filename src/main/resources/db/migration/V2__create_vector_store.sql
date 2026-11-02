CREATE TABLE vector_store (
    id uuid PRIMARY KEY,
    content text,
    metadata jsonb,
    embedding vector(384)
);

CREATE INDEX vector_store_embedding_idx ON vector_store USING hnsw (embedding vector_cosine_ops);
