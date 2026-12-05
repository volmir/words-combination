import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.variant.BuildConfigField
import groovy.json.JsonSlurper
import groovy.json.JsonOutput
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.security.MessageDigest
import java.security.KeyStore
import java.security.cert.X509Certificate
import java.util.Properties
import javax.inject.Inject
import javax.naming.ldap.LdapName
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val dictionaryData = rootProject.layout.projectDirectory.dir("data")

// Только локальные секреты. Переменные окружения имеют приоритет для каждого поля.
val releaseProperties = Properties().apply {
    val localFile = rootProject.file("keystore.properties")
    if (localFile.isFile) localFile.inputStream().use { load(it) }
}
fun releaseSigningValue(property: String, environment: String): String? =
    providers.environmentVariable(environment).orNull ?: releaseProperties.getProperty(property)

val releaseStorePath = releaseSigningValue("storeFile", "SOSTAVSLOVA_RELEASE_STORE_FILE")
val releaseStorePassword = releaseSigningValue("storePassword", "SOSTAVSLOVA_RELEASE_STORE_PASSWORD")
val releaseKeyAlias = releaseSigningValue("keyAlias", "SOSTAVSLOVA_RELEASE_KEY_ALIAS")
val releaseKeyPassword = releaseSigningValue("keyPassword", "SOSTAVSLOVA_RELEASE_KEY_PASSWORD")
val releaseSigningValues = listOf(releaseStorePath, releaseStorePassword, releaseKeyAlias, releaseKeyPassword)
val releaseSigningConfigured = releaseSigningValues.all { !it.isNullOrBlank() }
val releaseKeystore = releaseStorePath?.takeIf { it.isNotBlank() }?.let { rootProject.file(it) }

val verifyReleaseSigning = tasks.register("verifyReleaseSigning") {
    group = "verification"
    description = "Проверяет отдельный release-ключ без сборки APK и вывода секретов."
    doLast {
        if (releaseSigningValues.all { it == null }) {
            logger.warn("Release-ключ не настроен: артефакт будет НЕПОДПИСАННЫМ, НЕ предназначен для публикации или установки.")
        } else {
            check(releaseSigningConfigured) {
                "Неполная release-подпись: задайте все четыре поля в keystore.properties или SOSTAVSLOVA_RELEASE_*; значения скрыты."
            }
            val store = requireNotNull(releaseKeystore)
            check(store.isFile) { "Release-keystore недоступен; путь и секреты скрыты." }
            check(!store.name.equals("debug.keystore", ignoreCase = true) &&
                !releaseKeyAlias.equals("androiddebugkey", ignoreCase = true)) {
                "Debug-keystore или debug-alias запрещён для release."
            }
            val password = releaseStorePassword.orEmpty().toCharArray()
            val keystore = try {
                KeyStore.getInstance(store, password)
            } catch (_: Exception) {
                throw GradleException("Не удалось открыть release-keystore; проверьте файл и пароль. Значения скрыты.")
            } finally {
                password.fill('\u0000')
            }
            check(keystore.isKeyEntry(releaseKeyAlias)) { "Release-alias не содержит ключ; значение скрыто." }
            val certificate = keystore.getCertificate(releaseKeyAlias) as? X509Certificate
            check(certificate != null) { "Нет X.509-сертификата release-ключа." }
            check(LdapName(certificate.subjectX500Principal.name).rdns.none {
                it.type.equals("CN", ignoreCase = true) && it.value.toString().equals("Android Debug", ignoreCase = true)
            }) { "Отладочный сертификат Android Debug запрещён для release, включая переименованный ключ." }
        }
    }
}

tasks.matching {
    it.name in setOf("preReleaseBuild", "validateSigningRelease", "assembleRelease", "bundleRelease")
}.configureEach {
    dependsOn(verifyReleaseSigning)
}

fun sha256(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(65536)
        while (true) {
            val size = input.read(buffer)
            if (size < 0) break
            digest.update(buffer, 0, size)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

val verifiedAssets = layout.buildDirectory.dir("generated/verified-campaign-assets")
val verifyOwnedHints = tasks.register<Exec>("verifyOwnedHints") {
    description = "Проверяет словарь и все кампании с их правами. Генерирует runtime-каталог и список SHA assets."
    group = "verification"
    workingDir(rootProject.projectDir)
    inputs.dir(dictionaryData)
    inputs.dir(rootProject.file("legal"))
    inputs.file(rootProject.file("LICENSE"))
    outputs.dir(verifiedAssets)
    // Проверка прав и допустимых файлов читает также документы и исходники проекта.
    outputs.upToDateWhen { false }
    commandLine("python3", "tools/campaign_build_assets.py",
        "--data", dictionaryData.asFile.absolutePath, "--output", verifiedAssets.get().asFile.absolutePath)
}

val verifiedCatalogFile = verifyOwnedHints.flatMap { verifiedAssets.map { it.file("campaign_catalog.json") } }
val verifiedHashesFile = verifyOwnedHints.flatMap { verifiedAssets.map { it.file("asset-sha256.json") } }
val verifiedCatalog = providers.fileContents(verifiedCatalogFile).asText.map {
    JsonSlurper().parseText(it) as Map<*, *>
}
val assetHashes = providers.fileContents(verifiedHashesFile).asText.map {
    val hashes = JsonSlurper().parseText(it) as Map<*, *>
    hashes.entries.associate { (name, sha) -> name as String to sha as String }
}
val verifiedCampaigns = verifiedCatalog.map { catalog ->
    (catalog["campaigns"] as List<*>).map { it as Map<*, *> }
}
val normalCampaign = verifiedCampaigns.map { campaigns -> campaigns.single { it["id"] == "normal15" } }

val verifyDefinitionsAudit = tasks.register<Exec>("verifyDefinitionsAudit") {
    description = "Требует решение владельца и отдельный полный ручной аудит подсказок; waiver недопустим."
    group = "verification"
    workingDir(rootProject.projectDir)
    commandLine("python3", "tools/build_game_data.py", "--check-release",
        "--out", dictionaryData.asFile.absolutePath)
}

tasks.matching { it.name in setOf("preReleaseBuild", "assembleRelease", "bundleRelease") }.configureEach {
    dependsOn(verifyDefinitionsAudit)
}

val verifyDictionaryLicenses = tasks.register("verifyDictionaryLicenses") {
    description = "Проверяет происхождение словаря, права кампаний, лицензии библиотек и графики."
    group = "verification"
    dependsOn(verifyOwnedHints, "verifyRuntimeNotices", "verifyGraphics")
}

// Local audit input only: absolute cache paths never enter the APK or legal/.
tasks.register("exportRuntimeLicenseInputs") {
    group = "verification"
    description = "Экспортирует фактически разрешённые runtime-артефакты для проверки NOTICE."
    doLast {
        val profiles = listOf("debug", "release").associateWith { profile ->
            configurations.getByName("${profile}RuntimeClasspath").resolvedConfiguration.resolvedArtifacts
                .filter { it.moduleVersion.id.group != rootProject.group.toString() }
                .map { artifact ->
                    mapOf("artifact" to artifact.moduleVersion.id.toString(), "file" to artifact.file.absolutePath)
                }.filter { (it["file"] as String).contains("/caches/modules-2/") }
                .sortedBy { it["artifact"] }
        }
        val output = layout.buildDirectory.file("reports/licenses/runtime-inputs.json").get().asFile
        output.parentFile.mkdirs()
        output.writeText(JsonOutput.prettyPrint(JsonOutput.toJson(profiles)) + "\n")
    }
}

tasks.register<Exec>("verifyGraphics") {
    group = "verification"
    description = "Проверяет происхождение и хэши девяти векторов и утверждённых растров без сети."
    workingDir(rootProject.projectDir)
    commandLine("python3", "tools/verify_graphics.py")
}

tasks.register<Exec>("verifyRuntimeNotices") {
    group = "verification"
    dependsOn("exportRuntimeLicenseInputs")
    workingDir(rootProject.projectDir)
    commandLine("python3", "tools/build_library_notices.py", "--check")
}

android {
    namespace = "com.example.sostavslova"
    compileSdk = 36

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    defaultConfig {
        applicationId = "io.github.volmir.wordscombination"
        minSdk = 24
        targetSdk = 36
        versionCode = 7
        versionName = "1.1.1"
        testInstrumentationRunner = "com.example.sostavslova.WordsTestRunner"
    }

    signingConfigs {
        if (releaseSigningConfigured) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        // debug использует штатные keystore и signingConfig Android Gradle Plugin.
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.findByName("release")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

// Публикуемые файлы даёт только отдельный gate двух чистых Git-клонов.
// Штатный app-release.apk остаётся в Gradle outputs для обычной сборки.
val githubReleaseVersion = checkNotNull(android.defaultConfig.versionName) {
    "Для GitHub Release необходимо установить versionName."
}
tasks.register("prepareGithubRelease") {
    group = "distribution"
    description = "Требует PASS отдельного reproducible-gate и показывает проверенные файлы GitHub Release."
    doLast {
        val verifiedDirectory = layout.buildDirectory.dir(
            "outputs/verified-github-release/$githubReleaseVersion"
        ).get().asFile
        val evidenceFile = File(verifiedDirectory, "reproducibility-evidence.json")
        check(evidenceFile.isFile) {
            "Нет PASS-свидетельства независимой сборки: запустите tools/prepare_verified_release.py."
        }
        val evidence = JsonSlurper().parse(evidenceFile) as Map<*, *>
        val tagCommit = providers.exec {
            commandLine("git", "rev-parse", "$githubReleaseVersion^{commit}")
        }.standardOutput.asText.get().trim()
        check(evidence["status"] == "LOCAL_SOURCE_TO_SIGNED_APK_VERIFIED" &&
            evidence["tag"] == githubReleaseVersion &&
            evidence["version_name"] == githubReleaseVersion &&
            evidence["commit"] == tagCommit &&
            (evidence["version_code"] as? Number)?.toInt() == android.defaultConfig.versionCode &&
            evidence["signer_certificate_sha256"] ==
                "a10cdd4ff4000673f14db9fe4a814f8bbd63b6e2007f5f38b1fe5cfb7310f353") {
            "Свидетельство воспроизводимой сборки не соответствует выпуску или сертификату."
        }
        val apkName = "WordsCombination-v$githubReleaseVersion.apk"
        val verifiedApk = File(verifiedDirectory, apkName)
        val sums = File(verifiedDirectory, "SHA256SUMS.txt")
        check(verifiedApk.isFile && sums.isFile) {
            "Отсутствует проверенный APK или SHA256SUMS.txt."
        }
        val digest = sha256(verifiedApk)
        check(evidence["signed_sha256"] == digest &&
            sums.readText() == "$digest  $apkName\n") {
            "APK либо контрольная сумма изменены после reproducible-gate."
        }
        logger.lifecycle("Verified GitHub Release APK: $verifiedApk")
        logger.lifecycle("Verified GitHub Release checksum: $sums")
    }
}

// В AGP 9 Kotlin встроен; общая версия KGP задана в корневом plugins-блоке.
kotlin {
    jvmToolchain(21)
    compilerOptions {
        freeCompilerArgs.addAll(
            "-opt-in=androidx.compose.foundation.layout.ExperimentalLayoutApi",
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api"
        )
    }
}

val dictionaryAssets = layout.projectDirectory.dir("src/main/assets")
fun assetFiles(directory: File): Map<String, File> {
    if (!directory.exists()) return emptyMap()
    val root = directory.toPath()
    return Files.walk(root).use { paths ->
        paths.filter { !Files.isDirectory(it, NOFOLLOW_LINKS) }.toList()
            .associate { root.relativize(it).toFile().invariantSeparatorsPath to it.toFile() }
    }
}

val syncDictionaryAssets = tasks.register<Sync>("syncDictionaryAssets") {
    description = "Копирует только проверенные файлы словаря, кампаний, каталога и лицензий."
    group = "build"
    dependsOn(verifyDictionaryLicenses)
    inputs.file(verifiedHashesFile)
    // Gradle может считать Sync актуальным после добавления постороннего файла в выходной каталог.
    outputs.upToDateWhen { false }
    duplicatesStrategy = DuplicatesStrategy.FAIL
    from(dictionaryData) {
        include { it.path in assetHashes.get() }
    }
    from(rootProject.layout.projectDirectory.dir("legal")) {
        include { it.path in assetHashes.get() }
    }
    from(rootProject.layout.projectDirectory) {
        include("LICENSE")
    }
    from(verifiedCatalogFile)
    into(dictionaryAssets)
    doFirst {
        // Sync удаляет лишние файлы. Сначала обнаруживаем их в исходном каталоге assets.
        val unexpected = assetFiles(dictionaryAssets.asFile).keys - assetHashes.get().keys
        check(unexpected.isEmpty()) { "Лишние assets: $unexpected." }
    }
    doLast {
        val expected = assetHashes.get()
        val actual = assetFiles(dictionaryAssets.asFile)
        check(actual.keys == expected.keys) {
            "Лишние assets: ${actual.keys - expected.keys}. Отсутствуют: ${expected.keys - actual.keys}."
        }
        for ((name, hash) in expected) {
            val file = actual.getValue(name)
            check(Files.isRegularFile(file.toPath(), NOFOLLOW_LINKS) && sha256(file) == hash) {
                "Скопированный asset $name не совпадает с проверенным SHA-256."
            }
        }
    }
}

abstract class CopyDictionaryTestAssets : DefaultTask() {
    @get:InputFile abstract val goldenFile: RegularFileProperty
    @get:InputFiles abstract val campaignWitnesses: ConfigurableFileCollection
    @get:OutputDirectory abstract val outputDirectory: DirectoryProperty
    @get:Inject abstract val fileSystemOperations: FileSystemOperations

    @TaskAction fun copy() {
        fileSystemOperations.sync {
            from(goldenFile, campaignWitnesses)
            rename("bal-05-witnesses.json", "witness_normal15.json")
            into(outputDirectory)
        }
    }
}

val syncAndroidTestDictionary = tasks.register<CopyDictionaryTestAssets>("syncAndroidTestDictionary") {
    dependsOn(verifyOwnedHints)
    goldenFile.set(dictionaryData.file("golden_search.json"))
    campaignWitnesses.from(verifiedCampaigns.map { campaigns ->
        campaigns.map { row ->
            if (row["profile"] == "short15-all-stars-v1") {
                rootProject.file("docs/dictionary_campaign_review/bal-05-witnesses.json")
            } else {
                dictionaryData.file("witness_${row["id"]}.json").asFile
            }
        }
    })
    outputDirectory.set(layout.buildDirectory.dir("generated/dictionary-test-assets"))
}

val verifyPrivacyPublication = tasks.register<Exec>("verifyPrivacyPublication") {
    description = "Проверяет отсутствие персональных данных и сохранность уведомлений третьих лиц."
    group = "verification"
    dependsOn(syncDictionaryAssets)
    workingDir(rootProject.projectDir)
    commandLine(
        "python3", "tools/check_privacy_publication.py",
        "--root", rootProject.projectDir.absolutePath,
        "--require-generated",
    )
}

tasks.named("preBuild") {
    dependsOn(syncDictionaryAssets, verifyPrivacyPublication)
}

// androidx.core добавляет signature-permission для своих динамических receiver-ов.
// Приложение не регистрирует такие receiver-ы. Удаляем только этот маркер
// из объединённого манифеста, не запрашивая разрешений в исходном манифесте.
abstract class RemoveAndroidxReceiverPermission : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val inputManifest: RegularFileProperty

    @get:OutputFile
    abstract val outputManifest: RegularFileProperty

    @TaskAction
    fun removePermission() {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }
        val document = factory.newDocumentBuilder().parse(inputManifest.get().asFile)
        val androidNamespace = "http://schemas.android.com/apk/res/android"
        for (tag in listOf("uses-permission", "permission")) {
            val nodes = document.getElementsByTagName(tag)
            for (i in nodes.length - 1 downTo 0) {
                val node = nodes.item(i)
                val attrValue = node.attributes?.getNamedItemNS(androidNamespace, "name")?.nodeValue
                if (attrValue != null && attrValue.endsWith(".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")) {
                    node.parentNode.removeChild(node)
                }
            }
        }
        check(listOf("uses-permission", "uses-permission-sdk-23").all {
            document.getElementsByTagName(it).length == 0
        }) { "Офлайн-приложение не должно запрашивать разрешений: проверьте зависимости." }
        val output = outputManifest.get().asFile
        output.parentFile.mkdirs()
        TransformerFactory.newInstance().newTransformer().transform(DOMSource(document), StreamResult(output))
    }
}

androidComponents {
    onVariants { variant ->
        // Совместимость с текущими потребителями Обычной до перехода на каталог в MC-P04.
        fun field(value: String) = BuildConfigField("String", "\"$value\"", null)
        val fields = checkNotNull(variant.buildConfigFields)
        fields.put("CAMPAIGN_CATALOG_SHA256", assetHashes.map { field(it.getValue("campaign_catalog.json")) })
        fields.put("WORDS_SHA256", assetHashes.map { field(it.getValue("words.txt")) })
        fields.put("CAMPAIGN_PROFILE", normalCampaign.map { field(it["profile"] as String) })
        fields.put("CAMPAIGN_SHA256", normalCampaign.map { field((it["campaign"] as Map<*, *>)["sha256"] as String) })
        fields.put("RIDDLES_SHA256", normalCampaign.map { field((it["riddles"] as Map<*, *>)["sha256"] as String) })
        variant.androidTest?.sources?.assets?.addGeneratedSourceDirectory(
            syncAndroidTestDictionary, CopyDictionaryTestAssets::outputDirectory,
        )
        val removePermission = tasks.register<RemoveAndroidxReceiverPermission>(
            "${variant.name}RemoveAndroidxReceiverPermission",
        )
        variant.artifacts.use(removePermission)
            .wiredWithFiles(
                RemoveAndroidxReceiverPermission::inputManifest,
                RemoveAndroidxReceiverPermission::outputManifest,
            )
            .toTransform(SingleArtifact.MERGED_MANIFEST)
    }
}

dependencies {
    implementation(project(":core"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
    // Compose UI 1.12.1 транзитивно тянет Espresso 3.5.0, несовместимый с API 37.
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(libs.kotlinx.coroutines.test)
}
