import groovy.json.JsonSlurper

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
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
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // 沒有正式簽章前先用 debug 金鑰，方便直接裝；上架前換成自己的 keystore
            signingConfig = signingConfigs.getByName("debug")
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
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.androidx.test.junit)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
