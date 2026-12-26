// Protótipo isolado. Com NIGHT_LOCAL_REPO=1 (tools/build_local.py, para a
// máquina sem saída TCP no Java), resolve só do repositório em arquivo
// ./local-repo. Sem a variável, usa os repositórios públicos normais.
pluginManagement {
    repositories {
        if (System.getenv("NIGHT_LOCAL_REPO") == "1") {
            maven { url = uri("local-repo") }
        } else {
            google()
            mavenCentral()
            gradlePluginPortal()
        }
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        if (System.getenv("NIGHT_LOCAL_REPO") == "1") {
            maven { url = uri("local-repo") }
        } else {
            google()
            mavenCentral()
            maven {
                name = "OwnTV"
                url = uri("https://ahxn00.github.io/OwnTV_Core/maven")
                content { includeGroup("tv.own.owntv") }
            }
        }
    }
}

rootProject.name = "NightAir"
include(":app")
