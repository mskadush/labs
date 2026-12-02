CREATE TABLE posts (
  id uuid PRIMARY KEY, owner_id bigint NOT NULL, kind text NOT NULL,      -- IMAGE | VIDEO
  status text NOT NULL,                     -- PENDING, UPLOADED, READY, FAILED
  renditions jsonb, created_at timestamptz NOT NULL
);
CREATE TABLE media_jobs (
  id bigserial PRIMARY KEY, post_id uuid NOT NULL REFERENCES posts,
  queue text NOT NULL,                      -- images | videos
  status text NOT NULL DEFAULT 'QUEUED',    -- QUEUED, RUNNING, DONE, FAILED
  attempts int NOT NULL DEFAULT 0, locked_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now()   -- feeds media_time_to_ready_seconds
);
CREATE INDEX media_jobs_ready ON media_jobs (queue, id) WHERE status = 'QUEUED';
