variable "cluster_name" {
  description = "EKS cluster name — used as a name prefix for RDS resources"
  type        = string
}

variable "vpc_id" {
  description = "VPC in which to place the DB instance and its security group"
  type        = string
}

variable "private_subnet_ids" {
  description = "Private subnets for the DB subnet group (minimum 2 AZs required for Multi-AZ)"
  type        = list(string)
}

variable "eks_node_sg_id" {
  description = "Security group ID of the EKS managed node group — granted TCP 5432 ingress to RDS"
  type        = string
}

variable "postgres_password" {
  description = "Password for the 'frauduser' database owner"
  type        = string
  sensitive   = true
}
