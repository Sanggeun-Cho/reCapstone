plugins {
    java
    jacoco
    id("org.springframework.boot") version "4.1.2"
    id("io.spring.dependency-management") version "1.1.7"
}

group = "com"
version = "0.0.1-SNAPSHOT"
description = "reCapstone"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

repositories {
    mavenCentral()
}

extra["springAiVersion"] = "2.0.1"
extra["mybatisVersion"] = "4.1.0"
extra["springdocVersion"] = "3.2.0"
extra["greenmailVersion"] = "2.1.3"
extra["datasourceProxyVersion"] = "1.11.1"
extra["archunitVersion"] = "1.5.1"
extra["awsSdkVersion"] = "2.57.8"
extra["tikaVersion"] = "4.2.0"

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-data-redis")
    implementation("org.springframework.boot:spring-boot-starter-mail")
    implementation("org.springframework.boot:spring-boot-starter-session-data-redis")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.mybatis.spring.boot:mybatis-spring-boot-starter:${property("mybatisVersion")}")
    implementation("org.springdoc:springdoc-openapi-starter-webmvc-ui:${property("springdocVersion")}")
    // OpenAI 호환 클라이언트. 로컬 Ollama(/v1)와 공유 LLM API를 설정만 바꿔 쓴다 (정책 6.4)
    implementation("org.springframework.ai:spring-ai-starter-model-openai")
    // 챗봇 자료 반영의 텍스트 추출 (정책 6.1 제2항: PDF, 오피스 문서, 텍스트). tika-core와 같은 버전으로 맞춘다.
    // 전체 파서 묶음(tika-parsers-standard-package) 대신 쓰는 형식의 모듈만 둔다. 파서가 적을수록 공격 면이 좁다
    implementation("org.apache.tika:tika-parser-pdf-module:${property("tikaVersion")}")
    implementation("org.apache.tika:tika-parser-microsoft-module:${property("tikaVersion")}")
    implementation("org.apache.tika:tika-parser-text-module:${property("tikaVersion")}")
    implementation("org.flywaydb:flyway-database-postgresql")
    implementation("software.amazon.awssdk:s3")
    implementation("software.amazon.awssdk:apache-client")
    implementation("org.apache.tika:tika-core:${property("tikaVersion")}")
    compileOnly("org.projectlombok:lombok")
    runtimeOnly("org.postgresql:postgresql")
    developmentOnly("org.springframework.boot:spring-boot-docker-compose")
    annotationProcessor("org.projectlombok:lombok")
    testImplementation("org.springframework.boot:spring-boot-starter-data-jpa-test")
    testImplementation("org.springframework.boot:spring-boot-starter-security-test")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.testcontainers:testcontainers-junit-jupiter")
    testImplementation("org.testcontainers:testcontainers-postgresql")
    testImplementation("com.icegreen:greenmail:${property("greenmailVersion")}")
    testImplementation("net.ttddyy:datasource-proxy:${property("datasourceProxyVersion")}")
    testImplementation("com.tngtech.archunit:archunit:${property("archunitVersion")}")
    testCompileOnly("org.projectlombok:lombok")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testAnnotationProcessor("org.projectlombok:lombok")
}

dependencyManagement {
    imports {
        mavenBom("org.springframework.ai:spring-ai-bom:${property("springAiVersion")}")
        mavenBom("software.amazon.awssdk:bom:${property("awsSdkVersion")}")
    }
}

tasks.withType<Test> {
    useJUnitPlatform()
}

// AWS 에뮬레이터로 저장소 동작을 확인하는 적합성 테스트는 기본 테스트에서 빼고 따로 돌린다 (DESIGN_REVIEW.md 6.8)
tasks.named<Test>("test") {
    useJUnitPlatform {
        excludeTags("s3-conformance")
    }
    // OpenAPI 계약 스냅샷(docs/openapi.json)을 비교하므로 입력으로 둔다. -PupdateOpenApi를 주면 스냅샷을 다시 쓴다
    val updateOpenApi = project.hasProperty("updateOpenApi")
    inputs.files("docs/openapi.json")
    inputs.property("updateOpenApi", updateOpenApi)
    if (updateOpenApi) {
        systemProperty("updateOpenApi", "true")
    }
}

// 커버리지는 보고만 한다(기준선 강제 없음). CI가 test 뒤에 jacocoTestReport를 따로 부른다
jacoco {
    toolVersion = "0.8.14"
}

tasks.jacocoTestReport {
    reports {
        xml.required = true
        csv.required = true
        html.required = true
    }
}

tasks.register<Test>("conformanceTest") {
    description = "AWS 에뮬레이터를 대상으로 저장소 적합성 테스트를 돌린다. EMULATOR_HOME, EMULATOR_ENDPOINT가 필요하다."
    group = "verification"
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    useJUnitPlatform {
        includeTags("s3-conformance")
    }
    // 에뮬레이터의 자체 서명 인증서는 실행마다 바뀌므로, 에뮬레이터가 쓴 trust store를 테스트 JVM에만 지정한다
    System.getenv("EMULATOR_HOME")?.let { home ->
        jvmArgs("-Djavax.net.ssl.trustStore=$home/truststore.p12", "-Djavax.net.ssl.trustStoreType=PKCS12")
    }
}
