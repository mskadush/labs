FROM confluentinc/cp-kafka-connect:7.7.1
# Confluent Hub is unreachable from this box, so Debezium comes from Maven Central (fetch-plugins.sh downloads it
# into this build context; the tarball is git-ignored).
USER root
COPY debezium-connector-postgres-2.5.4.Final-plugin.tar.gz /tmp/debezium.tar.gz
RUN mkdir -p /usr/share/confluent-hub-components \
 && tar -xzf /tmp/debezium.tar.gz -C /usr/share/confluent-hub-components \
 && rm /tmp/debezium.tar.gz
# Real Elasticsearch sink, when you have confluentinc-kafka-connect-elasticsearch-14.1.1.zip (Confluent Hub only):
# put the zip next to this file, uncomment these three lines, rebuild, then register es-disputes.json and stop the
# service's built-in sink (leave LAB5_ENABLED unset).
# COPY confluentinc-kafka-connect-elasticsearch-14.1.1.zip /tmp/es-sink.zip
# RUN unzip -q /tmp/es-sink.zip -d /usr/share/confluent-hub-components && rm /tmp/es-sink.zip
USER appuser
