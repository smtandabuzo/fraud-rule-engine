variable "domain_name" {
  description = "FQDN for the ACM certificate, e.g. fraud-engine.example.com. The parent hosted zone must exist in Route 53."
  type        = string
}
