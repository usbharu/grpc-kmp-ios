plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.ktor)
    alias(libs.plugins.kotlinxRpc)
    application
}

kotlin {
    jvmToolchain(21)
}

group = "dev.usbharu.myapplication"
version = "1.0.0"
application {
    mainClass.set("dev.usbharu.myapplication.ApplicationKt")

    val isDevelopment: Boolean = project.ext.has("development")
    applicationDefaultJvmArgs = listOf("-Dio.ktor.development=$isDevelopment")
}

dependencies {
    implementation(libs.logback)
    implementation(libs.ktor.serverCore)
    implementation(libs.ktor.serverNetty)
    implementation(libs.kotlinx.coroutinesCore)
    implementation(libs.kotlinxRpc.grpcCore)
    implementation(libs.kotlinxRpc.protobufCore)
    implementation(libs.kotlinxRpc.grpcKtorServer)
    implementation(libs.kotlinxRpc.grpcServer)
    implementation(libs.grpc.netty)
    testImplementation(libs.ktor.serverTestHost)
    testImplementation(libs.kotlin.testJunit)
}

rpc {
    protoc()
}
