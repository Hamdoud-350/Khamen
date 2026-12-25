plugins {
    alias(libs.plugins.kotlin.jvm)
}

// محرك نقي بلغة Kotlin: لا يعتمد على Android إطلاقًا، ويمكن اختباره على JVM مباشرة.
kotlin {
    jvmToolchain(17)
}

dependencies {
    testImplementation(libs.junit)
}

tasks.test {
    useJUnit()
}
