# Quorum Test Runbook

Run these commands from the repository root. Apply one quorum configuration and
wait for the StatefulSet rollout to complete:

```bash
kubectl apply -f infrastructure/k6/quorum-test/balance.yml
kubectl rollout status statefulset/distributed-store
```

For the strong-write configuration, use `strong-write.yml` instead of
`balance.yml` in the apply command.

Set `BASE_URL` to the cluster's public API endpoint; the scripts append
`/distributed/kv` themselves.

## Write test

Run this first to populate the 300 keys used by the read test:

```bash
BASE_URL="http://<cluster-endpoint>" \
K6_WEB_DASHBOARD=true \
K6_WEB_DASHBOARD_EXPORT=quorum-write.html \
k6 run infrastructure/k6/quorum-test/write-test.js
```

## Read test

```bash
BASE_URL="http://<cluster-endpoint>" \
K6_WEB_DASHBOARD=true \
K6_WEB_DASHBOARD_EXPORT=quorum-read.html \
k6 run infrastructure/k6/quorum-test/read-test.js
```

Each test runs at a constant 300 VUs for 10 minutes with the live dashboard
available at <http://localhost:5665> on the machine running k6. The exported
reports are saved as `quorum-write.html` and `quorum-read.html` in the current
directory. The write test stores a stable key/value pair for each VU; the read
test randomly reads those keys and checks the returned key and value.
