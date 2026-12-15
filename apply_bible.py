"""
apply_bible.py — 給「聖經」分頁（按書卷讀、搜尋）用的兩張表，網頁與 App 共用。

  docs/data/bible.tsv   每節一行「簡稱\t章\t節\t天\t軌\t經文」，正典順序，經文去掉註標
                        上標。搜尋才載（約 3.8MB，gzip 後約 1.1MB）；App 直接打包。
  index.json 的 chap    {簡稱: [第 1 章的節數, 第 2 章的節數, …]}，鍵依正典順序。
                        書卷目錄、章數、經節位置的檢查用，不必先載 bible.tsv。

只讀 docs/data，可重複執行。build_site_data.py 重建 docs/data 後要再跑一次。
"""
import json
import re

import corpus

DATA = corpus.DATA

ORDER = [
    "創", "出", "利", "民", "申", "書", "士", "得", "撒上", "撒下", "王上", "王下",
    "代上", "代下", "拉", "尼", "斯", "伯", "詩", "箴", "傳", "歌", "賽", "耶", "哀",
    "結", "但", "何", "珥", "摩", "俄", "拿", "彌", "鴻", "哈", "番", "該", "亞", "瑪",
    "太", "可", "路", "約", "徒", "羅", "林前", "林後", "加", "弗", "腓", "西", "帖前",
    "帖後", "提前", "提後", "多", "門", "來", "雅", "彼前", "彼後", "約壹", "約貳",
    "約參", "猶", "啟",
]
SUP = re.compile("[⁰¹²³⁴⁵⁶⁷⁸⁹]")


def main():
    rows = []
    for f in sorted(DATA.glob("day-*.json")):
        d = json.loads(f.read_text(encoding="utf-8"))
        for tk in ("nt", "ot"):
            for v in (d.get(tk) or {}).get("verses", []):
                text = SUP.sub("", v["text"]).replace("\t", " ").replace("\n", " ")
                rows.append((v["abbr"], v["ch"], v["v"], d["day"], tk, text))
    rows.sort(key=lambda r: (ORDER.index(r[0]), r[1], r[2]))
    (DATA / "bible.tsv").write_text(
        "\n".join("\t".join(map(str, r)) for r in rows), encoding="utf-8")

    vmax, _, _ = corpus.load()
    chap = {}
    for ab in ORDER:
        n = max(ch for (a, ch) in vmax if a == ab)
        chap[ab] = [vmax[(ab, ch)] for ch in range(1, n + 1)]
    idx_path = DATA / "index.json"
    idx = json.loads(idx_path.read_text(encoding="utf-8"))
    idx["chap"] = chap
    idx_path.write_text(json.dumps(idx, ensure_ascii=False, separators=(",", ":")),
                        encoding="utf-8")

    print(f"bible.tsv：{len(rows)} 節；index.json chap：{len(chap)} 卷 "
          f"{sum(len(c) for c in chap.values())} 章")


if __name__ == "__main__":
    main()
