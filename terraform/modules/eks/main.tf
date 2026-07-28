data "aws_caller_identity" "current" {}

# ── KMS: EKS envelope encryption for Kubernetes Secrets ──────────────────────
# Without this, etcd stores Secrets in plaintext on disk. The EKS service
# principal needs Decrypt/GenerateDataKey so it can unwrap secrets at read time.

data "aws_iam_policy_document" "eks_kms" {
  statement {
    sid       = "EnableIAMRootAccess"
    effect    = "Allow"
    actions   = ["kms:*"]
    resources = ["*"]
    principals {
      type        = "AWS"
      identifiers = ["arn:aws:iam::${data.aws_caller_identity.current.account_id}:root"]
    }
  }

  statement {
    sid    = "AllowEKSToUseKey"
    effect = "Allow"
    actions = [
      "kms:Encrypt",
      "kms:Decrypt",
      "kms:ReEncrypt*",
      "kms:GenerateDataKey*",
      "kms:DescribeKey",
    ]
    resources = ["*"]
    principals {
      type        = "Service"
      identifiers = ["eks.amazonaws.com"]
    }
  }
}

resource "aws_kms_key" "eks_secrets" {
  description             = "${var.cluster_name} EKS secrets encryption"
  deletion_window_in_days = 7
  enable_key_rotation     = true
  policy                  = data.aws_iam_policy_document.eks_kms.json
}

resource "aws_kms_alias" "eks_secrets" {
  name          = "alias/${var.cluster_name}-eks-secrets"
  target_key_id = aws_kms_key.eks_secrets.key_id
}

# ── KMS: EBS node volume encryption ──────────────────────────────────────────
# The EC2 Auto Scaling service-linked role must be granted CreateGrant so that
# the service can generate data keys for each EBS volume during node launch.
# Without this grant, Auto Scaling launches will fail with AccessDenied.

data "aws_iam_policy_document" "ebs_kms" {
  statement {
    sid       = "EnableIAMRootAccess"
    effect    = "Allow"
    actions   = ["kms:*"]
    resources = ["*"]
    principals {
      type        = "AWS"
      identifiers = ["arn:aws:iam::${data.aws_caller_identity.current.account_id}:root"]
    }
  }

  statement {
    sid    = "AllowAutoScalingServiceLinkedRole"
    effect = "Allow"
    actions = [
      "kms:Encrypt",
      "kms:Decrypt",
      "kms:ReEncrypt*",
      "kms:GenerateDataKey*",
      "kms:CreateGrant",
      "kms:DescribeKey",
    ]
    resources = ["*"]
    principals {
      type = "AWS"
      identifiers = [
        "arn:aws:iam::${data.aws_caller_identity.current.account_id}:role/aws-service-role/autoscaling.amazonaws.com/AWSServiceRoleForAutoScaling",
      ]
    }
  }
}

resource "aws_kms_key" "ebs" {
  description             = "${var.cluster_name} EBS node volume encryption"
  deletion_window_in_days = 7
  enable_key_rotation     = true
  policy                  = data.aws_iam_policy_document.ebs_kms.json
}

resource "aws_kms_alias" "ebs" {
  name          = "alias/${var.cluster_name}-ebs"
  target_key_id = aws_kms_key.ebs.key_id
}

# ── EKS cluster ───────────────────────────────────────────────────────────────

module "eks" {
  source  = "terraform-aws-modules/eks/aws"
  version = "~> 20.31"

  cluster_name    = var.cluster_name
  cluster_version = var.kubernetes_version

  vpc_id     = var.vpc_id
  subnet_ids = var.private_subnet_ids

  # Public API endpoint so developers can use kubectl from outside the VPC.
  # Production hardening: restrict cluster_endpoint_public_access_cidrs to
  # known office/VPN CIDR ranges (e.g. ["203.0.113.0/24"]).
  cluster_endpoint_public_access = true

  # Encrypt Kubernetes Secrets at the etcd level with the dedicated KMS key.
  cluster_encryption_config = {
    resources        = ["secrets"]
    provider_key_arn = aws_kms_key.eks_secrets.arn
  }

  # Emit all control-plane log streams to CloudWatch for audit and forensics.
  cluster_enabled_log_types = ["audit", "api", "authenticator", "controllerManager", "scheduler"]

  # Grant the IAM identity running Terraform cluster-admin so subsequent
  # Helm installs (LBC) and kubectl apply calls work without manual aws-auth edits.
  enable_cluster_creator_admin_permissions = true

  eks_managed_node_groups = {
    fraud_engine = {
      min_size     = 2
      max_size     = 6
      desired_size = 2

      # t3.medium: 2 vCPU / 4 GiB — fraud-service (250m–1 CPU, 512–768 MiB)
      # plus system pods fits on two nodes with headroom for HPA scale-out.
      instance_types = ["t3.medium"]
      capacity_type  = "ON_DEMAND"

      subnet_ids = var.private_subnet_ids

      # Encrypt root EBS volumes on every node.
      block_device_mappings = {
        xvda = {
          device_name = "/dev/xvda"
          ebs = {
            volume_size           = 50
            volume_type           = "gp3"
            encrypted             = true
            kms_key_id            = aws_kms_key.ebs.arn
            delete_on_termination = true
          }
        }
      }
    }
  }
}
