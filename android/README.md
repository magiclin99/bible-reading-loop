# 一年讀經 · Android 版

網頁版（`../docs/`）的原生 Android App，Kotlin + Jetpack Compose（Material 3）。
資料就是網站的編譯產物 `../docs/data`，建置時直接打包成 assets，不另存一份。

## 兩大塊（底部導覽切換）

- **每日讀經**：一年一遍的雙軌計畫，同網頁版。左右滑換天；頂列切新約/舊約、朗讀、
  更多（日程表、標記讀完、只看綱目、字體大小）。內容最後有「標記讀完」「下一天」。
  拿掉了網頁版「設為第一天」：天數就是計畫的天數。
- **聖經**：按書卷一章一章讀。左右滑換章（跨卷接得上），點標題換書卷/章；右上搜尋
  （多個詞用空白隔開＝都要出現；輸入「約3:16」「詩23」直接前往）。

兩邊共用同一套經文顯示：綱目（點一條收合它底下的經文）、點經節展開註解、註解裡
的經節引用在底部面板直接查看（可一層層點下去，「在聖經中開啟」才真的跳過去）、
長按經節「從這節朗讀／複製／分享」。

## 畫面設計

- 經文畫滿全螢幕（edge-to-edge）。往下讀時頂列與底部導覽一起讓開，往回捲一點就回來；
  網頁版底部的前一天/下一天/讀完三顆按鈕改成左右滑與內容末端的按鈕。
- 朗讀時才出現的浮動播放列：播放/暫停、進度、語速、整段讀完自動接下一段、關閉。
  點標題回到正在唸的那一頁。
- 閱讀設定（右上「更多」）：主題（跟隨系統／米白／護眼／夜間／純黑）、字體大小
  14–30（預設 18）、行距（1.6／1.8／2.0，預設 1.8）、黑體／明體。
  配色都不用純白底純黑字，經文對比 10–13:1、小字 ≥ 4.5:1；理由與實算數字寫在
  `ui/theme/Theme.kt` 檔頭。平板、橫向時一行最多約 36 字，左右留白置中。

## 朗讀

Media3 ExoPlayer，播放器放在 Application 裡，`PlaybackService` 包 MediaSession：
背景、鎖定畫面、通知列、耳機都能控制。每段（一章一個 mp3）用 ClippingConfiguration
只播 [起, 迄)，銜接不靠畫面輪詢，所以背景也照常。上一首/下一首 = 前後一天（或一章）。
音檔照舊直接串流 `plan.bible365.today`。

## 建置

需要 JDK 17+ 與 Android SDK（compileSdk 36）。用 Android Studio 開這個資料夾，或：

```bash
./gradlew assembleDebug          # app/build/outputs/apk/debug/
./gradlew assembleRelease        # 有簽章設定才會簽（見下）；沒有就產出未簽的 APK
./gradlew testDebugUnitTest      # 資料規則測試 + Robolectric 截圖（app/build/screenshots/）
```

`docs/data/bible.tsv`（搜尋與書卷目錄用的精簡經文表）由根目錄的 `apply_bible.py` 產生、進版控，
網頁版也用同一份。

### 簽章

正式金鑰**不進版控**（公開 repo）。build 依序找：環境變數 `BLR_SIGNING_STORE_FILE`
/`_STORE_PASSWORD`/`_KEY_ALIAS`/`_KEY_PASSWORD` → `-Pblr.signing=<properties>` →
環境變數 `BLR_SIGNING_PROPERTIES` → `~/blr-secrets/android/signing.properties`。
properties 內容是 `storeFile`（相對於 properties 檔）、`storePassword`、`keyAlias`、`keyPassword`。
金鑰由擁有者另外保管。憑證指紋釘在 `signing/release-cert.sha256`；
**換金鑰等於換一個 App**：已安裝的使用者無法覆蓋更新，Google 登入也要重新登記 SHA-1。

### 自動建置與發佈

`.github/workflows/android-release.yml`：推上 `main` 且動到 `android/` 或 `docs/data/` 時，跑測試、
用正式金鑰建 APK、比對憑證指紋與版本，發佈成 GitHub Release（tag `android-v1.0.N`，versionCode
`1000 + N`，N 是 workflow 的 run number）。最新版永遠在
<https://github.com/magiclin99/bible-reading-loop/releases/latest/download/bible-loop.apk>。
也可以在 Actions 頁手動執行。簽章用的四個 repository secrets 由擁有者跑
`bash android/scripts/set-ci-secrets.sh` 設定（讀 `~/blr-secrets/android`）；沒設定時 workflow
什麼都不發佈。

## 跨裝置同步（Google 登入）

跟網頁版同一個 Firebase 專案、同一份 `progress/{uid}` 文件，所以手機與網頁的已讀標記、
每日讀經的位置互通。不用 Firebase SDK，直接打 REST（`sync/Cloud.kt`）：
Credential Manager 取得 Google ID token（audience 是專案的 Web client）→ Identity Toolkit
`signInWithIdp` → Firestore REST。合併規則在 `sync/Merge.kt`，**與網頁版 `mergeRemote()`
必須一致**（地雷 12、15），測試在 `MergeTest.kt`。

- 位置只同步每日讀經的天數與新舊約；聖經分頁讀到哪章、捲動位置不同步。
- App 沒有「設為第一天」：寫回時沿用雲端的 `startDay`，App 顯示的是計畫天數。
- 要能登入，Firebase 專案裡須有一個 Android app：套件 `io.github.magiclin99.bibleloop`，
  SHA-1 為正式金鑰的指紋（debug 版要另外登記 debug 金鑰的 SHA-1）。
