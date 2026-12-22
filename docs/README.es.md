# Vexel

[Tiếng Việt](../README.md) · [English](README.en.md) · [中文](README.zh.md) · [日本語](README.ja.md) · [한국어](README.ko.md) · **Español** · [Русский](README.ru.md)

Aplicación Android de código abierto (Kotlin + Jetpack Compose) que reúne ajuste de audio para altavoces (JBL, BOSE, Harman Kardon, Equilibrado), descargador multimedia multiplataforma y empaquetado de Live Photos para Vivo OriginOS y Xiaomi HyperOS.

- Descargar último APK: [GitHub Releases](https://github.com/GiangDio/Vexel/releases/latest)
- Registro de cambios: [CHANGELOG.md](../CHANGELOG.md)
- Privacidad y seguridad: [PRIVACY.md](../PRIVACY.md) · [SECURITY.md](../SECURITY.md) · [CONTRIBUTING.md](../CONTRIBUTING.md)
- Licencia: [GPL-3.0](../LICENSE)

## Descarga e instalación

1. Abre [Releases](https://github.com/GiangDio/Vexel/releases/latest) y descarga `Vexel_v1.0.0_newversion_Release_Signed.apk`.
2. Instala el APK en Android 8.0+ (se recomienda Android 11+ para todas las funciones de audio).
3. En **Audio -> Configuración en segundo plano**, elige el modo adecuado:
   - **Básico:** concede acceso a notificaciones y desactiva la optimización de batería.
   - **Avanzado (Shizuku integrado):** empareja la depuración inalámbrica desde la app para ejecutar el proceso de audio independiente (`uid=2000`).
   - **Root:** en dispositivos con Root (Magisk / KernelSU / APatch), inicia directamente con `uid=0` sin activar ADB.

## Funciones principales

- **Ajuste de audio:** 4 modos (JBL, BOSE, Harman Kardon con 3 escenarios + EQ de 7 bandas, y Equilibrado), EQ detallado de 10 bandas (80 Hz - 20 kHz), Preamp, balance L/R, Dynamic Loudness y perfiles automáticos por dispositivo de salida.
- **Reproductor de prueba y Comunidad EQ:** 5 pistas integradas + pista de muestra con comparación Antes/Después y test a ciegas; comunidad para compartir códigos (`VXEQ1-...`), filtrar por marca/modo, dar me gusta sincronizado y comentar mostrando el modelo del teléfono.
- **Utilidades:** visualizador en vivo, temporizador, laboratorio de altavoces, amplificador de audio, widget y acceso rápido en ajustes.
- **Descargador y Live Photo:** YouTube (hasta 4K con `yt-dlp` + FFmpegKit), TikTok, Douyin, Bilibili, Facebook e Instagram; creación y edición de Live Photos para Vivo OriginOS y Xiaomi HyperOS.

## Compilar desde el código fuente

```bash
git clone https://github.com/GiangDio/Vexel.git
cd Vexel
./gradlew assembleRelease
```

## Licencia

Distribuido bajo la licencia **GNU General Public License v3.0 (GPL-3.0)**. Consulta [LICENSE](../LICENSE).
