module "vpc" {
  source  = "terraform-aws-modules/vpc/aws"
  version = "~> 5.17"

  name = var.cluster_name
  cidr = "10.0.0.0/16"

  azs = var.availability_zones

  # Public subnets: ALB only. EKS nodes and RDS never placed here.
  public_subnets = ["10.0.0.0/24", "10.0.1.0/24", "10.0.2.0/24"]

  # Private subnets: EKS managed node groups and RDS subnet group.
  private_subnets = ["10.0.10.0/24", "10.0.11.0/24", "10.0.12.0/24"]

  enable_dns_hostnames = true
  enable_dns_support   = true

  # Single NAT GW: one egress path for all three private subnets.
  # Cost tradeoff: a NAT GW per AZ (~$135/month each) adds HA for outbound
  # traffic but is not required when inbound traffic is the critical path.
  # Increase to enable_nat_gateway=true + single_nat_gateway=false for HA.
  enable_nat_gateway     = true
  single_nat_gateway     = true
  one_nat_gateway_per_az = false

  # Tags required for the AWS Load Balancer Controller to discover subnets.
  public_subnet_tags = {
    "kubernetes.io/cluster/${var.cluster_name}" = "shared"
    "kubernetes.io/role/elb"                    = "1"
  }

  private_subnet_tags = {
    "kubernetes.io/cluster/${var.cluster_name}" = "shared"
    "kubernetes.io/role/internal-elb"           = "1"
  }
}
