# Module bluetape4k-images-vips-api

[English](./README.md) | 한국어

libvips 기반 이미지 처리를 위한 바인딩 중립 (binding-neutral) API입니다. JDK 25 백엔드 구현체인 JVips JNI (legacy `java21` artifact)와 vips-ffm에서 공유하는 인터페이스와 값 타입을 정의합니다. 기본 libvips 바인딩에 관계없이 통일된 인터페이스가 필요할 때 이 모듈을 사용하세요.

## 아키텍처

### 클래스 다이어그램

![images vips api Class Structure diagram](../docs/images/readme-diagrams/images-vips-api-class-01.png)

### 처리 파이프라인

![images vips api Architecture 2 diagram](../docs/images/readme-diagrams/images-vips-api-architecture-02.png)

## 주요 기능

### 핵심 인터페이스

| 타입                | 용도                                                         |
|---------------------|--------------------------------------------------------------|
| `VipsImage`         | libvips 이미지 추상화: 리사이즈, 크롭, 썸네일, 인코딩/디코딩 |
| `VipsRuntime`       | 런타임 라이프사이클: 초기화 및 종료                          |
| `VipsEncodeOptions` | 인코딩 옵션: 품질, 노력도, 메타데이터 제거 여부              |
| `VipsImageFormat`   | 지원 포맷: JPEG, PNG, WebP 및 incubating AVIF/HEIC           |

### 예외 계층

| 예외                          | 원인                                                                 | 복구 가능? |
|-------------------------------|----------------------------------------------------------------------|------------|
| `VipsException`               | 모든 libvips 에러의 기반 클래스                                      | 아니오     |
| `VipsDecodeException`         | 디코딩 실패: 미지원 포맷, 손상된 입력, 크기 초과                     | 아니오     |
| `VipsEncodeException`         | 인코딩 실패: I/O 에러, 잘못된 옵션                                   | 아니오     |
| `VipsInitializationException` | 런타임 초기화 실패 또는 종료 후 재초기화 시도 (프로세스 재시작 필요) | 아니오     |

### 인코딩 옵션

```kotlin
// 기본값 (quality=85, effort=4)
VipsEncodeOptions.Default

// 고품질 (quality=95, effort=6)
VipsEncodeOptions.HighQuality

// 저대역폭 (quality=60, effort=3)
VipsEncodeOptions.LowBandwidth

// 커스텀
VipsEncodeOptions(quality = 80, effort = 5, lossless = false, stripMetadata = true)
```

### 지원 포맷

| 포맷 | 상태       | 특징                                    |
|------|------------|-----------------------------------------|
| JPEG | 안정화     | 손실 압축, 실시간 처리에 빠름           |
| PNG  | 안정화     | 무손실, 투명도 보존                     |
| WebP | 안정화     | 최신 포맷, 최고 압축률                  |
| AVIF | Incubating | 백엔드와 native libvips capability 필요 |
| HEIC | Incubating | 백엔드와 native libvips capability 필요 |

#### AVIF / HEIC Capability Matrix

`VipsImageFormat.AVIF`와 `VipsImageFormat.HEIC`는 공유 API 상수이며, 모든 백엔드가 모든 호스트에서 해당 포맷을 decode/encode할 수 있다는 보장은 아닙니다.

| 백엔드                                      | AVIF decode      | AVIF encode      | HEIC decode      | HEIC encode      | 비고                                                             |
|---------------------------------------------|------------------|------------------|------------------|------------------|------------------------------------------------------------------|
| JDK 25 JVips/JNI (legacy `java21` artifact) | Capability-gated | Capability-gated | Capability-gated | N/A              | JVips는 HEIC 인코딩을 노출하지 않음. HEIC 출력은 FFM 백엔드 사용 |
| Java 25 FFM                                 | Capability-gated | Capability-gated | Capability-gated | Capability-gated | AVIF는 HEIF AV1 compression, HEIC는 HEIF HEVC compression 사용   |

Native AVIF/HEIC 지원은 libheif가 포함된 libvips 빌드가 필요합니다. AVIF 출력은 libaom 같은 AV1 인코더가 추가로 필요하고, HEIC 출력은 HEVC-capable libheif 빌드가 필요합니다. 지원하지 않는 입력 signature는 `VipsDecodeException`을 발생시킵니다. Native HEIF 계열 loader 또는 saver가 없으면 sanitized `VipsDecodeException` 또는 `VipsEncodeException`으로 실패합니다.

서비스 endpoint에서 AVIF/HEIC 지원 여부를 노출하기 전에는
`VipsRuntime.codecCapabilityReport()`를 사용하십시오. Report는 JPEG, PNG, WebP를 항상 stable format으로 표시하고, AVIF/HEIC decode/encode는 `AVAILABLE`, `UNAVAILABLE`,
`UNKNOWN` 중 하나로 보고합니다. 백엔드가 확인할 수 있는 경우 `heifload_buffer`,
`heifsave_buffer` 같은 native operation 단서도 함께 제공합니다. `UNKNOWN`은 operation 탐색 자체가 실패했다는 뜻이며, 원인은 native 경로·환경 값·raw exception text를 노출하지 않도록 정제해야 합니다. 백엔드는 해당 operation을 fail-closed로 처리하되 fatal JVM error는 호출자에게 보존해야 합니다.

배포 환경 검증에는 같은 호스트 이미지 파이프라인에서 준비한 작은 AVIF/HEIC 샘플로
`VipsRuntime.smokeTestCodec(...)`을 실행하십시오. 이 binding 전용 capability API는
`VipsIncubatingApi`로 표시됩니다.

```kotlin
import io.bluetape4k.images.vips.VipsImageFormat
import io.bluetape4k.images.vips.VipsIncubatingApi
import io.bluetape4k.images.vips.VipsRuntime

@OptIn(VipsIncubatingApi::class)
fun verifyAvif(runtime: VipsRuntime, avifSampleBytes: ByteArray) {
val report = runtime.codecCapabilityReport()
val avif = report.codec(VipsImageFormat.AVIF)

val smoke = runtime.smokeTestCodec(
    sampleBytes = avifSampleBytes,
    outputFormat = VipsImageFormat.AVIF,
)
require(smoke.succeeded) { smoke.failureReason.orEmpty() }
}
```

## 사용 예시

이 API 모듈은 런타임 싱글턴이나 이미지 factory를 제공하지 않습니다. 소비자
애플리케이션에서 백엔드 하나를 선택한 뒤, 이 모듈에만 의존하는 코드에는
런타임과 이미지 loader를 주입하십시오.

### 백엔드 선택

provider는 정확히 하나만 선택합니다. provider artifact가 공유 API를
transitive로 노출하므로 애플리케이션 코드가 runtime이나 factory를 직접
import할 때는 `implementation`을 사용합니다. native libvips prerequisite는
백엔드마다 다릅니다. macOS에서는 `brew install vips`를 실행하고, Java 25
FFM 백엔드는 `--enable-native-access=ALL-UNNAMED`도 필요합니다. JVips
artifact는 호환성을 위해 `java21` 이름을 유지하며 Linux native library를
번들하지만 시스템 shared-library prerequisite는 별도로 필요합니다.

```kotlin
// vips-ffm provider (Java 25)
dependencies {
    implementation("io.github.bluetape4k.image:bluetape4k-images-vips-java25:${version}")
}

import io.bluetape4k.images.vips.VipsImage
import io.bluetape4k.images.vips.VipsRuntime
import io.bluetape4k.images.vips.java25.FfmVipsRuntime
import io.bluetape4k.images.vips.java25.ffmVipsImageOf
import java.nio.file.Path

val runtime: VipsRuntime = FfmVipsRuntime
val loadImage: (Path) -> VipsImage = { path -> ffmVipsImageOf(path) }
runtime.init(maxPixels = 150_000_000L)
// JVM 실행 시 --enable-native-access=ALL-UNNAMED 플래그를 추가합니다.
```

```kotlin
// JVips JNI provider (Java 25, legacy java21 artifact name)
dependencies {
    implementation("io.github.bluetape4k.image:bluetape4k-images-vips-java21:${version}")
}

import io.bluetape4k.images.vips.VipsImage
import io.bluetape4k.images.vips.VipsRuntime
import io.bluetape4k.images.vips.java21.JVipsRuntime
import io.bluetape4k.images.vips.java21.vipsImageOf as jvipsImageOf
import java.nio.file.Path

val runtime: VipsRuntime = JVipsRuntime
val loadImage: (Path) -> VipsImage = { path -> jvipsImageOf(path) }
runtime.init(concurrency = 4, maxPixels = 150_000_000L)
```

두 provider 모두 macOS에서는 다음 native prerequisite를 먼저 설치해야
합니다.

```bash
brew install vips
```

아래 예시는 선택한 adapter의 `runtime`과 `loadImage`가 scope에 있다고
가정합니다. 애플리케이션 시작 시 런타임을 한 번만 초기화하고, JVM 종료
훅에서만 종료하십시오.

### 선택한 백엔드로 이미지 로드

```kotlin
import io.bluetape4k.images.vips.*
import java.nio.file.Paths
import kotlin.use

// 이미지 로드 및 처리
loadImage(Paths.get("input.jpg")).use { image ->
    println("너비: ${image.width}, 높이: ${image.height}, 채널: ${image.bands}")
    
    // 리사이즈
    val resized = image.resize(640, 480)
    resized.close()  // 수동 정리
}

// JVM 종료 시 종료
Runtime.getRuntime().addShutdownHook(Thread { runtime.shutdown() })
```

### 리사이즈 및 인코딩

```kotlin
import io.bluetape4k.images.vips.*
import java.nio.file.Paths

loadImage(Paths.get("photo.jpg")).use { image ->
    // 썸네일 (비율 유지, 800px 맞춤)
    val thumbnail = image.thumbnail(800)
    
    // WebP로 인코딩 (커스텀 옵션)
    val options = VipsEncodeOptions(quality = 75, effort = 5)
    val webpBytes = thumbnail.toBytes(VipsImageFormat.WEBP, options)
    
    // 파일로 저장
    thumbnail.writeTo(Paths.get("thumbnail.webp"), VipsImageFormat.WEBP, options)
}
```

### Coroutine 기반 비동기 인코딩

```kotlin
import io.bluetape4k.images.vips.*
import io.bluetape4k.images.vips.coroutines.*
import java.nio.file.Paths

suspend fun processImageAsync(inputPath: String) {
    loadImage(Paths.get(inputPath)).use { image ->
        val thumbnail = image.thumbnail(400)
        
        // Suspend 인코딩 (Dispatchers.IO에서 실행)
        val jpegBytes = thumbnail.suspendToBytes(
            format = VipsImageFormat.JPEG,
            options = VipsEncodeOptions.HighQuality
        )
        
        // Suspend 파일 쓰기
        thumbnail.suspendWriteTo(
            Paths.get("output.jpg"),
            VipsImageFormat.JPEG,
            VipsEncodeOptions.Default
        )
    }
}
```

### Streaming 경계를 위한 Okio Sink

```kotlin
import io.bluetape4k.images.vips.*
import io.bluetape4k.images.vips.coroutines.*
import io.bluetape4k.okio.asSink
import io.bluetape4k.okio.buffered
import io.bluetape4k.okio.coroutines.asSuspendedSink
import io.bluetape4k.okio.coroutines.buffered as bufferedSuspended
import java.io.File
import java.nio.channels.AsynchronousFileChannel
import java.nio.file.Paths
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.TRUNCATE_EXISTING
import java.nio.file.StandardOpenOption.WRITE

loadImage(Paths.get("photo.jpg")).use { image ->
    // Caller-owned BufferedSink: helper는 flush만 하고 닫지 않습니다.
    File("thumb.webp").outputStream().asSink().buffered().use { sink ->
        image.thumbnail(800).use { thumb ->
            thumb.writeTo(sink, VipsImageFormat.WEBP, VipsEncodeOptions.Default)
        }
    }
}

suspend fun writeWithSuspendedSink(image: VipsImage) {
    val channel = AsynchronousFileChannel.open(
        Paths.get("thumb.jpg"),
        WRITE,
        CREATE,
        TRUNCATE_EXISTING,
    )
    channel.use {
        val sink = channel.asSuspendedSink().bufferedSuspended()
        image.suspendWriteTo(sink, VipsImageFormat.JPEG, VipsEncodeOptions.Default)
    }
}
```

Local large file은 backend `Path` 진입점을 먼저 선택하세요. 이미지 바이트가 이미 streaming boundary를 지나고 있고 중간 `ByteArray` 없이 ownership을 명시하고 싶을 때 Okio sink를 사용합니다.

### 크롭 및 다중 연산 체인

```kotlin
import io.bluetape4k.images.vips.*

loadImage(Paths.get("large.jpg")).use { image ->
    // 영역 크롭
    val cropped = image.crop(left = 100, top = 50, width = 400, height = 300)
    
    // 크롭된 영역 리사이즈
    val scaled = cropped.resize(200, 150)
    
    // 저대역폭 설정으로 인코딩
    val pngBytes = scaled.toBytes(VipsImageFormat.PNG, VipsEncodeOptions.LowBandwidth)
}
```

## 예외 처리

```kotlin
import io.bluetape4k.images.vips.*

try {
    val image = loadImage(Paths.get("image.jpg"))
    val bytes = image.toBytes(VipsImageFormat.WEBP)
} catch (e: VipsDecodeException) {
    // 이미지 파일이 손상되었거나 미지원 포맷
    logger.error("이미지 디코딩 실패: ${e.message}", e.cause)
} catch (e: VipsEncodeException) {
    // 인코딩 실패 (I/O 에러 또는 잘못된 옵션)
    logger.error("이미지 인코딩 실패: ${e.message}", e.cause)
} catch (e: VipsInitializationException) {
    // 런타임이 초기화되지 않았거나 이미 종료됨
    // 프로세스 재시작 필요
    logger.fatal("VipsRuntime을 사용할 수 없음, 프로세스 재시작 필요", e.cause)
    System.exit(1)
}
```

## 스레드 안전성 및 라이프사이클

### VipsImage

- **스레드 안전하지 않음**: 각 `VipsImage` 인스턴스는 단일 스레드에 바인딩됨
- **리소스 관리**: 네이티브 메모리 해제를 위해 반드시 `close()` 호출 또는 `use { }` 사용
- **불변 연산**: 모든 연산은 새로운 `VipsImage` 인스턴스를 반환하며, 원본은 절대 변경되지 않음

```kotlin
// 좋은 예: 리소스 정리
loadImage(path).use { image ->
    val resized = image.resize(640, 480)
    resized.close()
}

// 나쁜 예: 리소스 누수
val image = loadImage(path)  // 네이티브 메모리 할당
val resized = image.resize(640, 480)  // 정리하지 않으면 둘 다 누수
```

### VipsRuntime

- **스레드 안전 초기화**: atomic CAS 사용, `@Synchronized` 미사용
- **Virtual Thread 친화적**: 모니터 잠금 없음, Virtual Thread 호환
- **동시 대기
  제한**: 경쟁 `init()` 또는 `shutdown()` 호출은 최대 60초만 기다리며, 인터럽트나 시간 초과 시 `VipsInitializationException`을 반환합니다. 이때 owner와 native 자원은 변경하지 않습니다
- **owner 실패 후 재시도**: 초기화 owner가 실패하면 런타임은 재시도 가능한 상태로 복구되고, 대기자는 실패 예외를 받습니다. 원인을 확인한 뒤 다시 시도할 수 있습니다
- **터미널 종료**: `shutdown()` 은 불가역적이며, 종료 후 `init()` 호출 시 `VipsInitializationException` 발생

```kotlin
// 1회만 초기화
runtime.init()

// 종료 후 재초기화 불가능
runtime.shutdown()
runtime.init()  // VipsInitializationException: 프로세스 재시작 필요
```

### Spring Boot 주의사항

VipsRuntime.shutdown ()을 `@PreDestroy` 빈 메서드로 등록하지 마세요. Spring DevTools가 ApplicationContext를 다시 로드하면 `@PreDestroy` 훅을 호출하여 shutdown → init 순서로 실행되어 `VipsInitializationException`이 발생합니다. 대신 JVM 종료 훅만 사용하세요:

```kotlin
// 좋은 예: JVM 종료 훅
Runtime.getRuntime().addShutdownHook(Thread { runtime.shutdown() })

// 나쁜 예: Spring @PreDestroy (devtools 리로드 시 실패)
@Bean
fun vipsRuntimeBean(): VipsRuntime {
    runtime.init()
    return runtime
}

@PreDestroy
fun shutdownVips() {  // 하지 마세요
    runtime.shutdown()
}
```

## 보안 고려사항

### 메시지 보안

예외 메시지는 내부 정보 (파일 경로, 메모리 주소)를 누출하지 않도록 정제됩니다. 상세한 에러 컨텍스트는 `cause` 필드에 서버 로그용으로만 보존됩니다:

```kotlin
try {
    image.toBytes(format)
} catch (e: VipsEncodeException) {
    // 사용자 대면 API에 안전
    response.error = e.message  // "이미지 인코딩 실패: ..."
    
    // 서버 로그용 상세 정보
    logger.error("인코딩 에러: ${e.cause?.message}", e.cause)
}
```

### 경로 탐색 (Path Traversal)

`writeTo(Path, ...)` 메서드는 경로를 검증하지 않습니다. 호출자는 경로가 허용된 디렉토리 내에 있는지 확인해야 합니다:

```kotlin
// 좋은 예: 호출 전 검증
val outputDir = Paths.get("/var/images/uploads")
val userPath = outputDir.resolve(sanitizedFilename)
image.writeTo(userPath, format)  // 경로가 안전함

// 나쁜 예: 신뢰할 수 없는 사용자 경로
val userPath = Paths.get(userInput)
image.writeTo(userPath, format)  // 경로 탐색 가능
```

## 모듈 통합

이 모듈은 API 레이어만 제공합니다. 실제 이미지 처리를 위해 구현체에 의존해야 합니다:

```kotlin
dependencies {
    // 다음 중 하나를 선택하세요:
    implementation("io.github.bluetape4k.image:bluetape4k-images-vips-java21:${version}")  // JVips (JDK 25+, legacy artifact name)
    // 또는
    implementation("io.github.bluetape4k.image:bluetape4k-images-vips-java25:${version}")  // vips-ffm (Java 25+)
}
```

기존에 이 모듈의 transitive dependency를 통해 `bluetape4k-images` 타입을 사용하던 소비자는 해당 의존성을 직접 선언해야 합니다. Rollback이 필요하면 소비 애플리케이션의 dependency block에 다음 의존성을 다시 추가하세요.

```kotlin
dependencies {
    implementation("io.github.bluetape4k.image:bluetape4k-images:${version}")
}
```

## testFixtures

Repository 테스트는 모듈의 main API에 이미지 구현 의존성을 추가하지 않고, pixel helper를 위해 local test-fixtures variant를 사용할 수 있습니다.

```kotlin
dependencies {
    // Repository test source only: uses the local test-fixtures variant.
    testImplementation(testFixtures(project(":bluetape4k-images-vips-api")))
}
```

### VipsGoldenAssert

`testFixtures`는 vips 연산에 대한 픽셀 단위 골든 이미지 비교를 위한 `VipsGoldenAssert`를 제공합니다.

- **갱신 모드**: Java 25+ 가드 적용 (`@EnabledForJreRange(min = JRE.JAVA_25)`) — java25 모듈만이 공식 골든 이미지를 생성합니다
- **CI 가드**: CI 환경에서 골든 이미지 재생성을 방지하기 위해 갱신 모드를 차단합니다
- **비교 허용 오차**: 채널당 픽셀 차이 허용 오차 설정 가능 (기본값: 2.0)

```kotlin
// testFixtures에 의존하는 테스트에서
VipsGoldenAssert(goldenDir = Path.of("src/testFixtures/resources/golden/vips"))
    .assertMatchesGolden(resultImage, "resize_800x600.png")
```

## 참고

- `bluetape4k-images-vips-java21` — JDK 25+ 용 JVips 바인딩 (legacy artifact name)
- `bluetape4k-images-vips-java25` — Java 25+ 용 Foreign Function Memory 바인딩
- `bluetape4k-images` — 고수준 이미지 조작 (Scrimage 기반, incubating AVIF/HEIC 인터페이스)
