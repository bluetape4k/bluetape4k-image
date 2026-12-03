package io.bluetape4k.images.vips

import io.bluetape4k.support.requireNotBlank
import io.bluetape4k.support.requireNotNull
import io.bluetape4k.support.requireNull
import io.bluetape4k.support.hashOf
import java.io.Serializable
import java.util.Collections

/**
 * 한 방향에 대한 native libvips codec 지원 상태입니다.
 */
enum class VipsCodecSupport {
    /** backend가 codec operation을 사용할 수 있음을 확인했습니다. */
    AVAILABLE,

    /** backend가 codec operation을 사용할 수 없음을 확인했습니다. */
    UNAVAILABLE,

    /** backend가 codec operation을 직접 inspect할 수 없습니다. */
    UNKNOWN,
}

/**
 * codec operation direction입니다.
 */
enum class VipsCodecDirection {
    /** image bytes를 libvips image로 decode합니다. */
    DECODE,

    /** libvips image를 image bytes로 encode합니다. */
    ENCODE,
}

/**
 * codec operation direction 하나의 capability입니다.
 *
 * @property direction decode 또는 encode direction입니다.
 * @property support 관측된 support state입니다.
 * @property operationName backend가 inspect할 수 있을 때의 native libvips operation name입니다.
 * @property reason 안전한 diagnostic detail입니다. raw native error text를 포함하면 안 됩니다.
 */
data class VipsCodecOperationCapability(
    val direction: VipsCodecDirection,
    val support: VipsCodecSupport,
    val operationName: String? = null,
    val reason: String? = null,
): Serializable {

    init {
        operationName?.requireNotBlank("operationName")
        reason?.requireNotBlank("reason")
    }

    private fun readResolve(): Any = copy()

    companion object {
        private const val serialVersionUID: Long = 8471687250112502126L

        /**
         * available operation capability를 생성합니다.
         */
        fun available(
            direction: VipsCodecDirection,
            operationName: String? = null,
            reason: String? = null,
        ): VipsCodecOperationCapability =
            VipsCodecOperationCapability(direction, VipsCodecSupport.AVAILABLE, operationName, reason)

        /**
         * unavailable operation capability를 생성합니다.
         */
        fun unavailable(
            direction: VipsCodecDirection,
            operationName: String? = null,
            reason: String,
        ): VipsCodecOperationCapability =
            VipsCodecOperationCapability(direction, VipsCodecSupport.UNAVAILABLE, operationName, reason)

        /**
         * unknown operation capability를 생성합니다.
         */
        fun unknown(
            direction: VipsCodecDirection,
            operationName: String? = null,
            reason: String,
        ): VipsCodecOperationCapability =
            VipsCodecOperationCapability(direction, VipsCodecSupport.UNKNOWN, operationName, reason)
    }
}

/**
 * HEIF-family image format 하나에 대한 capability report입니다.
 *
 * stable format(`JPEG`, `PNG`, `WEBP`)은 optional HEIF-family native codec이 필요하지 않으므로
 * [VipsCodecCapabilityReport.stableFormats]로 보고합니다.
 */
@OptIn(VipsIncubatingApi::class)
class VipsCodecCapability(
    val format: VipsImageFormat,
    val decode: VipsCodecOperationCapability,
    val encode: VipsCodecOperationCapability,
    nativeDependencies: List<String> = emptyList(),
): Serializable {

    val nativeDependencies: List<String> = Collections.unmodifiableList(nativeDependencies.toList())

    init {
        this.nativeDependencies.forEachIndexed { index, dependency ->
            dependency.requireNotBlank("nativeDependencies[$index]")
        }
    }

    operator fun component1(): VipsImageFormat = format
    operator fun component2(): VipsCodecOperationCapability = decode
    operator fun component3(): VipsCodecOperationCapability = encode
    operator fun component4(): List<String> = nativeDependencies

    fun copy(
        format: VipsImageFormat = this.format,
        decode: VipsCodecOperationCapability = this.decode,
        encode: VipsCodecOperationCapability = this.encode,
        nativeDependencies: List<String> = this.nativeDependencies,
    ): VipsCodecCapability = VipsCodecCapability(format, decode, encode, nativeDependencies)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other == null) return false

        return other is VipsCodecCapability &&
                format == other.format &&
                decode == other.decode &&
                encode == other.encode &&
                nativeDependencies == other.nativeDependencies
    }

    override fun hashCode(): Int = hashOf(format, decode, encode, nativeDependencies)

    override fun toString(): String =
        "VipsCodecCapability(format=$format, decode=$decode, encode=$encode, nativeDependencies=$nativeDependencies)"

    private fun readResolve(): Any = copy()

    companion object {
        private const val serialVersionUID: Long = -4414825673788643066L

        /**
         * AVIF 또는 HEIC format의 capability entry를 생성합니다.
         */
        fun heifFamily(
            format: VipsImageFormat,
            decode: VipsCodecOperationCapability,
            encode: VipsCodecOperationCapability,
            nativeDependencies: List<String>,
        ): VipsCodecCapability {
            require(format == VipsImageFormat.AVIF || format == VipsImageFormat.HEIC) {
                "format must be AVIF or HEIC: $format"
            }
            return VipsCodecCapability(format, decode, encode, nativeDependencies)
        }
    }
}

/**
 * backend-level codec capability report입니다.
 *
 * @property backendName `JVips/JNI` 또는 `vips-ffm` 같은 사람이 읽을 수 있는 backend name입니다.
 * @property libvipsVersion backend가 노출할 수 있을 때의 native libvips version입니다.
 * @property stableFormats optional HEIF-family codec 없이 지원되는 format입니다.
 * @property codecs HEIF-family codec capability 목록입니다.
 * @property inspectedOperations 이 report를 위해 inspect한 native libvips operation name입니다.
 */
class VipsCodecCapabilityReport(
    val backendName: String,
    val libvipsVersion: String? = null,
    stableFormats: Set<VipsImageFormat> = DEFAULT_STABLE_FORMATS,
    codecs: List<VipsCodecCapability>,
    inspectedOperations: Set<String> = emptySet(),
): Serializable {

    val stableFormats: Set<VipsImageFormat> = Collections.unmodifiableSet(stableFormats.toSet())
    val codecs: List<VipsCodecCapability> = Collections.unmodifiableList(codecs.toList())
    val inspectedOperations: Set<String> = Collections.unmodifiableSet(inspectedOperations.toSet())

    init {
        backendName.requireNotBlank("backendName")
        libvipsVersion?.requireNotBlank("libvipsVersion")
        require(this.stableFormats.containsAll(DEFAULT_STABLE_FORMATS)) {
            "stableFormats must include JPEG, PNG, and WEBP"
        }
        this.inspectedOperations.forEachIndexed { index, operation ->
            operation.requireNotBlank("inspectedOperations[$index]")
        }
        require(this.codecs.map { it.format }.toSet().size == this.codecs.size) {
            "codecs must not contain duplicate formats"
        }
    }

    /**
     * [format]이 stable unconditional format 중 하나이면 `true`를 반환합니다.
     */
    fun isStableFormat(format: VipsImageFormat): Boolean =
        format in stableFormats

    /**
     * [format]에 해당하는 HEIF-family codec capability를 찾습니다.
     *
     * @throws IllegalArgumentException [format]에 대한 capability가 없으면 던집니다.
     */
    fun codec(format: VipsImageFormat): VipsCodecCapability =
        codecs.firstOrNull { it.format == format }
            ?: throw IllegalArgumentException("No codec capability for $format")

    operator fun component1(): String = backendName
    operator fun component2(): String? = libvipsVersion
    operator fun component3(): Set<VipsImageFormat> = stableFormats
    operator fun component4(): List<VipsCodecCapability> = codecs
    operator fun component5(): Set<String> = inspectedOperations

    fun copy(
        backendName: String = this.backendName,
        libvipsVersion: String? = this.libvipsVersion,
        stableFormats: Set<VipsImageFormat> = this.stableFormats,
        codecs: List<VipsCodecCapability> = this.codecs,
        inspectedOperations: Set<String> = this.inspectedOperations,
    ): VipsCodecCapabilityReport = VipsCodecCapabilityReport(
        backendName,
        libvipsVersion,
        stableFormats,
        codecs,
        inspectedOperations,
    )

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other == null) return false

        return other is VipsCodecCapabilityReport &&
                backendName == other.backendName &&
                libvipsVersion == other.libvipsVersion &&
                stableFormats == other.stableFormats &&
                codecs == other.codecs &&
                inspectedOperations == other.inspectedOperations
    }

    override fun hashCode(): Int = hashOf(
        backendName,
        libvipsVersion,
        stableFormats,
        codecs,
        inspectedOperations,
    )

    override fun toString(): String =
        "VipsCodecCapabilityReport(backendName=$backendName, libvipsVersion=$libvipsVersion, " +
                "stableFormats=$stableFormats, codecs=$codecs, inspectedOperations=$inspectedOperations)"

    private fun readResolve(): Any = copy()

    companion object {
        private const val serialVersionUID: Long = -6234628369549391519L

        /** optional HEIF-family codec에 의존하지 않는 stable libvips format입니다. */
        val DEFAULT_STABLE_FORMATS = setOf(VipsImageFormat.JPEG, VipsImageFormat.PNG, VipsImageFormat.WEBP)
    }
}

/**
 * caller가 제공한 sample bytes로 실행한 opt-in codec smoke test 결과입니다.
 */
data class VipsCodecSmokeResult(
    val backendName: String,
    val format: VipsImageFormat,
    val decoded: Boolean,
    val encoded: Boolean,
    val failureStage: VipsCodecDirection? = null,
    val failureReason: String? = null,
): Serializable {

    init {
        backendName.requireNotBlank("backendName")
        failureReason?.requireNotBlank("failureReason")
        if (failureStage == null) {
            failureReason.requireNull { "failureReason requires failureStage" }
            require(decoded && encoded) { "successful smoke result must decode and encode" }
        } else {
            failureReason.requireNotNull { "failureStage requires failureReason" }
        }
    }

    private fun readResolve(): Any = copy()

    /** decode와 encode stage가 모두 완료되면 `true`입니다. */
    val succeeded: Boolean
        get() = decoded && encoded && failureStage == null

    companion object {
        private const val serialVersionUID: Long = -3548368494090999922L

        /**
         * 성공한 smoke-test result를 생성합니다.
         */
        fun success(backendName: String, format: VipsImageFormat): VipsCodecSmokeResult =
            VipsCodecSmokeResult(
                backendName = backendName,
                format = format,
                decoded = true,
                encoded = true,
            )

        /**
         * 안전한 diagnostic text를 담은 failed smoke-test result를 생성합니다.
         */
        fun failure(
            backendName: String,
            format: VipsImageFormat,
            stage: VipsCodecDirection,
            reason: String,
        ): VipsCodecSmokeResult =
            VipsCodecSmokeResult(
                backendName = backendName,
                format = format,
                decoded = stage != VipsCodecDirection.DECODE,
                encoded = false,
                failureStage = stage,
                failureReason = reason,
            )
    }
}
