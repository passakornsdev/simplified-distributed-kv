# k6 Runbook

Run these commands from the repository root. They use the EC2 public IP from
Terraform state and test each store separately.

## Distributed store

```bash
BASE_URL="http://$(terraform -chdir=infrastructure/terraform output -raw public_ip)" \
STORE=distributed \
K6_WEB_DASHBOARD=true \
K6_WEB_DASHBOARD_EXPORT=distributed.html \
k6 run infrastructure/k6/stores.js
```

## Monolith store

```bash
BASE_URL="http://$(terraform -chdir=infrastructure/terraform output -raw public_ip):81" \
STORE=monolith \
K6_WEB_DASHBOARD=true \
K6_WEB_DASHBOARD_EXPORT=monolith.html \
k6 run infrastructure/k6/stores.js
```

Each command tests only the selected store. While a test is running, view the
live dashboard at <http://localhost:5665> on the same machine running k6. When
the test finishes, open its exported report:

```bash
open distributed.html
open monolith.html
```

The dashboard reports request throughput, overall and PUT/GET latency, and
success rates. The Terraform output command requires initialized Terraform
state; alternatively, replace `BASE_URL` with the EC2 public URL.
