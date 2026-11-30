plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

description = "Shared Compose UI test helpers and matchers (test-only)"

dependencies {
    api(kotlin("test"))
    api(compose.desktop.uiTestJUnit4)
}
