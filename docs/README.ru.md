# Vexel

[Tiếng Việt](../README.md) · [English](README.en.md) · [中文](README.zh.md) · [日本語](README.ja.md) · [한국어](README.ko.md) · [Español](README.es.md) · **Русский**

Открытое Android-приложение (Kotlin + Jetpack Compose), объединяющее настройку звука динамиков (JBL, BOSE, Harman Kardon, Сбалансированный), загрузчик видео и аудио с разных платформ, а также упаковку Live Photo для Vivo OriginOS и Xiaomi HyperOS.

- Скачать последний APK: [GitHub Releases](https://github.com/GiangDio/Vexel/releases/latest)
- История изменений: [CHANGELOG.md](../CHANGELOG.md)
- Конфиденциальность и безопасность: [PRIVACY.md](../PRIVACY.md) · [SECURITY.md](../SECURITY.md) · [CONTRIBUTING.md](../CONTRIBUTING.md)
- Лицензия: [GPL-3.0](../LICENSE)

## Скачивание и установка

1. Перейдите в [Releases](https://github.com/GiangDio/Vexel/releases/latest) и скачайте `Vexel_v1.0.0_newversion_Release_Signed.apk`.
2. Установите APK на Android 8.0+ (рекомендуется Android 11+ для всех функций обработки звука).
3. В разделе **Звук -> Фоновый режим** выберите подходящий вариант:
   - **Базовый:** выдайте доступ к уведомлениям и отключите оптимизацию батареи.
   - **Расширенный (встроенный Shizuku):** выполните сопряжение по беспроводной отладке внутри приложения для запуска независимого аудио-демона (`uid=2000`).
   - **Root:** для устройств с Root (Magisk / KernelSU / APatch) запуск напрямую с `uid=0` без включения ADB.

## Основные возможности

- **Настройка звука:** 4 режима (JBL, BOSE, Harman Kardon со сценариями и 7-полосным EQ, Сбалансированный), 10-полосный EQ (80 Гц - 20 кГц), Preamp, баланс L/R, Dynamic Loudness и автопереключение профилей по устройству вывода.
- **Встроенный плеер и Сообщество EQ:** 5 треков + тестовый трек со сравнением До/После и слепым тестом; обмен пресетами (`VXEQ1-...`), фильтрация по бренду и режиму, синхронизация лайков и комментарии с отображением модели телефона.
- **Утилиты:** визуализатор, таймер сна, тест динамиков, усилитель громкости, виджет рабочего стола и плитка быстрых настроек.
- **Загрузчик и Live Photo:** YouTube (до 4K через `yt-dlp` + FFmpegKit), TikTok, Douyin, Bilibili, Facebook, Instagram; создание и редактирование Live Photo для Vivo OriginOS и Xiaomi HyperOS.

## Сборка из исходного кода

```bash
git clone https://github.com/GiangDio/Vexel.git
cd Vexel
./gradlew assembleRelease
```

## Лицензия

Распространяется под лицензией **GNU General Public License v3.0 (GPL-3.0)**. Подробнее в [LICENSE](../LICENSE).
