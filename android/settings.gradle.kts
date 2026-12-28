// Termovago's Android app, :app, and its watch module (Wear OS), :wear. What they do and how to install them: README.md in the
// repository root.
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
include(":app", ":wear")
