pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven(url = "https://jitpack.io")
    }
}

rootProject.name = "aniyomi-custom-extensions"

listOf("sources", "anime-sources").forEach { rootFolder ->
    File(rootDir, rootFolder).listFiles()?.filter { it.isDirectory }?.forEach { langDir ->
        langDir.listFiles()?.filter { it.isDirectory }?.forEach { extDir ->
            include(":$rootFolder:${langDir.name}:${extDir.name}")
        }
    }
}
