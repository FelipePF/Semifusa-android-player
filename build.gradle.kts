import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.net.HttpURLConnection
import java.net.URL
import java.util.Properties
import javax.imageio.ImageIO

val appProps = Properties().apply {
    val propsFile = rootProject.file("app.properties")
    require(propsFile.exists()) { "Arquivo app.properties não encontrado na raiz do projeto." }
    propsFile.inputStream().use(::load)
}

fun appProp(key: String): String =
    appProps.getProperty(key)?.trim()?.takeIf { it.isNotEmpty() }
        ?: error("Propriedade obrigatória '$key' ausente em app.properties.")

val appVersionName = appProp("APP_VERSION_NAME")
val appVersionCode = appProp("APP_VERSION_CODE").toIntOrNull()
    ?: error("APP_VERSION_CODE em app.properties precisa ser um número inteiro.")
val githubOwner = appProp("GITHUB_OWNER")
val githubRepo = appProp("GITHUB_REPO")
val castReceiverAppId = appProps.getProperty("CAST_RECEIVER_APP_ID")?.trim().orEmpty()

val releaseKeystorePropsFile = rootProject.file("keystore/keystore.properties")
val releaseKeystoreProps = Properties().apply {
    if (releaseKeystorePropsFile.exists()) {
        releaseKeystorePropsFile.inputStream().use(::load)
    }
}
val hasReleaseKeystore = releaseKeystorePropsFile.exists() &&
    !releaseKeystoreProps.getProperty("storeFile").isNullOrBlank()

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "io.github.felipepf.semifusa"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.felipepf.semifusa"
        minSdk = 26
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName

        buildConfigField("String", "GITHUB_OWNER", "\"$githubOwner\"")
        buildConfigField("String", "GITHUB_REPO", "\"$githubRepo\"")
        buildConfigField("String", "CAST_RECEIVER_APP_ID", "\"$castReceiverAppId\"")
    }

    signingConfigs {
        if (hasReleaseKeystore) {
            create("release") {
                storeFile = rootProject.file("keystore/${releaseKeystoreProps.getProperty("storeFile").trim()}")
                storePassword = releaseKeystoreProps.getProperty("storePassword").trim()
                keyAlias = releaseKeystoreProps.getProperty("keyAlias").trim()
                keyPassword = releaseKeystoreProps.getProperty("keyPassword").trim()
                enableV1Signing = false
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = if (hasReleaseKeystore) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
        debug {
            applicationIdSuffix = ""
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // Keep only the locales the app actually ships. AndroidX/Material bundle translations for ~70
    // extra languages that only bloat resources.arsc; those fall back to English strings instead.
    androidResources {
        localeFilters += listOf("en", "pt-rBR", "es", "de", "fr", "it", "hr", "ru")
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/DEPENDENCIES"
            excludes += "/META-INF/LICENSE*"
            excludes += "/META-INF/NOTICE*"
            excludes += "/META-INF/*.version"
            excludes += "/DebugProbesKt.bin"
            excludes += "/kotlin-tooling-metadata.json"
            excludes += "tinylog.properties"
            excludes += "**/*.kotlin_builtins"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        optIn.add("kotlin.time.ExperimentalTime")
        freeCompilerArgs.addAll(
            "-Xno-param-assertions",
            "-Xno-call-assertions",
            "-Xno-receiver-assertions",
        )
    }
}

composeCompiler {
    stabilityConfigurationFiles.add(
        layout.projectDirectory.file("compose_compiler_config.conf")
    )
}

dependencies {
    val composeVersion = "1.7.8"
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("androidx.media:media:1.7.0")
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    implementation("androidx.window:window:1.3.0")

    implementation("androidx.compose.ui:ui:$composeVersion")
    implementation("androidx.compose.foundation:foundation:$composeVersion")
    implementation("androidx.compose.animation:animation:$composeVersion")
    implementation("androidx.compose.material:material-icons-extended:$composeVersion")
    implementation("androidx.compose.material3:material3:1.3.1")

    val coroutine = "1.10.1"
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:$coroutine")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:$coroutine")
    implementation("org.jetbrains.kotlinx:kotlinx-datetime:0.7.1")

    // Logging
    implementation("io.github.oshai:kotlin-logging:7.0.3")
    implementation("org.slf4j:slf4j-android:1.7.36")

    // Music metadata & playlist readers
    implementation("net.jthink:jaudiotagger:3.0.1")
    implementation("com.github.bjoernpetersen:m3u-parser:1.4.0")

    // Google Cast (Chromecast, Google Home, Nest, Google TV)
    implementation("androidx.mediarouter:mediarouter:1.7.0")
    implementation("com.google.android.gms:play-services-cast-framework:21.5.0")
}

val fetchDevAvatars by tasks.registering {
    group = "semifusa"
    description = "Baixa as fotos de perfil públicas mais recentes dos devs no GitHub somente quando houver alteração (via ETag)."
    outputs.upToDateWhen { false }

    val outDir = layout.projectDirectory.dir("src/main/res/drawable-nodpi").asFile
    val etagFile = layout.buildDirectory.file("tmp/dev_avatars_etags.properties").get().asFile
    val avatars = mapOf(
        "avatar_felipepf.png" to "https://github.com/FelipePF.png?size=160",
        "avatar_mmarco94.png" to "https://github.com/MMarco94.png?size=160",
    )

    doLast {
        outDir.mkdirs()
        if (gradle.startParameter.isOffline) {
            logger.lifecycle("[fetchDevAvatars] Modo offline ativo; mantendo avatares locais existentes.")
            return@doLast
        }

        val etags = Properties().apply {
            if (etagFile.exists()) {
                etagFile.inputStream().use(::load)
            }
        }
        var etagsChanged = false

        avatars.forEach { (fileName, startUrl) ->
            val target = outDir.resolve(fileName)
            val tmp = outDir.resolve("$fileName.tmp")
            val savedEtag = if (target.exists()) etags.getProperty(fileName)?.trim() else null
            try {
                var currentUrl = startUrl
                var redirects = 0
                var downloaded = false
                var notModified = false
                var responseEtag: String? = null

                while (redirects < 5) {
                    val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        instanceFollowRedirects = false
                        connectTimeout = 6000
                        readTimeout = 10000
                        setRequestProperty("User-Agent", "Semifusa-Build/$appVersionName")
                        if (!savedEtag.isNullOrBlank()) {
                            setRequestProperty("If-None-Match", savedEtag)
                        }
                    }
                    try {
                        val code = conn.responseCode
                        if (code in listOf(301, 302, 303, 307, 308)) {
                            val loc = conn.getHeaderField("Location") ?: break
                            currentUrl = URL(URL(currentUrl), loc).toString()
                            redirects++
                            continue
                        }
                        if (code == HttpURLConnection.HTTP_NOT_MODIFIED) {
                            notModified = true
                            break
                        }
                        if (code in 200..299) {
                            responseEtag = conn.getHeaderField("ETag")?.trim()
                            conn.inputStream.use { input ->
                                tmp.outputStream().use { output -> input.copyTo(output) }
                            }
                            downloaded = tmp.length() > 200L
                        }
                        break
                    } finally {
                        conn.disconnect()
                    }
                }

                when {
                    notModified -> {
                        tmp.delete()
                        logger.lifecycle("[fetchDevAvatars] $fileName sem alterações (304 Not Modified).")
                    }
                    downloaded -> {
                        val decoded = ImageIO.read(tmp)
                        tmp.delete()
                        if (decoded != null) {
                            val pngTmp = outDir.resolve("$fileName.png.tmp")
                            ImageIO.write(decoded, "png", pngTmp)
                            val newBytes = pngTmp.readBytes()
                            val isSameContent = target.exists() && target.readBytes().contentEquals(newBytes)
                            if (isSameContent) {
                                pngTmp.delete()
                                logger.lifecycle("[fetchDevAvatars] $fileName idêntico ao local; arquivo preservado.")
                            } else {
                                if (target.exists()) target.delete()
                                if (!pngTmp.renameTo(target)) {
                                    pngTmp.copyTo(target, overwrite = true)
                                    pngTmp.delete()
                                }
                                logger.lifecycle("[fetchDevAvatars] Atualizado $fileName (${target.length()} bytes)")
                            }
                            if (!responseEtag.isNullOrBlank() && responseEtag != savedEtag) {
                                etags.setProperty(fileName, responseEtag)
                                etagsChanged = true
                            }
                        } else {
                            logger.warn("[fetchDevAvatars] Imagem inválida para $fileName; mantendo arquivo local se existir.")
                        }
                    }
                    else -> {
                        tmp.delete()
                        logger.warn("[fetchDevAvatars] Não foi possível baixar $fileName; mantendo arquivo local se existir.")
                    }
                }
            } catch (e: Exception) {
                tmp.delete()
                logger.warn("[fetchDevAvatars] Falha ao baixar $fileName (${e.message}); mantendo arquivo local.")
            }
        }

        if (etagsChanged) {
            etagFile.parentFile?.mkdirs()
            etagFile.outputStream().use { etags.store(it, "GitHub avatar ETags") }
        }
    }
}

tasks.matching { it.name == "preBuild" }.configureEach {
    dependsOn(fetchDevAvatars)
}
