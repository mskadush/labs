# Sourced by smoke-mysql.sh, smoke-mongo.sh and smoke-crdb.sh; no cAdvisor, its image is not on the box.
dc() { sudo docker --config /home/debian/.docker compose "$@"; }

# wipe_dir <dir> <marker file>: empties an engine's data dir, but only if it is empty or holds that engine's marker.
wipe_dir() {
  local dir=$1 marker=$2
  sudo mkdir -p "$dir"
  if [ -z "$(sudo ls -A "$dir")" ]; then return 0; fi
  if sudo test -e "$dir/$marker"; then
    sudo find "$dir" -mindepth 1 -delete
  else
    echo "refusing to empty $dir: marker $marker not found" >&2
    return 1
  fi
}

# smoke_checks <prometheus job>: the same checks as smoke-pg.sh, then the engine's exporter up-series.
smoke_checks() {
  local job=$1
  curl -fs "localhost:8080/disputes/1"; echo
  curl -fs "localhost:8080/merchants/1/disputes?status=OPEN&from=2020-01-01T00:00:00Z&to=2030-01-01T00:00:00Z" | head -3
  test "$(curl -s -o /dev/null -w '%{http_code}' -X POST 'localhost:8080/disputes?transactionId=999999999&consumerId=1&merchantId=1')" = 201
  test "$(curl -s -o /dev/null -w '%{http_code}' -X POST 'localhost:8080/disputes?transactionId=999999999&consumerId=1&merchantId=1')" = 409
  dc --profile tools run --rm -e RATE=50 -e DURATION=20s -e ROWS=100000 k6 run -o experimental-prometheus-rw /scripts/lab11.js
  sleep 6
  curl -fs 'localhost:19090/api/v1/query?query=sum(ktor_http_server_requests_seconds_count)' | grep -q '"result":\[{'
  curl -fs "localhost:19090/api/v1/query?query=up%7Bjob%3D%22$job%22%7D" | grep -q '"1"\]'
}

wait_service() { until curl -fs localhost:8080/ping; do sleep 2; done; }
wait_lab0_postgres() { until dc exec -T postgres pg_isready -U app -d disputes; do sleep 2; done; }
