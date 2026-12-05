package io.bluetape4k.images.vips

import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldContain
import io.bluetape4k.assertions.shouldNotContain
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

class VipsReadmeContractTest {

    @Test
    fun `locale READMEs inject a selected backend instead of inventing API factories`() {
        readmes.forEach { readme ->
            readme shouldNotContain "vipsRuntimeOf()"
            readme shouldNotContain "runtimeOnly(\"io.github.bluetape4k.image:bluetape4k-images-vips-"
            readme shouldContain "val runtime: VipsRuntime"
            readme shouldContain "val loadImage: (Path) -> VipsImage"
            readme shouldContain "ffmVipsImageOf"
            readme shouldContain "jvipsImageOf"
            readme shouldContain "implementation(\"io.github.bluetape4k.image:bluetape4k-images-vips-java21:"
            readme shouldContain "implementation(\"io.github.bluetape4k.image:bluetape4k-images-vips-java25:"
            readme shouldContain "brew install vips"
            readme shouldContain "--enable-native-access=ALL-UNNAMED"

            providerUnqualifiedFactoryInvocation.containsMatchIn(readme).shouldBeFalse()
        }
    }

    @Test
    fun `binding-neutral VipsImage KDoc delegates image loading to the caller`() {
        val kdoc = readRepositoryFile("images-vips-api/src/main/kotlin/io/bluetape4k/images/vips/VipsImage.kt")

        kdoc shouldContain "loadImage"
        providerUnqualifiedFactoryInvocation.containsMatchIn(kdoc).shouldBeFalse()
    }

    private fun readRepositoryFile(relativePath: String): String {
        var directory: Path? = Paths.get("").toAbsolutePath().normalize()
        while (directory != null) {
            val candidate = directory.resolve(relativePath)
            if (Files.isRegularFile(candidate)) {
                return Files.readString(candidate)
            }
            directory = directory.parent
        }
        error("Could not locate repository file: $relativePath")
    }

    private val readmes: List<String>
        get() = listOf(
            readRepositoryFile("images-vips-api/README.md"),
            readRepositoryFile("images-vips-api/README.ko.md"),
        )

    private companion object {
        val providerUnqualifiedFactoryInvocation = Regex("(?m)^\\s*(?:val\\s+\\w+\\s*=\\s*)?vipsImageOf\\(")
    }
}
