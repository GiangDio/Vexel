# Vexel

[Tiếng Việt](../README.md) · [English](README.en.md) · [中文](README.zh.md) · [日本語](README.ja.md) · [한국어](README.ko.md) · [Español](README.es.md) · **Русский**

![License](https://img.shields.io/badge/License-GPL--3.0-blue.svg)
![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026%2B)-green.svg)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF.svg)
![Release](https://img.shields.io/github/v/release/GiangDio/Vexel?label=Release)

Vexel — открытое Android-приложение на Kotlin и Jetpack Compose, объединяющее три основных инструмента:
1. Многоступенчатый DSP-движок `DynamicsProcessing` для динамиков и наушников (JBL, BOSE, Harman Kardon, Сбалансированный) с поддержкой базового режима, встроенного Shizuku (беспроводная отладка) и прямого запуска через Root.
2. Загрузчик видео, фото и аудио с разных платформ (YouTube до 4K, TikTok, Douyin, Bilibili, Facebook, Instagram).
3. Упаковка Live Photo, совместимых с галереей Vivo OriginOS и Xiaomi HyperOS/MIUI, со встроенным редактором.

- Официальная загрузка (APK): [GitHub Releases](https://github.com/GiangDio/Vexel/releases/latest)
- История изменений: [CHANGELOG.md](../CHANGELOG.md)
- Конфиденциальность и безопасность: [PRIVACY.md](../PRIVACY.md) · [SECURITY.md](../SECURITY.md)
- Руководство по участию: [CONTRIBUTING.md](../CONTRIBUTING.md)

## Сравнение 3 фоновых режимов

| Параметр | Базовый режим | Расширенный (встроенный Shizuku) | Режим Root (`uid=0`) |
|---|---|---|---|
| Требуемые права | Доступ к уведомлениям + без ограничений батареи | Однократное сопряжение по беспроводной отладке | Устройство с Root (Magisk / KernelSU / APatch) |
| Нужна ли отладка по USB / Wi-Fi | Нет | Только при запуске демона | Нет |
| Работает после смахивания из недавних | Нет (оставлять в недавних) | Да (независимый демон `uid=2000`) | Да (независимый демон `uid=0`) |
| Поддержка Android 11 (напр. Mi 10S) | Да (внутри приложения) | Автопереключение в приложение при запрете `uid=2000` | Прямое подключение Tier-1 `DynamicsProcessing` на `uid=0` |
| Прямые тумблеры ADB / Для разработчиков | Открывает Настройки | Прямое переключение (`WRITE_SECURE_SETTINGS`) | Прямое переключение (`su -c`) |

## Аудиодвижок (DSP и EQ)

- **4 режима звука:** JBL (плотный бас и чистый вокал), BOSE (глубокий мягкий бас), Harman Kardon (сценарии Умный, Музыка, Видео, Голос + 7-полосный EQ + компенсация громкости) и Сбалансированный.
- **10-полосный EQ (80 Гц - 20 кГц):** Preamp (-4..+4 дБ), баланс L/R (-6..+6 дБ), Dynamic Loudness и автопрофили для каждого устройства вывода (динамик, проводные наушники, USB DAC, Bluetooth).
- **3-уровневый фолбэк DSP:** полный `DynamicsProcessing` (Tier 1) -> облегчённый Pre-EQ (Tier 2) -> `Equalizer` + `LoudnessEnhancer` (Tier 3).
- **Встроенный плеер и Сообщество EQ:** 5 треков + тестовый трек со сравнением До/После и слепым тестом; обмен кодами `VXEQ1-...`, фильтры по бренду и режиму, синхронизация лайков и комментарии с указанием модели телефона.
- **Утилиты:** визуализатор спектра, таймер сна, тест динамиков, усилитель громкости, виджет и плитка быстрых настроек.

## Архитектура системы

```mermaid
flowchart LR
    UI["Vexel Jetpack Compose UI"] --> Engine["HarmanKardonEngine"]
    Engine -->|"Root (uid=0) / Shizuku (uid=2000)"| Socket["Loopback 127.0.0.1:19855"]
    Socket --> Daemon["HarmanDaemonMain (app_process)"]
    Engine -->|"Базовый режим / Фолбэк"| Service["HarmanDspService + KeepAlive"]
    Daemon --> AF["Android AudioFlinger (Session 0)"]
    Service --> AF
    UI --> Hub["HarmanCommunityHubClient"]
    Hub --> Worker["Cloudflare Worker + STATS_KV"]
```

## Частые вопросы (FAQ)

- **Эффект пропадает при переключении треков:** отключите системные улучшайзеры звука (Dolby Atmos / Mi Sound), если они перехватывают Session 0, либо используйте Shizuku / Root.
- **Устройства Xiaomi на Android 11 (Mi 10S):** при наличии Root откройте **Фоновый режим -> Другие способы запуска -> Запуск через Root** для работы Tier-1 на `uid=0`. Без Root используйте Базовый режим.

## Сборка из исходного кода

```bash
git clone https://github.com/GiangDio/Vexel.git
cd Vexel
./gradlew assembleRelease
```

## Лицензия

Распространяется по лицензии **GNU General Public License v3.0 (GPL-3.0)**. См. [LICENSE](../LICENSE).
