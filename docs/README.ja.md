# Vexel

[Tiếng Việt](../README.md) · [English](README.en.md) · [中文](README.zh.md) · **日本語** · [한국어](README.ko.md) · [Español](README.es.md) · [Русский](README.ru.md)

![License](https://img.shields.io/badge/License-GPL--3.0-blue.svg)
![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026%2B)-green.svg)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF.svg)
![Release](https://img.shields.io/github/v/release/GiangDio/Vexel?label=Release)

Vexel は Kotlin + Jetpack Compose で構築されたオープンソースの Android アプリです。以下の 3 つの主要機能を備えています:
1. スピーカー・イヤホン向けの多段 `DynamicsProcessing` サウンドチューニング（JBL、BOSE、Harman Kardon、バランス）。基本モード、内蔵 Shizuku（ワイヤレスデバッグ）、直接 Root 実行の 3 方式に対応。
2. マルチプラットフォーム動画・画像・音声ダウンローダー（YouTube 最大 4K、TikTok、Douyin、Bilibili、Facebook、Instagram）。
3. Vivo OriginOS / Xiaomi HyperOS・MIUI の純正ギャラリーと互換性のある Live Photo パッケージングおよび内蔵メディアエディター。

- 公式 APK ダウンロード: [GitHub Releases](https://github.com/GiangDio/Vexel/releases/latest)
- 変更履歴: [CHANGELOG.md](../CHANGELOG.md)
- プライバシーとセキュリティ: [PRIVACY.md](../PRIVACY.md) · [SECURITY.md](../SECURITY.md)
- コントリビュートガイド: [CONTRIBUTING.md](../CONTRIBUTING.md)

## ダウンロードとインストール

1. [GitHub Releases](https://github.com/GiangDio/Vexel/releases/latest) から `Vexel_v1.0.0_Release.apk` をダウンロードします。
2. Android 8.0（API 26）以上の端末にインストールします（ワイヤレスデバッグ連携には Android 11+ を推奨）。
3. アプリ内の **サウンド -> バックグラウンド設定** で端末に合う動作モードを選択してください。

## 3 つのバックグラウンドモード比較

| 項目 | 基本モード | 高度モード（内蔵 Shizuku） | Root モード（`uid=0`） |
|---|---|---|---|
| 必要な設定 | 通知へのアクセス + バッテリー最適化の除外 | アプリ内でワイヤレスデバッグを 1 回ペアリング | Root 化済み端末（Magisk / KernelSU / APatch） |
| USB / ワイヤレスデバッグ | 不要 | デーモン起動時のみ | 不要 |
| タスク一覧からスワイプ終了後の継続 | 不可（最近使ったアプリに保持） | 可（独立 `uid=2000` デーモン） | 可（独立 `uid=0` デーモン） |
| Android 11 対応（例: Mi 10S） | 可（アプリ内プロセス） | `uid=2000` が拒否された場合は自動でアプリ内へフォールバック | `uid=0` で Tier-1 `DynamicsProcessing` を Session 0 に直接接続 |
| アプリ内からの開発者/ADB 切替 | 設定画面を開く | 直接トグル（`WRITE_SECURE_SETTINGS`） | 直接トグル（`su -c`） |

## オーディオチューニング（DSP & EQ）

- **4 つのサウンドモード:** JBL（キレのある低音と明瞭なボーカル）、BOSE（深みのある温かい低音）、Harman Kardon（スマート/音楽/動画/音声シナリオ + 7 バンド EQ + 音量連動補正）、バランス。
- **10 バンド詳細イコライザー（80 Hz - 20 kHz）:** Preamp（-4 ～ +4 dB）、左右バランス（-6 ～ +6 dB）、ダイナミックラウドネス、出力デバイスごとの自動プロファイル保存（スピーカー、有線、USB DAC、Bluetooth）。
- **3 段階フォールバック:** フル `DynamicsProcessing`（Tier 1） -> 軽量 Pre-EQ（Tier 2） -> `Equalizer` + `LoudnessEnhancer`（Tier 3）。
- **試聴プレーヤー & EQ コミュニティ:** 5 曲 + サンプル曲の試聴と Before/After 比較、ブラインドテスト、`VXEQ1-...` プリセット共有、ブランド・モード別フィルター、複数端末同期いいね、機種名付きコメント。
- **ユーティリティ:** ライブビジュアライザー、スリープタイマー、スピーカーテスト、オーディオ Booster、ホーム画面ウィジェット、クイック設定タイル。

## システム構成

```mermaid
flowchart LR
    UI["Vexel Jetpack Compose UI"] --> Engine["HarmanKardonEngine"]
    Engine -->|"Root (uid=0) / Shizuku (uid=2000)"| Socket["Loopback 127.0.0.1:19855"]
    Socket --> Daemon["HarmanDaemonMain (app_process)"]
    Engine -->|"基本モード / フォールバック"| Service["HarmanDspService + KeepAlive"]
    Daemon --> AF["Android AudioFlinger (Session 0)"]
    Service --> AF
    UI --> Hub["HarmanCommunityHubClient"]
    Hub --> Worker["Cloudflare Worker + STATS_KV"]
```

## よくある質問（FAQ）

- **曲送りで効果が切れる:** 端末純正のサウンド効果（Dolby Atmos / Mi Sound 等）が Session 0 を奪う場合はオフにするか、Shizuku / Root モードに切り替えてください。
- **Xiaomi Android 11 端末（Mi 10S 等）:** Root 済みなら **バックグラウンド設定 -> その他の起動方法 -> Root で実行** を使うと `uid=0` で Tier-1 が直接動作します。非 Root の場合は基本モードを使用してください。

## ソースからビルド

```bash
git clone https://github.com/GiangDio/Vexel.git
cd Vexel
./gradlew assembleRelease
```

## ライセンス

**GNU General Public License v3.0 (GPL-3.0)** のもとで公開されています。詳細は [LICENSE](../LICENSE) を参照してください。
