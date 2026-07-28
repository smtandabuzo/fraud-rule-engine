# WAF v2 Web ACL — REGIONAL scope for ALB attachment.
#
# Attached to the ALB via the ingress.yaml annotation:
#   alb.ingress.kubernetes.io/wafv2-acl-arn: "${WAF_ACL_ARN}"
#
# Rule set:
#   1. AWSManagedRulesCommonRuleSet    — OWASP Top 10 protections (SQLi, XSS, etc.)
#   2. AWSManagedRulesKnownBadInputsRuleSet — Log4Shell, SSRF, Spring4Shell payloads
#
# Shield Standard DDoS protection is automatically included for all ALBs at no
# additional cost and does not require explicit Terraform configuration.

resource "aws_wafv2_web_acl" "fraud" {
  name  = var.name
  scope = "REGIONAL"

  default_action {
    allow {}
  }

  rule {
    name     = "AWSManagedRulesCommonRuleSet"
    priority = 1

    override_action {
      none {}
    }

    statement {
      managed_rule_group_statement {
        name        = "AWSManagedRulesCommonRuleSet"
        vendor_name = "AWS"
      }
    }

    visibility_config {
      cloudwatch_metrics_enabled = true
      metric_name                = "${var.name}-common"
      sampled_requests_enabled   = true
    }
  }

  rule {
    name     = "AWSManagedRulesKnownBadInputsRuleSet"
    priority = 2

    override_action {
      none {}
    }

    statement {
      managed_rule_group_statement {
        name        = "AWSManagedRulesKnownBadInputsRuleSet"
        vendor_name = "AWS"
      }
    }

    visibility_config {
      cloudwatch_metrics_enabled = true
      metric_name                = "${var.name}-bad-inputs"
      sampled_requests_enabled   = true
    }
  }

  visibility_config {
    cloudwatch_metrics_enabled = true
    metric_name                = var.name
    sampled_requests_enabled   = true
  }
}
