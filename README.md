# z2roN_PowerAndroid v0.1.1 - PC 전원 켜기·끄기 (안드로이드)

PC 이름·MAC·IP 를 등록하고 스위치로 켜기(Wake-on-LAN, 폰이 직접 신호 전송) / 끄기(Windows 의 z2roN_Power v0.2.0+ 서버에 요청).
- 상태: IP 로 연결 확인(8초마다). 같은 공유기 Wi-Fi 에서만 동작.
- 서버에서 PC 목록 가져오기, 백업(공유/클립보드)·복원(붙여넣기).
- 요구: Android 7.0(API 24) 이상.

## 빌드 (APK)
1. 폴더를 GitHub 저장소에 올리면 Actions(.github/workflows/build.yml)가 APK 를 만듭니다. (Actions → Build APK → Artifacts)
2. 또는 Android Studio 에서 폴더를 열어 Build → Build APK.

## 버전 기록
- v0.1.1 외부 접속 모드 추가(서버 설정에서 켜기·상태 확인도 서버 경유, DDNS 주소:포트 사용)
- v0.1.0 최초 버전 (Java/Android, 실제 빌드·실행은 하지 못함)

Product by z2roN
