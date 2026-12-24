package app.pocketkoan.ui

import app.pocketkoan.ui.markdown.LatexLruCache
import app.pocketkoan.ui.markdown.isLatexBitmapSizeAllowed
import app.pocketkoan.ui.markdown.isLatexSourceRenderable
import app.pocketkoan.ui.markdown.sanitizeLatexSource
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LatexPlanTest {

    @Test
    fun sanitizeDropsControlsAndNormalizesWhitespace() {
        assertThat(sanitizeLatexSource("  \\frac{1}{2}\n\t ")).isEqualTo("\\frac{1}{2}")
        assertThat(sanitizeLatexSource("a\nb\u0000c")).isEqualTo("a bc")
    }

    @Test
    fun rejectsEmptyAndOversizedSources() {
        assertThat(isLatexSourceRenderable("")).isFalse()
        assertThat(isLatexSourceRenderable("   ")).isFalse()
        assertThat(isLatexSourceRenderable("x^2 + \\frac{a}{b}")).isTrue()
        assertThat(isLatexSourceRenderable("x".repeat(4096))).isTrue()
        assertThat(isLatexSourceRenderable("x".repeat(4097))).isFalse()
    }

    @Test
    fun rejectsHostileBraceNestingAndControls() {
        val ok = "{".repeat(48) + "x" + "}".repeat(48)
        val tooDeep = "{".repeat(49) + "x" + "}".repeat(49)
        assertThat(isLatexSourceRenderable(ok)).isTrue()
        assertThat(isLatexSourceRenderable(tooDeep)).isFalse()
        assertThat(isLatexSourceRenderable("a\u0000b")).isFalse()
        assertThat(isLatexSourceRenderable("a\u0007b")).isFalse()
    }

    @Test
    fun bitmapSizeGuardRejectsEmptyNegativeAndHugeDimensions() {
        assertThat(isLatexBitmapSizeAllowed(100, 100)).isTrue()
        assertThat(isLatexBitmapSizeAllowed(1, 1)).isTrue()
        assertThat(isLatexBitmapSizeAllowed(0, 10)).isFalse()
        assertThat(isLatexBitmapSizeAllowed(10, 0)).isFalse()
        assertThat(isLatexBitmapSizeAllowed(-5, 10)).isFalse()
        assertThat(isLatexBitmapSizeAllowed(8193, 1)).isFalse()
        assertThat(isLatexBitmapSizeAllowed(1, 8193)).isFalse()
        assertThat(isLatexBitmapSizeAllowed(8192, 245)).isFalse()
        assertThat(isLatexBitmapSizeAllowed(8192, 244)).isTrue()
    }

    @Test
    fun lruCacheEvictsLeastRecentlyUsedEntry() {
        val cache = LatexLruCache<String, Int>(2)
        cache.put("a", 1)
        cache.put("b", 2)
        assertThat(cache.get("a")).isEqualTo(1)
        cache.put("c", 3)
        assertThat(cache.size()).isEqualTo(2)
        assertThat(cache.get("a")).isEqualTo(1)
        assertThat(cache.get("b")).isNull()
        assertThat(cache.get("c")).isEqualTo(3)
        cache.clear()
        assertThat(cache.size()).isEqualTo(0)
    }

    @Test
    fun lruCacheHonoursTotalWeightBudget() {
        val cache = LatexLruCache<String, Int>(maxEntries = 10, maxWeight = 100L) { it.toLong() }
        cache.put("a", 40)
        cache.put("b", 40)
        cache.put("c", 40)
        // a + b + c exceed 100, so the least recently used entry (a) is evicted.
        assertThat(cache.get("a")).isNull()
        assertThat(cache.get("b")).isEqualTo(40)
        assertThat(cache.get("c")).isEqualTo(40)
        // A single entry heavier than the whole budget is not kept at all.
        cache.put("huge", 500)
        assertThat(cache.get("huge")).isNull()
        assertThat(cache.size()).isEqualTo(0)
    }
}
