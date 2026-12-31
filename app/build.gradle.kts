plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Identifiants AdMob : à définir dans gradle.properties (ou secrets CI). Par défaut : IDs de TEST Google.
fun prop(name: String, default: String): String =
    (findProperty(name) as String?)?.takeIf { it.isNotBlank() } ?: default

android {
    namespace = "app.boostz"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.boostz"
        minSdk = 23 // Android 6 : minimum exigé par AdMob
        targetSdk = 36
        versionCode = 8
        versionName = "2.5.0"
    }

    // Deux éditions du même projet. « libre » (par défaut) ne contient ni achat, ni publicité, ni
    // accès à Internet. « commerciale » ajoute app/src/commerciale. Voir la documentation, partie 7.
    flavorDimensions += "edition"
    productFlavors {
        create("libre") {
            dimension = "edition"
            isDefault = true
        }
        create("commerciale") {
            dimension = "edition"
            manifestPlaceholders["admobAppId"] =
                prop("ADMOB_APP_ID", "ca-app-pub-3940256099942544~3347511713")
            buildConfigField("String", "ADMOB_BANNER",
                "\"${prop("ADMOB_BANNER_ID", "ca-app-pub-3940256099942544/9214589741")}\"")
            buildConfigField("String", "ADMOB_INTERSTITIAL",
                "\"${prop("ADMOB_INTERSTITIAL_ID", "ca-app-pub-3940256099942544/1033173712")}\"")
            buildConfigField("String", "ADMOB_REWARDED",
                "\"${prop("ADMOB_REWARDED_ID", "ca-app-pub-3940256099942544/5224354917")}\"")
            // Clé de licence RSA de la Play Console (facultative) : vérifie la signature des achats.
            buildConfigField("String", "PLAY_LICENSE_KEY", "\"${prop("PLAY_LICENSE_KEY", "")}\"")
        }
    }

    // Clé de signature fournie par le workflow GitHub Actions (variables d'environnement).
    val releaseKeystore = System.getenv("BOOSTZ_KEYSTORE")
    signingConfigs {
        create("release") {
            if (releaseKeystore != null) {
                storeFile = file(releaseKeystore)
                storePassword = System.getenv("BOOSTZ_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("BOOSTZ_KEY_ALIAS")
                keyPassword = System.getenv("BOOSTZ_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            // R8 : retire le code et les icônes inutilisés => APK beaucoup plus léger.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (releaseKeystore != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = true
        // Refuse tout appel absent des anciennes versions d'Android (tâche lintRelease).
        checkOnly += "NewApi"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    // Installe le profil de démarrage (baseline-prof.txt + celui de Compose), même hors Play Store.
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")

    // Achats et publicités : édition commerciale seulement.
    "commercialeImplementation"("com.android.billingclient:billing:8.0.0")
    "commercialeImplementation"("com.google.android.gms:play-services-ads:24.4.0")
    "commercialeImplementation"("com.google.android.ump:user-messaging-platform:3.2.0")

    testImplementation("junit:junit:4.13.2")
    // org.json réel pour les tests JVM (Android n'en fournit qu'une version vide).
    testImplementation("org.json:json:20240303")
}
