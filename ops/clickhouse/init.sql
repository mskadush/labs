CREATE TABLE disputes_queue (id UInt64, merchant_id UInt64, status String, created_at String)
  ENGINE = Kafka SETTINGS kafka_broker_list = 'kafka:19092', kafka_topic_list = 'lab.public.disputes',
  kafka_group_name = 'clickhouse', kafka_format = 'JSONEachRow',
  input_format_skip_unknown_fields = 1, kafka_skip_broken_messages = 100;

CREATE TABLE disputes_olap (id UInt64, merchant_id UInt64, status LowCardinality(String), created_at DateTime64(3))
  ENGINE = ReplacingMergeTree ORDER BY (merchant_id, created_at, id);

CREATE MATERIALIZED VIEW disputes_mv TO disputes_olap AS
  SELECT id, merchant_id, status, parseDateTime64BestEffort(created_at) AS created_at FROM disputes_queue;
