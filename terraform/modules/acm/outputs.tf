output "certificate_arn" {
  description = "Validated ACM certificate ARN — set as ACM_CERTIFICATE_ARN in deploy.sh"
  value       = aws_acm_certificate_validation.fraud.certificate_arn
}
