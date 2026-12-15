# CLAUDE.md — 給 AI 的專案地圖

一年讀經一遍的靜態讀經器。使用者面向的功能說明見 `README.md`；這裡是
**開發者/AI 視角的結構圖與地雷清單**，尤其是 README 沒涵蓋的「註解經節引用
超連結」子系統。

## 兩句話總覽

- 網站是純靜態的，**執行時只讀 `docs/`**。所有 `.py`、`links.tsv`、`audit/`
  都是 build 工具或記錄，不會被運行中的網站載入。
- 核心資料流：`refs.py`（解析器）→ `links.tsv`（可稽核清單）→ `docs/data`（編譯產物）→ `docs/app.js`（前端渲染）。
- 綱目是另一條平行的管線：恢復本資料庫 → `outline.tsv` → `docs/data`，與連結互不影響。
- 朗讀也是：網上聖經恢復本的時間軸 → `audio.tsv` → `docs/data`。
- 聖經分頁（按書卷讀、搜尋）用的 `docs/data/bible.tsv` 與 index.json 的 `chap`
  由 `apply_bible.py` 從 docs/data 產生，網頁與 App 共用。

## 檔案地圖

### 網站本體（改這些會直接影響使用者）
- `docs/index.html` `docs/app.js` `docs/style.css` — 前端
- `docs/data/day-NNN.json` `docs/data/index.json` — **編譯產物，不要手改**
- `docs/firebase-config.js` — 跨裝置同步的 Firebase 設定；`null` = 功能整個關閉
- `firestore.rules` `firebase.json` — 同步的安全規則與模擬器設定（網站不載入，
  但規則是雲端資料唯一的防線）

### 引用連結管線（改註解或解析規則時用）
| 檔案 | 作用 |
|---|---|
| `refs.py` | 引用解析器。純函式。規則與理由都寫在檔頭與行內註解 |
| `corpus.py` | 從 docs/data 讀出解析器要的表（各章最大節、簡稱↔全名、日段定位） |
| `build_links.py` | 跑解析器 → 產出 `links.tsv` + 報告；套用人工覆寫 |
| `apply_links.py` | 把 `links.tsv` 編譯進 docs/data，並補 index.json 的 loc/abbr |
| `test_refs.py` | 回歸測試，每個 case 都是踩過的真坑。**改 refs.py 前後必跑** |
| `links.tsv` | 29371 個連結的清單，**這是可稽核的成品**（進版控） |
| `links_overrides.tsv` | 人工修正（稽核抓到的語意錯誤）。**不可刪**，刪了重建會退回錯連結 |

### 綱目管線
| 檔案 | 作用 |
|---|---|
| `build_outline.py` | 恢復本資料庫 → `outline.tsv`。**需要資料庫實體檔**（見下） |
| `apply_outline.py` | 把 `outline.tsv` 編譯進 docs/data（每節的 `outline` / `carry` 欄位） |
| `outline.tsv` | 3141 條綱目的清單，進版控。平常重建只需要它，不需要資料庫 |

資料庫是 `../cloud-food/db/bible.sqlite`（Git LFS；沒 pull 時只是 133 bytes 的
指標檔），同一個檔也在 `../bible-mcp/Bible20240820.sqlite`。綱目在
`outline_all_big5_05` 表，欄位名會誤導，對照寫在 `build_outline.py` 檔頭。

### 朗讀管線
| 檔案 | 作用 |
|---|---|
| `build_audio.py` | 抓網上聖經恢復本的逐章時間軸 → `audio.tsv` + 報告。快取在 `.cache/timeline/`（不進版控），`--offline` 只用快取 |
| `apply_audio.py` | 把 `audio.tsv` 編譯進 docs/data（每個日段的 `audio` 片段清單，格式見檔頭） |
| `audio.tsv` | 35177 筆「座標 → 秒數」，進版控。平常重建只需要它 |
| `align_audio.py` | 用語音辨識（faster-whisper）補 audio.tsv 的洞 → `audio_asr.tsv`。`--check N` 挖洞自我驗證準度 |
| `audio_asr.tsv` | 補上的時間，多一欄 match（對上的字數比例）。進版控，apply 時與 audio.tsv 合併 |

```bash
python3 build_audio.py --offline   # 有快取時；沒有就拿掉 --offline（第一次約 13 分鐘）
python3 align_audio.py             # 只在 audio.tsv 變了才需要重跑（約 15 分鐘，CPU）
python3 apply_audio.py             # 可重複執行
```
align_audio.py 需要 ffmpeg 與 `pip install faster-whisper opencc-python-reimplemented`
（另開 venv；模型第一次會從 huggingface 下載）。它自己用 ffmpeg 解碼成 numpy
餵給模型，不走 faster-whisper 內建的 PyAV —— 新版 PyAV 的 API 對不上會直接炸。
音檔不在本站：前端直接串流 `plan.bible365.today/plan/mp3/bible/{卷號}/{章}-{英文卷名}.mp3`。

### Android App（`android/`）
原生 Kotlin + Compose，說明見 `android/README.md`。**資料直接打包 `docs/data`**
（`app/build.gradle.kts` 的 `assets.srcDir`），所以上面任何管線改了 docs/data，
重新建置 App 就會帶到。經文列的規則在 `ui/reader/PassageModel.kt`，是 `buildDayHTML`
的 Kotlin 版，地雷 10/11 同樣適用；改規則要兩邊一起改。
同步的合併規則在 `sync/Merge.kt`，是 `mergeRemote()` 的 Kotlin 版（地雷 12/15），兩邊寫同一份
雲端文件，**改一邊就要改另一邊**。正式簽章金鑰不進版控（公開 repo）。金鑰由擁有者另外保管，不在 repo 也不在容器裡（容器是拋棄式的）。
要出正式版 APK 時**先問使用者要金鑰**，放到 `~/blr-secrets/android/`（chmod 600），build 會自動找到；
簽完用 `apksigner verify --print-certs` 比對 `android/signing/release-cert.sha256`。
**絕不可重新產生金鑰**：換金鑰 = 換一個 App，使用者無法更新、Google 登入的 SHA-1 也要重登記。
```bash
cd android && ./gradlew testDebugUnitTest   # 規則測試 + Robolectric 截圖到 app/build/screenshots/
```
容器裡沒有 KVM，模擬器開不起來，畫面驗證靠上面的截圖；朗讀（要網路串流）只能在實機驗。

### 建置（源頭重建，需要 `../cloud-food/verses`）
- `build_site_data.py` — 計畫 + 經文源 → docs/data
- `scrape_oneyear.py` — 抓讀經計畫

### 稽核記錄（一次性，保留供追溯）
- `audit/README.md` `progress.tsv` `concerns.tsv` `verdicts.tsv` — 364 天語意稽核的過程與裁決
- `audit/consolidate.py` `audit-ref-links.js` — 當時的工具。**consolidate.py 已是死碼**（依賴已清除的 session transcript）

## 重建連結的流程

```bash
python3 build_links.py    # refs.py → links.tsv（看報告：未解釋數字應≈0）
python3 test_refs.py      # 必須全綠
python3 apply_links.py    # links.tsv → docs/data
```
改 `docs/data` 註解或改 `refs.py` 後跑這三步。**只跑這個不需要 verses/。**

`build_site_data.py` 從頭重建 docs/data 之後，連結和綱目都要重新編譯進去：
```bash
python3 apply_links.py
python3 apply_outline.py  # outline.tsv → docs/data，可重複執行
python3 apply_bible.py    # docs/data → bible.tsv 與 index.json 的 chap（聖經分頁、搜尋）
```

## 地雷（都是實際踩過、修過的，別重犯）

1. **href 存聖經座標，不存天數**。`#ref=創5:1` 不是 `#ref=day6`。天數是讀經
   計畫的產物，計畫一改所有連結就爛；座標永遠有效。天數在載入時用 `index.loc` 反查。

2. **驗證失敗不可退一格重試**。`書十三47`（無效）若退成 `十三47` 用 host 卷
   重解，會生出看似合理的錯連結。見 refs.py 的 `i = m.end(); continue`。

3. **承接歧義用覆寫，不改規則**。放寬承接會「修 1 個壞 30 個」（實測）。
   已知語意錯誤逐筆寫進 `links_overrides.tsv`，解析器維持不動。

4. **peek 模式**：localStorage 跨分頁共用。查考分頁（`#ref=` 開啟）**絕不可
   寫 state**，否則開新分頁會蓋掉原分頁閱讀位置。guard 在 `saveState()` 單點。

5. **空殼註解**：上游 extract_verses.py 對重複註標會產生空 body 的第二筆。
   已在 corpus.py / build_site_data.py 濾除；不濾會讓標號在一節內不唯一。

6. **中文數字含 `○`（=0）**，如 `一○四`=104。字元集是 `一二三四五六七八九十○`；
   `百`/`零` 不是章數字（只在散文出現）。

7. **全形阿拉伯數字**：`（１）（２）` 是大綱編號不是節號，但 Python `\d` 會吃。
   已在覆寫清單處理掉那 6 處。

8. **驗證的「零失敗」只證明目標存在，不證明指對了**。承接錯誤（如可14:20）
   目標是存在的，只有語意判讀抓得到。這是 audit/ 那輪稽核存在的理由。

9. **綱目收合狀態只放記憶體**（`folded`），不寫 localStorage。理由同第 4 點，
   而且預設就該是「綱目＋經文」全展開。

10. **一節可能是兩個 `.verse` 元素**。74 節被綱目從中間切開（如創1:2），上下
    兩塊帶同樣的 `data-bk/ch/v`。找經節一律用 `verseEls()`，註解框接在最後
    一塊之後；用 `querySelector` 只會拿到上半節。

11. **綱目收的是經文，不是子綱目**。點一條綱目只藏它轄下的 `.ol-body`，各層
    子綱目照樣顯示，所以「全部收合」剩下的是當日綱目骨架。少數綱目在原始
    資料裡同節並列、底下沒有經文（`.ol.empty`），不可收合。

12. **同步不可取聯集，也不可在套用雲端資料時重蓋時間戳**。已讀標記逐筆比
    `blr:stamps` 的時間（取消已讀也是一筆改動，取聯集會讓它在另一台復活）；
    閱讀位置比 `state.posAt`。`mergeRemote()` 套用別台的位置時先把 `lastPos`
    對齊，否則 `saveState()` 會把它當成本機剛改的、蓋成現在時間，下次就
    反過來壓掉真正較新的那台。

13. **查考分頁完全不碰雲端**（`loadFirebase()` 單點擋掉，理由同第 4 點）。它
    標的已讀靠 `storage` 事件由原分頁代傳。

14. **登入按鈕不可在 `await` 之後才開視窗**。Safari 只准在點擊的同一拍
    `window.open`，所以 SDK 在打開日程頁時就預載；別為了省流量改成按下才載。

15. **剛登入的第一次同步，位置不可照時間戳自動決定**。在新裝置上隨手翻兩頁
    的時間戳，會比另一台讀了 23 天、升級前沒有時間戳的位置「新」，照「新的
    贏」就把真正的進度蓋掉了。所以 `blr:sync` 有 `link`（剛登入）這個狀態：
    兩邊都動過位置且不同時 `askLink()` 問使用者，期間位置擱著、已讀照常
    合併。選完才轉成 `1`，重新整理也不會跳過這一問。

16. **One Tap 只問一次，且不可拖著 Firebase SDK 一起載**。`offerOneTap()` 只載
    Google 的登入腳本，使用者點了才 `loadFirebase()`；關掉或登出就寫
    `blr:onetap`，之後不再跳。它的浮層是瀏覽器畫的（FedCM），不在 DOM 裡，
    自動化截圖看不到，只能人眼驗。

17. **時間軸的 selector 綁的是對方的 DOM，要換成座標才收**（同第 1 點）。
    `#verse-V-K` 是被綱目切開的第 K 塊，`#outline-V-P-J` 依 (P,J) 排序後
    就是我們那一節的第幾條綱目。綱目條數對不上的節（撒下、王上一帶，對方
    沒做綱目時間）就不收那幾條，不硬配。

18. **來源時間軸有對齊失敗的節**，例如箴14:1 被標在 126 秒、疊在 14:16 上，
    14:2～15 全缺。留著會讓「從14:1 開始」的片段晚兩分鐘才開口，所以
    `misaligned()` 丟掉這類節。這些洞（連同條數對不上的綱目、整章沒時間軸
    的申24 與多3）由 `align_audio.py` 用語音辨識補：只辨識洞前後兩個錨點之間
    那一小段，跟經文逐字比對取時間，對上的字不到四成就不收。補不上的才退回
    「片段起訖用前後節推估、中間不亮」。
    - **洞旁的錨點本身常是錯的**（撒上1:1 標在其實唸 1:3 的地方），所以錨點
      也一起比對，對不上就往外擴，並以辨識結果改正（apply 時 asr 優先）。
    - **單字的零星匹配要丟**，否則短綱目會被東湊西湊拉成 20 秒；另有
      `plausible()` 擋「唸 n 字花太久」。
    - 實測（`--check 8`）：經文起點誤差中位數 0.3 秒、九成在 1.5 秒內。剩下的
      大誤差是**來源標錯**（太19:16、徒17:19 的綱目，辨識顯示實際早 8 秒）。
    - 現況：補上 278、改正錨點 40；仍不亮 12 節（詩118:1-4、詩136:2-3 等句子
      重複的經文，比對易混淆，寧缺勿錯），其餘對不上的是音檔沒唸的綱目。

19. **換日時要不要接著播只看 `ap.want`**。自動下一天、手動按下一天、耳機
    「下一首」都走 `next()` → `render()` → `audioOnRender()`。換檔、換日時
    自己呼叫的 `pause()` 也會觸發 `pause` 事件，用 `ap.holdUntil` 擋掉，不然會被
    當成使用者按了暫停。

20. **音檔是 VBR，跳轉後的時間不準，唸到章末的片段不可照 `e` 切**。靜音段用低
    位元率壓縮，播放器跳到某秒只能估位置，跳完回報的時間比實際快 0～2 秒（實測
    Chrome：代下36 跳到 300 秒快 2.0 秒），照 `e` 切就吃掉最後一兩秒（使用者聽到
    「最後一句唸到一半就跳走」）。所以 `apply_audio.py` 給唸到章末的片段加
    `eof: 1`，前端播到檔尾、交給 `ended` 換段；`e` 只用來算長度。App 另外用
    `Mp3Extractor.FLAG_ENABLE_INDEX_SEEKING` 跳得準。量時間別用 `ffmpeg -ss`
    當真實時間的唯一根據，要從頭解碼比對。

21. **播到檔尾時瀏覽器先發 `pause` 再發 `ended`**（HTML 規範）。`pause` 監聽若照常
    清掉 `ap.want`，`ended` 就不換段，eof 片段唸完整個停住（第 20 點上線後網頁的
    「下一章／自動下一天」因此失效過）。`pause` 監聽要略過 `audio.ended`。

## 驗證真的動起來

改完務必實跑，不能只看程式碼：
- `python3 test_refs.py` 全綠
- `cd docs && python3 -m http.server 8000`，實測 deep link（`#ref=加3:14` 應落在
  加拉太書、`#ref=伯9:5&n=1` 應展開註1）、跨分頁不覆蓋閱讀位置
- 同步：`firebase emulators:start --only auth,firestore --project demo-blr`，
  把 `docs/firebase-config.js` 暫時改成
  `{ apiKey: 'demo', authDomain: 'demo-blr.firebaseapp.com', projectId: 'demo-blr', emulator: true }`，
  用兩個不同 port 的 http.server 當兩台裝置（origin 不同，localStorage 就分開）。
  現在設定檔裡是正式專案，別直接改它：另開一個目錄把 `docs/` 的檔案 symlink
  過去、只換掉 `firebase-config.js`，從那裡起 server。瀏覽器會快取 `app.js`，
  改完程式要強制重新整理
- 綱目：舊約第 1 天（創1:2 應切成「2」「2下」兩塊）、右上「收合」後只剩綱目、
  點單條綱目只收它底下的經文
- 聖經分頁：太5（跨兩天的章）應有 48 節、朗讀合成一段；搜尋「約3:16」只出「前往」；
  切分頁再切回來，兩邊各自停在原本捲到的地方
- 朗讀：舊約第 1 天按播放，「壹 神的創造」綱目先亮；右鍵創1:5 應從該節唸起；
  第 2 天唸到創1:31 後應換到第 2 章音檔；開「自動下一天」拖到結尾，應跳到下
  一天並繼續播。Playwright 要給 `proxy: { server: HTTPS_PROXY, bypass: 'localhost' }`
  和 `--autoplay-policy=no-user-gesture-required`
