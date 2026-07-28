output "web_acl_arn" {
  description = "WAF v2 Web ACL ARN — set as WAF_ACL_ARN in deploy.sh and referenced by ingress.yaml annotation"
  value       = aws_wafv2_web_acl.fraud.arn
}
