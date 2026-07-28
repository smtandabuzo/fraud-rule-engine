# Fraud Rule Engine — AWS Infrastructure
#
# Provisions EKS, VPC, RDS (PostgreSQL Multi-AZ), ACM, WAF v2, LBC, and ECR.
# Outputs feed directly into k8s/deploy.sh as documented in README.md.
#
# Apply order (two-pass required because the helm/kubernetes providers need the
# EKS endpoint which isn't known until the cluster exists):
#
#   Step 1 — build cluster and ECR repos:
#     terraform init
#     terraform apply -target=module.vpc -target=module.eks -target=aws_ecr_repository.fraud_service \
#                     -target=aws_ecr_repository.transaction_service -target=aws_ecr_repository.api_gateway
#
#   Step 2 — install LBC and remaining infra:
#     terraform apply
#
# After Step 2:
#   aws eks update-kubeconfig --name <cluster_name> --region <region>
#   terraform output deploy_commands   # copy-paste to build ECR images and run deploy.sh

terraform {
  required_version = ">= 1.5"

  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "~> 5.80"
    }
    kubernetes = {
      source  = "hashicorp/kubernetes"
      version = "~> 2.35"
    }
    helm = {
      source  = "hashicorp/helm"
      version = "~> 2.17"
    }
  }
}

provider "aws" {
  region = var.region

  default_tags {
    tags = {
      Project   = "fraud-engine"
      ManagedBy = "terraform"
    }
  }
}

# The kubernetes and helm providers use the AWS CLI exec plugin so no static
# token is embedded. The `aws eks get-token` call happens at plan/apply time
# after the EKS cluster exists (Step 2 above).
provider "kubernetes" {
  host                   = module.eks.cluster_endpoint
  cluster_ca_certificate = base64decode(module.eks.cluster_ca_certificate)

  exec {
    api_version = "client.authentication.k8s.io/v1beta1"
    command     = "aws"
    args        = ["eks", "get-token", "--cluster-name", var.cluster_name, "--region", var.region]
  }
}

provider "helm" {
  kubernetes {
    host                   = module.eks.cluster_endpoint
    cluster_ca_certificate = base64decode(module.eks.cluster_ca_certificate)

    exec {
      api_version = "client.authentication.k8s.io/v1beta1"
      command     = "aws"
      args        = ["eks", "get-token", "--cluster-name", var.cluster_name, "--region", var.region]
    }
  }
}

# ── Availability zones ────────────────────────────────────────────────────────

data "aws_availability_zones" "available" {
  state = "available"
}

# ── Modules ───────────────────────────────────────────────────────────────────

module "vpc" {
  source = "./modules/vpc"

  cluster_name       = var.cluster_name
  availability_zones = slice(data.aws_availability_zones.available.names, 0, 3)
}

module "eks" {
  source = "./modules/eks"

  cluster_name       = var.cluster_name
  kubernetes_version = var.kubernetes_version
  vpc_id             = module.vpc.vpc_id
  private_subnet_ids = module.vpc.private_subnet_ids
}

module "lbc" {
  source = "./modules/lbc"

  cluster_name      = var.cluster_name
  oidc_provider_arn = module.eks.oidc_provider_arn
  oidc_provider_url = module.eks.oidc_provider_url
  region            = var.region
  vpc_id            = module.vpc.vpc_id

  depends_on = [module.eks]
}

module "rds" {
  source = "./modules/rds"

  cluster_name       = var.cluster_name
  vpc_id             = module.vpc.vpc_id
  private_subnet_ids = module.vpc.private_subnet_ids
  eks_node_sg_id     = module.eks.node_security_group_id
  postgres_password  = var.postgres_password
}

module "acm" {
  source = "./modules/acm"

  domain_name = var.domain_name
}

module "waf" {
  source = "./modules/waf"

  name = "${var.cluster_name}-waf"
}

# ── ECR repositories ──────────────────────────────────────────────────────────
# One repo per service. Images are pushed here before running deploy.sh.
# Update k8s/deployment.yaml, k8s/transaction-service-deployment.yaml, and
# k8s/gateway-deployment.yaml to reference <repo_url>:<git-sha> instead of
# the local sebackend-*:latest tags before running deploy.sh on EKS.

resource "aws_ecr_repository" "fraud_service" {
  name                 = "${var.cluster_name}/fraud-service"
  image_tag_mutability = "MUTABLE"

  image_scanning_configuration {
    scan_on_push = true
  }
}

resource "aws_ecr_repository" "transaction_service" {
  name                 = "${var.cluster_name}/transaction-service"
  image_tag_mutability = "MUTABLE"

  image_scanning_configuration {
    scan_on_push = true
  }
}

resource "aws_ecr_repository" "api_gateway" {
  name                 = "${var.cluster_name}/api-gateway"
  image_tag_mutability = "MUTABLE"

  image_scanning_configuration {
    scan_on_push = true
  }
}

# ECR lifecycle policy — keep only the 10 most recent tagged images per repo
# to prevent unbounded storage growth.
resource "aws_ecr_lifecycle_policy" "keep_last_10" {
  for_each   = toset(["fraud-service", "transaction-service", "api-gateway"])
  repository = "${var.cluster_name}/${each.key}"

  policy = jsonencode({
    rules = [{
      rulePriority = 1
      description  = "Keep last 10 images"
      selection = {
        tagStatus   = "any"
        countType   = "imageCountMoreThan"
        countNumber = 10
      }
      action = { type = "expire" }
    }]
  })

  depends_on = [
    aws_ecr_repository.fraud_service,
    aws_ecr_repository.transaction_service,
    aws_ecr_repository.api_gateway,
  ]
}
