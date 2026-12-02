terraform {
  required_version = ">= 1.5"

  required_providers {
    google = {
      source  = "hashicorp/google"
      version = "~> 8.12"
    }
  }

  backend "gcs" {
    bucket = "fridgeboard-516419-terraform-state"
    prefix = "fridgeboard"
  }
}

provider "google" {
  project = local.project_id
  region  = local.region

  # The budget belongs to the billing account, so its requests are counted against this project.
  billing_project       = local.project_id
  user_project_override = true
}
