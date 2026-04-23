
plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidKmpLibrary)
    alias(libs.plugins.kotlinxRpc)
}

kotlin {
    listOf(
        iosArm64(),
        iosSimulatorArm64()
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "Shared"
            isStatic = true
        }
    }

    android {
        namespace = "dev.usbharu.myapplication"
        compileSdk = libs.versions.androidCompileSdk.get().toInt()
        minSdk = libs.versions.androidMinSdk.get().toInt()
    }

    jvm()

    jvmToolchain(21)

    sourceSets {
        commonMain.dependencies {
            api(libs.kotlinxRpc.grpcCore)
            api(libs.kotlinxRpc.grpcClient)
            api(libs.kotlinxRpc.protobufCore)
            api(libs.kotlinx.coroutinesCore)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
        androidMain.dependencies {
            api(libs.grpc.okhttp)
        }
    }
}

rpc {
    protoc()
}
