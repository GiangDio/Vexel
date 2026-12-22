# Vexel

[Tiếng Việt](../README.md) · [English](README.en.md) · [中文](README.zh.md) · [日本語](README.ja.md) · **한국어** · [Español](README.es.md) · [Русский](README.ru.md)

![License](https://img.shields.io/badge/License-GPL--3.0-blue.svg)
![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026%2B)-green.svg)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF.svg)
![Release](https://img.shields.io/github/v/release/GiangDio/Vexel?label=Release)

Vexel은 Kotlin + Jetpack Compose로 제작된 오픈소스 Android 앱으로, 세 가지 핵심 기능을 통합 제공합니다:
1. 스마트폰 스피커 및 이어폰용 다단계 `DynamicsProcessing` 오디오 튜닝(JBL, BOSE, Harman Kardon, 밸런스) — 기본 모드, 내장 Shizuku(무선 디버깅), 직접 Root 실행 지원.
2. 멀티 플랫폼 동영상·이미지·오디오 다운로더(YouTube 최대 4K, TikTok, Douyin, Bilibili, Facebook, Instagram).
3. Vivo OriginOS 및 Xiaomi HyperOS/MIUI 기본 갤러리와 호환되는 Live Photo 패키징 및 내장 미디어 편집기.

- 공식 APK 다운로드: [GitHub Releases](https://github.com/GiangDio/Vexel/releases/latest)
- 변경 이력: [CHANGELOG.md](../CHANGELOG.md)
- 개인정보 및 보안: [PRIVACY.md](../PRIVACY.md) · [SECURITY.md](../SECURITY.md)
- 기여 가이드: [CONTRIBUTING.md](../CONTRIBUTING.md)

## 다운로드 및 설치

1. [GitHub Releases](https://github.com/GiangDio/Vexel/releases/latest)에서 `Vexel_v1.0.0_Release.apk`를 다운로드합니다.
2. Android 8.0(API 26) 이상 기기에 설치합니다(내장 무선 디버깅 페어링은 Android 11+ 권장).
3. 앱의 **사운드 -> 백그라운드 설정**에서 기기에 맞는 실행 모드를 선택하세요.

## 3가지 백그라운드 모드 비교

| 항목 | 기본 모드 | 고급 모드(내장 Shizuku) | Root 모드(`uid=0`) |
|---|---|---|---|
| 필요 권한 | 알림 접근 권한 + 배터리 최적화 해제 | 앱 내 무선 디버깅 1회 페어링 | 루팅된 기기(Magisk / KernelSU / APatch) |
| USB / 무선 디버깅 필요 여부 | 불필요 | 데몬 시작 시에만 필요 | 불필요 |
| 최근 앱 목록에서 스와이프 종료 후 유지 | 불가(최근 앱에 유지 필요) | 가능(독립 `uid=2000` 데몬) | 가능(독립 `uid=0` 데몬) |
| Android 11 지원(예: Mi 10S) | 가능(앱 내부 처리) | `uid=2000` 차단 시 자동 앱 내부 폴백 | `uid=0`으로 Session 0에 Tier-1 직접 연결 |
| 앱 내 개발자 옵션 / ADB 즉시 토글 | 시스템 설정 열기 | 즉시 토글(`WRITE_SECURE_SETTINGS`) | 즉시 토글(`su -c`) |

## 오디오 튜닝(DSP & EQ)

- **4가지 사운드 모드:** JBL(탄탄한 저음과 선명한 보컬), BOSE(깊고 따뜻한 저음), Harman Kardon(스마트/음악/비디오/음성 시나리오 + 7밴드 EQ + 볼륨 연동 보정), 밸런스.
- **10밴드 세부 EQ(80 Hz - 20 kHz):** 프리앰프(-4 ~ +4 dB), 좌우 밸런스(-6 ~ +6 dB), 다이나믹 라우드니스, 출력 기기별(스피커, 유선, USB DAC, 블루투스) 자동 프로필 저장.
- **3단계 DSP 폴백:** 풀 `DynamicsProcessing`(Tier 1) -> 경량 Pre-EQ(Tier 2) -> `Equalizer` + `LoudnessEnhancer`(Tier 3).
- **미리듣기 및 EQ 커뮤니티:** 5곡 + 샘플 트랙 미리듣기(적용 전/후 비교 및 블라인드 테스트 연동), `VXEQ1-...` 프리셋 공유, 브랜드·모드별 필터, 멀티 기기 좋아요 동기화, 기기 모델명이 표시되는 댓글.
- **유틸리티:** 실시간 비주얼라이저, 취침 타이머, 스피커 테스트 랩, 오디오 부스터, 홈 화면 위젯, 빠른 설정 타일.

## 시스템 아키텍처

```mermaid
flowchart LR
    UI["Vexel Jetpack Compose UI"] --> Engine["HarmanKardonEngine"]
    Engine -->|"Root (uid=0) / Shizuku (uid=2000)"| Socket["Loopback 127.0.0.1:19855"]
    Socket --> Daemon["HarmanDaemonMain (app_process)"]
    Engine -->|"기본 모드 / 폴백"| Service["HarmanDspService + KeepAlive"]
    Daemon --> AF["Android AudioFlinger (Session 0)"]
    Service --> AF
    UI --> Hub["HarmanCommunityHubClient"]
    Hub --> Worker["Cloudflare Worker + STATS_KV"]
```

## 자주 묻는 질문(FAQ)

- **다음 곡으로 넘어갈 때 효과가 꺼짐:** 시스템 기본 음향 효과(Dolby Atmos / Mi Sound 등)가 Session 0을 점유하는 경우 끄거나 Shizuku / Root 모드를 사용하세요.
- **Xiaomi Android 11 기기(Mi 10S 등):** 루팅 기기는 **백그라운드 설정 -> 기타 실행 방법 -> Root로 실행**을 사용하면 `uid=0`에서 Tier-1이 즉시 작동합니다. 비루팅 Android 11은 기본 모드를 권장합니다.

## 소스에서 빌드

```bash
git clone https://github.com/GiangDio/Vexel.git
cd Vexel
./gradlew assembleRelease
```

## 라이선스

**GNU General Public License v3.0 (GPL-3.0)** 라이선스로 배포됩니다. 자세한 내용은 [LICENSE](../LICENSE)를 참조하세요.
