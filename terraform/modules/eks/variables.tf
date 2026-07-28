variable "cluster_name" {
  description = "EKS cluster name"
  type        = string
}

variable "kubernetes_version" {
  description = "Kubernetes control plane version"
  type        = string
}

variable "vpc_id" {
  description = "VPC in which to place the EKS cluster"
  type        = string
}

variable "private_subnet_ids" {
  description = "Private subnets for managed node groups"
  type        = list(string)
}
