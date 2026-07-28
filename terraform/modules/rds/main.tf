# RDS PostgreSQL 16 — Multi-AZ
#
# The application user `frauduser` owns the `frauddb` database.
# Schema is managed by Hibernate DDL (ddl-auto=validate in production).
# On first deploy to a fresh instance, set DDL_AUTO=update once to create
# the schema, then leave validate as the default for all subsequent deploys.

resource "aws_db_subnet_group" "fraud" {
  name        = "${var.cluster_name}-db-subnet-group"
  subnet_ids  = var.private_subnet_ids
  description = "Private subnets for the Fraud Engine RDS instance"
}

resource "aws_security_group" "rds" {
  name        = "${var.cluster_name}-rds-sg"
  description = "Allow PostgreSQL from EKS managed node group only"
  vpc_id      = var.vpc_id

  ingress {
    description     = "PostgreSQL from EKS nodes"
    from_port       = 5432
    to_port         = 5432
    protocol        = "tcp"
    security_groups = [var.eks_node_sg_id]
  }

  egress {
    description = "Allow all outbound (RDS may need to reach KMS endpoints)"
    from_port   = 0
    to_port     = 0
    protocol    = "-1"
    cidr_blocks = ["0.0.0.0/0"]
  }
}

resource "aws_db_parameter_group" "fraud" {
  name        = "${var.cluster_name}-pg16"
  family      = "postgres16"
  description = "Fraud Engine PostgreSQL 16 parameter group"

  parameter {
    name  = "log_min_duration_statement"
    value = "1000"
  }

  parameter {
    name  = "log_connections"
    value = "1"
  }
}

resource "aws_db_instance" "fraud" {
  identifier        = "${var.cluster_name}-postgres"
  engine            = "postgres"
  engine_version    = "16.6"
  instance_class    = "db.t3.medium"
  allocated_storage = 20
  storage_type      = "gp3"

  db_name  = "frauddb"
  username = "frauduser"
  password = var.postgres_password

  # Multi-AZ: RDS maintains a synchronous standby in a second AZ.
  # Automatic failover in ~60 s with no application changes.
  multi_az            = true
  publicly_accessible = false

  db_subnet_group_name   = aws_db_subnet_group.fraud.name
  vpc_security_group_ids = [aws_security_group.rds.id]
  parameter_group_name   = aws_db_parameter_group.fraud.name

  # Automated backups retained for 7 days; point-in-time restore enabled.
  backup_retention_period = 7
  backup_window           = "02:00-03:00"
  maintenance_window      = "sun:04:00-sun:05:00"

  # deletion_protection = true is recommended for production.
  # Set to false here to allow `terraform destroy` without manual intervention.
  deletion_protection = false
  skip_final_snapshot = true

  storage_encrypted = true
}
