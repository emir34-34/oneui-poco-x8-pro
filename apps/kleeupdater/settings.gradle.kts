pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement {
    repositories {
        google(); mavenCentral()
        // SESL yalniz GitHub Packages'ta. Token ortam degiskeninden gelir (build.sh: gh auth token), dosyaya yazilmaz.
        for (r in listOf("sesl-androidx", "sesl-material-components-android", "oneui-design")) maven {
            url = uri("https://maven.pkg.github.com/tribalfs/$r")
            credentials { username = "token"; password = System.getenv("GITHUB_TOKEN") ?: "" }
            content { includeGroupByRegex("sesl\\..*"); includeGroup("io.github.tribalfs") }
        }
    }
}
rootProject.name = "KleeUpdater"
