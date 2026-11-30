package dev.celastrina.build

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ApkArtworkTest {
    // aapt2 xmltree/resources shape; optimized APK file paths need not retain resource names.
    private val manifest = """
        E: application (line=32)
          A: http://schemas.android.com/apk/res/android:icon(0x01010002)=@0x7f0a0000
          A: http://schemas.android.com/apk/res/android:banner(0x010103f2)=@0x7f050002
          E: activity (line=43)
    """.trimIndent()
    private val resources = """
        resource 0x7f050002 drawable/banner
          (mdpi) (file) res/a.png type=PNG
        resource 0x7f0a0000 mipmap/ic_launcher
          (mdpi) (file) res/b.png type=PNG
    """.trimIndent()

    @Test fun `main artwork survives renamed optimized APK files`() {
        assertEquals(emptyList(), ApkArtwork.problems(false, manifest, resources, setOf("res/a.png", "res/b.png")))
    }

    @Test fun `main artwork cannot pass as Nightly artwork`() {
        assertEquals(2, ApkArtwork.problems(true, manifest, resources, setOf("res/a.png", "res/b.png")).size)
    }

    @Test fun `artwork reference must resolve to a packaged file`() {
        val problems = ApkArtwork.problems(false, manifest, resources, setOf("res/a.png"))
        assertEquals(1, problems.size)
        assertTrue(problems.single().contains("ic_launcher"))
    }
}
