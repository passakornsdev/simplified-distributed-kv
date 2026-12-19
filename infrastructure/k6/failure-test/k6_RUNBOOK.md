# k6 Failure Test Runbook

Run these commands from the repository root. They use the EC2 public IP from
Terraform output by default. Seed the test keys before starting k6.

## Seed test keys

```bash
./infrastructure/k6/failure-test/seed-keys.sh
```

To seed a different instance, pass its public IP or base URL:

```bash
./infrastructure/k6/failure-test/seed-keys.sh http://<public_ip>
```

The script writes `failure-test-0` through `failure-test-9999` to the
distributed store at `/distributed/kv`. It sends up to 16 PUT requests at a
time; set `SEED_PARALLELISM` to change that limit.

## Run the GET test

```bash
BASE_URL="http://$(terraform -chdir=infrastructure/terraform output -raw public_ip)" \
K6_WEB_DASHBOARD=true \
K6_WEB_DASHBOARD_EXPORT=failure-test.html \
k6 run infrastructure/k6/failure-test/get-random.js
```

To target a different instance, replace `BASE_URL` with its base URL.

The test GETs a uniformly random key from the seeded range at a constant 300
VUs for 10 minutes, checking the response status, key, and seeded value.
Each GET has a 3-second timeout. A timeout or 5xx response is retried once,
for up to two attempts per key; other HTTP statuses are not retried.
While the test is running, view the live dashboard at
<http://localhost:5665> on the machine running k6. When the test finishes,
open the exported report:

```bash
open failure-test.html
```
