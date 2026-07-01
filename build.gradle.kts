import org.gradle.plugin.compatibility.compatibility

plugins {
    `java-gradle-plugin`
    `maven-publish`
    id("com.gradle.plugin-publish") version("2.1.1")
}

group = "net.mcberry"
version = "1.0.1"

repositories {
    mavenCentral()
}

java {
    sourceCompatibility = JavaVersion.VERSION_25
    targetCompatibility = JavaVersion.VERSION_25
    withSourcesJar()
    withJavadocJar()
}

dependencies {
    implementation(gradleApi())
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("org.ow2.asm:asm:9.10")
    implementation("org.ow2.asm:asm-commons:9.10")
    implementation("org.ow2.asm:asm-tree:9.10")
}

gradlePlugin {
    website.set("https://github.com/VoidSingularity/stem")
    vcsUrl.set("https://github.com/VoidSingularity/stem")
    plugins {
        register("stem") {
            id = "net.mcberry.stem"
            displayName = "Stem"
            description = "A plugin for Minecraft mod development"
            tags = listOf("minecraft", "modding")
            implementationClass = "net.mcberry.stem.StemPlugin"
            compatibility {
                features {
                    configurationCache = false
                }
            }
        }
    }
}

publishing {
    repositories {
        mavenLocal()
    }
}
