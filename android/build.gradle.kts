// Root build.gradle.kts — PaySentry Android
// AGP 9.1.0: required since 29 Nov 2026 — Reown BOM 1.6.14 and its
// transitive androidx libs (core-ktx 1.19.0, compose 1.11.2,
// activity 1.12.4) need compileSdk 37 and AGP >= 9.1.0; the old
// AGP 8.5.2 / compileSdk 34 combo fails :app:checkDebugAarMetadata
// with 53 issues. Keep targetSdk at 34 (no runtime behavior change).
// AGP 9.0+ has BUILT-IN Kotlin: do NOT declare
// org.jetbrains.kotlin.android anywhere (it registers the 'kotlin'
// extension twice -> "Cannot add extension with name 'kotlin'").
// Built-in Kotlin needs KGP >= 2.2.10, so the compose compiler
// plugin is pinned at 2.2.10 (2.2.0 fails dependency resolution).
plugins {
    id("com.android.application") version "9.1.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.10" apply false
}