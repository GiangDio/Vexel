# Vexel

[Tiếng Việt](../README.md) · [English](README.en.md) · [中文](README.zh.md) · [日本語](README.ja.md) · **한국어** · [Español](README.es.md) · [Русский](README.ru.md)

Kotlin + Jetpack Compose로 제작된 오픈소스 Android 앱입니다. 외장 스피커 오디오 튜닝(JBL, BOSE, Harman Kardon, 밸런스), 멀티 플랫폼 미디어 다운로더, Vivo OriginOS / Xiaomi HyperOS용 Live Photo 패키징 기능을 제공합니다.

- 최신 APK 다운로드: [GitHub Releases](https://github.com/GiangDio/Vexel/releases/latest)
- 변경 이력: [CHANGELOG.md](../CHANGELOG.md)
- 개인정보 및 보안: [PRIVACY.md](../PRIVACY.md) · [SECURITY.md](../SECURITY.md) · [CONTRIBUTING.md](../CONTRIBUTING.md)
- 라이선스: [GPL-3.0](../LICENSE)

## 다운로드 및 설치

1. [Releases](https://github.com/GiangDio/Vexel/releases/latest)에서 `Vexel_v1.0.0_newversion_Release_Signed.apk` 파일을 다운로드합니다.
2. Android 8.0 이상 기기에 설치합니다(전체 오디오 기능은 Android 11+ 권장).
3. **사운드 -> 백그라운드 설정**에서 기기에 맞는 실행 모드를 선택합니다:
   - **기본 모드:** 알림 접근 권한 허용 및 배터리 최적화 해제.
   - **고급 모드(내장 Shizuku):** 앱 내에서 무선 디버깅을 페어링하여 독립 오디오 데몬(`uid=2000`)으로 실행.
   - **Root 모드:** 루팅된 기기(Magisk / KernelSU / APatch)에서 ADB 없이 `uid=0`으로 직접 실행.

## 주요 기능

- **오디오 튜닝:** JBL / BOSE / Harman Kardon(스마트·음악·비디오·음성 시나리오 + 7밴드 EQ) / 밸런스 4가지 모드, 10밴드 세부 EQ(80 Hz - 20 kHz), 프리앰프, 좌우 밸런스, 다이나믹 라우드니스, 출력 기기별 자동 프로필 저장.
- **미리듣기 및 EQ 커뮤니티:** 내장 미리듣기 트랙(적용 전/후 비교 및 블라인드 테스트 연동), 프리셋 공유(`VXEQ1-...`), 브랜드·모드별 필터, 멀티 기기 좋아요 동기화, 기기 모델명이 표시되는 댓글.
- **유틸리티:** 실시간 비주얼라이저, 취침 타이머, 스피커 테스트 랩, 오디오 부스터, 홈 화면 위젯, 빠른 설정 타일.
- **다운로더 및 Live Photo:** YouTube(최대 4K, `yt-dlp` + FFmpegKit), TikTok, Douyin, Bilibili, Facebook, Instagram 지원 및 Vivo/Xiaomi Live Photo 생성·편집.

## 소스에서 빌드

```bash
git clone https://github.com/GiangDio/Vexel.git
cd Vexel
./gradlew assembleRelease
```

## 라이선스

**GNU General Public License v3.0 (GPL-3.0)** 라이선스로 배포됩니다. 자세한 내용은 [LICENSE](../LICENSE)를 확인하세요.
