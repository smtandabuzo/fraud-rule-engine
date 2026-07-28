# ACM certificate with automatic Route 53 DNS validation.
#
# Prerequisite: a Route 53 public hosted zone for the parent domain must exist
# in the same AWS account. For example, if domain_name = "fraud-engine.example.com",
# a hosted zone for "example.com" must be present.

locals {
  # Derive the parent zone name: drop the first label from the FQDN.
  parent_zone = join(".", slice(split(".", var.domain_name), 1, length(split(".", var.domain_name))))
}

data "aws_route53_zone" "parent" {
  name         = local.parent_zone
  private_zone = false
}

resource "aws_acm_certificate" "fraud" {
  domain_name       = var.domain_name
  validation_method = "DNS"

  lifecycle {
    create_before_destroy = true
  }
}

resource "aws_route53_record" "validation" {
  for_each = {
    for dvo in aws_acm_certificate.fraud.domain_validation_options : dvo.domain_name => {
      name   = dvo.resource_record_name
      record = dvo.resource_record_value
      type   = dvo.resource_record_type
    }
  }

  zone_id = data.aws_route53_zone.parent.zone_id
  name    = each.value.name
  type    = each.value.type
  records = [each.value.record]
  ttl     = 60

  allow_overwrite = true
}

resource "aws_acm_certificate_validation" "fraud" {
  certificate_arn         = aws_acm_certificate.fraud.arn
  validation_record_fqdns = [for record in aws_route53_record.validation : record.fqdn]
}
