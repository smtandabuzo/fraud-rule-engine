variable "region" {
  description = "AWS region"
  type        = string
  default     = "eu-west-1"
}

variable "cluster_name" {
  description = "EKS cluster name — also used as a name prefix for VPC, RDS, WAF, and IAM resources"
  type        = string
  default     = "fraud-engine"
}

variable "kubernetes_version" {
  description = "Kubernetes version for the EKS control plane"
  type        = string
  default     = "1.31"
}

variable "domain_name" {
  description = "Fully-qualified domain name for the ALB HTTPS certificate, e.g. fraud-engine.example.com. The parent zone must already exist in Route 53."
  type        = string
  default     = "fraud-engine.example.com"
}

variable "postgres_password" {
  description = "Password for the 'frauduser' RDS application user. Pass via TF_VAR_postgres_password — never commit to VCS."
  type        = string
  sensitive   = true
}
