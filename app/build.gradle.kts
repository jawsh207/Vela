import java.util.Base64
import javax.inject.Inject

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.vela.launcher"
    // Material 3 Expressive (1.5.0-beta01) requires compileSdk 37 and AGP 9.1+.
    compileSdk = 37

    defaultConfig {
        applicationId = "app.vela.launcher"
        // Android 16 (API 36) and 17 only, the versions Loom supports.
        minSdk = 36
        targetSdk = 36
        versionCode = 20
        versionName = "0.3.10"
    }

    // Release signing. CI passes the keystore base64-encoded in KEYSTORE_BASE64 and decodes it
    // into the build directory, so no key file is ever committed. Locally KEYSTORE_FILE can point
    // at a .jks instead. With neither set, the release build stays unsigned.
    signingConfigs {
        create("release") {
            val encoded = System.getenv("KEYSTORE_BASE64")
            val external = System.getenv("KEYSTORE_FILE")
            if (!encoded.isNullOrBlank()) {
                val jks = layout.buildDirectory.file("signing/release.jks").get().asFile
                jks.parentFile?.mkdirs()
                jks.writeBytes(Base64.getMimeDecoder().decode(encoded))
                storeFile = jks
            } else if (!external.isNullOrBlank()) {
                storeFile = file(external)
            }
            storePassword = System.getenv("KEYSTORE_PASSWORD")
            keyAlias = System.getenv("KEY_ALIAS")
            keyPassword = System.getenv("KEY_PASSWORD")
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // Only sign when a keystore was supplied, so a bare `assembleRelease` still works.
            signingConfigs.getByName("release")
                .takeIf { it.storeFile != null }
                ?.let { signingConfig = it }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    // The unit tests cover plain layout and feed logic; Android classes they touch only for
    // constants return defaults instead of throwing.
    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    packaging {
        resources.excludes += setOf(
            "/META-INF/{AL2.0,LGPL2.1}",
            "/META-INF/LICENSE*",
            "DebugProbesKt.bin",
        )
    }
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        freeCompilerArgs.addAll(
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3ExpressiveApi",
            "-opt-in=androidx.compose.foundation.ExperimentalFoundationApi",
            "-opt-in=androidx.compose.foundation.layout.ExperimentalLayoutApi",
        )
    }
}

/**
 * Puts the credits and licence texts from the top of the repository inside the app, where Home
 * settings shows them, so they reach everyone who gets the APK and there is only one copy to edit.
 */
abstract class BundleLicences : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val texts: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val assets: DirectoryProperty

    @get:Inject
    abstract val files: FileSystemOperations

    @TaskAction
    fun bundle() {
        files.sync {
            from(texts)
            into(assets.dir("licences"))
        }
    }
}

val bundleLicences = tasks.register<BundleLicences>("bundleLicences") {
    texts.from(rootProject.files("NOTICE", "LICENSE", "licenses/MIT.txt", "licenses/OFL-1.1.txt"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(bundleLicences, BundleLicences::assets)
    }
}

dependencies {
    implementation("androidx.activity:activity-compose:1.10.1")
    // The launcher's state lives in a ViewModel and is collected with the screen's lifecycle.
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    // Material 3 Expressive: MaterialExpressiveTheme, MaterialShapes, LoadingIndicator.
    implementation("androidx.compose.material3:material3:1.5.0-beta01")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")

    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    // The article reader is the same stack Loom uses: Readability4J, a port of the algorithm
    // behind Firefox's Reader View (Apache-2.0), on jsoup (MIT). Same versions as Loom.
    implementation("net.dankito.readability4j:readability4j:1.0.8")
    implementation("org.jsoup:jsoup:1.23.2")

    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    // Android has its own XML and JSON readers, which are empty shells in unit tests.
    testImplementation("net.sf.kxml:kxml2:2.3.0")
    testImplementation("org.json:json:20240303")
}
