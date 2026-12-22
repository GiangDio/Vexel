# Vexel

[Tiếng Việt](../README.md) · [English](README.en.md) · [中文](README.zh.md) · **日本語** · [한국어](README.ko.md) · [Español](README.es.md) · [Русский](README.ru.md)

Kotlin + Jetpack Compose で構築されたオープンソースの Android アプリです。スピーカー向けサウンドチューニング（JBL / BOSE / Harman Kardon / バランス）、マルチプラットフォーム動画・音声ダウンローダー、Vivo OriginOS / Xiaomi HyperOS 対応 Live Photo パッケージャーを備えています。

- 最新 APK ダウンロード: [GitHub Releases](https://github.com/GiangDio/Vexel/releases/latest)
- 変更履歴: [CHANGELOG.md](../CHANGELOG.md)
- 透明性・ポリシー: [PRIVACY.md](../PRIVACY.md) · [SECURITY.md](../SECURITY.md) · [CONTRIBUTING.md](../CONTRIBUTING.md)
- ライセンス: [GPL-3.0](../LICENSE)

## ダウンロードとインストール

1. [Releases](https://github.com/GiangDio/Vexel/releases/latest) から `Vexel_v1.0.0_newversion_Release_Signed.apk` をダウンロードします。
2. Android 8.0 以上の端末にインストールします（フル機能には Android 11+ を推奨）。
3. **サウンド設定 -> バックグラウンド設定** で実行方式を選択します:
   - **基本モード:** 通知へのアクセスを許可し、バッテリー最適化を無効にします。
   - **高度モード（内蔵 Shizuku）:** アプリ内からワイヤレスデバッグをペアリングし、独立したオーディオデーモン（`uid=2000`）で動作させます。
   - **Root モード:** Root 化済み端末（Magisk / KernelSU / APatch）向けに、ADB なしで `uid=0` から直接起動します。

## 主な機能

- **オーディオチューニング:** JBL / BOSE / Harman Kardon（スマート・音楽・動画・音声シナリオ + 7バンド EQ）/ バランスの 4 モード、10 バンド詳細 EQ（80 Hz - 20 kHz）、プリアンプ、左右バランス、ダイナミックラウドネス、出力機器ごとの自動プロファイル保存。
- **試聴プレーヤー & コミュニティ EQ:** 試聴トラック内蔵（Before/After 比較、ブラインドテスト連携）、プリセット共有（`VXEQ1-...`）、メーカー・モード別フィルター、いいね同期、機種名付きコメント。
- **ユーティリティ:** ライブビジュアライザー、スリープタイマー、スピーカーテスト、オーディオ Booster、ホーム画面ウィジェット、クイック設定タイル。
- **ダウンローダー & Live Photo:** YouTube（最大 4K、`yt-dlp` + FFmpegKit）、TikTok、Douyin、Bilibili、Facebook、Instagram 対応。Vivo OriginOS / Xiaomi HyperOS 向け Live Photo 作成とメディア編集。

## ソースからビルド

```bash
git clone https://github.com/GiangDio/Vexel.git
cd Vexel
./gradlew assembleRelease
```

## ライセンス

**GNU General Public License v3.0 (GPL-3.0)** のもとで公開されています。詳細は [LICENSE](../LICENSE) を参照してください。
