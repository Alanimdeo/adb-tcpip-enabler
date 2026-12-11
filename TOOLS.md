# 개발 도구 (툴체인) — 어떤 도구를 쓰면 되는지

> 기준 문서: `IMPLEMENTATION_PLAN.md` §1(확정 사항), §8.1(로컬 검증 계획)
> 이 문서의 버전 조합은 2026-12-11에 실제 최소 프로젝트로 빌드·단위테스트·lint를 통과시켜 검증한 것이다. 검증 프로젝트는 `/tmp/opencode/toolchain-verify`에 있다.

## 1. 결론 요약 — 이 프로젝트가 쓰는 도구

| 도구 | 버전 / 위치 | 비고 |
|---|---|---|
| JDK | OpenJDK **17.0.21** (`/usr/bin/java`, 시스템 기본값) | `JAVA_HOME`은 설정하지 않음(미설정 = 시스템 JDK 17 사용). JDK 21 설치 불필요 |
| Gradle | **9.8.0**, 프로젝트 wrapper (`./gradlew`) | 시스템 `gradle` 명령은 없음/쓰지 않음. wrapper가 `~/.gradle/` 캐시 사용 |
| Android Gradle Plugin | **9.5.0** | 아래 §2의 built-in Kotlin 주의 참조 |
| Kotlin | AGP 9 **built-in Kotlin** + Compose 컴파일러 플러그인 **2.4.21** | 독립 `kotlinc` 없음/쓰지 않음 |
| Android SDK | `~/Android/Sdk` (`ANDROID_SDK_ROOT`/`ANDROID_HOME`) | §5 패키지 목록 참조 |
| SDK Platform / Build-Tools | **android-36** / **36.0.0** | 계획서 확정값 compile/target SDK 36, build-tools 36.0.0 |
| adb (platform-tools) | 패키지 **37.0.3** | 로컬 검증·호스트 접속 확인용 |
| 에뮬레이터 | 37.3.10 설치돼 있으나 **이 프로젝트 검증에 쓰지 않음** | 계획서 §8.1은 로컬 빌드·단위테스트·lint까지, §8.2 실기기 인수는 사용자가 수행. AVD도 만들지 않음 |
| git | 2.53 (전역 identity 설정 완료) | 단, 이 레포 자체는 아직 git 초기화 안 됨(구현 착수 시 결정) |

NDK, CMake도 설치돼 있지만 이 프로젝트(순수 Kotlin, 네이티브 코드 없음)에서는 쓰지 않는다.

## 2. 쓰지 않기로 한 것 / 주의사항

- **`org.jetbrains.kotlin.android` 플러그인 금지**: AGP 9.0부터 Kotlin이 built-in이라 이 플러그인을 적용하면 빌드가 실패한다. `org.jetbrains.kotlin.plugin.compose`만 적용한다. JVM 타깃은 `compileOptions`의 Java 17 설정을 따른다(별도 `kotlin {}` 블록 없음).
- **최신 라이브러리를 그대로 쓰면 compileSdk 37을 요구한다**: 캐시에 있던 Compose BOM 2026.09.00(compose 1.12.1), core-ktx 1.19.1, lifecycle 2.11.0은 모두 compileSdk 37 이상을 요구해 계획서 확정값(36)과 충돌했다. compileSdk를 올리는 대신 SDK 36 호환 버전으로 핀을 내렸다(§4). 이 핀을 확인 없이 올리면 `requires libraries ... to compile against version 37` 오류가 난다.
- **시스템 Gradle/Kotlin CLI 설치 불필요**: Android 프로젝트는 wrapper가 표준이다. `gradle`/`kotlinc` 명령이 없어도 정상이다.
- **`sdkmanager`는 새 `android` CLI의 셰임**: cmdline-tools 24.0부터 "deprecated" 경고를 내며 `android sdk`로 위임하지만 기존 명령(`--list_installed`, `--install`, `--update`)은 그대로 동작한다.
- **JDK 21 캐시는 미사용**: `~/.gradle/jdks/`의 Temurin 21은 이전 프로젝트용 프로비저닝 잔여물이다. 이 프로젝트는 JDK 17로 검증됐다.

## 3. 이미 있던 것 재사용 / 업데이트한 것

| 구분 | 내역 |
|---|---|
| 재사용 | JDK 17.0.21, SDK 플랫폼 36·빌드툴 36.0.0·SDK 라이선스, Gradle 9.8.0 wrapper 캐시, git·identity |
| 업데이트 | cmdline-tools **11.0 → 24.0**(구버전 백업: `/tmp/opencode/cmdline-tools-11-backup`), platform-tools 37.0.0 → **37.0.3**, emulator 37.3.10 |
| 신규 설치 | 없음 (SDK 패키지 추가 설치 불필요. 부족분을 채울 명령은 §5) |

## 4. 검증된 버전 고정 (구현 시 그대로 복사)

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

## 5. Android SDK 패키지

설치돼 있어 추가 설치가 필요 없다. 다른 머신에서 재현할 때 필요한 최소 구성:

```sh
sdkmanager --install "platforms;android-36" "build-tools;36.0.0" "platform-tools" "cmdline-tools;latest"
```

현재 설치 상태(`sdkmanager --list_installed` 중 관련분): `platforms/android-36` 2.0.0, `build-tools/36.0.0`, `platform-tools` 37.0.3, `cmdline-tools/latest` 24.0.0.

환경변수는 `~/.zshrc`에 이미 있다(대화형 셸 기준):

```sh
export ANDROID_SDK_ROOT=$HOME/Android/Sdk
export ANDROID_HOME=$ANDROID_SDK_ROOT
export PATH=$ANDROID_SDK_ROOT/cmdline-tools/latest/bin:$ANDROID_SDK_ROOT/platform-tools:$PATH
```

주의: 비대화형 셸에서는 `.zshrc`가 적용되지 않으므로, 필요하면 명령 실행 전에 `export ANDROID_HOME="$HOME/Android/Sdk"`를 명시한다. 프로젝트 스캐폴드 시 `local.properties`에 `sdk.dir`을 적는 방식을 권장하며, 이 파일은 git에 올리지 않는다.

## 6. 로컬 검증 명령 (계획서 §8.1)

```sh
./gradlew assembleDebug testDebugUnitTest lintDebug
```

- `assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk` 생성 (검증 프로젝트에서 약 11 MB)
- `testDebugUnitTest` → JVM 단위테스트 (포트 검증, 루트 분류, `ss`/`netstat` 파싱, 인터페이스 분류, Fake 실행기 흐름 등 계획서 §8.1 목록)
- `lintDebug` → lint 통과 확인, 리포트 `app/build/reports/lint-results-debug.html`

실기기에 설치하지 않는다. 호스트에서 `adb connect <기기IP>:<포트>`로 확인하는 인수 테스트(§8.2)는 사용자 수행이다.

## 7. 검증 증거

검증 프로젝트 `/tmp/opencode/toolchain-verify`(패키지명·SDK 설정·의존성은 §4와 동일, `MainActivity`에 Compose `Text`만 있는 최소 앱)에서 2026-12-11에 확인:

- `assembleDebug`: **BUILD SUCCESSFUL**, APK 생성
- `testDebugUnitTest`: 테스트 1개 실행, failures/errors 0
- `lintDebug`: **BUILD SUCCESSFUL**

실행 환경: JDK 17.0.21, `JAVA_HOME` 미설정.
