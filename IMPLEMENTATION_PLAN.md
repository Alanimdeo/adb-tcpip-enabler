# ADB TCPIP 구현 계획

> 기준 문서: `REQUIREMENTS.md` (FR-01 ~ FR-06, 인수 조건 §6)
> 이 문서는 구현 착수 전에 확정한 사항만 정리한 것이며, 미결정 사항은 §9에 명시한다.

## 1. 확정 사항 요약

| 항목 | 확정 내용 |
|---|---|
| 앱 라벨 | `ADB TCPIP` |
| 패키지명 (applicationId) | `dev.imdeo.adb_tcpip` |
| 언어 / UI | Kotlin + Jetpack Compose (Material3) |
| 최소 버전 | minSdk 26 (Android 8.0), compile/target SDK 36 |
| 프로젝트 구성 | Gradle 단일 모듈 `:app`, 단일 Activity |
| 포트 닫기 (FR-06) | **MVP 포함** |
| 재부팅 후 유지 | 토글 스위치로 선택 가능. 1차 구현은 `persist.adb.tcp.port` 속성만 사용 |
| 네트워크 인터페이스 | 선택 기능 **없음**. 발견되는 모든 IPv4 주소를 접속 안내로 표시 (방화벽 제한도 없음) |
| 루트 확인 타임아웃 | 자동 확인 10초 / 명시적 요청(버튼) 60초 |
| 루트 경로 | 표준 `su` 직접 승인. Zygisk+Vector 경유에는 의존하지 않음 |
| 테스트 | 로컬 빌드·단위테스트까지 구현하고, 실기기 인수 테스트는 사용자가 수행 |

## 2. 루트 실행 계층

- 표준 `su -c <command>` 실행. 단계마다 종료 코드(exit code), 표준 출력(stdout), 표준 오류(stderr)를 수집할 수 있어야 한다.
- stdout/stderr를 비동기로 drain해 파이프가 차서 프로세스가 멈추는 상황을 방지한다. 실행은 UI 스레드가 아닌 IO 디스패처(coroutine)에서 수행한다.
- 타임아웃 시 프로세스를 강제 종료(`destroyForcibly`)하고 실패로 처리한다. 자동 확인은 10초, 사용자가 `루트 권한 요청` 버튼을 누른 명시적 요청은 관리자 다이얼로그 응답 시간을 고려해 60초로 둔다.
- 루트 확인 판정 기준(`su -c id` 결과):
  - `granted`: 실행 성공하고 출력에 `uid=0` 포함
  - `denied`: `su`는 있으나 exit code가 0이 아니거나 거절 문구가 포함됨 (루트 관리자마다 문구가 다르므로 "permission denied" 등 대표 문구 + exit code 휴리스틱)
  - `unavailable`: `su` 바이너리가 없거나 실행 자체가 불가능함 (`IOException` 등)
  - `timeout`: 제한 시간 안에 결과 없음
- 제안 파일: `root/RootShellExecutor.kt`, `root/RootChecker.kt`

## 3. 포트 열기 / 닫기

### 3.1 열기 (FR-03, FR-04)

1. `stop adbd`
2. `setprop service.adb.tcp.port <port>`
3. 재부팅 유지 토글이 켜져 있으면 `setprop persist.adb.tcp.port <port>`
4. `start adbd`
5. 검증 (폴링): `getprop service.adb.tcp.port`가 요청 포트와 일치하는지, `getprop init.svc.adbd`가 `running`인지, `ss -ltn`(실패 시 `netstat -ltn` 폴백)으로 해당 포트가 리스닝 중인지 확인

- 각 단계를 개별 `su -c` 호출로 실행해 단계별 exit code를 구분한다. 실패 단계는 `STOP / SET_PROP / START / VERIFY`로 구분해 표시한다.
- `stop adbd`가 성공한 뒤 `setprop`이 실패하면, 원래 모드로 복구하려고 `start adbd`를 best-effort로 한 번 더 시도한다.
- `ss`/`netstat`가 모두 없는 기기에서만 리스닝 확인을 생략한다. 이 경우에도 속성값과 adbd 실행 상태가 맞으면 성공으로 표시하되, 호스트에서 실제 접속으로 최종 확인할 것을 안내한다.
- OEM 기기에서 `start adbd` 후에도 adbd가 `stopped`로 남으면 검증 폴링 타임아웃 후 실패로 표시하고, "이 기기에서는 adbd 자동 시작이 USB 디버깅 설정에 묶여 있을 수 있습니다" 취지의 안내를 제공한다.
- `<port>`에는 검증된 `Int` 값만 전달한다. 사용자 입력 원본 문자열을 셸에 그대로 넣지 않는다(명령 주입 방지).

### 3.2 닫기 (FR-06)

1. `stop adbd`
2. `setprop service.adb.tcp.port -1`
3. `setprop persist.adb.tcp.port -1`
4. `start adbd`
5. 검증: 두 속성값이 모두 `-1`이고 해당 포트가 리스닝 중이지 않은지 확인

- 닫으면 재부팅 유지 토글도 OFF가 되고 영속 속성이 정리된다.
- 닫기 버튼은 현재 포트가 열려 있는 것으로 확인될 때(속성값이 유효한 포트이거나 검증 성공 상태일 때) 활성화한다.

### 3.3 포트 검증

- 빈 값, 숫자가 아닌 문자, `1` 미만, `65535` 초과는 오류 문구를 표시하고 실행 버튼을 비활성화한다. 유효하지 않은 값으로는 셸 명령을 실행하지 않는다.
- 기본값은 `5555`이며 숫자 키패드로 입력할 수 있게 한다.
- 제안 파일: `domain/PortValidator.kt`, `domain/AdbTcpController.kt`

## 4. 재부팅 유지 (토글)

- 1차 구현은 `persist.adb.tcp.port` 속성만 사용한다. BOOT_COMPLETED 리시버나 `/data/adb/service.d` 부트 스크립트는 포함하지 않는다.
- 토글 상태의 진실원천은 기기 속성이다. 앱 시작 시(또는 재확인 시) `persist.adb.tcp.port` 값을 읽어 토글 상태를 동기화하고, 로컬 저장값과 다르면 기기 속성을 우선한다.
- 토글 설정 자체는 프로세스 재실행에 대비해 `SharedPreferences`에 저장한다. (`data/PreferencesStore.kt`)
- 주의: `persist.adb.tcp.port`만으로 재부팅 자동 시작이 되지 않는 기기가 있을 수 있다. §8의 사용자 시험 결과 그렇게 판명되면 BOOT_COMPLETED 리시버 추가를 별도 범위 조정으로 검토한다.

## 5. 접속 안내 주소 표시

- 인터페이스 선택 UI와 방화벽 제한은 구현하지 않는다.
- `NetworkInterface` 열거로 up 상태의 non-loopback IPv4 인터페이스를 모두 찾아 Wi-Fi / 모바일 / 이더넷 / 기타 라벨을 붙여 목록 표시한다. 정렬 우선순위는 Wi-Fi > 이더넷 > 모바일 > 핫스팟 > 기타로 한다.
- 성공 시 주소마다 `adb connect <IP>:<포트>` 안내와 복사 버튼을 제공한다.
- 모바일 네트워크 주소가 있으면 통신사 NAT 뒤라 LAN 호스트에서 닿지 않을 수 있음을 경고 문구로 표시한다.
- 참고: adbd는 전체 인터페이스(`*:port`)에 바인딩되므로, 안내 목록은 접속 대상을 알려주는 용도이며 특정 인터페이스만 여는 기능은 아니다.
- 제안 파일: `network/InterfaceCatalog.kt`

## 6. UI 구성 (Compose, 한국어)

단일 Activity + ViewModel(`StateFlow`) 구조. 화면 상태:

| 상태 | 표시 조건 | 주요 요소 |
|---|---|---|
| 확인 중 (Checking) | 앱 실행 직후 루트 확인 중 | 진행 표시 |
| 루트 권한 요청 (RootRequired) | 루트 없음/거절/사용 불가/타임아웃 | 이유 설명, 사유별 안내 문구, `루트 권한 요청` 버튼, `상태 다시 확인` 액션. 포트 입력 칸과 열기 버튼은 표시하지 않음 |
| 메인 (PortInput) | 루트 확인 완료 | 루트 상태와 현재 adbd 상태 카드, 포트 입력 칸(기본값 `5555`, 실시간 검증), 재부팅 유지 토글, `TCP 포트 열기` / `TCP 포트 닫기` 버튼, 보안 안내, 주소 목록 |
| 실행 중 (Opening/Closing) | 열기/닫기 명령 실행 중 | 단계별 진행 표시(중지 → 속성 설정 → 시작 → 검증), 버튼 비활성화로 중복 실행 방지 |
| 결과 (Result) | 실행/검증 완료 | 성공 시 열린 포트와 주소별 접속 안내+복사 버튼. 실패 시 실패 단계, 오류 코드를 포함한 펼침 로그, 로그 복사 버튼 |

- 실행 중 화면이 다시 활성화되거나 사용자가 재확인을 요청하면 루트 상태를 다시 확인한다. 단, 확인이 진행 중일 때는 중복 실행을 막아 루트 관리자 다이얼로그가 반복 표시되는 루프를 방지한다.
- `상태 다시 확인`도 내부적으로 `su` 재실행이므로, 관리자가 이미 승인해 둔 경우에만 다이얼로그 없이 확인된다.
- 실패해도 앱이 종료되거나 루트 확인 상태가 잘못 초기화되지 않아야 하며, 사용자가 다시 시도할 수 있어야 한다.
- 보안 안내: "TCP ADB가 열려 있는 동안에는 신뢰할 수 있는 네트워크에서만 사용하세요."
- 제안 파일: `ui/MainViewModel.kt`, `ui/MainScreen.kt`

## 7. 제안 파일 구조

```text
app/src/main/java/dev/imdeo/adb_tcpip/
├── MainActivity.kt
├── root/
│   ├── RootShellExecutor.kt      # su 실행, 타임아웃, 결과 수집
│   └── RootChecker.kt            # granted/denied/unavailable/timeout 분류
├── domain/
│   ├── PortValidator.kt          # 1~65535 검증, 오류 종류 구분
│   └── AdbTcpController.kt       # 열기/닫기 단계 실행 + 검증 폴링
├── network/
│   └── InterfaceCatalog.kt       # IPv4 열거, 타입 라벨, 정렬
├── data/
│   └── PreferencesStore.kt       # 유지 토글 등 로컬 저장
└── ui/
    ├── MainViewModel.kt          # 상태머신 (StateFlow)
    └── MainScreen.kt             # Compose 화면 전부
```

## 8. 검증 계획

### 8.1 로컬 (구현 단계에서 수행)

- JVM 단위테스트
  - 포트 검증 경계값: 빈 값, 문자, `0`, `65536`, 음수, `1`, `5555`, `65535`
  - 루트 결과 분류: `uid=0` 출력, 거절 문구, `su` 없음(`IOException`), 타임아웃
  - `ss -ltn` / `netstat -ltn` 파싱: `:포트` 정확 일치 판정(예: `15555`를 `5555`로 오인하지 않음), 두 도구 모두 없을 때 검증 생략 조건
  - 인터페이스 분류·정렬: 이름 접두사 기준 타입 판정, loopback/link-local 제외
  - 가짜(Fake) 실행기로 열기/닫기 단계 흐름: 단계 실패 시 중단, `setprop` 실패 시 복구 시작 시도, 유지 토글 ON/OFF에 따른 persist 속성 적용 여부, 닫기 시 토글 OFF 전이
- `lint` 통과, `assembleDebug`로 설치용 APK 생성까지 수행한다. 이 단계에서는 실기기에 설치하지 않는다.

### 8.2 실기기 인수 테스트 (사용자 수행)

테스트 기기: DirtyFrag + KernelSU (앱에 직접 루트 승인하는 경로 사용).

1. **권한 흐름**
   - 루트 미승인 상태로 실행하면 요청 화면만 표시되는지 확인
   - 거부하면 앱이 종료되지 않고 사유를 표시한 뒤 다시 요청할 수 있는지 확인
   - KernelSU에서 승인하면 포트 화면으로 이동하는지 확인
   - `su`가 없는 경우(에뮬레이터 등으로 대체 가능)는 비정상 종료 없이 안내 문구가 표시되는지 확인
2. **포트 동작**
   - 빈 값/문자/`0`/`65536` 입력 시 오류 문구와 함께 버튼 비활성화, 셸 명령이 실행되지 않는지 확인
   - 기본값 `5555` 및 사용자 지정 포트(예: `5556`)로 열기 실행 후 속성값·adbd 상태 검증 통과 확인
   - 호스트 PC에서 `adb connect <기기IP>:<포트>`로 실제 접속하고 `adb devices`에 보이는지 확인
   - 닫기 후 호스트에서 접속이 되지 않는지, 앱 상태 표시가 닫힘으로 바뀌는지 확인
   - 검증에 실패하는 조건에서는 성공으로 표시하지 않고 실패 단계와 오류 상세가 표시되는지 확인
3. **재부팅 유지**
   - 유지 토글 ON으로 연 뒤 재부팅하고, 앱을 열지 않고 호스트에서 `adb connect` 재접속 시도
   - 유지 토글 OFF 상태이거나 닫은 뒤 재부팅하면 자동으로 열리지 않는지 확인

실패 사례가 있으면 앱 상세 로그 복사 버튼으로 수집한 로그(명령, exit code, stdout/stderr)를 전달받아 원인을 수정한다.

## 9. 범위에서 제외한 것 / 미결정 사항

- 제외: 기기 루팅 기능, Android 설정 화면의 USB/Wi-Fi 디버깅을 대신 켜는 기능, 호스트 PC에서 `adb connect`를 대신 실행하는 기능
- 제외: 특정 인터페이스만 열기 위한 선택 UI 및 방화벽(iptables/ip6tables) 제한
- 제외(1차): BOOT_COMPLETED 리시버, KernelSU/Magisk 부트 스크립트 (`persist.adb.tcp.port`로 재부팅 유지가 안 되는 기기에서만 재검토)
- 제외: Zygisk+Vector 경유 권한 획득 (표준 `su` 직접 승인으로 `uid=0`을 얻지 못하는 경우에만 재검토)
- 미결정: 메뉴얼/릴리스 서명 방식, 앱 아이콘. 첫 릴리스 전에 확정한다.
