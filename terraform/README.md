# Terraform — AWS Infrastructure

Provisions the AWS foundation that `k8s/deploy.sh` requires. Uses
[terraform-aws-modules](https://registry.terraform.io/namespaces/terraform-aws-modules) throughout.

See also: [Project README](../README.md) · [Architecture & design decisions](../docs/DESIGN.md) · [K8s deploy script](../k8s/deploy.sh)

## Module structure

```
terraform/
├── main.tf          # root module — wires child modules together
├── variables.tf     # region, cluster name, RDS password (sensitive)
├── outputs.tf       # EKS endpoint, RDS endpoint, ACM ARN, WAF ACL ARN
└── modules/
    ├── vpc/         # VPC, public/private subnets, NAT GW, IGW, route tables
    ├── eks/         # EKS cluster, managed node group, OIDC provider
    ├── lbc/         # AWS Load Balancer Controller — IRSA role + Helm release
    ├── rds/         # RDS PostgreSQL Multi-AZ, subnet group, security group
    ├── acm/         # ACM certificate + Route 53 DNS validation record
    └── waf/         # WAF v2 ACL — AWSManagedRulesCommonRuleSet,
                     #               AWSManagedRulesKnownBadInputsRuleSet
```

## Usage

```bash
terraform init
terraform apply -var="postgres_password=$POSTGRES_APP_PASSWORD"

# Wire outputs into deploy.sh
export RDS_ENDPOINT=$(terraform output -raw rds_endpoint)
export ACM_CERTIFICATE_ARN=$(terraform output -raw acm_certificate_arn)
export WAF_ACL_ARN=$(terraform output -raw waf_acl_arn)
bash k8s/deploy.sh
```

## Key design decisions

- **Private subnets** for EKS nodes and RDS; **public subnets** for ALB only.
- **IRSA** (IAM Roles for Service Accounts) for the Load Balancer Controller — no static credentials on nodes.
- **RDS Multi-AZ** with automated backups; application user provisioned separately from the RDS superuser.
- **WAF ACL** attached to the ALB via `k8s/ingress.yaml`; Shield Standard DDoS protection included automatically.
