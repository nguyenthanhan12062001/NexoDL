// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
  alias(libs.plugins.android.application) apply false
  alias(libs.plugins.kotlin.compose) apply false
  alias(libs.plugins.google.devtools.ksp) apply false
  alias(libs.plugins.secrets) apply false
  alias(libs.plugins.google.services) apply false
}

tasks.register<Exec>("validateVersion") {
  group = "verification"
  description = "Validates version.json schema, monotonic versionCode, and Git release history."
  val requireGit = project.findProperty("requireGitHistory")?.toString()?.toBoolean() ?: false
  val channel = project.findProperty("versionChannel")?.toString() ?: ""
  val argsList = mutableListOf("python3", "${rootDir}/scripts/ci/validate_version.py")
  if (requireGit) {
    argsList.add("--require-git-history")
  }
  if (channel.isNotBlank()) {
    argsList.add("--channel")
    argsList.add(channel)
  }
  commandLine(argsList)
}

tasks.register<Exec>("validateWorkflows") {
  group = "verification"
  description = "Validates GitHub Actions YAML workflows, permissions, and Node 24 compatibility."
  commandLine("python3", "${rootDir}/scripts/ci/validate_workflows.py")
}

tasks.register<Exec>("generateChangelog") {
  group = "documentation"
  description = "Generates separated Stable and Beta changelogs from version.json and Git history."
  commandLine("python3", "${rootDir}/scripts/ci/generate_changelog.py")
}
