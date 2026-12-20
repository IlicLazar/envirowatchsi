plugins {
    kotlin("jvm") version "2.3.21"
    application
}

group = "si.envirowatchsi"

kotlin {
    jvmToolchain(17)
}

application {
    mainClass.set("lexer.MainKt")
}

dependencies {
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
}
