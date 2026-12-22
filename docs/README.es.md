# Vexel

[Tiếng Việt](../README.md) · [English](README.en.md) · [中文](README.zh.md) · [日本語](README.ja.md) · [한국어](README.ko.md) · **Español** · [Русский](README.ru.md)

![License](https://img.shields.io/badge/License-GPL--3.0-blue.svg)
![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026%2B)-green.svg)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF.svg)
![Release](https://img.shields.io/github/v/release/GiangDio/Vexel?label=Release)

Vexel es una aplicación Android de código abierto escrita en Kotlin y Jetpack Compose que reúne tres herramientas principales:
1. Motor de ajuste de audio multietapa `DynamicsProcessing` para altavoces y auriculares (JBL, BOSE, Harman Kardon, Equilibrado), con modo Básico, Shizuku integrado (Depuración inalámbrica) y ejecución directa con Root.
2. Descargador multimedia multiplataforma (YouTube hasta 4K, TikTok, Douyin, Bilibili, Facebook, Instagram).
3. Empaquetado nativo de Live Photos compatible con Vivo OriginOS y Xiaomi HyperOS/MIUI, junto con editor multimedia integrado.

- Descarga oficial (APK): [GitHub Releases](https://github.com/GiangDio/Vexel/releases/latest)
- Registro de cambios: [CHANGELOG.md](../CHANGELOG.md)
- Privacidad y seguridad: [PRIVACY.md](../PRIVACY.md) · [SECURITY.md](../SECURITY.md)
- Guía de contribución: [CONTRIBUTING.md](../CONTRIBUTING.md)

## Comparación de los 3 modos en segundo plano

| Aspecto | Modo Básico | Avanzado (Shizuku integrado) | Modo Root (`uid=0`) |
|---|---|---|---|
| Configuración requerida | Acceso a notificaciones + sin restricción de batería | Emparejar Depuración inalámbrica una vez en la app | Dispositivo con Root (Magisk / KernelSU / APatch) |
| Requiere depuración USB / inalámbrica | No | Solo al iniciar el servicio | No |
| Se mantiene tras cerrar Vexel de recientes | No (mantener en recientes) | Sí (proceso independiente `uid=2000`) | Sí (proceso independiente `uid=0`) |
| Compatibilidad Android 11 (p. ej. Mi 10S) | Sí (en la app) | Vuelve a la app si `AudioFlinger` bloquea `uid=2000` | Conecta `DynamicsProcessing` Tier-1 en `uid=0` |
| Interruptores directos de Opciones de desarrollador / ADB | Abre Ajustes | Cambio directo (`WRITE_SECURE_SETTINGS`) | Cambio directo (`su -c`) |

## Motor de audio (DSP y EQ)

- **4 modos de sonido:** JBL (graves firmes y voces claras), BOSE (graves profundos y cálidos), Harman Kardon (escenarios Inteligente, Música, Vídeo, Voz + EQ de 7 bandas + compensación de volumen) y Equilibrado.
- **Ecualizador detallado de 10 bandas (80 Hz - 20 kHz):** Preamp (-4 a +4 dB), balance L/R (-6 a +6 dB), Dynamic Loudness y perfiles automáticos por dispositivo de salida (altavoz, cable, USB DAC, Bluetooth).
- **Respaldo DSP en 3 niveles:** `DynamicsProcessing` completo (Tier 1) -> Pre-EQ ligero (Tier 2) -> `Equalizer` + `LoudnessEnhancer` (Tier 3).
- **Reproductor de prueba y Comunidad EQ:** 5 pistas + muestra con comparación Antes/Después y test a ciegas; intercambio de presets `VXEQ1-...`, filtros por marca y modo, me gusta sincronizados y comentarios con el modelo del dispositivo.
- **Utilidades:** visualizador en vivo, temporizador, laboratorio de altavoces, amplificador de audio, widget y mosaico de Ajustes rápidos.

## Arquitectura del sistema

```mermaid
flowchart LR
    UI["Vexel Jetpack Compose UI"] --> Engine["HarmanKardonEngine"]
    Engine -->|"Root (uid=0) / Shizuku (uid=2000)"| Socket["Loopback 127.0.0.1:19855"]
    Socket --> Daemon["HarmanDaemonMain (app_process)"]
    Engine -->|"Modo Básico / Respaldo"| Service["HarmanDspService + KeepAlive"]
    Daemon --> AF["Android AudioFlinger (Session 0)"]
    Service --> AF
    UI --> Hub["HarmanCommunityHubClient"]
    Hub --> Worker["Cloudflare Worker + STATS_KV"]
```

## Preguntas frecuentes (FAQ)

- **El efecto se pierde al cambiar de canción:** desactiva los efectos del sistema (Dolby Atmos / Mi Sound) si compiten por la Session 0, o cambia al modo Shizuku / Root.
- **Dispositivos Xiaomi con Android 11 (Mi 10S):** si tienes Root, usa **Configuración en segundo plano -> Otros métodos -> Ejecutar con Root** para activar Tier-1 en `uid=0`. Sin Root en Android 11, utiliza el modo Básico.

## Compilar desde el código fuente

```bash
git clone https://github.com/GiangDio/Vexel.git
cd Vexel
./gradlew assembleRelease
```

## Licencia

Distribuido bajo la licencia **GNU General Public License v3.0 (GPL-3.0)**. Ver [LICENSE](../LICENSE).
