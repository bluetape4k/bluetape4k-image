package io.bluetape4k.images.vips

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.io.serializer.JdkBinarySerializer
import io.bluetape4k.logging.KLogging
import io.bluetape4k.logging.debug
import org.junit.jupiter.api.Test

@OptIn(VipsIncubatingApi::class)
class VipsCodecCapabilityReportTest {

    companion object: KLogging()

    @Test
    fun `report keeps stable formats available unconditionally`() {
        val report = VipsCodecCapabilityReport(
            backendName = "test-backend",
            codecs = listOf(
                VipsCodecCapability.heifFamily(
                    format = VipsImageFormat.AVIF,
                    decode = VipsCodecOperationCapability.available(
                        direction = VipsCodecDirection.DECODE,
                        operationName = "heifload_buffer",
                    ),
                    encode = VipsCodecOperationCapability.available(
                        direction = VipsCodecDirection.ENCODE,
                        operationName = "heifsave_buffer",
                    ),
                    nativeDependencies = listOf("libheif", "libaom"),
                ),
            ),
            inspectedOperations = setOf("heifload_buffer", "heifsave_buffer"),
        )

        log.debug { "report=$report" }

        report.stableFormats shouldBeEqualTo setOf(
            VipsImageFormat.JPEG,
            VipsImageFormat.PNG,
            VipsImageFormat.WEBP,
        )
        report.isStableFormat(VipsImageFormat.JPEG).shouldBeTrue()
        report.codec(VipsImageFormat.AVIF).decode.support shouldBeEqualTo VipsCodecSupport.AVAILABLE
    }

    @Test
    fun `codec and report snapshot mutable capability collections`() {
        val nativeDependencies = mutableListOf("libheif", "libaom")
        val capability = VipsCodecCapability.heifFamily(
            format = VipsImageFormat.AVIF,
            decode = VipsCodecOperationCapability.available(VipsCodecDirection.DECODE),
            encode = VipsCodecOperationCapability.available(VipsCodecDirection.ENCODE),
            nativeDependencies = nativeDependencies,
        )

        nativeDependencies.clear()
        capability.nativeDependencies shouldBeEqualTo listOf("libheif", "libaom")

        val stableFormats = linkedSetOf(
            VipsImageFormat.JPEG,
            VipsImageFormat.PNG,
            VipsImageFormat.WEBP,
            VipsImageFormat.AVIF,
        )
        val codecs = mutableListOf(capability)
        val inspectedOperations = linkedSetOf("heifload_buffer", "heifsave_buffer")
        val report = VipsCodecCapabilityReport(
            backendName = "test-backend",
            stableFormats = stableFormats,
            codecs = codecs,
            inspectedOperations = inspectedOperations,
        )

        stableFormats.clear()
        codecs.clear()
        inspectedOperations.clear()

        report.isStableFormat(VipsImageFormat.AVIF).shouldBeTrue()
        report.codec(VipsImageFormat.AVIF).nativeDependencies shouldBeEqualTo listOf("libheif", "libaom")
        report.inspectedOperations shouldBeEqualTo setOf("heifload_buffer", "heifsave_buffer")

        val copiedDependencies = mutableListOf("libde265")
        val copiedCapability = capability.copy(nativeDependencies = copiedDependencies)
        copiedDependencies.clear()
        copiedCapability.nativeDependencies shouldBeEqualTo listOf("libde265")
    }

    @Test
    fun `unknown capability preserves safe diagnostic detail`() {
        val capability = VipsCodecOperationCapability.unknown(
            direction = VipsCodecDirection.DECODE,
            operationName = "heifload_buffer",
            reason = "Backend cannot inspect libvips operations; run smokeTestCodec with caller samples.",
        )

        log.debug { "capability=$capability" }
        capability.support shouldBeEqualTo VipsCodecSupport.UNKNOWN
        capability.operationName shouldBeEqualTo "heifload_buffer"
        capability.reason shouldBeEqualTo "Backend cannot inspect libvips operations; run smokeTestCodec with caller samples."
    }

    @Test
    fun `smoke result reports sanitized failure without native exception text`() {
        val result = VipsCodecSmokeResult.failure(
            backendName = "test-backend",
            format = VipsImageFormat.HEIC,
            stage = VipsCodecDirection.ENCODE,
            reason = "HEIC encode failed on test-backend; verify native codec support.",
        )

        log.debug { "result=$result" }
        result.succeeded.shouldBeFalse()
        result.failureStage shouldBeEqualTo VipsCodecDirection.ENCODE
        result.failureReason shouldBeEqualTo "HEIC encode failed on test-backend; verify native codec support."
    }

    @Test
    fun `partial smoke result requires failure stage and reason`() {
        assertFailsWith<IllegalArgumentException> {
            VipsCodecSmokeResult(
                backendName = "test-backend",
                format = VipsImageFormat.AVIF,
                decoded = true,
                encoded = false,
            )
        }
    }

    @Test
    fun `Java deserialization revalidates Vips invariants`() {
        assertInvalidSerializedField(
            VipsCodecOperationCapability.available(VipsCodecDirection.DECODE, operationName = "heifload_buffer"),
            "operationName",
            " ",
        )
        assertInvalidSerializedField(
            VipsCodecCapability.heifFamily(
                format = VipsImageFormat.AVIF,
                decode = VipsCodecOperationCapability.available(VipsCodecDirection.DECODE),
                encode = VipsCodecOperationCapability.available(VipsCodecDirection.ENCODE),
                nativeDependencies = listOf("libheif"),
            ),
            "nativeDependencies",
            listOf(" "),
        )
        assertInvalidSerializedField(
            VipsCodecCapabilityReport(backendName = "test-backend", codecs = emptyList()),
            "backendName",
            " ",
        )
        assertInvalidSerializedField(
            VipsCodecCapabilityReport(backendName = "test-backend", codecs = emptyList()),
            "stableFormats",
            emptySet<VipsImageFormat>(),
        )
        assertInvalidSerializedField(
            VipsCodecSmokeResult.success("test-backend", VipsImageFormat.AVIF),
            "decoded",
            false,
        )
        assertInvalidSerializedField(
            VipsConcurrencyCapability.configurable(requested = 3),
            "requested",
            0,
        )
    }

    private fun <T:Any> roundTrip(value: T): T? {
        val serializer = JdkBinarySerializer(objectInputFilter = null)
        val bytes = serializer.serialize(value)
        return serializer.deserialize(bytes)
    }

    private fun assertInvalidSerializedField(instance: Any, fieldName: String, replacement: Any?) {
        instance.javaClass.getDeclaredField(fieldName).apply {
            isAccessible = true
            set(instance, replacement)
        }

        assertFailsWith<Exception> {
            roundTrip(instance)
        }
    }
}
