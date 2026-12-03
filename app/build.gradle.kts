import java.io.File
import java.net.URI
import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.handvolume"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.example.handvolume"
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    androidResources { noCompress += "task" }
}

dependencies {
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.camera:camera-core:1.4.2")
    implementation("androidx.camera:camera-camera2:1.4.2")
    implementation("androidx.camera:camera-lifecycle:1.4.2")
    implementation("com.google.mediapipe:tasks-vision:0.10.14")
}

// Download the official model once at build time (not on the phone).
val modelFile = layout.projectDirectory.file("src/main/assets/hand_landmarker.task").asFile
val modelUrl = "https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/1/hand_landmarker.task"
val modelHash = "fbc2a30080c3c557093b5ddfc334698132eb341044ccee322ccf8bcf3607cde1"
fun sha256(file: File): String = MessageDigest.getInstance("SHA-256")
    .digest(file.readBytes()).joinToString("") { "%02x".format(it.toInt() and 0xff) }
val downloadHandModel by tasks.registering {
    outputs.file(modelFile)
    outputs.upToDateWhen { modelFile.isFile && sha256(modelFile) == modelHash }
    doLast {
        if (modelFile.isFile && sha256(modelFile) == modelHash) return@doLast
        modelFile.parentFile.mkdirs()
        val temp = File(modelFile.parentFile, "hand_landmarker.task.part")
        try {
            val connection = URI(modelUrl).toURL().openConnection().apply {
                connectTimeout = 15000
                readTimeout = 60000
            }
            connection.getInputStream().use { input ->
                temp.outputStream().use { output -> input.copyTo(output) }
            }
            check(sha256(temp) == modelHash) { "Hand model SHA-256 mismatch" }
            temp.copyTo(modelFile, overwrite = true)
        } finally { temp.delete() }
    }
}
tasks.named("preBuild") { dependsOn(downloadHandModel) }
