plugins { kotlin("jvm") version "2.1.0" }
repositories { mavenCentral() }
dependencies {
    testImplementation(kotlin("test"))
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
kotlin { jvmToolchain(17) }
// 경로(Route)·안내(Instruction) 형식은 길안내 모듈 것을 그대로 사용
sourceSets["main"].kotlin.srcDir("../guidance/src/main/kotlin")
tasks.test {
    useJUnitPlatform()
    maxHeapSize = "6g"
    systemProperty("graph", System.getProperty("graph") ?: "")
    systemProperty("routes", System.getProperty("routes") ?: "")
    systemProperty("ice", System.getProperty("ice") ?: "")   // 자료 만들기 (IceSectionsBuild)
    testLogging { events("passed", "failed"); showStandardStreams = true; exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}
