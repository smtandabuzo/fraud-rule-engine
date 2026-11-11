---
applyTo: "terraform/**"
---

# Terraform Verification & Conventions

Run all Terraform checks inside the `terraform/` directory:

```bash
cd terraform
terraform init -backend=false
terraform fmt -check -recursive
terraform validate
```
