-- No keys here: the seed script adds them after the bulk load, which is far faster.
CREATE TABLE follows (
  follower_id bigint NOT NULL,
  followee_id bigint NOT NULL
);
CREATE TABLE celebrities (user_id bigint PRIMARY KEY);
