# Module bluetape4k-images-vips-api

English | [한국어](./README.ko.md)

Binding-neutral API for libvips-backed image processing. Defines shared interfaces and value types for both JDK 25 backend implementations: JVips JNI (legacy `java21` artifact) and vips-ffm. Use this module when you need a unified interface independent of the underlying libvips binding.

## Architecture

### Class Diagram

![images vips api Class Structure diagram](../docs/images/readme-diagrams/images-vips-api-class-01.png)

### Processing Pipeline

![Processing Pipeline diagram](../docs/images/readme-diagrams/images-vips-api-architecture-02.png)

## Key Features

### Core Interfaces

| Type                | Purpose                                                                      |
|---------------------|------------------------------------------------------------------------------|
| `VipsImage`         | libvips image abstraction: resize, crop, thumbnail, encode/decode operations |
| `VipsRuntime`       | Runtime lifecycle: initialization and graceful shutdown                      |
| `VipsEncodeOptions` | Encoding parameters: quality, effort, metadata stripping                     |
| `VipsImageFormat`   | Supported output formats: JPEG, PNG, WebP, and incubating AVIF/HEIC          |

### Exception Hierarchy

| Exception                     | Cause                                                                    | Recover? |
|-------------------------------|--------------------------------------------------------------------------|----------|
| `VipsException`               | Base class for all libvips errors                                        | No       |
| `VipsDecodeException`         | Image decode failed: unsupported format, corrupted input, size exceeded  | No       |
| `VipsEncodeException`         | Image encode failed: I/O error, invalid options                          | No       |
| `VipsInitializationException` | Runtime init failed or re-init after shutdown (process restart required) | No       |

### Encoding Options

```kotlin
// Default (quality=85, effort=4)
VipsEncodeOptions.Default

// High quality (quality=95, effort=6)
VipsEncodeOptions.HighQuality

// Low bandwidth (quality=60, effort=3)
VipsEncodeOptions.LowBandwidth

// Custom
VipsEncodeOptions(quality = 80, effort = 5, lossless = false, stripMetadata = true)
```

### Supported Formats

| Format | Status     | Notes                                          |
|--------|------------|------------------------------------------------|
| JPEG   | Stable     | Lossy, fast for real-time processing           |
| PNG    | Stable     | Lossless, preserves transparency               |
| WebP   | Stable     | Modern format, best compression                |
| AVIF   | Incubating | Backend and native libvips capability required |
| HEIC   | Incubating | Backend and native libvips capability required |

#### AVIF / HEIC Capability Matrix

`VipsImageFormat.AVIF` and `VipsImageFormat.HEIC` are shared API constants, not a guarantee that every backend can decode or encode those formats on every host.

| Backend                                     | AVIF decode      | AVIF encode      | HEIC decode      | HEIC encode      | Notes                                                                                 |
|---------------------------------------------|------------------|------------------|------------------|------------------|---------------------------------------------------------------------------------------|
| JDK 25 JVips/JNI (legacy `java21` artifact) | Capability-gated | Capability-gated | Capability-gated | N/A              | JVips does not expose HEIC encoding; use the FFM backend when HEIC output is required |
| Java 25 FFM                                 | Capability-gated | Capability-gated | Capability-gated | Capability-gated | AVIF uses HEIF AV1 compression; HEIC uses HEIF HEVC compression                       |

Native AVIF/HEIC support requires libvips built with libheif. AVIF output also requires an AV1 encoder such as libaom; HEIC output requires an HEVC-capable libheif build. Unsupported input signatures raise `VipsDecodeException`. Missing native HEIF-family loader or saver support raises sanitized `VipsDecodeException`
or `VipsEncodeException`.

Use `VipsRuntime.codecCapabilityReport()` before advertising AVIF/HEIC support from a service endpoint. The report always lists JPEG, PNG, and WebP as stable formats, then marks AVIF/HEIC decode and encode as `AVAILABLE`, `UNAVAILABLE`, or `UNKNOWN` with backend-specific native operation clues such as
`heifload_buffer` and `heifsave_buffer`. `UNKNOWN` means the operation probe itself failed; its reason is sanitized and must not expose native paths, environment values, or raw exception text. A backend should fail closed for the operation while preserving fatal JVM errors for the caller.

For deployment checks, run `VipsRuntime.smokeTestCodec(...)` with small caller-provided AVIF or HEIC samples from the same host image pipeline. This binding-specific capability API is marked with `VipsIncubatingApi`:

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

## Usage Examples

The API module does not provide a runtime singleton or an image factory. Choose
one backend in the consuming application and inject its runtime and image
loader into code that depends only on `images-vips-api`.

### Select a Backend

Choose exactly one provider. The provider artifact exposes the shared API
transitively, so use `implementation` when application code imports its runtime
or factory. Native libvips prerequisites are backend-specific: on macOS install
`brew install vips`; the Java 25 FFM backend also requires
`--enable-native-access=ALL-UNNAMED`, while the JVips artifact keeps the legacy
`java21` name and uses bundled Linux native libraries plus their system shared
library prerequisites.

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
// Launch the JVM with: --enable-native-access=ALL-UNNAMED
```

```kotlin
// JVips JNI provider (Java 25; legacy java21 artifact name)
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

Install the native prerequisite on macOS before running either provider:

```bash
brew install vips
```

The examples below assume that `runtime` and `loadImage` from one selected
adapter are in scope. Initialize the runtime once during application startup
and close it only from a JVM shutdown hook.

### Load Image with the Selected Backend

```kotlin
import io.bluetape4k.images.vips.*
import java.nio.file.Paths
import kotlin.use

// Load and process image
loadImage(Paths.get("input.jpg")).use { image ->
    println("Width: ${image.width}, Height: ${image.height}, Bands: ${image.bands}")
    
    // Resize
    val resized = image.resize(640, 480)
    resized.close()  // Manual cleanup
}

// Shutdown on JVM exit
Runtime.getRuntime().addShutdownHook(Thread { runtime.shutdown() })
```

### Resize and Encode

```kotlin
import io.bluetape4k.images.vips.*
import java.nio.file.Paths

loadImage(Paths.get("photo.jpg")).use { image ->
    // Thumbnail (maintain aspect ratio, fit to 800px)
    val thumbnail = image.thumbnail(800)
    
    // Encode to WebP with custom options
    val options = VipsEncodeOptions(quality = 75, effort = 5)
    val webpBytes = thumbnail.toBytes(VipsImageFormat.WEBP, options)
    
    // Save to file
    thumbnail.writeTo(Paths.get("thumbnail.webp"), VipsImageFormat.WEBP, options)
}
```

### Coroutine-based Async Encoding

```kotlin
import io.bluetape4k.images.vips.*
import io.bluetape4k.images.vips.coroutines.*
import java.nio.file.Paths

suspend fun processImageAsync(inputPath: String) {
    loadImage(Paths.get(inputPath)).use { image ->
        val thumbnail = image.thumbnail(400)
        
        // Suspend encoding (runs on Dispatchers.IO)
        val jpegBytes = thumbnail.suspendToBytes(
            format = VipsImageFormat.JPEG,
            options = VipsEncodeOptions.HighQuality
        )
        
        // Suspend file write
        thumbnail.suspendWriteTo(
            Paths.get("output.jpg"),
            VipsImageFormat.JPEG,
            VipsEncodeOptions.Default
        )
    }
}
```

### Okio Sinks for Streaming Boundaries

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
    // Caller-owned BufferedSink: flushed, not closed by the helper.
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

For local large files, prefer backend `Path` entry points first. Use Okio sinks when bytes already move through a streaming boundary and you want explicit ownership control without an intermediate `ByteArray`.

### Crop and Multi-Operation Chain

```kotlin
import io.bluetape4k.images.vips.*

loadImage(Paths.get("large.jpg")).use { image ->
    // Crop region
    val cropped = image.crop(left = 100, top = 50, width = 400, height = 300)
    
    // Resize the cropped region
    val scaled = cropped.resize(200, 150)
    
    // Encode with low bandwidth settings
    val pngBytes = scaled.toBytes(VipsImageFormat.PNG, VipsEncodeOptions.LowBandwidth)
}
```

## Exception Handling

```kotlin
import io.bluetape4k.images.vips.*

try {
    val image = loadImage(Paths.get("image.jpg"))
    val bytes = image.toBytes(VipsImageFormat.WEBP)
} catch (e: VipsDecodeException) {
    // Image file is corrupted or unsupported format
    logger.error("Failed to decode image: ${e.message}", e.cause)
} catch (e: VipsEncodeException) {
    // Encoding failed (I/O error or invalid options)
    logger.error("Failed to encode image: ${e.message}", e.cause)
} catch (e: VipsInitializationException) {
    // Runtime not initialized or already shutdown
    // Process must be restarted
    logger.fatal("VipsRuntime is unusable, process restart required", e.cause)
    System.exit(1)
}
```

## Thread Safety and Lifecycle

### VipsImage

- **Not thread-safe**: Each `VipsImage` instance is bound to a single thread
- **Resource management**: Must call `close()` or use `use { }` to free native memory
- **Immutable operations**: All operations return new `VipsImage` instances; original is never mutated

```kotlin
// GOOD: Resource cleanup
loadImage(path).use { image ->
    val resized = image.resize(640, 480)
    resized.close()
}

// BAD: Resource leak
val image = loadImage(path)  // Native memory allocated
val resized = image.resize(640, 480)  // Both leak if not closed
```

### VipsRuntime

- **Thread-safe initialization**: Using atomic CAS, not `@Synchronized`
- **Virtual Thread friendly**: No monitor locking, compatible with Virtual Threads
- **Bounded concurrent
  waits**: A competing `init()` or `shutdown()` caller waits at most 60 seconds; interruption or timeout raises `VipsInitializationException` without changing the owner or native resources
- **Retry after owner
  failure**: If the initialization owner fails, the runtime returns to a retryable state; a waiter receives the failure exception and may retry after checking the cause
- **Terminal shutdown**: `shutdown()` is irreversible; `init()` after shutdown throws `VipsInitializationException`

```kotlin
// Initialize once
runtime.init()

// Cannot re-initialize after shutdown
runtime.shutdown()
runtime.init()  // VipsInitializationException: process restart required
```

### Spring Boot Caution

Do NOT register `VipsRuntime.shutdown()` as a `@PreDestroy` bean method. Spring DevTools reloads the ApplicationContext by calling `@PreDestroy` hooks, which would trigger shutdown followed by init—resulting in `VipsInitializationException`. Instead, use only JVM shutdown hooks:

```kotlin
// GOOD: JVM shutdown hook
Runtime.getRuntime().addShutdownHook(Thread { runtime.shutdown() })

// BAD: Spring @PreDestroy (fails with devtools reload)
@Bean
fun vipsRuntimeBean(): VipsRuntime {
    runtime.init()
    return runtime
}

@PreDestroy
fun shutdownVips() {  // DON'T DO THIS
    runtime.shutdown()
}
```

## Security Considerations

### Message Security

Exception messages are sanitized to avoid leaking internal information (file paths, memory addresses). Detailed error context is preserved in the `cause` field for server-side logging only:

```kotlin
try {
    image.toBytes(format)
} catch (e: VipsEncodeException) {
    // Safe for user-facing API
    response.error = e.message  // "Image encode failed: ..."
    
    // Detailed context for server logs
    logger.error("Encode error: ${e.cause?.message}", e.cause)
}
```

### Path Traversal

The `writeTo(Path, ...)` method does
**not** validate paths. Callers must ensure the path is within an allowed directory:

```kotlin
// GOOD: Validate before calling
val outputDir = Paths.get("/var/images/uploads")
val userPath = outputDir.resolve(sanitizedFilename)
image.writeTo(userPath, format)  // Path is safe

// BAD: Untrusted user path
val userPath = Paths.get(userInput)
image.writeTo(userPath, format)  // Path traversal possible
```

## Module Integration

This module provides only the API layer. For actual image processing, depend on an implementation:

```kotlin
dependencies {
    // Choose ONE implementation:
    implementation("io.github.bluetape4k.image:bluetape4k-images-vips-java21:${version}")  // JVips (JDK 25+; legacy artifact name)
    // OR
    implementation("io.github.bluetape4k.image:bluetape4k-images-vips-java25:${version}")  // vips-ffm (Java 25+)
}
```

Existing consumers that used `bluetape4k-images` types through this module's former transitive dependency must declare that dependency directly. Add it back to the consuming application's dependency block if a rollback is required:

```kotlin
dependencies {
    implementation("io.github.bluetape4k.image:bluetape4k-images:${version}")
}
```

## testFixtures

Repository tests can use the local test-fixtures variant for pixel helpers without adding an image implementation dependency to the module's main API:

```kotlin
dependencies {
    // Repository test source only: uses the local test-fixtures variant.
    testImplementation(testFixtures(project(":bluetape4k-images-vips-api")))
}
```

### VipsGoldenAssert

`testFixtures` provides `VipsGoldenAssert` for pixel-level golden image comparison of vips operations.

- **Update
  mode**: guarded by Java 25+ (`@EnabledForJreRange(min = JRE.JAVA_25)`) — only the java25 module generates authoritative golden images
- **CI guard**: update mode is blocked in CI environments to prevent accidental golden regeneration
- **Comparison tolerance**: configurable per-channel pixel delta tolerance (default: 2.0)

```kotlin
// In tests that depend on testFixtures
VipsGoldenAssert(goldenDir = Path.of("src/testFixtures/resources/golden/vips"))
    .assertMatchesGolden(resultImage, "resize_800x600.png")
```

## See Also

- `bluetape4k-images-vips-java21` — JVips binding for JDK 25+ (legacy artifact name)
- `bluetape4k-images-vips-java25` — Foreign Function Memory binding for Java 25+
- `bluetape4k-images` — High-level image operations (Scrimage-based, incubating AVIF/HEIC interfaces)
