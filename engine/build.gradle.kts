plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

// محرك نقي بلغة Kotlin: لا يعتمد على Android إطلاقًا، ويمكن اختباره على JVM مباشرة.
// التسلسل JSON لبروتوكول الشبكة المحلية فقط، وهو مكتبة Kotlin خالصة أيضًا.
kotlin {
    jvmToolchain(17)
}

dependencies {
    // api: وحدتا ui/app تستعملان أنواع البروتوكول الموسومة بـ @Serializable.
    api(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
}

tasks.test {
    useJUnit()
}
