variable "cluster_name" {
  description = "EKS cluster name — passed to the Helm chart as clusterName"
  type        = string
}

variable "oidc_provider_arn" {
  description = "ARN of the cluster OIDC provider (for IRSA trust policy)"
  type        = string
}

variable "oidc_provider_url" {
  description = "URL of the cluster OIDC provider without https:// prefix"
  type        = string
}

variable "region" {
  description = "AWS region — passed to the Helm chart"
  type        = string
}

variable "vpc_id" {
  description = "VPC ID — passed to the Helm chart"
  type        = string
}
