#!/usr/bin/env bash
# Creates the bucket and wires the upload webhook. The service must already answer on /hooks/s3.
set -euo pipefail
DC="sudo docker --config /home/debian/.docker compose"
mc() { $DC exec -T minio mc "$@"; }
mc alias set local http://localhost:9000 minio minio123
mc mb --ignore-existing local/media
mc event add local/media arn:minio:sqs::primary:webhook --event put --prefix uploads/
mc anonymous set download local/media   # lab only: the player fetches renditions unsigned
mc event list local/media
