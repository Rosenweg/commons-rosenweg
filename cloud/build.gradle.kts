import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

// Rosenweg Cloud: Anmeldung (Nextcloud Login Flow v2) und WebDAV fuer die
// Rosenweg-Apps. Eigenes Modul, damit Commons ohne Netz bleibt — nur Apps,
// die selbst hochladen, binden es ein und bekommen damit INTERNET.
plugins {
    alias(libs.plugins.library)
    `maven-publish`
}

group = "ch.rosenweg4303"
version = findProperty("CLOUD_VERSION")?.toString() ?: "0.15.3"

android {
    namespace = "ch.rosenweg4303.cloud"
    compileSdk {
        version = release(libs.versions.app.build.compileSDKVersion.get().toInt()) {
            minorApiLevel = libs.versions.app.build.compileSDKMinor.get().toInt()
        }
    }
    defaultConfig {
        minSdk = libs.versions.app.build.minimumSDK.get().toInt()
        consumerProguardFiles("consumer-rules.pro")
    }
    buildTypes {
        release { isMinifyEnabled = false }
    }
    publishing {
        singleVariant("release") {}
    }
    compileOptions {
        val v = JavaVersion.valueOf(libs.versions.app.build.javaVersion.get())
        sourceCompatibility = v
        targetCompatibility = v
    }
    sourceSets {
        getByName("main").java.directories.add("src/main/kotlin")
        getByName("test").java.directories.add("src/test/kotlin")
    }
}

tasks.withType<KotlinCompile> {
    compilerOptions.jvmTarget.set(JvmTarget.fromTarget(project.libs.versions.app.build.kotlinJVMTarget.get()))
}

publishing.publications {
    create<MavenPublication>("release") {
        artifactId = "cloud"
        afterEvaluate { from(components["release"]) }
    }
}

dependencies {
    // Rosenweg Updater: jede Cloud-App kann ohne Geraet alle Rosenweg-Apps aktualisieren.
    // Optional seit 0.15.2: cloud ruft ihn nur per Name auf (Updater.kt), Play-Builds schliessen
    // das Modul aus (rosenweg_basis, Gradle-Eigenschaft rosenweg.play).
    api(project(":updater"))
    // Aussehen, Texte und Kartenleser des Anmeldeschirms (auch Rosenweg Geraet)
    api(project(":anmeldeschirm"))
    api(libs.okhttp)
    implementation(libs.androidx.work)
    // QR-Code scannen im Anmeldeschirm: derselbe Scanner wie der Sperrbildschirm von Rosenweg
    // Geraet (BarcodeView); ohne seine alten Abhaengigkeiten, zxing-core neuer
    implementation(libs.zxing.embedded) { isTransitive = false }
    implementation(libs.zxing.core)
    // vCard/iCalendar (dav/Formate.kt) ohne Android pruefen
    testImplementation("junit:junit:4.13.2")
}
