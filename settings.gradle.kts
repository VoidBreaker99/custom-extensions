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

File(rootDir, "sources").listFiles()?.filter { it.isDirectory }?.forEach { langDir ->
    langDir.listFiles()?.filter { it.isDirectory }?.forEach { extDir ->
        include(":sources:${langDir.name}:${extDir.name}")
    }
}
