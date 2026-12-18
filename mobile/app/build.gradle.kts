import java.net.URI
import java.util.Properties

plugins { id("com.android.application") }
// D87: Firebase config of the user's own project; without it the app builds and alerts stay in-app only.
val hasFirebaseConfig = file("google-services.json").exists()
if (hasFirebaseConfig) apply(plugin = "com.google.gms.google-services")
android {
    buildFeatures { buildConfig = true }
    namespace = "com.hydromate.mobile"
    compileSdk { version = release(37) }
    defaultConfig {
        applicationId = "com.hydromate.mobile"
        minSdk = 26
        targetSdk = 35
        versionCode = 11
        versionName = "1.0.1"
        // Read only the public URL from the versioned template, never a private .env.
        val defaultProductionUrl = providers.fileContents(rootProject.layout.projectDirectory.file("../.env.example"))
            .asText.map { text -> text.lineSequence().first { it.startsWith("HYDROMATE_APP_URL=") }.substringAfter('=') }
        val productionUrl = providers.environmentVariable("HYDROMATE_APP_URL").orElse(defaultProductionUrl).get().trim().trimEnd('/')
        if (productionUrl.isNotEmpty()) {
            val uri = URI(productionUrl)
            require(uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.rawUserInfo == null
                && uri.rawQuery == null && uri.rawFragment == null && uri.path.isNullOrEmpty()
                && (uri.port == -1 || uri.port in 1..65535)) { "HYDROMATE_APP_URL must be an HTTPS base URL without /api or credentials" }
        }
        buildConfigField("boolean", "FIREBASE_CONFIGURED", hasFirebaseConfig.toString())
        buildConfigField("String", "PRODUCTION_API_URL", "\"${productionUrl.replace("\\", "\\\\").replace("\"", "\\\"")}\"")
    }
    // D87: release signed with a key that lives outside the repository (never committed):
    // HYDROMATE_KEYSTORE_PROPERTIES or ~/.hydromate/keystore.properties (storeFile, storePassword, keyAlias, keyPassword).
    val signingFile = providers.environmentVariable("HYDROMATE_KEYSTORE_PROPERTIES").orNull?.let { File(it) }
        ?: File(System.getProperty("user.home"), ".hydromate/keystore.properties")
    if (signingFile.isFile) {
        val signing = Properties().apply { signingFile.inputStream().use { load(it) } }
        signingConfigs {
            create("release") {
                storeFile = File(signing.getProperty("storeFile"))
                storePassword = signing.getProperty("storePassword")
                keyAlias = signing.getProperty("keyAlias")
                keyPassword = signing.getProperty("keyPassword")
            }
        }
        buildTypes { getByName("release") { signingConfig = signingConfigs.getByName("release") } }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    // Test JVM only; never packaged in APK or used to relax Android TLS.
    providers.environmentVariable("HYDROMATE_TEST_TLS_TRUSTSTORE").orNull?.let {
        systemProperty("javax.net.ssl.trustStore", it)
        systemProperty("javax.net.ssl.trustStorePassword", "validation-only")
    }
}
dependencies {
    implementation("com.google.firebase:firebase-messaging:26.0.3")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
