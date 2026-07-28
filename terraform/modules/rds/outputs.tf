output "endpoint" {
  description = "RDS instance endpoint hostname (without port) — set as RDS_ENDPOINT in deploy.sh"
  value       = aws_db_instance.fraud.address
}
