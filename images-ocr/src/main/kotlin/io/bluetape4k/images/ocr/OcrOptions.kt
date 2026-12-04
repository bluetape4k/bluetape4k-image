package io.bluetape4k.images.ocr

import io.bluetape4k.ToStringBuilder
import io.bluetape4k.support.hashOf
import io.bluetape4k.support.requireGe
import io.bluetape4k.support.requireGt
import io.bluetape4k.support.requireInRange
import io.bluetape4k.support.requireNotBlank
import io.bluetape4k.support.requireNotEmpty
import net.sourceforge.tess4j.ITessAPI
import java.awt.Rectangle
import java.io.Serializable
import java.util.*

/**
 * Tesseract 기반 OCR recognition option입니다.
 *
 * ## 동작/계약
 * - [languages]는 `+`로 join되어 Tess4J에 Tesseract language expression으로 전달됩니다.
 * - [tessdataPath]는 선택값입니다. 생략하면 Tesseract가 `TESSDATA_PREFIX` 또는 자체
 *   default lookup path에서 trained data를 찾습니다.
 * - [variables]와 [configs]는 OCR 시작 전에 call별 Tess4J instance에 적용됩니다.
 * - [structuredDetail]은 요청할 structured OCR data의 양을 제어합니다.
 * - [regions]는 underlying engine이 region-limited extraction을 지원할 때 caller가
 *   제공한 source region으로 recognition 범위를 제한합니다.
 *
 * ```kotlin
 * val options = OcrOptions(languages = listOf("eng", "kor"))
 * ```
 */
class OcrOptions(
    languages: List<String> = listOf(DEFAULT_LANGUAGE),
    val tessdataPath: String? = null,
    val engineMode: TesseractEngineMode = TesseractEngineMode.DEFAULT,
    val pageSegmentationMode: TesseractPageSegmentationMode = TesseractPageSegmentationMode.AUTO,
    variables: Map<String, String> = emptyMap(),
    configs: List<String> = emptyList(),
    val trimText: Boolean = true,
    val structuredDetail: OcrStructuredDetail = OcrStructuredDetail.PLAIN_TEXT,
    regions: List<OcrRegion> = emptyList(),
): Serializable {

    val languages: List<String> = Collections.unmodifiableList(languages.toList())
    val variables: Map<String, String> = Collections.unmodifiableMap(variables.toMap())
    val configs: List<String> = Collections.unmodifiableList(configs.toList())
    val regions: List<OcrRegion> = Collections.unmodifiableList(regions.toList())

    init {
        this.languages.requireNotEmpty("languages")
        this.languages.forEach { it.requireNotBlank("language") }
        this.tessdataPath?.requireNotBlank("tessdataPath")
        this.variables.keys.forEach { it.requireNotBlank("variable key") }
        this.configs.forEach { it.requireNotBlank("config") }
    }

    /**
     * Tess4J에 전달되는 language expression입니다.
     */
    val languageExpression: String
        get() = languages.joinToString(separator = "+")

    operator fun component1(): List<String> = languages
    operator fun component2(): String? = tessdataPath
    operator fun component3(): TesseractEngineMode = engineMode
    operator fun component4(): TesseractPageSegmentationMode = pageSegmentationMode
    operator fun component5(): Map<String, String> = variables
    operator fun component6(): List<String> = configs
    operator fun component7(): Boolean = trimText
    operator fun component8(): OcrStructuredDetail = structuredDetail
    operator fun component9(): List<OcrRegion> = regions

    fun copy(
        languages: List<String> = this.languages,
        tessdataPath: String? = this.tessdataPath,
        engineMode: TesseractEngineMode = this.engineMode,
        pageSegmentationMode: TesseractPageSegmentationMode = this.pageSegmentationMode,
        variables: Map<String, String> = this.variables,
        configs: List<String> = this.configs,
        trimText: Boolean = this.trimText,
        structuredDetail: OcrStructuredDetail = this.structuredDetail,
        regions: List<OcrRegion> = this.regions,
    ): OcrOptions = OcrOptions(
        languages,
        tessdataPath,
        engineMode,
        pageSegmentationMode,
        variables,
        configs,
        trimText,
        structuredDetail,
        regions,
    )

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other == null) return false

        return other is OcrOptions &&
                languages == other.languages &&
                tessdataPath == other.tessdataPath &&
                engineMode == other.engineMode &&
                pageSegmentationMode == other.pageSegmentationMode &&
                variables == other.variables &&
                configs == other.configs &&
                trimText == other.trimText &&
                structuredDetail == other.structuredDetail &&
                regions == other.regions
    }

    override fun hashCode(): Int = hashOf(
        languages,
        tessdataPath,
        engineMode,
        pageSegmentationMode,
        variables,
        configs,
        trimText,
        structuredDetail,
        regions,
    )

    override fun toString(): String =
        ToStringBuilder(this)
            .add("languages", languages)
            .add("tessdataPath", tessdataPath)
            .add("engineMode", engineMode)
            .add("pageSegmentationMode", pageSegmentationMode)
            .add("variables", variables)
            .add("configs", configs)
            .add("trimText", trimText)
            .add("structuredDetail", structuredDetail)
            .add("regions", regions)
            .toString()

    private fun readResolve(): Any = copy()

    companion object {
        private const val serialVersionUID: Long = -2101859296994037212L

        const val DEFAULT_LANGUAGE: String = "eng"
    }
}

/**
 * [OcrEngine]에 요청하는 structured OCR extraction detail입니다.
 *
 * ## 동작/계약
 * - [PLAIN_TEXT]는 현재 text-only baseline을 보존합니다.
 * - [LINE]은 사용 가능할 때 block 및 line entry를 요청합니다.
 * - [WORD]는 사용 가능할 때 block, line, word entry를 요청합니다.
 */
enum class OcrStructuredDetail {
    PLAIN_TEXT,
    LINE,
    WORD,
}

/**
 * pixel-space OCR bounding box입니다.
 *
 * ## 동작/계약
 * coordinate는 source image coordinate system의 0 기준 pixel 값입니다. width와 height는
 * 양수여야 합니다. engine box data가 없으면 zero-sized box를 만들어내지 않고 OCR entry에서
 * `null`로 모델링합니다.
 */
@ConsistentCopyVisibility
data class OcrBoundingBox private constructor(
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
): Serializable {

    private fun readResolve(): Any = OcrBoundingBox.invoke(x, y, width, height)

    /** Tess4J region API에 넘길 AWT rectangle로 이 box를 변환합니다. */
    fun toAwtRectangle(): Rectangle =
        Rectangle(x, y, width, height)

    /** 이 box가 [region]과 교차하면 `true`를 반환합니다. */
    fun intersects(region: OcrRegion): Boolean =
        toAwtRectangle().intersects(region.boundingBox.toAwtRectangle())

    companion object {
        private const val serialVersionUID: Long = -4678925178294803917L

        operator fun invoke(
            x: Int,
            y: Int,
            width: Int,
            height: Int,
        ): OcrBoundingBox {
            x.requireGe(0, "x")
            y.requireGe(0, "y")
            width.requireGt(0, "width")
            height.requireGt(0, "height")

            return OcrBoundingBox(x, y, width, height)
        }

        fun from(rectangle: Rectangle?): OcrBoundingBox? =
            rectangle
                ?.takeIf { it.x >= 0 && it.y >= 0 && it.width > 0 && it.height > 0 }
                ?.let {
                    OcrBoundingBox(
                        x = it.x,
                        y = it.y,
                        width = it.width,
                        height = it.height,
                    )
                }
    }
}

/**
 * region-limited OCR을 위해 caller가 제공하는 source region입니다.
 *
 * ## 동작/계약
 * [id]는 선택값이며, 인식된 box가 이 region과 교차하면 structured entry로 복사됩니다.
 * 이는 metadata일 뿐이고 storage 및 workflow side effect는 계속 caller 소유입니다.
 */
@ConsistentCopyVisibility
data class OcrRegion private constructor(
    val boundingBox: OcrBoundingBox,
    val id: String?,
): Serializable {

    private fun readResolve(): Any = OcrRegion.invoke(boundingBox, id)

    companion object {
        private const val serialVersionUID: Long = 3158388464829739136L

        operator fun invoke(
            boundingBox: OcrBoundingBox,
            id: String? = null,
        ): OcrRegion {
            id?.requireNotBlank("id")
            return OcrRegion(boundingBox, id)
        }
    }
}

/**
 * [OcrEngine]이 반환하는 OCR result입니다.
 *
 * ## 동작/계약
 * [text]는 [options]가 정의한 engine-level post processing 이후의 정확한 인식 text를 담습니다.
 */
data class OcrResult(
    val text: String,
    val options: OcrOptions,
): Serializable {
    private fun readResolve(): Any = copy()

    companion object {
        private const val serialVersionUID: Long = 4084561701396397733L
    }
}

/**
 * [StructuredOcrEngine]이 반환하는 structured OCR result입니다.
 *
 * ## 동작/계약
 * - [text]는 [OcrResult]와 같은 plain-text extraction surface입니다.
 * - [pages]는 항상 하나 이상의 source page entry를 포함합니다.
 * - [blocks], [lines], [words]는 [OcrOptions.structuredDetail]와 engine support에 따라 채워집니다.
 * - confidence 또는 bounding-box data가 없으면 `null`로 유지됩니다.
 */
class OcrStructuredResult(
    val text: String,
    val options: OcrOptions,
    pages: List<OcrPage>,
    blocks: List<OcrTextBlock> = emptyList(),
    lines: List<OcrTextLine> = emptyList(),
    words: List<OcrWord> = emptyList(),
): Serializable {

    val pages: List<OcrPage> = Collections.unmodifiableList(pages.toList())
    val blocks: List<OcrTextBlock> = Collections.unmodifiableList(blocks.toList())
    val lines: List<OcrTextLine> = Collections.unmodifiableList(lines.toList())
    val words: List<OcrWord> = Collections.unmodifiableList(words.toList())

    init {
        this.pages.requireNotEmpty("pages")
    }

    operator fun component1(): String = text
    operator fun component2(): OcrOptions = options
    operator fun component3(): List<OcrPage> = pages
    operator fun component4(): List<OcrTextBlock> = blocks
    operator fun component5(): List<OcrTextLine> = lines
    operator fun component6(): List<OcrWord> = words

    fun copy(
        text: String = this.text,
        options: OcrOptions = this.options,
        pages: List<OcrPage> = this.pages,
        blocks: List<OcrTextBlock> = this.blocks,
        lines: List<OcrTextLine> = this.lines,
        words: List<OcrWord> = this.words,
    ): OcrStructuredResult = OcrStructuredResult(
        text,
        options,
        pages,
        blocks,
        lines,
        words,
    )

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other == null) return false

        return other is OcrStructuredResult &&
                text == other.text &&
                options == other.options &&
                pages == other.pages &&
                blocks == other.blocks &&
                lines == other.lines &&
                words == other.words
    }

    override fun hashCode(): Int = hashOf(text, options, pages, blocks, lines, words)

    override fun toString(): String =
        "OcrStructuredResult(text=$text, options=$options, pages=$pages, blocks=$blocks, lines=$lines, words=$words)"

    private fun readResolve(): Any = copy()

    companion object {
        private const val serialVersionUID: Long = 6856357658866475452L
    }
}

/**
 * OCR source page metadata입니다.
 */
data class OcrPage(
    val pageIndex: Int,
    val text: String,
    val boundingBox: OcrBoundingBox? = null,
    val confidence: Double? = null,
    val sourceRegion: OcrRegion? = null,
): Serializable {

    init {
        pageIndex.requireGe(0, "pageIndex")
        confidence?.requireInRange(CONFIDENCE_MIN, CONFIDENCE_MAX, "confidence")
    }

    private fun readResolve(): Any = copy()

    companion object {
        private const val serialVersionUID: Long = -7671084136414993225L
    }
}

/**
 * OCR text block entry입니다.
 */
data class OcrTextBlock(
    val pageIndex: Int,
    val text: String,
    val boundingBox: OcrBoundingBox? = null,
    val confidence: Double? = null,
    val sourceRegion: OcrRegion? = null,
): Serializable {

    init {
        pageIndex.requireGe(0, "pageIndex")
        confidence?.requireInRange(CONFIDENCE_MIN, CONFIDENCE_MAX, "confidence")
    }

    private fun readResolve(): Any = copy()

    companion object {
        private const val serialVersionUID: Long = -7691293991597434082L
    }
}

/**
 * OCR text line entry입니다.
 */
data class OcrTextLine(
    val pageIndex: Int,
    val text: String,
    val boundingBox: OcrBoundingBox? = null,
    val confidence: Double? = null,
    val sourceRegion: OcrRegion? = null,
): Serializable {

    init {
        pageIndex.requireGe(0, "pageIndex")
        confidence?.requireInRange(CONFIDENCE_MIN, CONFIDENCE_MAX, "confidence")
    }

    private fun readResolve(): Any = copy()

    companion object {
        private const val serialVersionUID: Long = 7334580711811413156L
    }
}

/**
 * OCR word entry입니다.
 */
data class OcrWord(
    val pageIndex: Int,
    val text: String,
    val boundingBox: OcrBoundingBox? = null,
    val confidence: Double? = null,
    val sourceRegion: OcrRegion? = null,
): Serializable {

    init {
//        pageIndex.requireNonNegative("pageIndex")
//        confidence?.requireConfidence("confidence")
        pageIndex.requireGe(0, "pageIndex")
        confidence?.requireInRange(CONFIDENCE_MIN, CONFIDENCE_MAX, "confidence")
    }

    private fun readResolve(): Any = copy()

    companion object {
        private const val serialVersionUID: Long = 1134024054627217479L
    }
}

/**
 * Tess4J OCR engine mode constant를 감싸는 안정적인 wrapper입니다.
 */
enum class TesseractEngineMode(
    val value: Int,
) {
    TESSERACT_ONLY(ITessAPI.TessOcrEngineMode.OEM_TESSERACT_ONLY),
    LSTM_ONLY(ITessAPI.TessOcrEngineMode.OEM_LSTM_ONLY),
    TESSERACT_LSTM_COMBINED(ITessAPI.TessOcrEngineMode.OEM_TESSERACT_LSTM_COMBINED),
    DEFAULT(ITessAPI.TessOcrEngineMode.OEM_DEFAULT),
}

/**
 * Tess4J page segmentation mode constant를 감싸는 안정적인 wrapper입니다.
 */
enum class TesseractPageSegmentationMode(
    val value: Int,
) {
    OSD_ONLY(ITessAPI.TessPageSegMode.PSM_OSD_ONLY),
    AUTO_OSD(ITessAPI.TessPageSegMode.PSM_AUTO_OSD),
    AUTO_ONLY(ITessAPI.TessPageSegMode.PSM_AUTO_ONLY),
    AUTO(ITessAPI.TessPageSegMode.PSM_AUTO),
    SINGLE_COLUMN(ITessAPI.TessPageSegMode.PSM_SINGLE_COLUMN),
    SINGLE_BLOCK_VERTICAL_TEXT(ITessAPI.TessPageSegMode.PSM_SINGLE_BLOCK_VERT_TEXT),
    SINGLE_BLOCK(ITessAPI.TessPageSegMode.PSM_SINGLE_BLOCK),
    SINGLE_LINE(ITessAPI.TessPageSegMode.PSM_SINGLE_LINE),
    SINGLE_WORD(ITessAPI.TessPageSegMode.PSM_SINGLE_WORD),
    CIRCLE_WORD(ITessAPI.TessPageSegMode.PSM_CIRCLE_WORD),
    SINGLE_CHAR(ITessAPI.TessPageSegMode.PSM_SINGLE_CHAR),
    SPARSE_TEXT(ITessAPI.TessPageSegMode.PSM_SPARSE_TEXT),
    SPARSE_TEXT_OSD(ITessAPI.TessPageSegMode.PSM_SPARSE_TEXT_OSD),
    RAW_LINE(ITessAPI.TessPageSegMode.PSM_RAW_LINE),
}

//internal fun Int.requireNonNegative(name: String) {
//    require(this >= 0) { "$name must be >= 0, but was $this" }
//}
//
//internal fun Double.requireConfidence(name: String) {
//    require(isFinite()) { "$name must be finite, but was $this" }
//    require(this in CONFIDENCE_MIN..CONFIDENCE_MAX) { "$name must be in 0.0..100.0, but was $this" }
//}

private const val CONFIDENCE_MIN = 0.0
private const val CONFIDENCE_MAX = 100.0
