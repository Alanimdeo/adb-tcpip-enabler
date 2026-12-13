# ADB TCPIP 스펙 — ADB TCP Port Enabler

> 이 문서는 기존 `REQUIREMENTS.md`(요구사항), `IMPLEMENTATION_PLAN.md`(구현 계획),
> `TOOLS.md`(개발 도구)를 합쳐 만든 단일 스펙이다. 내용이 겹치는 부분은 한 번으로
> 정리했고, 문서 간에 결정이 달라진 항목은 구현 계획의 확정 사항을 우선한다(§1.4).
> 원본 세 문서는 이 문서로 대체한다.

## 목차

1. 개요
2. 기능 요구사항 (FR-01 ~ FR-08)
3. 화면 구성
4. 아키텍처 / 구현 설계
5. 비기능 요구사항
6. 인수 조건
7. 개발 환경 / 툴체인
8. 검증 계획
9. 범위 제외 / 가정 / 미결정 사항
10. 부록

---

## 1. 개요

### 1.1 목적

USB 디버깅이나 Wi-Fi 디버깅을 설정 화면에서 켜지 않은 Android 기기에서, 기기 내부의
루트 셸을 이용해 ADB TCP 포트를 여는 안드로이드 앱을 만든다.

호스트에서 실행하는 `adb tcpip <port>` 명령은 실제로 기기 안의 adbd에게 TCP 리스닝 포트
속성을 설정하고 adbd를 재시작하라는 취지이다. 루트 권한이 있으면 호스트 연결 없이 기기
안에서 같은 작업을 수행할 수 있다.

앱이 수행하는 핵심 동작은 다음과 같다.

```sh
stop adbd
setprop service.adb.tcp.port <port>
start adbd
```

### 1.2 확정 사항 요약

| 항목 | 확정 내용 |
|---|---|
| 앱 라벨 | `ADB TCPIP` |
| 패키지명 (applicationId) | `dev.imdeo.adb_tcpip` |
| 언어 / UI | Kotlin + Jetpack Compose (Material3), UI 다국어 지원 (기본 한국어, 영어) |
| 최소 버전 | minSdk 26 (Android 8.0), compile/target SDK 36 |
| 프로젝트 구성 | Gradle 단일 모듈 `:app`, 단일 Activity + ViewModel(`StateFlow`) |
| 포트 닫기 (FR-06) | **MVP 포함** |
| 재부팅 후 유지 | 토글 스위치로 선택 가능. 1차 구현은 `persist.adb.tcp.port` 속성만 사용 |
| 네트워크 인터페이스 | 선택 기능 **없음**. 발견되는 모든 IPv4 주소를 접속 안내로 표시 (방화벽 제한도 없음) |
| 루트 확인 타임아웃 | 자동 확인 10초 / 명시적 요청(버튼) 60초 |
| 루트 경로 | 표준 `su` 직접 승인. Zygisk+Vector 경유에는 의존하지 않음 |
| 테스트 책임 | 로컬 빌드·단위테스트까지 구현하고, 실기기 인수 테스트는 사용자가 수행 |
| 릴리스 서명 | 공용 릴리스 키 (`~/.android/signing/`, 다른 프로젝트와 공유), §7.5 |

### 1.3 범위

- 이 앱은 루트 권한이 이미 부여된 기기 또는 루트 관리자(Magisk, KernelSU, APatch 등)의
  승인을 받을 수 있는 기기에서 동작한다.
- 루트 권한이 없으면 포트 열기 화면을 보여주지 않고, 루트 권한을 요청하는 화면을 먼저
  보여준다.
- 루트 권한이 확인되면 포트 번호 입력 화면(열기/닫기, 재부팅 유지 토글 포함)을 보여준다.
- 기본 포트는 `5555`이다.

범위에 포함되지 않는 것 (§9에 상세):

- 기기를 루팅하거나 루트 관리자를 설치하는 기능
- Android 설정 화면에서 USB/Wi-Fi 디버깅을 대신 켜는 기능
- 호스트 PC에서 `adb connect`를 대신 실행하는 기능
- 특정 인터페이스만 열기 위한 선택 UI 및 방화벽(iptables/ip6tables) 제한
- 1차 구현에서 BOOT_COMPLETED 리시버 / 부트 스크립트 (§4.3)

### 1.4 통합 시 정리한 충돌·변경 사항

요구사항 문서의 미결정/제안 항목 중 구현 계획에서 확정된 것들을 아래와 같이 확정한다.

| 항목 | 요구사항 문서 | 이 스펙의 확정 내용 |
|---|---|---|
| 대상 Android 버전 | 제안: API 26 이상 검토 | minSdk 26, compile/target SDK 36으로 확정 |
| 포트 닫기 (FR-06) | MVP 이후 선택, 포함 여부 미결정 | **MVP 포함** (§2 FR-06) |
| 재부팅 후 자동 열기 | MVP 범위에서 제외할지 미결정 | 토글로 선택 가능하게 포함. 1차는 `persist.adb.tcp.port`만 사용 (§2 FR-07) |
| 구현 기술 / UI 방식 | Kotlin 가정, UI 방식은 별도 설계에서 결정 | Kotlin + Compose(Material3), 단일 Activity + ViewModel |
| 루트 타임아웃 | 예: 10초 내외 | 자동 확인 10초 / 명시적 요청 60초 |
| 루트 솔루션 | 무엇을 기준으로 할지 미결정 | 표준 `su`를 제공하는 루트 솔루션 (Magisk/KernelSU/APatch 등). Zygisk+Vector 경유에 의존하지 않음 |
| 릴리스 서명 | (없음) | 공용 릴리스 키 사용으로 확정 (2026-12-12), §7.5 |

### 1.5 사용자 흐름

```text
앱 실행
  -> 루트 권한 확인
     -> 권한 없음: 루트 권한 요청 화면
             -> 요청/승인: 포트 입력 화면
             -> 거절/루트 없음: 사유 표시 + 다시 시도
     -> 권한 있음: 포트 입력 화면
             -> 포트 입력 + [TCP 포트 열기]
                     -> adbd 재시작 -> 리스닝 검증 -> 성공/실패 표시
             -> [TCP 포트 닫기]
                     -> adbd 재시작(persist 포함 정리) -> 검증 -> 성공/실패 표시
```

---

## 2. 기능 요구사항

### FR-01 루트 권한 확인

- 앱은 실행 시점에 기기 내부에서 `su`를 실행해 루트 권한 여부를 확인한다.
- 확인 방법은 `su -c id` 실행 결과로 `uid=0(root)`를 확인하는 것을 기준으로 한다.
- 실행 중 화면이 다시 활성화되거나 사용자가 재확인을 요청하면 루트 상태를 다시 확인한다.
  루트 권한이 취소된 기기에서는 포트 열기/닫기 버튼을 실행할 수 없어야 한다.
- 자동 확인은 10초, 사용자가 `루트 권한 요청` 버튼을 누른 명시적 요청은 루트 관리자
  다이얼로그 응답 시간을 고려해 60초를 타임아웃으로 둔다.
- 확인 결과는 최소한 다음 상태로 구분해 처리한다.
  - `granted`: `su` 실행 성공, 출력에 `uid=0` 포함
  - `denied`: `su`는 있으나 사용자가 루트 관리자에서 거절하거나 권한이 없는 경우
    (exit code가 0이 아니거나 거절 문구가 포함됨. 루트 관리자마다 문구가 다르므로
    "permission denied" 등 대표 문구 + exit code 휴리스틱을 함께 사용)
  - `unavailable`: `su` 바이너리가 없거나 실행 자체가 불가능한 경우 (`IOException` 등)
  - `timeout`: 제한 시간 안에 결과를 받지 못한 경우
- Android 앱은 스스로 루트 권한을 부여할 수 없다. 실제 권한 부여는 기기에 설치된 루트
  관리자(Magisk, KernelSU, APatch 등)의 시스템 다이얼로그 또는 정책에 의해 결정된다.

### FR-02 루트 권한 요청 화면

루트 권한이 없는 상태에서는 포트 입력 화면 대신 이 화면을 보여준다.

화면에 포함되어야 하는 요소:

- 제목: 예를 들어 `루트 권한이 필요합니다`
- 설명:
  - 이 앱이 루트 권한을 필요로 하는 이유: USB/Wi-Fi 디버깅 설정 없이
    `service.adb.tcp.port` 속성을 설정하고 adbd를 재시작하기 위해서이다.
  - 루트 권한 사용 범위: 기기 내부에서 adbd 포트 설정에만 사용하며, 루트 셸을 외부로
    전송하지 않는다.
- 버튼: `루트 권한 요청`
  - 누르면 `su` 확인을 다시 실행한다. 루트 관리자 다이얼로그가 필요한 기기에서는 그
    다이얼로그가 표시된다.
  - 승인되면 포트 입력 화면으로 이동한다.
  - 거절되면 이 화면에 남아 거절 사유를 표시하고 다시 요청할 수 있게 한다.
  - `su`가 없어서 요청 자체가 불가능한 경우, 해당 사유와 "루팅된 기기에서만 사용할 수
    있습니다"라는 안내를 표시한다.
- 보조 액션: `상태 다시 확인`
  - 루트 관리자에서 이미 승인한 뒤 앱으로 돌아온 경우, 다이얼로그 재표시 없이 상태만
    다시 확인해 포트 입력 화면으로 이동할 수 있어야 한다. (내부적으로는 `su` 재실행이므로,
    관리자가 이미 승인해 둔 경우에만 다이얼로그 없이 확인된다.)

루트 권한이 없는 상태에서는 포트 번호 입력 칸과 포트 열기/닫기 버튼을 표시하면 안 된다.

### FR-03 포트 입력 화면

루트 권한이 확인된 상태에서는 이 화면을 보여준다.

화면에 포함되어야 하는 요소:

- 상태 표시: `루트 권한 확인됨`과 같이 현재 루트 상태를 알 수 있는 문구. 현재 adbd 상태
  카드도 함께 표시한다.
- 포트 번호 입력 칸:
  - 기본값은 `5555`가 입력되어 있어야 한다.
  - 숫자 키패드로 입력할 수 있어야 한다.
  - 입력값 검증:
    - 빈 값이 아니어야 한다.
    - 숫자로만 이루어져야 한다.
    - `1` 이상 `65535` 이하의 범위여야 한다.
    - 유효하지 않은 값이면 입력 칸 아래에 오류 문구를 표시하고 포트 열기 버튼을
      비활성화한다.
- 버튼: `TCP 포트 열기`
  - 포트 번호가 유효할 때만 활성화된다.
  - 누르면 FR-04의 열기 동작을 실행한다.
- 버튼: `TCP 포트 닫기` (FR-06)
- 재부팅 유지 토글 (FR-07)
- 보안 안내 문구:
  - "TCP ADB가 열려 있는 동안에는 신뢰할 수 있는 네트워크에서만 사용하세요."

### FR-04 TCP 포트 열기 실행

- `TCP 포트 열기` 버튼을 누르면 기기 내부 루트 셸에서 아래 순서로 실행한다.

```sh
stop adbd
setprop service.adb.tcp.port <port>
# 재부팅 유지 토글이 켜져 있으면:
setprop persist.adb.tcp.port <port>
start adbd
```

- `<port>`에는 사용자가 입력한 문자열을 그대로 넣지 않는다. 입력값을 정수로 변환하고
  범위를 검증한 뒤 그 정수만 명령에 사용한다. 셸 인젝션을 방지하기 위함이다.
- 각 단계를 개별 `su -c` 호출로 실행해 단계별 exit code를 구분한다. 실패 단계는
  `STOP / SET_PROP / START / VERIFY`로 구분해 표시한다.
- `stop adbd`가 성공한 뒤 `setprop`이 실패하면, 원래 모드로 복구하려고 `start adbd`를
  best-effort로 한 번 더 시도한다.
- 실행 중에는:
  - 버튼을 비활성화해 중복 실행을 막는다.
  - `TCP 포트를 여는 중...`과 같은 진행 상태(중지 → 속성 설정 → 시작 → 검증)를 표시한다.
  - UI 스레드를 차단하지 않는다.
- 각 단계의 종료 코드와 표준 출력/표준 오류를 수집해 실패 시 원인 표시와 상세 로그에
  사용할 수 있어야 한다.
- `stop adbd`는 기존 USB ADB 세션을 끊을 수 있다. 앱 자체는 기기 내부에서 실행되므로
  세션 단절이 동작을 막아서는 안 되며, 이 사실을 화면 안내 또는 결과 문구에 반영할 수 있다.
- 실행에는 타임아웃을 둬야 한다. 타임아웃 시 UI가 멈춘 상태로 남지 않고 실패로 처리한다.

### FR-05 결과 검증 및 표시

열기 실행 후에는 성공으로 단정하기 전에 다음을 확인한다 (폴링으로 확인).

- `getprop service.adb.tcp.port`의 값이 요청한 포트와 일치하는지
- `getprop init.svc.adbd`가 `running`인지
- 리스닝 소켓 확인 명령(`ss -ltn` 또는 `netstat -ltn` 중 사용 가능한 것)으로 해당 포트가
  리스닝 중인지

단, `ss`/`netstat`가 모두 기기에 없는 경우에만 리스닝 소켓 확인을 생략할 수 있다. 이
경우에도 속성값과 adbd 실행 상태가 모두 맞으면 성공으로 표시하되, 호스트에서의 실제
접속으로 최종 확인할 것을 안내한다.

결과 표시:

- 성공 시:
  - 열린 포트 번호를 표시한다.
  - 호스트에서 접속하는 방법인 `adb connect <기기IP>:<포트>` 형태의 안내를 표시한다.
  - 기기의 IPv4 주소(Wi-Fi/이더넷/모바일 등)를 자동으로 찾아 접속 안내에 사용한다.
    인터페이스가 여러 개이면 목록으로 보여준다 (FR-08).
- 실패 시:
  - 어느 단계에서 실패했는지(중지, 속성 설정, 시작, 검증)를 구분해 표시한다.
  - 수집한 오류 출력과 종료 코드를 상세 정보로 확인할 수 있어야 한다 (펼침 로그 + 로그 복사).
  - OEM 기기에서 `start adbd` 후에도 adbd가 `stopped` 상태로 남는 경우를 실패로 처리해야
    하며(검증 폴링 타임아웃 후 실패 표시), 이 경우 "이 기기에서는 adbd 자동 시작이 USB
    디버깅 설정에 묶여 있을 수 있습니다" 취지의 안내를 제공한다.
- 실패해도 앱이 종료되거나 루트 확인 상태가 잘못 초기화되어서는 안 된다.

### FR-06 TCP 포트 닫기 (MVP 포함)

- 루트 셸에서 아래를 실행해 TCP 리스닝을 닫는다.

```sh
stop adbd
setprop service.adb.tcp.port -1
setprop persist.adb.tcp.port -1
start adbd
```

- 닫은 뒤에는 속성값과 리스닝 상태를 다시 확인해 표시한다: 두 속성값이 모두 `-1`이고
  해당 포트가 리스닝 중이지 않은지 확인한다.
- 닫으면 재부팅 유지 토글도 OFF가 되고 영속 속성이 정리된다.
- 닫기 버튼은 현재 포트가 열려 있는 것으로 확인될 때(속성값이 유효한 포트이거나 검증
  성공 상태일 때) 활성화한다.

### FR-07 재부팅 유지 토글

- 재부팅 후에도 TCP 포트를 유지할지를 토글 스위치로 선택할 수 있게 한다.
- 1차 구현은 `persist.adb.tcp.port` 속성만 사용한다. BOOT_COMPLETED 리시버나
  `/data/adb/service.d` 부트 스크립트는 포함하지 않는다.
- 토글 상태의 진실원천은 기기 속성이다. 앱 시작 시(또는 재확인 시) `persist.adb.tcp.port`
  값을 읽어 토글 상태를 동기화하고, 로컬 저장값과 다르면 기기 속성을 우선한다.
- 토글 설정 자체는 프로세스 재실행에 대비해 `SharedPreferences`에 저장한다.
- 주의: `persist.adb.tcp.port`만으로 재부팅 자동 시작이 되지 않는 기기가 있을 수 있다.
  §8.2의 사용자 시험 결과 그렇게 판명되면 BOOT_COMPLETED 리시버 추가를 별도 범위
  조정으로 검토한다 (§9).

### FR-08 접속 안내 주소 표시

- 인터페이스 선택 UI와 방화벽 제한은 구현하지 않는다.
- `NetworkInterface` 열거로 up 상태의 non-loopback IPv4 인터페이스를 모두 찾아
  Wi-Fi / 모바일 / 이더넷 / 기타 라벨을 붙여 목록 표시한다. 정렬 우선순위는
  Wi-Fi > 이더넷 > 모바일 > 핫스팟 > 기타로 한다.
- 성공 시 주소마다 `adb connect <IP>:<포트>` 안내와 복사 버튼을 제공한다.
- 모바일 네트워크 주소가 있으면 통신사 NAT 뒤라 LAN 호스트에서 닿지 않을 수 있음을 경고
  문구로 표시한다.
- 참고: adbd는 전체 인터페이스(`*:port`)에 바인딩되므로, 안내 목록은 접속 대상을
  알려주는 용도이며 특정 인터페이스만 여는 기능은 아니다.

---

## 3. 화면 구성

단일 Activity + ViewModel(`StateFlow`) 구조. 화면 상태는 다음과 같다.

| 상태 | 표시 조건 | 주요 요소 |
|---|---|---|
| 확인 중 (Checking) | 앱 실행 직후 루트 확인 중 | 진행 표시 |
| 루트 권한 요청 (RootRequired) | 루트 없음/거절/사용 불가/타임아웃 | 이유 설명, 사유별 안내 문구, `루트 권한 요청` 버튼, `상태 다시 확인` 액션. 포트 입력 칸과 열기/닫기 버튼은 표시하지 않음 |
| 메인 (PortInput) | 루트 확인 완료 | 루트 상태와 현재 adbd 상태 카드, 포트 입력 칸(기본값 `5555`, 실시간 검증), 재부팅 유지 토글, `TCP 포트 열기` / `TCP 포트 닫기` 버튼, 보안 안내, 주소 목록 |
| 실행 중 (Opening/Closing) | 열기/닫기 명령 실행 중 | 단계별 진행 표시(중지 → 속성 설정 → 시작 → 검증), 버튼 비활성화로 중복 실행 방지 |
| 결과 (Result) | 실행/검증 완료 | 성공 시 열린 포트와 주소별 접속 안내+복사 버튼. 실패 시 실패 단계, 오류 코드를 포함한 펼침 로그, 로그 복사 버튼 |

- 실행 중 화면이 다시 활성화되거나 사용자가 재확인을 요청하면 루트 상태를 다시 확인한다.
  단, 확인이 진행 중일 때는 중복 실행을 막아 루트 관리자 다이얼로그가 반복 표시되는
  루프를 방지한다.
- 실패해도 앱이 종료되거나 루트 확인 상태가 잘못 초기화되지 않아야 하며, 사용자가 다시
  시도할 수 있어야 한다.
- UI 문구는 `res/values/strings.xml`(한국어 기본)과 `res/values-<locale>/strings.xml` 로케일
  리소스로 제공한다. 현재 영어(`values-en`)를 지원하며, Android 13+ 앱별 언어 선택은
  `res/xml/locales_config.xml`에 등록한다.

---

## 4. 아키텍처 / 구현 설계

### 4.1 루트 실행 계층

- 표준 `su -c <command>` 실행. 단계마다 종료 코드(exit code), 표준 출력(stdout), 표준
  오류(stderr)를 수집할 수 있어야 한다.
- stdout/stderr를 비동기로 drain해 파이프가 차서 프로세스가 멈추는 상황을 방지한다.
  실행은 UI 스레드가 아닌 IO 디스패처(coroutine)에서 수행한다.
- 타임아웃 시 프로세스를 강제 종료(`destroyForcibly`)하고 실패로 처리한다. 자동 확인은
  10초, 사용자가 `루트 권한 요청` 버튼을 누른 명시적 요청은 관리자 다이얼로그 응답 시간을
  고려해 60초로 둔다.
- 루트 확인 판정 기준(`su -c id` 결과): FR-01 참조.
- 관련 파일: `root/RootShellExecutor.kt`, `root/RootChecker.kt`

### 4.2 포트 열기 / 닫기 제어

- 열기(FR-04): `stop adbd` → `setprop service.adb.tcp.port <port>` → (토글 ON 시)
  `setprop persist.adb.tcp.port <port>` → `start adbd` → 검증 폴링 (FR-05).
- 닫기(FR-06): `stop adbd` → 두 속성 모두 `-1` → `start adbd` → 검증.
- 각 단계를 개별 `su -c` 호출로 실행해 단계별 exit code를 구분한다. 실패 단계는
  `STOP / SET_PROP / START / VERIFY`로 구분해 표시한다.
- `stop adbd` 성공 후 `setprop` 실패 시 `start adbd` 복구 best-effort 1회 (FR-04).
- `ss`/`netstat`가 모두 없는 기기에서만 리스닝 확인을 생략한다 (FR-05).
- `<port>`에는 검증된 `Int` 값만 전달한다. 사용자 입력 원본 문자열을 셸에 그대로 넣지
  않는다 (명령 주입 방지).
- 포트 검증: 빈 값, 숫자가 아닌 문자, `1` 미만, `65535` 초과는 오류 문구를 표시하고
  실행 버튼을 비활성화한다. 유효하지 않은 값으로는 셸 명령을 실행하지 않는다. 기본값은
  `5555`이며 숫자 키패드로 입력할 수 있게 한다.
- 관련 파일: `domain/PortValidator.kt`, `domain/AdbTcpController.kt`
  (리스닝 포트 파싱은 `domain/ListeningPorts.kt`)

### 4.3 재부팅 유지 설계

FR-07 참조. 1차 구현은 `persist.adb.tcp.port`만 사용하고, BOOT_COMPLETED 리시버나 부트
스크립트는 포함하지 않는다. 토글의 진실원천은 기기 속성, 로컬 백업은
`SharedPreferences` (`data/PreferencesStore.kt`).

### 4.4 네트워크 인터페이스

FR-08 참조. 관련 파일: `network/InterfaceCatalog.kt`

### 4.5 파일 구조

```text
app/src/main/java/dev/imdeo/adb_tcpip/
├── MainActivity.kt
├── root/
│   ├── RootShellExecutor.kt      # su 실행, 타임아웃, 결과 수집
│   ├── RootChecker.kt            # 루트 확인 오케스트레이션
│   └── RootResultClassifier.kt   # granted/denied/unavailable/timeout 분류
├── domain/
│   ├── PortValidator.kt          # 1~65535 검증, 오류 종류 구분
│   ├── AdbTcpController.kt       # 열기/닫기 단계 실행 + 검증 폴링
│   └── ListeningPorts.kt         # ss/netstat 리스닝 포트 파싱
├── network/
│   └── InterfaceCatalog.kt       # IPv4 열거, 타입 라벨, 정렬
├── data/
│   └── PreferencesStore.kt       # 유지 토글 등 로컬 저장
└── ui/
    ├── MainViewModel.kt          # 상태머신 (StateFlow)
    └── MainScreen.kt             # Compose 화면 전부
```

---

## 5. 비기능 요구사항

- **기기 내부 동작:** 루트 명령은 기기 내부에서만 실행한다. 루트 셸이나 명령 실행 결과를
  외부 서버로 전송하지 않는다.
- **명령 주입 방지:** 포트 입력은 정수로 변환·검증한 뒤에만 셸 명령에 사용한다. 사용자가
  입력한 원본 문자열을 셸에 그대로 전달하지 않는다.
- **응답성:** 루트 확인과 포트 열기/닫기 실행은 UI를 차단하지 않으며, 타임아웃(자동 확인
  10초 / 명시적 요청 60초, 그 외 실행도 제한 시간 내외)을 초과하면 실패로 처리하고 UI를
  복구한다.
- **오프라인 동작:** 인터넷 연결 없이도 루트 확인, 포트 열기/닫기, 결과 검증이 동작해야
  한다. 호스트와의 접속은 사용자가 같은 네트워크에서 직접 수행한다.
- **오류 복구:** 루트 거절, `su` 없음, 명령 실패, 검증 실패 어떤 경우에도 앱이 비정상
  종료하지 않아야 하며, 사용자가 다시 시도할 수 있어야 한다.
- **권한 최소 사용:** 루트 권한은 adbd 포트 속성 설정과 adbd 재시작, 상태 확인에 필요한
  명령에만 사용한다.

---

## 6. 인수 조건

1. 루트 관리자로 승인된 기기에서 앱을 실행하면 포트 입력 화면이 표시되고, 포트 칸에는
   `5555`가 기본 입력되어 있다.
2. 루트 권한이 없는 기기에서 앱을 실행하면 포트 입력 화면이 표시되지 않고 루트 권한 요청
   화면이 표시된다.
3. 루트 권한 요청 화면에서 `루트 권한 요청`을 눌러 사용자가 승인하면 포트 입력 화면으로
   이동한다.
4. 사용자가 루트 권한을 거절하면 앱이 종료되지 않고, 거절 사유를 표시한 뒤 다시 요청할 수
   있다.
5. `su`가 없는 기기에서는 비정상 종료 없이 루트를 사용할 수 없다는 안내가 표시된다.
6. 빈 값, 문자, `0`, `65536`, 음수 등 유효하지 않은 포트는 오류 문구와 함께 실행 버튼이
   비활성화되며, 셸 명령이 실행되지 않는다.
7. 유효한 포트(예: 기본값 `5555`, 또는 사용자 지정 `5556`)로 열기를 실행하면 루트 셸에서
   adbd가 재시작되고, 속성값과 adbd 상태 검증을 통과한다.
8. 검증에 성공하면 화면에 열린 포트와 `adb connect <기기IP>:<포트>` 안내가 표시되며,
   호스트에서 `adb connect`로 실제 접속할 수 있다.
9. 검증에 실패하면 성공으로 표시하지 않고 실패 단계와 오류 상세를 표시한다.
10. TCP 포트를 닫으면(FR-06) 호스트에서 접속이 되지 않고, 앱 상태 표시가 닫힘으로 바뀐다.
11. 재부팅 유지 토글을 켜고 포트를 열면 재부팅 후에도 포트가 유지된다. 토글이 꺼져 있거나
    포트를 닫은 뒤 재부팅하면 자동으로 열리지 않는다. (단, `persist.adb.tcp.port`만으로
    유지되지 않는 기기는 §9의 재검토 대상)

---

## 7. 개발 환경 / 툴체인

> 아래 버전 조합은 2026-12-11에 실제 최소 프로젝트로 빌드·단위테스트·lint를 통과시켜
> 검증한 것이다. 검증 프로젝트는 `/tmp/opencode/toolchain-verify`에 있었다 (§8.1, 부록 B).

### 7.1 결론 요약 — 이 프로젝트가 쓰는 도구

| 도구 | 버전 / 위치 | 비고 |
|---|---|---|
| JDK | OpenJDK **17.0.21** (`/usr/bin/java`, 시스템 기본값) | `JAVA_HOME`은 설정하지 않음(미설정 = 시스템 JDK 17 사용). JDK 21 설치 불필요 |
| Gradle | **9.8.0**, 프로젝트 wrapper (`./gradlew`) | 시스템 `gradle` 명령은 없음/쓰지 않음. wrapper가 `~/.gradle/` 캐시 사용 |
| Android Gradle Plugin | **9.5.0** | 아래 §7.2의 built-in Kotlin 주의 참조 |
| Kotlin | AGP 9 **built-in Kotlin** + Compose 컴파일러 플러그인 **2.4.21** | 독립 `kotlinc` 없음/쓰지 않음 |
| Android SDK | `~/Android/Sdk` (`ANDROID_SDK_ROOT`/`ANDROID_HOME`) | §7.4 패키지 목록 참조 |
| SDK Platform / Build-Tools | **android-36** / **36.0.0** | 확정값 compile/target SDK 36, build-tools 36.0.0 |
| adb (platform-tools) | 패키지 **37.0.3** | 로컬 검증·호스트 접속 확인용 |
| 에뮬레이터 | 37.3.10 설치돼 있으나 **이 프로젝트 검증에 쓰지 않음** | §8.1은 로컬 빌드·단위테스트·lint까지, §8.2 실기기 인수는 사용자가 수행. AVD도 만들지 않음 |
| git | 2.53 (전역 identity 설정 완료) | |

NDK, CMake도 설치돼 있지만 이 프로젝트(순수 Kotlin, 네이티브 코드 없음)에서는 쓰지 않는다.

### 7.2 쓰지 않기로 한 것 / 주의사항

- **`org.jetbrains.kotlin.android` 플러그인 금지**: AGP 9.0부터 Kotlin이 built-in이라 이
  플러그인을 적용하면 빌드가 실패한다. `org.jetbrains.kotlin.plugin.compose`만 적용한다.
  JVM 타깃은 `compileOptions`의 Java 17 설정을 따른다(별도 `kotlin {}` 블록 없음).
- **최신 라이브러리를 그대로 쓰면 compileSdk 37을 요구한다**: 캐시에 있던 Compose BOM
  2026.09.00(compose 1.12.1), core-ktx 1.19.1, lifecycle 2.11.0은 모두 compileSdk 37
  이상을 요구해 확정값(36)과 충돌했다. compileSdk를 올리는 대신 SDK 36 호환 버전으로 핀을
  내렸다(§7.3). 이 핀을 확인 없이 올리면 `requires libraries ... to compile against
  version 37` 오류가 난다.
- **시스템 Gradle/Kotlin CLI 설치 불필요**: Android 프로젝트는 wrapper가 표준이다.
  `gradle`/`kotlinc` 명령이 없어도 정상이다.
- **`sdkmanager`는 새 `android` CLI의 셰임**: cmdline-tools 24.0부터 "deprecated" 경고를
  내며 `android sdk`로 위임하지만 기존 명령(`--list_installed`, `--install`, `--update`)은
  그대로 동작한다.
- **JDK 21 캐시는 미사용**: `~/.gradle/jdks/`의 Temurin 21은 이전 프로젝트용 프로비저닝
  잔여물이다. 이 프로젝트는 JDK 17로 검증됐다.

로컬 환경 이력(참고): cmdline-tools 11.0 → 24.0 (구버전 백업
`/tmp/opencode/cmdline-tools-11-backup`), platform-tools 37.0.0 → 37.0.3, emulator
37.3.10 설치. SDK 패키지 신규 설치는 없음.

### 7.3 검증된 버전 고정 (구현 시 그대로 복사)

루트 `build.gradle.kts`:

```kotlin
plugins {
    id("com.android.application") version "9.5.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
}
```

`app/build.gradle.kts` 요지:

```kotlin
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "dev.imdeo.adb_tcpip"
    compileSdk = 36
    buildToolsVersion = "36.0.0"
    defaultConfig {
        applicationId = "dev.imdeo.adb_tcpip"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.core:core-ktx:1.18.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    testImplementation("junit:junit:4.13.2")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
```

`gradle.properties`:

```properties
org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8
android.useAndroidX=true
kotlin.code.style=official
android.nonTransitiveRClass=true
```

### 7.4 Android SDK 패키지

설치돼 있어 추가 설치가 필요 없다. 다른 머신에서 재현할 때 필요한 최소 구성:

```sh
sdkmanager --install "platforms;android-36" "build-tools;36.0.0" "platform-tools" "cmdline-tools;latest"
```

현재 설치 상태(`sdkmanager --list_installed` 중 관련분): `platforms/android-36` 2.0.0,
`build-tools/36.0.0`, `platform-tools` 37.0.3, `cmdline-tools/latest` 24.0.0.

환경변수는 `~/.zshrc`에 이미 있다(대화형 셸 기준):

```sh
export ANDROID_SDK_ROOT=$HOME/Android/Sdk
export ANDROID_HOME=$ANDROID_SDK_ROOT
export PATH=$ANDROID_SDK_ROOT/cmdline-tools/latest/bin:$ANDROID_SDK_ROOT/platform-tools:$PATH
```

주의: 비대화형 셸에서는 `.zshrc`가 적용되지 않으므로, 필요하면 명령 실행 전에
`export ANDROID_HOME="$HOME/Android/Sdk"`를 명시한다. 프로젝트 스캐폴드 시
`local.properties`에 `sdk.dir`을 적는 방식을 권장하며, 이 파일은 git에 올리지 않는다.

### 7.5 공용 릴리스 서명 (직접 배포용)

- 위치: `~/.android/signing/` (`release.jks` + `signing.properties`, 둘 다 `600`). 레포 밖
  공용 키라 다른 프로젝트에도 같은 방식을 쓴다.
- 2026-12-12 생성, alias `imdeo`, RSA 4096, SHA-256
  `EB:62:2A:B8:D1:23:D9:37:91:DE:8B:B2:78:96:45:EF:42:14:40:22:6B:3F:0F:2B:6E:49:AA:9D:EA:54:00:23`
- 이 프로젝트는 `app/build.gradle.kts` 상단 블록이 해당 properties를 읽어 `release`에
  서명한다. 없으면 경고와 함께 unsigned로 빌드된다.
- 상세 사용법(Kotlin/Groovy DSL 스니펫, 복원 절차): `~/.android/signing/README.md`
- **백업 필수:** 키스토어와 비밀번호를 안전한 곳에 별도 보관한다. 비밀번호는 이 문서에
  적지 않는다.
- 검증: `./gradlew assembleRelease` 후 `apksigner verify --print-certs`로 지문 일치 확인.

---

## 8. 검증 계획

### 8.1 로컬 (구현 단계에서 수행)

```sh
./gradlew assembleDebug testDebugUnitTest lintDebug
```

- `assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk` 생성 (검증 프로젝트에서 약 11 MB)
- `testDebugUnitTest` → JVM 단위테스트 (아래 목록)
- `lintDebug` → lint 통과 확인, 리포트 `app/build/reports/lint-results-debug.html`

JVM 단위테스트 항목:

- 포트 검증 경계값: 빈 값, 문자, `0`, `65536`, 음수, `1`, `5555`, `65535`
- 루트 결과 분류: `uid=0` 출력, 거절 문구, `su` 없음(`IOException`), 타임아웃
- `ss -ltn` / `netstat -ltn` 파싱: `:포트` 정확 일치 판정(예: `15555`를 `5555`로 오인하지
  않음), 두 도구 모두 없을 때 검증 생략 조건
- 인터페이스 분류·정렬: 이름 접두사 기준 타입 판정, loopback/link-local 제외
- 가짜(Fake) 실행기로 열기/닫기 단계 흐름: 단계 실패 시 중단, `setprop` 실패 시 복구 시작
  시도, 유지 토글 ON/OFF에 따른 persist 속성 적용 여부, 닫기 시 토글 OFF 전이

`lint` 통과, `assembleDebug`로 설치용 APK 생성까지 수행한다. 이 단계에서는 실기기에
설치하지 않는다.

### 8.2 실기기 인수 테스트 (사용자 수행)

테스트 기기: DirtyFrag + KernelSU (앱에 직접 루트 승인하는 경로 사용).

1. **권한 흐름**
   - 루트 미승인 상태로 실행하면 요청 화면만 표시되는지 확인
   - 거부하면 앱이 종료되지 않고 사유를 표시한 뒤 다시 요청할 수 있는지 확인
   - KernelSU에서 승인하면 포트 화면으로 이동하는지 확인
   - `su`가 없는 경우(에뮬레이터 등으로 대체 가능)는 비정상 종료 없이 안내 문구가
     표시되는지 확인
2. **포트 동작**
   - 빈 값/문자/`0`/`65536` 입력 시 오류 문구와 함께 버튼 비활성화, 셸 명령이 실행되지
     않는지 확인
   - 기본값 `5555` 및 사용자 지정 포트(예: `5556`)로 열기 실행 후 속성값·adbd 상태 검증
     통과 확인
   - 호스트 PC에서 `adb connect <기기IP>:<포트>`로 실제 접속하고 `adb devices`에 보이는지
     확인
   - 닫기 후 호스트에서 접속이 되지 않는지, 앱 상태 표시가 닫힘으로 바뀌는지 확인
   - 검증에 실패하는 조건에서는 성공으로 표시하지 않고 실패 단계와 오류 상세가
     표시되는지 확인
3. **재부팅 유지**
   - 유지 토글 ON으로 연 뒤 재부팅하고, 앱을 열지 않고 호스트에서 `adb connect` 재접속
     시도
   - 유지 토글 OFF 상태이거나 닫은 뒤 재부팅하면 자동으로 열리지 않는지 확인

실패 사례가 있으면 앱 상세 로그 복사 버튼으로 수집한 로그(명령, exit code, stdout/stderr)를
전달받아 원인을 수정한다.

---

## 9. 범위 제외 / 가정 / 미결정 사항

범위에서 제외한 것:

- 기기 루팅 기능, Android 설정 화면의 USB/Wi-Fi 디버깅을 대신 켜는 기능, 호스트 PC에서
  `adb connect`를 대신 실행하는 기능
- 특정 인터페이스만 열기 위한 선택 UI 및 방화벽(iptables/ip6tables) 제한
- 제외(1차): BOOT_COMPLETED 리시버, KernelSU/Magisk 부트 스크립트
  (`persist.adb.tcp.port`로 재부팅 유지가 안 되는 기기에서만 재검토)
- 제외: Zygisk+Vector 경유 권한 획득 (표준 `su` 직접 승인으로 `uid=0`을 얻지 못하는
  경우에만 재검토)

가정:

- 루트 솔루션은 표준 `su` 바이너리를 제공하는 것(Magisk, KernelSU, APatch 등)을 가정한다.
- adbd의 속성 처리와 init 서비스 시작 정책은 Android 버전·OEM마다 다를 수 있다.
- 대상 기기에 따라 IP 표시와 안내 문구가 달라질 수 있다.

미결정:

- 메뉴얼, 앱 아이콘. 첫 릴리스 전에 확정한다.

재검토 트리거:

- `persist.adb.tcp.port`로 재부팅 유지가 안 되는 기기가 §8.2 시험에서 확인되면
  BOOT_COMPLETED 리시버 추가를 별도 범위 조정으로 검토한다.
- 표준 `su` 직접 승인으로 `uid=0`을 얻지 못하는 경우에만 Zygisk+Vector 경유를 재검토한다.

---

## 10. 부록

### A. 핵심 실행 명령

앱이 루트 셸에서 실행하는 명령은 아래와 같다.

```sh
# 루트 확인
su -c id

# 포트 열기 (예: 5555, 재부팅 유지 토글 ON인 경우 persist 속성 추가)
stop adbd
setprop service.adb.tcp.port 5555
start adbd

# 포트 닫기
stop adbd
setprop service.adb.tcp.port -1
setprop persist.adb.tcp.port -1
start adbd

# 검증
getprop service.adb.tcp.port
getprop init.svc.adbd
ss -ltn
```

호스트에서는 아래로 접속한다.

```sh
adb connect <기기IP>:5555
adb devices
```

### B. 툴체인 검증 증거 (2026-12-11)

검증 프로젝트 `/tmp/opencode/toolchain-verify`(패키지명·SDK 설정·의존성은 §7.3과 동일,
`MainActivity`에 Compose `Text`만 있는 최소 앱)에서 확인:

- `assembleDebug`: **BUILD SUCCESSFUL**, APK 생성
- `testDebugUnitTest`: 테스트 1개 실행, failures/errors 0
- `lintDebug`: **BUILD SUCCESSFUL**

실행 환경: JDK 17.0.21, `JAVA_HOME` 미설정.

### C. 문서 통합 대조표

| 기존 문서 | 이 스펙에서의 위치 |
|---|---|
| `REQUIREMENTS.md` §1 개요·범위 | §1.1, §1.3, §9 |
| `REQUIREMENTS.md` §2 사용자 흐름 | §1.5 |
| `REQUIREMENTS.md` §3 FR-01~FR-05 | §2 FR-01~FR-05 (구현 계획의 확정 내용 반영) |
| `REQUIREMENTS.md` §3 FR-06 포트 닫기 | §2 FR-06 (MVP 포함으로 확정) |
| `REQUIREMENTS.md` §4 화면 구성 | §3 |
| `REQUIREMENTS.md` §5 비기능 요구사항 | §5 |
| `REQUIREMENTS.md` §6 인수 조건 | §6 (닫기·재부팅 유지 항목 추가) |
| `REQUIREMENTS.md` §7 가정 및 미결정 | §1.2 확정 사항, §9 |
| `REQUIREMENTS.md` §8 핵심 실행 명령 | 부록 A |
| `IMPLEMENTATION_PLAN.md` §1 확정 사항 | §1.2, §1.4 |
| `IMPLEMENTATION_PLAN.md` §2 루트 실행 계층 | §2 FR-01, §4.1 |
| `IMPLEMENTATION_PLAN.md` §3 포트 열기/닫기·검증 | §2 FR-03~FR-06, §4.2 |
| `IMPLEMENTATION_PLAN.md` §4 재부팅 유지 | §2 FR-07, §4.3 |
| `IMPLEMENTATION_PLAN.md` §5 접속 안내 주소 | §2 FR-08, §4.4 |
| `IMPLEMENTATION_PLAN.md` §6 UI 구성 | §3 |
| `IMPLEMENTATION_PLAN.md` §7 파일 구조 | §4.5 |
| `IMPLEMENTATION_PLAN.md` §8 검증 계획 | §8 |
| `IMPLEMENTATION_PLAN.md` §9 제외/미결정 | §9 |
| `TOOLS.md` §1~§3 도구 요약·주의·이력 | §7.1, §7.2 |
| `TOOLS.md` §4 버전 고정 | §7.3 |
| `TOOLS.md` §5 SDK 패키지 | §7.4 |
| `TOOLS.md` §6 로컬 검증 명령 | §8.1 |
| `TOOLS.md` §7 검증 증거 | 부록 B |
| `TOOLS.md` §8 공용 릴리스 서명 | §7.5 |
