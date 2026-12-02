# Infrastructure

The Google Cloud setup of the Fridgeboard server, described in Terraform ([D77](../docs/decisions.md#d77)).

| File | Contents |
|---|---|
| `versions.tf` | Terraform and Google provider versions, the bucket that keeps the state |
| `main.tf` | Services, image repository, service accounts, the database secret, Cloud Run, GitHub sign-in, budget |
| `imports.tf` | Resources first created by hand, taken over by Terraform |

## Run

You need Terraform and the Google Cloud CLI, signed in once with `gcloud auth application-default login`.

```bash
cd infra
terraform init    # once: downloads the provider and connects to the state
terraform plan    # shows what would change, changes nothing
terraform apply   # makes the changes after you type "yes"
```

Change the infrastructure here, then run `plan` and `apply`. A new server version is not deployed from here: the image is set by the deployment workflow ([D76](../docs/decisions.md#d76)).

## Set up by hand

- The state bucket `fridgeboard-516419-terraform-state` (versioned), because Terraform needs it before it can create anything.
- The value of the `database-password` secret, so the password is never stored in the Terraform state.
- The database in Neon ([D75](../docs/decisions.md#d75)), with its address in `main.tf`.
