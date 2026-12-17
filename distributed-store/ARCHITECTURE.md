# Distributed Key-Value Store: Architecture

## 1. Goals and Scope

A simplified key-value store inspired by Dynamo (DeCandia et al., 2007). It is compared against the
monolithic baseline in `../monolith-store` on throughput, latency, and request success rate under
increasing load and node failure.

**Implementation status:** The module provides in-memory `GET`/`PUT`, a static consistent-hash ring,
versioned replica APIs, quorum replication and reads, read repair, peer HTTP clients, and a
Kubernetes five-node deployment. Peers periodically probe member health and hand off current
replicas when an unavailable node recovers.

**In scope**
- `GET` and `PUT` only, with the same external contract as the monolith (fair comparison).
- Data partitioning with consistent hashing.
- Replication with configurable quorums (N, W, R).
- Request routing: any node can coordinate a request.
- Basic failure handling when a node is unavailable.

**Non-goals** (documented as limitations): `DELETE`, gossip/dynamic membership, vector clocks,
hinted handoff / sloppy quorum, Merkle-tree anti-entropy, persistence, authentication.

## 2. Technology

Java 25, Spring Boot 4, Maven (same stack as the monolith). Package: `edu.uw.tcss5622.distributed_store`.
Every node runs the same application image; behavior is set by configuration.

## 3. System Overview

```
            +------------------------+
 clients -> | Kubernetes Service     |  round-robin load balancer
            +-----------+------------+
                | any node
   +------+-----+-----+------+------+
   |      |     |     |      |      |
 node1  node2 node3  node4  node5      each node: coordinator + replica
   \______ consistent-hash ring ______/
         node <-> node over HTTP (/internal/*)
```

- The load balancer forwards each client request to any node. That node becomes the **coordinator**
  for the request.
- The coordinator hashes the key, finds the **preference list** (N replicas), and forwards the
  operation to them (handling itself locally if it is a replica).
- Every node holds a share of the keyspace; there is no master.

## 4. External API (identical to the monolith)

| Operation | Endpoint | Request | Success |
| --- | --- | --- | --- |
| PUT | `PUT /kv/{key}` | Plain-text value | `200` `{"key":"...","value":"..."}` |
| GET | `GET /kv/{key}` | none | `200` `{"key":"...","value":"..."}` |

`GET /health/k8s` is used by Kubernetes readiness and liveness probes. Its first call
triggers the initial seed join; periodic anti-entropy retries while the node remains alone.

Errors: `400` blank key/value, `404` key not found, plus distributed-specific
`503 Service Unavailable` when the quorum (W or R) cannot be met (error body shape matches the monolith's `ErrorResponse`).

## 5. Internal Node API

Used only between nodes (not exposed through the load balancer).

| Endpoint | Purpose | Body / Response |
| --- | --- | --- |
| `PUT /internal/kv/{key}` | Store a replica | `{"value":"...","timestamp":<physicalTimestamp>,"origin":"nodeId"}` -> `200` |
| `GET /internal/kv/{key}` | Read a replica | `200` `{"value","timestamp"}` or `404` |
| `GET /internal/health` | Peer-to-peer liveness check | `200` |
| `POST /internal/cluster/join` | Add a member through any seed | `{"nodeId","url","incarnation"}` -> membership view |
| `PUT /internal/cluster/gossip` | Merge a peer membership view | `{"members":[...]}` -> `200` |

A replica applies a write only if its timestamp is newer than the stored one (ties broken by `origin` id).

## 6. Partitioning: Consistent Hashing

- Hash ring over a 64-bit space using MD5 (first 8 bytes) or Murmur3 for key and node positions.
- Each physical node owns **V virtual nodes** (default 128) at positions `hash(nodeId + "#" + i)`, for even load.
- A key's coordinator-independent **preference list** is the first N *distinct physical* nodes found
  walking clockwise from `hash(key)`.
- Nodes join through any configured seed, then periodically gossip their membership views. A node rebuilds
  its ring whenever the merged view has at least N members.

## 7. Replication and Quorums

Defaults: **N=3, W=2, R=2** (R + W > N). All configurable.

**PUT**
1. Coordinator assigns a physical wall-clock timestamp in milliseconds.
2. Sends the versioned write to all N replicas in parallel (with per-call timeout).
3. Returns `200` once W replicas ack; remaining writes continue best effort.
4. If fewer than W ack within the timeout, return `503`.

**GET**
1. Coordinator queries all N replicas in parallel.
2. After R responses, returns the value with the newest timestamp; `404` if no replica among those responding has the key
   (and R responded).
3. Fewer than R responses within the timeout -> `503`.
4. Read repair (optional, asynchronous): push the newest version to stale replicas that responded.

**Conflict resolution:** last-write-wins by physical timestamp, with node ID as a deterministic tie-breaker.

## 8. Failure Detection and Handling

- Each node probes one round-robin peer per membership-gossip interval through `/internal/health`.
  Availability transitions are broadcast to members and exchanged during health checks so missed
  notifications can converge through anti-entropy.
- Nodes suppress ordinary replica, membership, dashboard, and handoff requests to peers marked unavailable.
  The selected health probe and availability synchronization remain allowed so peers can recover.
- An outage does not remove a member from membership or change ring ownership. Each node that observes
  a recovery broadcasts the transition; members that receive it rebalance their local keys to their
  current N-node preference lists, including keys for which the recovered node is a replica.
- Failure detection for requests remains timeout-based: a failed or slow replica call counts as a missing ack.
- One node down (with N=3, W=2, R=2): reads and writes still succeed using the remaining replicas.
- Recovery handoff is best-effort and retries failed transfers up to the configured retry limit. A recovered
  node may remain stale if transfers cannot reach the necessary peers.
- Two or more replicas of a key down: operations on that key return `503` (availability traded for consistency).
- The load balancer uses passive health checks to avoid a dead coordinator node.

## 9. Node Storage

In-memory `ConcurrentHashMap<String, VersionedValue(value, timestamp, origin)>`, discarded on restart,
mirroring the monolith's storage lifecycle so comparisons isolate distribution effects.

## 10. Configuration

| Property | Default | Meaning |
| --- | --- | --- |
| `kv.node-id` | required | This node's ID |
| `kv.membership.self-url` | required | This node's externally reachable HTTP URL |
| `kv.membership.seed-urls` | empty | Seed URLs used to join the cluster |
| `kv.membership.gossip-interval-ms` | 1000 | Delay between membership gossip rounds |
| `REPLICATION_FACTOR` / `WRITE_QUORUM` / `READ_QUORUM` | 3 / 2 / 2 | Replication factor and write/read quorums (`kv.replication.n` / `w` / `r`); write and read quorums must each be no greater than `n`, and their sum must exceed `n` |
| `kv.ring.virtual-nodes` | 128 | Virtual nodes per physical node |
| `kv.client.timeout-ms` | 500 | Per-replica call timeout |
| `kv.read-repair.enabled` | true | Enable read repair |

Every node must use the same `kv.ring.node-ids` and `kv.ring.virtual-nodes`. The receiving node
coordinates each request by contacting the preference list through configured
`kv.peers.<node-id>` internal endpoints.

## 11. Code Structure

```
edu.uw.tcss5622.distributed_store
  api/          KeyValueController (public), InternalController, error handling
  ring/         ConsistentHashRing, HashFunction
  cluster/      ClusterProperties, RingConfiguration, HttpPeerClient
  replication/  GetCoordinator, PutCoordinator, quorum coordination
  store/        LocalStore (in-memory)
```

## 12. Deployment

Build the application image and make `distributed-store:latest` available to the Kubernetes
cluster. Then, from `distributed-store`, deploy five application Pods behind one Service:

```bash
docker build -t distributed-store:latest .
kubectl apply -f k8s/distributed-store.yaml
kubectl port-forward service/distributed-store 8080:8080
```

The headless `distributed-store` Service gives each StatefulSet Pod a stable address, such as
`distributed-store-0.distributed-store`. Each Pod uses that address as its membership URL and
uses pods `0`, `1`, and `2` as initial seeds; no node has special control-plane authority. Scale
the cluster with `kubectl scale statefulset distributed-store --replicas=4`.

The monolith runs as one container on the same host and resources budget for comparison.

## 13. Evaluation Plan

Metrics: throughput (req/s), latency (p50/p95/p99), success rate.

| Experiment | Description |
| --- | --- |
| Scalability | Ramp concurrent clients (e.g. 10 -> 500) with a fixed read/write mix against both systems |
| Node failure | Stop 1 node mid-run (and 2 nodes for the quorum-loss case); compare success rate; monolith failure = whole service down |
| Recovery | Restart the node; observe latency and staleness |
| Quorum tuning | Vary (N, W, R) to show the latency vs. consistency trade-off |

Use the same load generator (e.g. k6 or wrk), key distribution, and value sizes for both systems.

## 14. Trade-offs and Limitations

- Extra network hops and quorum waits increase per-request latency versus the monolith, but removing the single point of failure improves availability.
- LWW can lose concurrent updates; health probing and handoff are best-effort, and storage remains in-memory.
- Single-host Kubernetes testing limits realistic network and scalability conclusions.

## 15. Future Improvements

- **Dynamic cluster scaling:** Rebalance affected key ranges when nodes join or leave. During a ring transition, retain old replicas until
  data transfer is verified and use read repair or anti-entropy to converge replicas. Keep `N`, `W`,
  and `R` cluster-wide so physical node count can grow without changing the quorum policy.

## 16. Mapping to Timeline

- Week 4: node storage, internal API, consistent hash ring, inter-node client.
- Week 5: quorum replication, coordinator routing, failure handling, node-down tests.
- Week 6: experiments for both systems.
