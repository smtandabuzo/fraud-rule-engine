variable "cluster_name" {
  description = "EKS cluster name — used in resource names and subnet tags for ALB/EKS discovery"
  type        = string
}

variable "availability_zones" {
  description = "List of 3 availability zone names in the target region"
  type        = list(string)
}
