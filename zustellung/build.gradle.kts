import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

// Rosenweg Zustellung (Entscheid 09.12.2026): kann FCM nicht zustellen (keine Google-Play-Dienste,
// kein Token, Netz ohne geprueftes Internet aber Rosenweg-Broker erreichbar, Krise), schaltet die
// App von selbst auf eine eigene MQTT-Verbindung um und wieder zurueck. Eigenes Modul: nur Apps, die
// es einbinden, bekommen den Vordergrund-Dienst. Regeln: README.md (gleich wie rosenweg-basis
// Zustellung in Flutter).
plugins {
    alias(libs.plugins.library)
    `maven-publish`
}

group = "ch.rosenweg4303"
version = findProperty("ZUSTELLUNG_VERSION")?.toString() ?: "0.1.0"

android {
    namespace = "ch.rosenweg4303.zustellung"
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
    }
}

tasks.withType<KotlinCompile> {
    compilerOptions.jvmTarget.set(JvmTarget.fromTarget(project.libs.versions.app.build.kotlinJVMTarget.get()))
}

publishing.publications {
    create<MavenPublication>("release") {
        artifactId = "zustellung"
        afterEvaluate { from(components["release"]) }
    }
}

dependencies {
    implementation(libs.okhttp)
    implementation(libs.androidx.core.ktx)
    // Nur zum Nachsehen, ob es die Play-Dienste gibt. compileOnly: die App bringt sie mit (z.B. ueber
    // firebase-messaging); fehlen sie, gilt "keine Play-Dienste" (NoClassDefFoundError abgefangen).
    compileOnly("com.google.android.gms:play-services-base:18.9.0")
    testImplementation("junit:junit:4.13.2")
}
