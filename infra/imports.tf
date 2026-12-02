
import {
  for_each = local.enabled_services
  to       = google_project_service.enabled[each.key]
  id       = "${local.project_id}/${each.key}"
}

import {
  to = google_artifact_registry_repository.images
  id = "projects/${local.project_id}/locations/${local.region}/repositories/fridgeboard"
}

import {
  to = google_service_account.server
  id = "projects/${local.project_id}/serviceAccounts/fridgeboard-server@${local.project_id}.iam.gserviceaccount.com"
}

import {
  to = google_secret_manager_secret.database_password
  id = "projects/${local.project_id}/secrets/database-password"
}

import {
  to = google_secret_manager_secret_iam_member.server_reads_database_password
  id = "projects/${local.project_id}/secrets/database-password roles/secretmanager.secretAccessor serviceAccount:fridgeboard-server@${local.project_id}.iam.gserviceaccount.com"
}

import {
  to = google_cloud_run_v2_service.server
  id = "projects/${local.project_id}/locations/${local.region}/services/fridgeboard-server"
}

import {
  to = google_cloud_run_v2_service_iam_member.anyone_can_connect
  id = "projects/${local.project_id}/locations/${local.region}/services/fridgeboard-server roles/run.invoker allUsers"
}

import {
  to = google_iam_workload_identity_pool.github
  id = "projects/${local.project_id}/locations/global/workloadIdentityPools/github"
}

import {
  to = google_iam_workload_identity_pool_provider.repository
  id = "projects/${local.project_id}/locations/global/workloadIdentityPools/github/providers/fridgeboard-repository"
}

import {
  to = google_service_account.github_deployer
  id = "projects/${local.project_id}/serviceAccounts/github-deployer@${local.project_id}.iam.gserviceaccount.com"
}

import {
  to = google_service_account_iam_member.github_acts_as_deployer
  id = "projects/${local.project_id}/serviceAccounts/github-deployer@${local.project_id}.iam.gserviceaccount.com roles/iam.workloadIdentityUser principalSet://iam.googleapis.com/projects/${local.project_number}/locations/global/workloadIdentityPools/github/attribute.repository/${local.github_repository}"
}

import {
  to = google_artifact_registry_repository_iam_member.deployer_pushes_images
  id = "projects/${local.project_id}/locations/${local.region}/repositories/fridgeboard roles/artifactregistry.writer serviceAccount:github-deployer@${local.project_id}.iam.gserviceaccount.com"
}

import {
  to = google_cloud_run_v2_service_iam_member.deployer_deploys_server
  id = "projects/${local.project_id}/locations/${local.region}/services/fridgeboard-server roles/run.developer serviceAccount:github-deployer@${local.project_id}.iam.gserviceaccount.com"
}

import {
  to = google_service_account_iam_member.deployer_runs_as_server
  id = "projects/${local.project_id}/serviceAccounts/fridgeboard-server@${local.project_id}.iam.gserviceaccount.com roles/iam.serviceAccountUser serviceAccount:github-deployer@${local.project_id}.iam.gserviceaccount.com"
}

import {
  to = google_billing_budget.monthly
  id = "billingAccounts/${local.billing_account_id}/budgets/c709a723-ad43-4033-9bbf-eb82b7e0288b"
}
