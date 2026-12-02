CREATE EXTENSION IF NOT EXISTS vector;
CREATE TABLE IF NOT EXISTS post_vectors (post_id bigint PRIMARY KEY, embedding vector(384));
