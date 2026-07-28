# Terraform — AWS Infrastructure

Provisions the AWS foundation that `k8s/deploy.sh` requires. Uses
[terraform-aws-modules](https://registry.terraform.io/namespaces/terraform-aws-modules) throughout.

See also: [Project README](../README.md) · [Architecture & design decisions](../docs/DESIGN.md) · [K8s deploy script](../k8s/deploy.sh)

## Module structure

```
terraform/
├── main.tf               # root module — wires child modules + ECR repos together
├── variables.tf          # region, cluster name, kubernetes version, domain, RDS password
├── outputs.tf            # EKS endpoint, RDS endpoint, ACM ARN, WAF ACL ARN, ECR URLs
├── backend.tf.example    # S3 + DynamoDB remote state — copy to backend.tf before init
├── terraform.tfvars.example
└── modules/
    ├── vpc/         # VPC, public/private subnets, NAT GW, IGW, route tables
    ├── eks/         # EKS cluster, managed node group, OIDC provider, KMS encryption
    ├── lbc/         # AWS Load Balancer Controller — IRSA role + Helm release
    ├── rds/         # RDS PostgreSQL Multi-AZ, subnet group, security group
    ├── acm/         # ACM certificate + Route 53 DNS validation record
    └── waf/         # WAF v2 ACL — AWSManagedRulesCommonRuleSet,
                     #               AWSManagedRulesKnownBadInputsRuleSet
```

## Prerequisites

| Tool | Purpose |
|---|---|
| Terraform ≥ 1.5 | `brew install terraform` |
| AWS CLI v2 | `brew install awscli` + `aws configure` |
| kubectl | `brew install kubectl` |
| Helm | `brew install helm` |
| Docker | for building service images |
| `keytool` | ships with JDK — required by `deploy.sh` for Kafka TLS |
| `envsubst` | `brew install gettext` — required by `deploy.sh` |

The ACM module creates DNS validation records in Route 53. A public hosted zone for the configured `domain_name` must exist in the target AWS account before applying.

## Remote state (recommended before first apply)

```bash
# 1. Bootstrap the S3 bucket and DynamoDB table (one-time)
#    Commands are documented inside backend.tf.example

# 2. Copy the example and point init at it
cp backend.tf.example backend.tf
```

## Configuration

```bash
cp terraform.tfvars.example terraform.tfvars
# Edit terraform.tfvars — set region, cluster_name, domain_name

# Pass the RDS password via environment variable — never in a file
export TF_VAR_postgres_password='choose-a-strong-password'
```

## Usage

The Helm and Kubernetes providers need the EKS API endpoint to install the
Load Balancer Controller. That endpoint does not exist on the first apply, so
a two-pass approach is required.

### Pass 1 — cluster + ECR

```bash
terraform init
terraform apply \
  -target=module.vpc \
  -target=module.eks \
  -target=aws_ecr_repository.fraud_service \
  -target=aws_ecr_repository.transaction_service \
  -target=aws_ecr_repository.api_gateway
```

### Pass 2 — LBC, RDS, ACM, WAF

```bash
terraform apply
```

### Authenticate kubectl

```bash
aws eks update-kubeconfig \
  --name $(terraform output -raw eks_cluster_name) \
  --region $(terraform output -raw region 2>/dev/null || echo "eu-west-1")
kubectl get nodes   # expect 2 Ready nodes
```

### Build and push images to ECR

The k8s deployment manifests reference local image tags (`sebackend-*:latest`) which
are never present on EKS nodes. Before running `deploy.sh`, build and push to ECR.

```bash
# Authenticate Docker to ECR
aws ecr get-login-password --region eu-west-1 \
  | docker login --username AWS --password-stdin \
      $(terraform output -raw ecr_fraud_service_url)

IMAGE_TAG=$(git rev-parse --short HEAD)

docker build -t $(terraform output -raw ecr_fraud_service_url):$IMAGE_TAG      fraud-service/
docker build -t $(terraform output -raw ecr_transaction_service_url):$IMAGE_TAG transaction-service/
docker build -t $(terraform output -raw ecr_api_gateway_url):$IMAGE_TAG         api-gateway/

docker push $(terraform output -raw ecr_fraud_service_url):$IMAGE_TAG
docker push $(terraform output -raw ecr_transaction_service_url):$IMAGE_TAG
docker push $(terraform output -raw ecr_api_gateway_url):$IMAGE_TAG
```

### Update k8s deployment manifests

Edit three files to replace local image tags with ECR URLs, and change
`imagePullPolicy: IfNotPresent` to `imagePullPolicy: Always` in each
(EKS nodes never pre-cache ECR images):

| File | Image field |
|---|---|
| `k8s/deployment.yaml` | `$(terraform output -raw ecr_fraud_service_url):<TAG>` |
| `k8s/transaction-service-deployment.yaml` | `$(terraform output -raw ecr_transaction_service_url):<TAG>` |
| `k8s/gateway-deployment.yaml` | `$(terraform output -raw ecr_api_gateway_url):<TAG>` |

### Wire outputs into deploy.sh and deploy

```bash
export RDS_ENDPOINT=$(terraform output -raw rds_endpoint)
export ACM_CERTIFICATE_ARN=$(terraform output -raw acm_certificate_arn)
export WAF_ACL_ARN=$(terraform output -raw waf_acl_arn)
export POSTGRES_APP_PASSWORD=$TF_VAR_postgres_password
bash k8s/deploy.sh
```

`terraform output next_steps` prints the complete sequence as copy-paste commands.

## Key design decisions

- **Private subnets** for EKS nodes and RDS; **public subnets** for ALB only.
- **IRSA** (IAM Roles for Service Accounts) for the Load Balancer Controller — no static credentials on nodes.
- **KMS encryption** — Kubernetes Secrets encrypted at the etcd level; EBS node volumes encrypted at rest. Separate keys per concern with automatic key rotation enabled. The AutoScaling service-linked role is granted `CreateGrant` on the EBS key so node launches succeed.
- **RDS Multi-AZ** with automated backups (7-day retention); application user `frauduser` owns `frauddb` — no superuser credentials in application config.
- **WAF ACL** attached to the ALB via `k8s/ingress.yaml`; Shield Standard DDoS protection included automatically with all ALBs.
- **ECR scan-on-push** — every image push triggers an automated vulnerability scan; lifecycle policy retains the last 10 images per repository.
- **CloudWatch control-plane logs** — audit, api, authenticator, controllerManager, and scheduler streams forwarded for forensics and compliance.
- **S3 remote state** with DynamoDB locking — prevents concurrent apply corruption; state encrypted at rest with KMS.
