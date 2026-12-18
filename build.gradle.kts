plugins {
  application
  kotlin("jvm") version "2.5.0"
  kotlin("plugin.serialization") version "2.5.0"
  id("com.gradleup.shadow") version "9.6.1"
}

group = property("project.group") as String
version = property("project.version") as String

repositories {
  mavenCentral()
}

dependencies {
  implementation("ch.qos.logback:logback-classic:1.5.38")
  implementation("club.minnced:jda-ktx:0.15.0")
  implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
  implementation("net.dv8tion:JDA:6.8.0")
}

// Only needed for voice. Excluded here because jda-ktx depends on JDA as well.
configurations.runtimeClasspath {
  exclude(module = "opus-java")
  exclude(module = "tink")
}

application {
  mainClass.set("dev.gradienttim.farbverlauf.LaunchKt")
}

tasks {
  shadowJar {
    archiveFileName = "farbverlauf.jar"
  }
}
