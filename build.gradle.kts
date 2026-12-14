plugins {
    id("com.android.application") version "8.13.0" apply false
    id("org.jetbrains.kotlin.android") version "2.2.10" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.10" apply false
}

// Stage Android release artifacts in the same convenient layout as asfw:
// signed (or unsigned) APK + AAB copied to <repo>/release/anepse.apk/.aab.
tasks.register("release") {
    description = "Build and stage Anepse release APK and AAB artifacts."
    group = "build"
    dependsOn(":app:assembleRelease", ":app:bundleRelease")
    doLast {
        val releaseDir = file("release")
        releaseDir.mkdirs()
        val apk = file("app/build/outputs/apk/release/app-release.apk")
            .takeIf { it.exists() }
            ?: file("app/build/outputs/apk/release/app-release-unsigned.apk")
        if (apk.exists()) {
            copy {
                from(apk)
                into(releaseDir)
                rename { "anepse.apk" }
            }
        }
        val aab = file("app/build/outputs/bundle/release/app-release.aab")
        if (aab.exists()) {
            copy {
                from(aab)
                into(releaseDir)
                rename { "anepse.aab" }
            }
        }
        logger.lifecycle("Anepse release artifacts are available under ${releaseDir.canonicalPath}")
    }
}
