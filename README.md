# ADB TCPIP

**USB/Wi-Fi 디버깅을 켜지 않고, 루트 셸로 adbd의 TCP 포트를 여는 Android 앱**

호스트에서 실행하는 `adb tcpip <port>`는 사실 기기 안의 adbd에게 TCP 리스닝 포트를
설정하고 재시작하라는 명령입니다. 이 앱은 루트 권한으로 같은 일을 기기 안에서 직접
수행합니다. Android 설정에서 디버깅을 켤 수 없는 상황이나, 자동화·반복 작업에서
`adb connect`만으로 접속하고 싶을 때 사용합니다.

```sh
stop adbd
setprop service.adb.tcp.port 5555
start adbd
```

## 기능

- **루트 권한 확인** — `su -c id`로 `uid=0`을 확인하고, 거절·`su` 없음·타임아웃을 구분해 안내
- **포트 열기/닫기** — 기본 포트 `5555`, 1~65535 검증 후에만 실행 (셸 인젝션 방지)
- **결과 검증** — `service.adb.tcp.port` 속성, `init.svc.adbd` 상태, `ss`/`netstat` 리스닝 확인
- **재부팅 유지 토글** — `persist.adb.tcp.port` 설정 (기기 속성이 진실 원천)
- **접속 안내** — 기기의 IPv4 주소를 Wi-Fi/이더넷/모바일로 분류해 `adb connect <IP>:<포트>` 표시·복사
- **실패 진단** — 실패 단계(`STOP`/`SET_PROP`/`START`/`VERIFY`)와 exit code, stdout/stderr 로그 복사
- **다국어 UI** — 한국어, English (Android 13+ 앱별 언어 선택 지원)

## 요구 사항

- **루트 권한** — 표준 `su`를 제공하는 루트 관리자(Magisk, KernelSU, APatch 등)의 승인 필요.
  이 앱은 기기를 루팅하거나 디버깅 설정을 대신 켜지 않습니다.
- Android 8.0 (API 26) 이상
- 호스트: `adb`가 설치된 같은 네트워크의 PC

## 사용법

1. 앱을 실행하고 루트 관리자 다이얼로그에서 **허용**합니다.
2. 포트 번호를 입력하고(기본 `5555`, 재부팅 유지가 필요하면 토글 ON) **TCP 포트 열기**를 누릅니다.
3. 성공하면 표시되는 주소로 호스트에서 접속합니다.

```sh
adb connect 192.168.0.23:5555
adb devices
```

포트를 닫으려면 앱에서 **TCP 포트 닫기**를 누릅니다. 두 속성이 `-1`로 정리되고 adbd가
재시작됩니다.

> **보안:** TCP ADB가 열려 있는 동안에는 신뢰할 수 있는 네트워크에서만 사용하세요.
> 같은 네트워크의 누구든 접속을 시도할 수 있습니다. 사용 후에는 포트를 닫는 것을 권장합니다.

## 빌드

JDK 17과 Android SDK(platform 36, build-tools 36.0.0)가 필요합니다.

```sh
./gradlew assembleDebug            # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest        # JVM 단위 테스트
./gradlew lintDebug                # lint
./gradlew installDebug             # 연결된 기기에 설치
```

`ANDROID_HOME`이 설정돼 있지 않다면 `local.properties`에 SDK 경로를 적습니다
(이 파일은 커밋되지 않습니다).

```properties
sdk.dir=/home/<user>/Android/Sdk
```

릴리스 빌드는 레포 밖의 공용 서명 키(`~/.android/signing/signing.properties`)가 있을 때만
서명되고, 없으면 경고와 함께 unsigned로 빌드됩니다.

## 구조

```text
app/src/main/java/dev/imdeo/adb_tcpip/
├── MainActivity.kt
├── root/       # su 실행, 타임아웃, granted/denied/unavailable/timeout 분류
├── domain/     # 포트 검증, 열기/닫기 단계 실행, 리스닝 포트 파싱
├── network/    # IPv4 인터페이스 열거·분류·정렬
├── data/       # 재부팅 유지 토글 로컬 저장
└── ui/         # 단일 Activity + ViewModel(StateFlow) + Compose 화면
```

## 문서

- [SPEC.md](SPEC.md) — 요구사항, 아키텍처, 인수 조건, 툴체인, 검증 계획

## 알려진 제한

- `persist.adb.tcp.port`만으로 재부팅 유지가 되지 않는 기기가 있습니다. 이 경우
  `BOOT_COMPLETED` 리시버는 아직 포함되어 있지 않습니다.
- 일부 OEM 기기에서는 `start adbd` 후에도 adbd가 `stopped`로 남을 수 있습니다. 앱은 이를
  실패로 표시하고 USB 디버깅 설정을 안내합니다.
- 특정 인터페이스만 열거나 방화벽으로 제한하는 기능은 없습니다. adbd는 모든 인터페이스에
  바인딩됩니다.

## 라이선스

라이선스 파일이 아직 없습니다.
