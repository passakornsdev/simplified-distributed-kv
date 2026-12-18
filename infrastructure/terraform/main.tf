locals {
  region        = "ap-southeast-1"
  instance_type = "m5n.2xlarge"

  common_tags = merge(
    {
      Project   = var.project_name
      ManagedBy = "Terraform"
    },
    var.project_tags
  )
}

data "aws_ami" "amazon_linux_2023" {
  most_recent = true
  owners      = ["amazon"]

  filter {
    name   = "name"
    values = ["al2023-ami-2023.*-x86_64"]
  }

  filter {
    name   = "architecture"
    values = ["x86_64"]
  }

  filter {
    name   = "virtualization-type"
    values = ["hvm"]
  }

  filter {
    name   = "root-device-type"
    values = ["ebs"]
  }
}

resource "aws_vpc" "main" {
  cidr_block           = "10.0.0.0/16"
  enable_dns_support   = true
  enable_dns_hostnames = true

  tags = merge(local.common_tags, { Name = "${var.project_name}-vpc" })
}

resource "aws_internet_gateway" "main" {
  vpc_id = aws_vpc.main.id

  tags = merge(local.common_tags, { Name = "${var.project_name}-igw" })
}

resource "aws_subnet" "public" {
  vpc_id                  = aws_vpc.main.id
  cidr_block              = "10.0.1.0/24"
  availability_zone       = "${local.region}a"
  map_public_ip_on_launch = true

  tags = merge(local.common_tags, { Name = "${var.project_name}-public" })
}

resource "aws_route_table" "public" {
  vpc_id = aws_vpc.main.id

  route {
    cidr_block = "0.0.0.0/0"
    gateway_id = aws_internet_gateway.main.id
  }

  tags = merge(local.common_tags, { Name = "${var.project_name}-public" })
}

resource "aws_route_table_association" "public" {
  subnet_id      = aws_subnet.public.id
  route_table_id = aws_route_table.public.id
}

resource "aws_security_group" "ssh" {
  name        = "${var.project_name}-ssh"
  description = "Allow public SSH and HTTP access"
  vpc_id      = aws_vpc.main.id

  ingress {
    description = "Public SSH"
    from_port   = 22
    to_port     = 22
    protocol    = "tcp"
    cidr_blocks = ["0.0.0.0/0"]
  }

  ingress {
    description = "Public HTTP"
    from_port   = 80
    to_port     = 80
    protocol    = "tcp"
    cidr_blocks = ["0.0.0.0/0"]
  }

  ingress {
    description = "Public HTTP for monolith"
    from_port   = 81
    to_port     = 81
    protocol    = "tcp"
    cidr_blocks = ["0.0.0.0/0"]
  }

  egress {
    description = "Allow outbound traffic"
    from_port   = 0
    to_port     = 0
    protocol    = "-1"
    cidr_blocks = ["0.0.0.0/0"]
  }

  tags = merge(local.common_tags, { Name = "${var.project_name}-ssh" })
}

resource "aws_instance" "main" {
  ami                         = data.aws_ami.amazon_linux_2023.id
  instance_type               = local.instance_type
  subnet_id                   = aws_subnet.public.id
  vpc_security_group_ids      = [aws_security_group.ssh.id]
  associate_public_ip_address = true
  key_name                    = var.ssh_key_name
  user_data                   = <<-EOF
    #!/bin/bash
    set -euxo pipefail

    dnf install -y docker git
    systemctl enable --now docker
    usermod -aG docker ec2-user

    curl --fail --silent --show-error --location \
      https://storage.googleapis.com/minikube/releases/latest/minikube-linux-amd64 \
      --output /usr/local/bin/minikube
    chmod 0755 /usr/local/bin/minikube

    kubectl_version="$(curl --fail --silent --show-error --location \
      https://dl.k8s.io/release/stable.txt)"
    curl --fail --silent --show-error --location \
      "https://dl.k8s.io/release/$kubectl_version/bin/linux/amd64/kubectl" \
      --output /usr/local/bin/kubectl
    chmod 0755 /usr/local/bin/kubectl

    cat >/usr/local/sbin/bootstrap-kv-images <<'BOOTSTRAP'
    #!/usr/bin/env bash
    set -euxo pipefail

    git clone https://github.com/passakornsdev/simplified-distributed-kv.git \
      "$HOME/simplified-distributed-kv"
    cd "$HOME/simplified-distributed-kv"

    minikube start --driver=docker \
      --ports=0.0.0.0:80:30080 \
      --ports=0.0.0.0:81:30081
    docker build --tag monolith-store:latest monolith-store
    docker build --tag distributed-store:latest distributed-store
    minikube image load monolith-store:latest
    minikube image load distributed-store:latest
    kubectl apply -f infrastructure/distributed-store.yml
    kubectl apply -f infrastructure/monolith-store.yml
    curl -sL https://github.com/derailed/k9s/releases/latest/download/k9s_Linux_amd64.tar.gz | sudo tar xz -C /usr/local/bin k9s
    BOOTSTRAP

    chmod 0755 /usr/local/sbin/bootstrap-kv-images
    runuser --login ec2-user --command /usr/local/sbin/bootstrap-kv-images
  EOF

  root_block_device {
    volume_type = "gp3"
    volume_size = 50
  }

  tags = merge(local.common_tags, { Name = "${var.project_name}-instance" })
}

resource "aws_eip" "main" {
  domain = "vpc"

  tags = merge(local.common_tags, { Name = "${var.project_name}-eip" })
}

resource "aws_eip_association" "main" {
  instance_id   = aws_instance.main.id
  allocation_id = aws_eip.main.id
}
