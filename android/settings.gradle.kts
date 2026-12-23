// Termovago's Android app: a single module, :app. What it does and how to install it: README.md in the repository root.
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "termovago"
include(":app")
