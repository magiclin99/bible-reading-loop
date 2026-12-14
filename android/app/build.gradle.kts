import groovy.json.JsonSlurper
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

/*
 * Release 簽章（同 ata 的做法）。App 以 APK 側載發佈，這把金鑰就是 App 的身分：每一版都要用它簽，
 * 手機才肯覆蓋更新；Google 登入登記的 SHA-1 也是它。金鑰與密碼放在 repo 外、永不 commit，依序找：
 *   1. env BLR_SIGNING_STORE_FILE / _STORE_PASSWORD / _KEY_ALIAS / _KEY_PASSWORD（CI，從 repository secrets）
 *   2. properties 檔（storeFile, storePassword, keyAlias, keyPassword）：Gradle 屬性 blr.signing、
 *      env BLR_SIGNING_PROPERTIES、~/blr-secrets/android/signing.properties
 * 都沒有就產出未簽章的 release（別台機器照樣能建置），絕不退回 debug 金鑰。
 * 金鑰由擁有者另外保管。
 */
val signingProps: Properties? = run {
    val env = System.getenv()
    if (!env["BLR_SIGNING_STORE_FILE"].isNullOrEmpty()) {
        return@run Properties().apply {
            setProperty("storeFile", env["BLR_SIGNING_STORE_FILE"])
            setProperty("storePassword", env["BLR_SIGNING_STORE_PASSWORD"])
            setProperty("keyAlias", env["BLR_SIGNING_KEY_ALIAS"])
            setProperty("keyPassword", env["BLR_SIGNING_KEY_PASSWORD"])
        }
    }
    val f = listOfNotNull(
        findProperty("blr.signing")?.toString(),
        env["BLR_SIGNING_PROPERTIES"],
        "${System.getProperty("user.home")}/blr-secrets/android/signing.properties",
    ).map { file(it) }.firstOrNull { it.isFile } ?: return@run null
    Properties().apply {
        f.inputStream().use { load(it) }
        // storeFile 寫相對路徑時，相對於 properties 檔所在的資料夾
        val store = File(getProperty("storeFile"))
        if (!store.isAbsolute) setProperty("storeFile", File(f.parentFile, store.path).path)
    }
}

// 網站的編譯產物（docs/data）就是 App 的資料，直接當 assets 打包，不另存一份。
val siteData = rootProject.file("../docs/data")

android {
    namespace = "io.github.magiclin99.bibleloop"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.magiclin99.bibleloop"
        minSdk = 26
        targetSdk = 36
        // CI 用 -Pblr.versionCode / -Pblr.versionName 帶入，每次發佈都比上一版大
        versionCode = (findProperty("blr.versionCode") ?: "1").toString().toInt()
        versionName = (findProperty("blr.versionName") ?: "1.0.0").toString()
    }

    signingConfigs {
        if (signingProps != null) {
            create("release") {
                storeFile = file(signingProps.getProperty("storeFile"))
                storePassword = signingProps.getProperty("storePassword")
                keyAlias = signingProps.getProperty("keyAlias")
                keyPassword = signingProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    sourceSets["main"].assets.srcDir(siteData)
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.systemProperty("robolectric.graphicsMode", "NATIVE")
                it.systemProperty("roborazzi.test.record", "true")
                it.maxHeapSize = "4g"
            }
        }
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

// 搜尋與書卷目錄用的精簡經文表：每節一行「簡稱\t章\t節\t天\t軌\t經文」，
// 依正典順序排好。從 docs/data 產生，不進版控。
abstract class BibleIndexTask : DefaultTask() {
    @get:InputDirectory abstract val dataDir: DirectoryProperty
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction
    fun run() {
        val order = listOf("創", "出", "利", "民", "申", "書", "士", "得", "撒上", "撒下", "王上", "王下",
            "代上", "代下", "拉", "尼", "斯", "伯", "詩", "箴", "傳", "歌", "賽", "耶", "哀",
            "結", "但", "何", "珥", "摩", "俄", "拿", "彌", "鴻", "哈", "番", "該", "亞", "瑪",
            "太", "可", "路", "約", "徒", "羅", "林前", "林後", "加", "弗", "腓", "西", "帖前",
            "帖後", "提前", "提後", "多", "門", "來", "雅", "彼前", "彼後", "約壹", "約貳",
            "約參", "猶", "啟")
        val rows = mutableListOf<List<Any>>()
        val slurper = JsonSlurper()
        dataDir.get().asFile.listFiles { f -> f.name.matches(Regex("day-\\d{3}\\.json")) }!!.sorted().forEach { f ->
            @Suppress("UNCHECKED_CAST")
            val d = slurper.parse(f, "UTF-8") as Map<String, Any?>
            for (tk in listOf("nt", "ot")) {
                @Suppress("UNCHECKED_CAST")
                val seg = d[tk] as? Map<String, Any?> ?: continue
                @Suppress("UNCHECKED_CAST")
                for (v in seg["verses"] as List<Map<String, Any?>>) {
                    val text = (v["text"] as String).replace(Regex("[⁰¹²³⁴⁵⁶⁷⁸⁹]"), "")
                        .replace('\t', ' ').replace('\n', ' ')
                    rows += listOf(v["abbr"] as String, v["ch"] as Int, v["v"] as Int, d["day"] as Int, tk, text)
                }
            }
        }
        rows.sortWith(compareBy<List<Any>>({ order.indexOf(it[0] as String) }, { it[1] as Int }, { it[2] as Int }))
        val out = outputDir.get().asFile.resolve("bible.tsv")
        out.parentFile.mkdirs()
        out.writeText(rows.joinToString("\n") { it.joinToString("\t") }, Charsets.UTF_8)
    }
}

val bibleIndex = tasks.register<BibleIndexTask>("bibleIndex") {
    dataDir.set(siteData)
    outputDir.set(layout.buildDirectory.dir("generated/bibleIndex"))
}
androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(bibleIndex, BibleIndexTask::outputDir)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons)
    implementation(libs.compose.tooling.preview)
    debugImplementation(libs.compose.tooling)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.credentials)
    implementation(libs.credentials.play)
    implementation(libs.googleid)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.androidx.test.junit)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
