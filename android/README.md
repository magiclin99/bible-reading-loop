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
./gradlew assembleRelease        # 目前用 debug 金鑰簽，上架前換成自己的 keystore
./gradlew testDebugUnitTest      # 資料規則測試 + Robolectric 截圖（app/build/screenshots/）
```

`bible.tsv`（搜尋與書卷目錄用的精簡經文表）由 Gradle 任務 `bibleIndex` 從 docs/data
產生，不進版控。

尚未做：跨裝置同步（網頁版的 Firebase）。進度目前只存在手機上。
