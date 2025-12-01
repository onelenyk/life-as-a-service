import java.util.UUID

plugins {
    id("com.android.library")
}

android {
    namespace = "dev.onelenyk.laas.models"
    compileSdk = 36
    defaultConfig {
        minSdk = 33
        targetSdk = 36
    }
    buildFeatures {
        buildConfig = false
    }
    sourceSets {
        getByName("main") {
            assets.srcDirs(layout.buildDirectory.dir("generated/assets").get().asFile)
        }
    }
}

tasks.register("genUUID") {
    doLast {
        val uuid = UUID.randomUUID().toString()
        val odir = layout.buildDirectory.dir("generated/assets/uk-model-sm").get().asFile
        val ofile = odir.resolve("uuid")
        odir.mkdirs()
        ofile.writeText(uuid)
    }
}

tasks.preBuild {
    dependsOn(tasks.named("genUUID"))
}
