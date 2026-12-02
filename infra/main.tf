locals {
  project_id         = "fridgeboard-516419"
  project_number     = "302480944836"
  region             = "europe-west1"
  billing_account_id = "010C3F-DD8770-1B8B0E"
  github_repository  = "aant0ni0/fridgeboard"
  database_url       = "jdbc:postgresql://ep-spring-bread-bh5pshw1.c-10.eu-central-1.aws.neon.tech/fridgeboard?sslmode=require"
  database_user      = "fridgeboard_owner"

  enabled_services = toset([
    "run.googleapis.com",
    "artifactregistry.googleapis.com",
    "secretmanager.googleapis.com",
    "iam.googleapis.com",
    "iamcredentials.googleapis.com",
    "sts.googleapis.com",
    "billingbudgets.googleapis.com",
    "cloudresourcemanager.googleapis.com",
    "monitoring.googleapis.com",
  ])
}

# Set in terraform.tfvars, which is not in the repository (D78).
variable "alert_email" {
  description = "Where the alert about the server not answering is sent"
  type        = string
}

# Services

resource "google_project_service" "enabled" {
  for_each = local.enabled_services

  service            = each.value
  disable_on_destroy = false
}

# Images

resource "google_artifact_registry_repository" "images" {
  repository_id = "fridgeboard"
  location      = local.region
  format        = "DOCKER"
  description   = "Fridgeboard server images"

  cleanup_policy_dry_run = false

  cleanup_policies {
    id     = "delete-images"
    action = "DELETE"
    condition {
      tag_state = "ANY"
    }
  }

  # A keep rule wins over a delete rule, so only the five newest images stay.
  cleanup_policies {
    id     = "keep-five-newest"
    action = "KEEP"
    most_recent_versions {
      keep_count = 5
    }
  }
}

# Server identity and database password

resource "google_service_account" "server" {
  account_id   = "fridgeboard-server"
  display_name = "Fridgeboard server on Cloud Run"
}

# Only the empty secret: its value is added by hand, so the password never lands in the Terraform state.
resource "google_secret_manager_secret" "database_password" {
  secret_id = "database-password"

  replication {
    auto {}
  }
}

resource "google_secret_manager_secret_iam_member" "server_reads_database_password" {
  secret_id = google_secret_manager_secret.database_password.id
  role      = "roles/secretmanager.secretAccessor"
  member    = "serviceAccount:${google_service_account.server.email}"
}

# Server

resource "google_cloud_run_v2_service" "server" {
  name     = "fridgeboard-server"
  location = local.region

  template {
    service_account = google_service_account.server.email
    timeout         = "3600s"

    # One instance, because the locks live in the server's memory (D11).
    scaling {
      max_instance_count = 1
    }

    containers {
      image = "europe-west1-docker.pkg.dev/fridgeboard-516419/fridgeboard/server:manual-1"

      ports {
        container_port = 8080
      }

      resources {
        limits = {
          cpu    = "1000m"
          memory = "512Mi"
        }
        cpu_idle          = true
        startup_cpu_boost = true
      }

      env {
        name  = "DATABASE_URL"
        value = local.database_url
      }

      env {
        name  = "DATABASE_USER"
        value = local.database_user
      }

      env {
        name = "DATABASE_PASSWORD"
        value_source {
          secret_key_ref {
            secret  = google_secret_manager_secret.database_password.secret_id
            version = "latest"
          }
        }
      }
    }
  }

  # The deployment workflow sets the image after every server change (D76).
  lifecycle {
    ignore_changes = [
      template[0].containers[0].image,
      client,
      client_version,
    ]
  }
}

resource "google_cloud_run_v2_service_iam_member" "anyone_can_connect" {
  name     = google_cloud_run_v2_service.server.name
  location = local.region
  role     = "roles/run.invoker"
  member   = "allUsers"
}

# Deployment from GitHub Actions

resource "google_iam_workload_identity_pool" "github" {
  workload_identity_pool_id = "github"
  display_name              = "GitHub Actions"
}

resource "google_iam_workload_identity_pool_provider" "repository" {
  workload_identity_pool_id          = google_iam_workload_identity_pool.github.workload_identity_pool_id
  workload_identity_pool_provider_id = "fridgeboard-repository"
  display_name                       = local.github_repository

  attribute_mapping = {
    "google.subject"       = "assertion.sub"
    "attribute.repository" = "assertion.repository"
  }
  attribute_condition = "assertion.repository == '${local.github_repository}'"

  oidc {
    issuer_uri = "https://token.actions.githubusercontent.com"
  }
}

resource "google_service_account" "github_deployer" {
  account_id   = "github-deployer"
  display_name = "GitHub Actions deployer"
}

resource "google_service_account_iam_member" "github_acts_as_deployer" {
  service_account_id = google_service_account.github_deployer.name
  role               = "roles/iam.workloadIdentityUser"
  member             = "principalSet://iam.googleapis.com/${google_iam_workload_identity_pool.github.name}/attribute.repository/${local.github_repository}"
}

resource "google_artifact_registry_repository_iam_member" "deployer_pushes_images" {
  repository = google_artifact_registry_repository.images.name
  location   = local.region
  role       = "roles/artifactregistry.writer"
  member     = "serviceAccount:${google_service_account.github_deployer.email}"
}

resource "google_cloud_run_v2_service_iam_member" "deployer_deploys_server" {
  name     = google_cloud_run_v2_service.server.name
  location = local.region
  role     = "roles/run.developer"
  member   = "serviceAccount:${google_service_account.github_deployer.email}"
}

resource "google_service_account_iam_member" "deployer_runs_as_server" {
  service_account_id = google_service_account.server.name
  role               = "roles/iam.serviceAccountUser"
  member             = "serviceAccount:${google_service_account.github_deployer.email}"
}

# Alert when the server stops answering

resource "google_monitoring_uptime_check_config" "server_health" {
  display_name     = "Fridgeboard server health"
  period           = "300s"
  timeout          = "10s"
  selected_regions = ["EUROPE", "USA_IOWA", "ASIA_PACIFIC"]

  http_check {
    path         = "/health"
    port         = 443
    use_ssl      = true
    validate_ssl = true
  }

  monitored_resource {
    type = "uptime_url"
    labels = {
      project_id = local.project_id
      host       = trimprefix(google_cloud_run_v2_service.server.uri, "https://")
    }
  }
}

resource "google_monitoring_notification_channel" "email" {
  display_name = "Fridgeboard alerts"
  type         = "email"
  labels = {
    email_address = var.alert_email
  }
}

# Fires when the check fails in more than one region for 10 minutes, so a single slow start does not count.
resource "google_monitoring_alert_policy" "server_not_answering" {
  display_name          = "Fridgeboard server is not answering"
  combiner              = "OR"
  notification_channels = [google_monitoring_notification_channel.email.id]

  conditions {
    display_name = "Health check fails"

    condition_threshold {
      filter          = "metric.type=\"monitoring.googleapis.com/uptime_check/check_passed\" AND metric.label.check_id=\"${google_monitoring_uptime_check_config.server_health.uptime_check_id}\" AND resource.type=\"uptime_url\""
      comparison      = "COMPARISON_GT"
      threshold_value = 1
      duration        = "600s"

      aggregations {
        alignment_period     = "1200s"
        per_series_aligner   = "ALIGN_NEXT_OLDER"
        cross_series_reducer = "REDUCE_COUNT_FALSE"
        group_by_fields      = ["resource.label.*"]
      }

      trigger {
        count = 1
      }
    }
  }
}

# Dashboard in Grafana Cloud

# Its key is created by hand and kept only in Grafana, so it never lands in the Terraform state (D78).
resource "google_service_account" "grafana_reader" {
  account_id   = "grafana-reader"
  display_name = "Grafana Cloud dashboard (read-only)"
}

resource "google_project_iam_member" "grafana_reads_metrics" {
  project = local.project_id
  role    = "roles/monitoring.viewer"
  member  = "serviceAccount:${google_service_account.grafana_reader.email}"
}

# Costs

resource "google_billing_budget" "monthly" {
  billing_account = local.billing_account_id
  display_name    = "fridgeboard-budget"

  amount {
    specified_amount {
      currency_code = "PLN"
      units         = "20"
    }
  }

  threshold_rules {
    threshold_percent = 0.5
  }
  threshold_rules {
    threshold_percent = 0.9
  }
  threshold_rules {
    threshold_percent = 1.0
  }
}
