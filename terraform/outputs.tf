output "eks_cluster_endpoint" {
  description = "EKS API server endpoint"
  value       = module.eks.cluster_endpoint
}

output "eks_cluster_name" {
  description = "EKS cluster name — used in aws eks update-kubeconfig"
  value       = module.eks.cluster_name
}

output "rds_endpoint" {
  description = "RDS PostgreSQL endpoint hostname (no port) — export as RDS_ENDPOINT before running deploy.sh"
  value       = module.rds.endpoint
}

output "acm_certificate_arn" {
  description = "Validated ACM certificate ARN — export as ACM_CERTIFICATE_ARN before running deploy.sh"
  value       = module.acm.certificate_arn
}

output "waf_acl_arn" {
  description = "WAF v2 Web ACL ARN — export as WAF_ACL_ARN before running deploy.sh"
  value       = module.waf.web_acl_arn
}

output "ecr_fraud_service_url" {
  description = "ECR repository URL for fraud-service"
  value       = aws_ecr_repository.fraud_service.repository_url
}

output "ecr_transaction_service_url" {
  description = "ECR repository URL for transaction-service"
  value       = aws_ecr_repository.transaction_service.repository_url
}

output "ecr_api_gateway_url" {
  description = "ECR repository URL for api-gateway"
  value       = aws_ecr_repository.api_gateway.repository_url
}

output "next_steps" {
  description = "Post-apply checklist"
  value       = <<-EOT

    ── Post-apply checklist ─────────────────────────────────────────────────────

    1. Authenticate kubectl:
         aws eks update-kubeconfig --name ${module.eks.cluster_name} --region ${var.region}

    2. Authenticate Docker to ECR:
         aws ecr get-login-password --region ${var.region} \
           | docker login --username AWS --password-stdin \
               ${aws_ecr_repository.fraud_service.repository_url}

    3. Build and push images (run from repo root):
         IMAGE_TAG=$$(git rev-parse --short HEAD)
         docker build -t ${aws_ecr_repository.fraud_service.repository_url}:$$IMAGE_TAG fraud-service/
         docker push  ${aws_ecr_repository.fraud_service.repository_url}:$$IMAGE_TAG

         docker build -t ${aws_ecr_repository.transaction_service.repository_url}:$$IMAGE_TAG transaction-service/
         docker push  ${aws_ecr_repository.transaction_service.repository_url}:$$IMAGE_TAG

         docker build -t ${aws_ecr_repository.api_gateway.repository_url}:$$IMAGE_TAG api-gateway/
         docker push  ${aws_ecr_repository.api_gateway.repository_url}:$$IMAGE_TAG

    4. Update k8s deployment manifests — replace local image tags with ECR URLs:
         k8s/deployment.yaml               → ${aws_ecr_repository.fraud_service.repository_url}:<TAG>
         k8s/transaction-service-deployment.yaml → ${aws_ecr_repository.transaction_service.repository_url}:<TAG>
         k8s/gateway-deployment.yaml       → ${aws_ecr_repository.api_gateway.repository_url}:<TAG>
         Set imagePullPolicy: Always (was IfNotPresent — ECR images are never pre-cached on nodes).

    5. Export Terraform outputs and run deploy.sh:
         export RDS_ENDPOINT="${module.rds.endpoint}"
         export ACM_CERTIFICATE_ARN="${module.acm.certificate_arn}"
         export WAF_ACL_ARN="${module.waf.web_acl_arn}"
         export POSTGRES_APP_PASSWORD="$${TF_VAR_postgres_password}"
         bash k8s/deploy.sh

    ─────────────────────────────────────────────────────────────────────────────
  EOT
}
