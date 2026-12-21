pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        google()
        mavenCentral()
        mavenLocal()
    }
}

val localGlissUi = providers.gradleProperty("glissuiDir").orNull?.let(::file)
    ?: providers.environmentVariable("GLISSUI_DIR").orNull?.let(::file)
    ?: file("../glissui")
if (localGlissUi.isDirectory) {
    includeBuild(localGlissUi) {
        dependencySubstitution {
            substitute(module("dev.gliss:glissui")).using(project(":glissui"))
        }
    }
}

rootProject.name = "Glissend"
include(":app")
