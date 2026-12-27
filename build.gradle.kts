plugins {
  kotlin("jvm") version "2.4.21"
  kotlin("plugin.spring") version "2.4.21"
  id("org.springframework.boot") version "4.2.0"
  id("io.spring.dependency-management") version "1.1.7"
  kotlin("plugin.jpa") version "2.4.21"
  id("com.google.protobuf") version "0.10.1"
  id("com.ncorti.ktfmt.gradle") version "0.29.0"
}

group = "com.alok"

version = "0.0.1-SNAPSHOT"

java {
  toolchain {
    languageVersion = JavaLanguageVersion.of(21)
  }
}

repositories {
  mavenCentral()
}

extra["springGrpcVersion"] = "1.0.3"

val grpcVersion = "1.77.1"
val grpcKotlinVersion = "1.5.0"
val protobufVersion = "4.33.4"

dependencyManagement {
  imports {
    mavenBom("org.springframework.grpc:spring-grpc-dependencies:${property("springGrpcVersion")}")
  }
}

dependencies {
  implementation("org.springframework.grpc:spring-grpc-server-spring-boot-starter")
  implementation("io.grpc:grpc-kotlin-stub:$grpcKotlinVersion")
  implementation("io.grpc:grpc-protobuf")
  implementation("com.google.protobuf:protobuf-java:$protobufVersion")
  implementation("com.google.protobuf:protobuf-kotlin:$protobufVersion")
  implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core")
  implementation("org.jline:jline:3.30.17")
  testImplementation("io.grpc:grpc-testing")
  implementation("org.springframework.boot:spring-boot-starter-data-jpa")
  implementation("org.springframework.boot:spring-boot-starter-flyway")
  implementation("org.springframework.boot:spring-boot-starter-security")
  implementation("org.springframework.boot:spring-boot-starter-validation")
  implementation("org.flywaydb:flyway-database-postgresql")
  implementation("org.jetbrains.kotlin:kotlin-reflect")
  runtimeOnly("org.postgresql:postgresql")
  testImplementation("org.springframework.boot:spring-boot-starter-data-jpa-test")
  testImplementation("org.springframework.boot:spring-boot-starter-flyway-test")
  testImplementation("org.springframework.boot:spring-boot-starter-security-test")
  testImplementation("org.springframework.boot:spring-boot-starter-validation-test")
  testImplementation("org.jetbrains.kotlin:kotlin-test-junit5")
  testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

kotlin {
  compilerOptions {
    freeCompilerArgs.addAll("-Xjsr305=strict", "-Xemit-jvm-type-annotations")
  }
}

tasks.withType<Test> {
  useJUnitPlatform()
}

protobuf {
  protoc { artifact = "com.google.protobuf:protoc:$protobufVersion" }
  plugins {
    create("grpc") { artifact = "io.grpc:protoc-gen-grpc-java:$grpcVersion" }
    create("grpckt") { artifact = "io.grpc:protoc-gen-grpc-kotlin:$grpcKotlinVersion:jdk8@jar" }
  }
  generateProtoTasks {
    all().forEach {
      it.plugins { create("grpckt") }
      it.builtins { create("kotlin") }
    }
  }
}

// The project now has two main() functions (server + console client), so name the server
// explicitly.
springBoot {
  mainClass = "com.alok.chat.ChatApplicationKt"
}

tasks.register<JavaExec>("runClient") {
  group = "application"
  description =
    "Runs the console chat client: ./gradlew runClient --args=\"<username> [host:port]\""
  classpath = sourceSets["main"].runtimeClasspath
  mainClass = "com.alok.chat.client.ConsoleClientKt"
  standardInput = System.`in`
}

// Google Kotlin style (2-space indent). Format with: ./gradlew ktfmtFormat
ktfmt {
  googleStyle()
}
