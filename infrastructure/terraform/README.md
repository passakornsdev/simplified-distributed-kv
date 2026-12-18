# Single EC2 Terraform Project

This project provisions one Amazon Linux 2023 EC2 instance in
`ap-southeast-1` (Singapore) with the `m5n.4xlarge` instance type and a
stable Elastic IP.

The project creates a minimal VPC, one public subnet, an internet gateway,
public routing, a security group, the EC2 instance, and an Elastic IP. SSH and
HTTP are publicly exposed on TCP ports 22, 80, and 81. Opening SSH to the
internet increases exposure; use a protected EC2 key pair. On first boot,
user data installs Docker, Minikube, and kubectl, enables the Docker service,
adds `ec2-user` to the `docker` group, clones this repository, starts Minikube
with the Docker driver, builds both application images, and loads them into
Minikube. It applies the separate store manifests, each containing its
dedicated nginx resources. The monolith runs as a single replica with no
autoscaler. Distributed nginx is public on TCP 80; monolith nginx is public on
TCP 81. The initial boot takes longer while images are built; wait for
cloud-init to finish before using the instance.

## Primitives

- AWS CLI configured with credentials permitted to create VPC, EC2, and
  Elastic IP resources.
- Terraform 1.5 or newer.
- An existing EC2 key pair in `ap-southeast-1` if SSH access is required.

## Configure

Copy the example variables and set the name of an existing EC2 key pair if
SSH access is required.

```bash
cd infrastructure/terraform
cp terraform.tfvars.example terraform.tfvars
```

Set `ssh_key_name` in `terraform.tfvars` if you want to connect over SSH.

The region and instance type are fixed project settings:

- Region: `ap-southeast-1`
- Instance: `m5n.4xlarge`
- OS: latest Amazon Linux 2023 x86_64 AMI

## Provision

Provisioning, access checks, and destruction are operator-controlled:

```bash
terraform -chdir=./infrastructure/terraform init
terraform -chdir=./infrastructure/terraform validate
terraform -chdir=./infrastructure/terraform plan
terraform -chdir=./infrastructure/terraform apply
```

Confirm the instance type's availability and pricing in the target AWS account
before applying.

After cloud-init finishes, reconnect over SSH. Distributed is available at
`http://<public_ip>/`; monolith is available at `http://<public_ip>:81/`.

To switch an already-running instance back to dedicated nginx, run on the EC2
host:

```bash
cd ~/simplified-distributed-kv
git pull --ff-only
kubectl delete deployment,service,configmap store-nginx --ignore-not-found
kubectl apply -f infrastructure/distributed-store.yml
kubectl apply -f infrastructure/monolith-store.yml
```

This keeps the existing Minikube cluster and store data. The monolith will be
reachable on port 81 if Minikube was started with the port 81 mapping.

## Load testing

Install k6 on the machine generating load. From the repository root, run:

```bash
./infrastructure/k6/run-benchmark.sh
```

The runner reads the EC2 public IP from Terraform output. To target another
instance, pass its public IP or base URL:

```bash
./infrastructure/k6/run-benchmark.sh http://<public_ip>
```

The distributed and monolith ramp benchmarks run sequentially. Each VU
repeatedly PUTs and GETs a new random key/value across one-minute stages that
ramp to 200, 400, 600, 800, and 1000 VUs. This grows the in-memory stores for
the duration of the benchmark. k6 reports request throughput, PUT/GET latency
percentiles, and success rates without enforcing a success-rate threshold.

## Clean up

To remove the resources:

```bash
terraform -chdir=./infrastructure/terraform destroy
```

## Outputs

After apply:

- `public_ip`: Elastic IP address.
- `instance_id`: EC2 instance ID.
- `ssh_connection`: Suggested SSH command.
