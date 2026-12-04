// com.ks:utility: no code, only every standard-library helper, so an app that depends on it
// keeps building unchanged (specs/plan-modules.md, M3). A new helper is added here too.
plugins {
    `java-library`
}

group = "com.ks"

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    api(project(":utility-app-update"))
    api(project(":utility-lang"))
    api(project(":utility-theme"))
}
