pluginManagement {
    repositories {
        // GitHub Actions 海外 runner 访问阿里云镜像会收到 HTTP 502，且 Gradle 不会回退到其他仓库；
        // CI 直接使用官方仓库。本地仍优先镜像，镜像缺失版本再回退官方仓库。
        if (gradle.providers.environmentVariable("GITHUB_ACTIONS").orNull == "true") {
            google()
            mavenCentral()
            gradlePluginPortal()
        } else {
            maven("https://maven.aliyun.com/repository/google") {
                content {
                    includeGroupByRegex("com\\.android.*")
                    includeGroupByRegex("com\\.google.*")
                    includeGroupByRegex("androidx.*")
                }
            }
            maven("https://maven.aliyun.com/repository/central")
            maven("https://maven.aliyun.com/repository/gradle-plugin")
            google()
            mavenCentral()
            gradlePluginPortal()
        }
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        // Phase 10.5.1：P0-1（androidx/media3#3519）修复补丁。
        // 默认使用本地文件式 Maven 仓库 tools/media3-effect-patch/repo 中的
        // media3-effect:1.11.1（回移上游 GL 同步对象释放），不依赖任何 Maven 服务。
        // -Pmedia3EffectPatch=diag|count 切换到诊断/对照变体，
        // -Pmedia3EffectPatch=off 关闭替换、回退到官方 1.11.1。
        val media3EffectPatch = providers.gradleProperty("media3EffectPatch").orNull ?: "1"
        if (media3EffectPatch != "off") {
            maven {
                name = "media3EffectPatch"
                url = rootDir
                    .resolve(
                        when (media3EffectPatch) {
                            "diag" -> "tools/media3-effect-patch/repo-diag"
                            "count" -> "tools/media3-effect-patch/repo-count"
                            else -> "tools/media3-effect-patch/repo"
                        }
                    )
                    .toURI()
                content {
                    includeModule("androidx.media3", "media3-effect")
                }
            }
        }
        if (gradle.providers.environmentVariable("GITHUB_ACTIONS").orNull == "true") {
            google()
            mavenCentral()
        } else {
            maven("https://maven.aliyun.com/repository/google")
            maven("https://maven.aliyun.com/repository/central")
            google()
            mavenCentral()
        }
    }
}

rootProject.name = "Lrc to cc video"
include(":app")
