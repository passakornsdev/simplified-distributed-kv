# Local Kubernetes Runbook

This runbook deploys the five-node distributed store to a local Kubernetes cluster using
`k8s/distributed-store.yaml`.

## Prerequisites

- Docker with a running daemon.
- Minikube
- Enough cluster memory for five Pods; each Pod requests 512 MiB.

Build and publish image to minikube

```bash
docker build -t distributed-store:latest .

minikube image load distributed-store:latest
```

For Docker Desktop Kubernetes, the locally built image is generally available without an image-load
step.

## Deploy

Apply the manifest and wait for the StatefulSet Pods:

```bash
kubectl apply -f k8s/distributed-store.yaml
kubectl rollout status statefulset/distributed-store
kubectl rollout status deployment/distributed-store-nginx
kubectl get pods -l app=distributed-store
kubectl get services distributed-store distributed-store-backend distributed-store-public distributed-store-nginx
```

The manifest creates five Pods named `distributed-store-0` through `distributed-store-4`, a
headless peer-discovery Service, a headless backend Service, an Nginx Deployment and Service for
round-robin access, a public NodePort Service, and an HPA. The HPA has a minimum of five replicas.
Its CPU metrics require metrics-server; missing metrics do not prevent the store Pods from starting.

## Access the API

In a separate terminal, forward the Nginx Service to local port 8080:

```bash
kubectl port-forward service/distributed-store-nginx 8080:8080
```

The foreground command keeps the tunnel open. Nginx round-robins requests across ready store Pods;
the `X-Upstream-Addr` response header identifies the selected Pod IP. In another terminal, try a
write and read:

```bash
curl --fail-with-body -X PUT http://localhost:8080/kv/greeting \
  -H 'Content-Type: text/plain' \
  --data 'hello'

curl --fail-with-body http://localhost:8080/kv/greeting
```

`PUT /kv/{key}` expects a plain-text request body. The API can be reached through Nginx, which
updates its backend list as Pods scale.

### Dashboard

With the port-forward running, open [http://localhost:8080/distributed](http://localhost:8080/distributed) in a browser.
The bundled `index.html` displays key distribution and each node's local snapshot; it refreshes data
from `GET /cluster/values`.

## Test Multiple Keys

From the `distributed-store` directory, run the helper to write and verify 100 test keys:

```bash
bash scripts/test-keys.sh
```

By default, the script targets `http://localhost:8080`. Pass another base URL as its first argument
if needed:

```bash
bash scripts/test-keys.sh http://localhost:8080
```

The script writes `test-key-1` through `test-key-100` and then checks their values with `GET`.
Because the store has no delete operation, these keys remain until the in-memory store is cleared.

## Test Node Recovery

Delete one Pod to simulate a node restart. The StatefulSet recreates it with the same stable identity:

```bash
kubectl delete pod distributed-store-2
kubectl get pods -l app=distributed-store --watch
```

After the Pod becomes ready, the other members should detect its recovery and rebalance its replica
data. Follow its logs with:

```bash
kubectl logs --follow distributed-store-2
```

## Troubleshooting

```bash
kubectl get pods -l app=distributed-store
kubectl describe pod distributed-store-0
kubectl logs distributed-store-0
kubectl get hpa distributed-store
```

If a Pod reports `ImagePullBackOff`, load the image into the local cluster and recreate the Pods.
If the API is unreachable, confirm the port-forward command is still running and check that all Pods
are ready.

## Stop the Local Deployment

```bash
kubectl delete -f k8s/distributed-store.yaml
```
