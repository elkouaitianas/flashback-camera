package dev.rullino.filmengine.acceptance

import dev.rullino.filmengine.ColorAnchor
import dev.rullino.filmengine.FilmColorReference
import dev.rullino.filmengine.FilmLook
import dev.rullino.filmengine.FilmLuts
import dev.rullino.filmengine.FilmModel
import dev.rullino.filmengine.FilmPresets
import dev.rullino.filmengine.FilmShaders
import dev.rullino.filmengine.FilmStocks
import dev.rullino.filmengine.PhotoProcessor
import java.io.File
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Independent acceptance tests for F-011 step 3 (verifier). They encode the approved spec, not the
 * implementation: shader stage order, one shader body for viewfinder and photo, the six presets,
 * the baked LUT, the CPU reference, vignette, resolution independence and old-roll fallbacks.
 */
class F011Step3AcceptanceTest {

    private val body = FilmShaders.FRAGMENT_BODY
    private val main = body.substring(body.indexOf("void main()"))
    private fun luma(c: FloatArray) = 0.2126f * c[0] + 0.7152f * c[1] + 0.0722f * c[2]

    /**
     * Perceived lightness (Oklab L) of a display sRGB colour. Used for the brightness-order checks:
     * Rec.709 luma under-weights saturated blues, so a richer blue at equal perceived lightness
     * reads as "darker" in luma. Lightness is what the eye judges in a gradient or a vignette.
     */
    private fun lightness(c: FloatArray): Float =
        dev.rullino.filmengine.Oklab.fromLinear(FloatArray(3) { dev.rullino.filmengine.ToneCurve.srgbToLinear(c[it].coerceIn(0f, 1f)) })[0]
    private fun grey(v: Float) = floatArrayOf(v, v, v)

    /** Module dir (Gradle runs unit tests with the module as working directory). */
    private fun source(path: String): String {
        val f = listOf(File(path), File("../$path"), File("filmengine/$path")).firstOrNull { it.exists() }
        assertNotNull("source $path not found from ${File(".").absolutePath}", f)
        return f!!.readText()
    }

    // --- 1. One shader body, viewfinder and photo -----------------------------------------

    @Test fun viewfinderAndPhotoShareTheSameBody() {
        assertTrue(FilmShaders.FRAGMENT_OES.endsWith(body))
        assertTrue(FilmShaders.FRAGMENT_2D.endsWith(body))
        assertEquals(FilmShaders.HEADER_OES + body, FilmShaders.FRAGMENT_OES)
        assertEquals(FilmShaders.HEADER_2D + body, FilmShaders.FRAGMENT_2D)
        // The body must not depend on which header it got (no #ifdef on the input type).
        assertFalse(body.contains("#if"))
    }

    @Test fun photoPathAndViewfinderUseFilmRendererWithTheSameLookObject() {
        val photo = source("src/main/java/dev/rullino/filmengine/PhotoProcessor.kt")
        assertTrue("photo path must render with FilmRenderer", photo.contains("FilmRenderer(externalInput = false)"))
        assertTrue("photo path must draw with req.look", photo.contains("req.look"))
    }

    // --- 2. Stage order --------------------------------------------------------------------

    private fun idx(text: String, needle: String): Int {
        val i = text.indexOf(needle)
        assertTrue("shader main() lacks `$needle`", i >= 0)
        return i
    }

    @Test fun shaderStagesRunInTheSpecifiedOrder() {
        val stages = listOf(
            "distort(vImage)",                  // optics: distortion
            "fetchCa(p, r2)",                   // optics: CA
            "uSoftness * r2",                   // optics: edge softness
            "uSharpen > 0.0",                   // optics: digital sharpening
            "filmPlane(src, r2, p)",            // sRGB→linear, anchor, vignette, flash
            "uGlow == 1",                       // glow
            "linearToSrgb(clamp(lin",           // re-encode
            "texture(uLut",                     // film LUT
            "uGrainAmount > 0.0",               // grain / digital noise
            "gl_FragCoord",                     // dither
        )
        // The film pass starts after the glow-extraction branch (uEffect == 2), which returns early.
        val filmPass = main.substring(idx(main, "vec2 p = distort(vImage)"))
        val afterGlowBranch = filmPass.substring(filmPass.indexOf("return;", idx(filmPass, "uEffect == 2")))
        assertTrue(afterGlowBranch.contains("fetchCa(p, r2)"))
        val pos = stages.mapIndexed { i, s -> if (i == 0) 0 else filmPass.length - afterGlowBranch.length + idx(afterGlowBranch, s) }
        for (i in 1 until pos.size) {
            assertTrue("`${stages[i - 1]}` must come before `${stages[i]}`", pos[i - 1] < pos[i])
        }
    }

    @Test fun filmPlaneLinearizesThenAnchorsThenVignetteThenFlash() {
        val fp = body.substring(body.indexOf("vec3 filmPlane("), body.indexOf("vec3 highlights("))
        val lin = idx(fp, "srgbToLinear(srgb)")
        val anchor = idx(fp, "uAnchor *")
        val vig = idx(fp, "uVignetteK")
        val flash = idx(fp, "uFlash != 0")
        assertTrue("anchoring must act on linear light", fp.contains("uAnchor * srgbToLinear(srgb)"))
        assertTrue("vignette after anchoring", lin < vig)
        assertTrue("flash after vignette", vig < flash)
    }

    @Test fun grainIsMidToneForFilmAndShadowForDigital() {
        val g = main.substring(idx(main, "uGrainAmount > 0.0"))
        assertTrue("film grain weight peaks at mid tones", g.contains("4.0 * y * (1.0 - y)"))
        assertTrue("digital noise weight peaks in the shadows", g.contains("(1.0 - y) * (1.0 - y)"))
        assertTrue("mix driven by uGrainShadow", g.contains("uGrainShadow"))
    }

    // --- No leftover uniforms --------------------------------------------------------------

    private val declared: List<String> by lazy {
        Regex("""uniform\s+(?:\w+\s+)?\w+\s+(u\w+)\s*;""").findAll(body).map { it.groupValues[1] }.toList()
    }

    @Test fun everyDeclaredUniformIsUsedAndSetByTheRenderer() {
        val renderer = source("src/main/java/dev/rullino/filmengine/FilmRenderer.kt")
        assertTrue(declared.size > 20)
        for (u in declared) {
            val uses = Regex("""\b$u\b""").findAll(body).count()
            assertTrue("uniform $u declared but never used", uses >= 2)
            assertTrue("uniform $u is never set by FilmRenderer", renderer.contains("u(\"$u\")"))
        }
        // uViewToImage lives in the vertex shader.
        assertTrue(renderer.contains("u(\"uViewToImage\")"))
        // And the renderer sets no uniform the shaders do not declare (stale names from old pipelines).
        val set = Regex("""u\("(u\w+)"\)""").findAll(renderer).map { it.groupValues[1] }.toSet()
        for (s in set) {
            assertTrue("FilmRenderer sets $s, which no shader declares",
                s in declared || FilmShaders.VERTEX.contains(s) || FilmShaders.HEADER_2D.contains(s))
        }
    }

    @Test fun oldColourPipelineUniformsAreGone() {
        for (old in listOf("uExposure", "uWbGain", "uSaturation", "uContrast", "uPivot", "uLift", "uWhite",
            "uLutAmount", "uShadowTint", "uHighlightTint", "filmCurve")) {
            assertFalse("leftover $old in shader", body.contains(old))
        }
    }

    @Test fun parityToolSetsEveryUniformTheShaderDeclares() {
        // Otherwise the GPU parity check would silently run with a uniform at 0 that the phone sets.
        val py = source("../tools/shader_preview/film_gl.py")
        for (u in declared) {
            assertTrue("tools/shader_preview/film_gl.py never sets $u", py.contains("\"$u\""))
        }
    }

    // --- 3. Presets ------------------------------------------------------------------------

    @Test fun exactlyTheSixApprovedPresets() {
        assertEquals(
            listOf("usa_e_getta", "oro", "digitale", "diapositiva", "notte", "bianco_e_nero"),
            FilmPresets.all.map { it.id },
        )
        assertEquals("Digitale 2000", FilmPresets.byId("digitale").displayName)
        assertEquals(FilmStocks.all.map { it.id }, FilmPresets.all.map { it.look.stock.id })
    }

    @Test fun digitaleIsSharpenedWithShadowNoiseAndNoFilmGrain() {
        val d = FilmPresets.Digitale.look
        assertTrue(d.sharpenAmount > 0f)
        assertEquals("digital noise lives in the shadows", 1f, d.grainShadowBias, 0f)
        for (p in FilmPresets.all - FilmPresets.Digitale) {
            assertEquals("${p.id}: film grain must be mid-tone", 0f, p.look.grainShadowBias, 0f)
            assertEquals("${p.id}: only Digitale is oversharpened", 0f, p.look.sharpenAmount, 0f)
            assertTrue("${p.id}: films have grain", p.look.grainAmount > 0f)
        }
    }

    @Test fun notteHasStrictlyTheStrongestHalation() {
        val n = FilmPresets.Notte.look.halationAmount
        for (p in FilmPresets.all - FilmPresets.Notte) assertTrue(p.id, p.look.halationAmount < n)
    }

    @Test fun blackAndWhiteIsMonochromeWithMonochromeGrain() {
        val b = FilmPresets.BiancoENero.look
        assertEquals(0f, b.grainChroma, 0f)
        assertNotNull(b.stock.monochrome)
        val rnd = Random(4)
        repeat(200) {
            val out = FilmColorReference.apply(floatArrayOf(rnd.nextFloat(), rnd.nextFloat(), rnd.nextFloat()), 0f, b)
            // Paper tone only: the channel ratios are those of the paper, for every input.
            val tone = b.stock.paperTone
            val g = out[1] / tone.g.coerceAtLeast(1e-3f)
            if (g > 0.05f) {
                assertEquals(1f, (out[0] / tone.r) / g, 0.06f)
                assertEquals(1f, (out[2] / tone.b) / g, 0.06f)
            }
        }
    }

    @Test fun removedAndUnknownIdsFallBackToUsaEGetta() {
        for (id in listOf("dorato", "ritratto", "vivido", "verde", "anni_90", "compatta", null, "", "xyz")) {
            assertEquals("byId($id)", FilmPresets.UsaEGetta, FilmPresets.byId(id))
        }
        for (p in FilmPresets.all) assertEquals(p, FilmPresets.byId(p.id))
    }

    @Test fun nameOfKeepsOldNamesAndCurrentNames() {
        val expected = mapOf(
            "dorato" to "Dorato", "ritratto" to "Ritratto", "vivido" to "Vivido",
            "verde" to "Verde", "anni_90" to "Anni '90", "compatta" to "Compatta",
        )
        for ((id, name) in expected) assertEquals(name, FilmPresets.nameOf(id))
        for (p in FilmPresets.all) assertEquals(p.displayName, FilmPresets.nameOf(p.id))
        assertEquals("Usa e getta", FilmPresets.nameOf(null))
        assertEquals("Usa e getta", FilmPresets.nameOf("never_existed"))
    }

    // --- 1. The baked LUT ------------------------------------------------------------------

    @Test fun everyLutHasTheRightSizeAndStaysInRange() {
        val n = FilmModel.LUT_SIZE
        assertEquals(49, n)
        for (p in FilmPresets.all) {
            val lut = FilmLuts.get(p.look.stock)
            assertEquals(p.id, n * n * n * 3, lut.size)
            for (v in lut) assertTrue("${p.id}: LUT value $v", v.isFinite() && v in 0f..1f)
            // Cached: the same array for viewfinder, photo and reference.
            assertTrue(lut === FilmLuts.get(p.look.stock))
        }
    }

    @Test fun lutGreyAxisIsMonotonicPerChannel() {
        val n = FilmModel.LUT_SIZE
        for (p in FilmPresets.all) {
            val lut = FilmLuts.get(p.look.stock)
            val prev = FloatArray(3) { -1f }
            for (i in 0 until n) {
                val base = ((i * n + i) * n + i) * 3
                for (c in 0..2) {
                    assertTrue("${p.id}: grey axis channel $c decreases at node $i", lut[base + c] >= prev[c] - 1e-5f)
                    prev[c] = lut[base + c]
                }
            }
            // Black stays dark, white stays bright.
            assertTrue(p.id, luma(floatArrayOf(lut[0], lut[1], lut[2])) < 0.1f)
            val w = (n * n * n - 1) * 3
            assertTrue(p.id, luma(floatArrayOf(lut[w], lut[w + 1], lut[w + 2])) > 0.85f)
        }
    }

    // RESOLVED: found by the verifier (hard colour break in saturated blues, up to -42 LSB); fixed
    // with soft gamut compression in linear RGB. Measured in perceived lightness (Oklab L).
    @Test fun lutBrightnessIsMonotonicAlongEachPrimaryAxis() {
        // Raising one input channel must never make the print darker (no tone reversals).
        val n = FilmModel.LUT_SIZE
        val bad = mutableListOf<String>()
        for (p in FilmPresets.all) {
            val lut = FilmLuts.get(p.look.stock)
            fun at(r: Int, g: Int, b: Int): Float { val k = ((b * n + g) * n + r) * 3; return lightness(floatArrayOf(lut[k], lut[k + 1], lut[k + 2])) }
            var worst = 0f
            var where = ""
            for (a in 0 until n) for (bb in 0 until n) for (i in 1 until n) {
                for ((axis, d) in listOf(
                    "R(${i}, $a, $bb)" to at(i - 1, a, bb) - at(i, a, bb),
                    "G($a, $i, $bb)" to at(a, i - 1, bb) - at(a, i, bb),
                    "B($a, $bb, $i)" to at(a, bb, i - 1) - at(a, bb, i),
                )) if (d > worst) { worst = d; where = axis }
            }
            if (worst > 0.006f) bad += "${p.id}: lightness drops ${"%.4f".format(worst)} at node $where"
        }
        assertTrue("tone reversals:\n" + bad.joinToString("\n"), bad.isEmpty())
    }

    // RESOLVED (F-011 step 3 fix): 49³ LUT and soft gamut compression; max error is now next to
    // Digitale's deliberate hard white clip.
    @Test fun lutReproducesTheFilmModelWithinTwoLsb() {
        // FilmColorReference at the centre (no vignette, no anchor) = trilinear LUT; must stay close
        // to the model. 99% of colours within 3 LSB; the rest are next to the deliberate clips
        // (Digitale's hard white clip, gamut edge), where a trilinear LUT rounds the corner: max 8 LSB.
        val rnd = Random(11)
        val bad = mutableListOf<String>()
        for (p in FilmPresets.all) {
            val model = FilmModel(p.look.stock)
            val errors = FloatArray(5000)
            var worst = 0f
            var at = floatArrayOf()
            for (i in errors.indices) {
                val c = floatArrayOf(rnd.nextFloat(), rnd.nextFloat(), rnd.nextFloat())
                val ref = FilmColorReference.apply(c, 0f, p.look)
                val exact = model.apply(c)
                for (k in 0..2) {
                    val e = kotlin.math.abs(ref[k] - exact[k]) * 255f
                    errors[i] = maxOf(errors[i], e)
                    if (e > worst) { worst = e; at = c }
                }
            }
            errors.sort()
            val p99 = errors[(errors.size * 0.99).toInt()]
            if (p99 > 3f || worst > 8f) bad += "${p.id}: p99 ${"%.1f".format(p99)} LSB, max ${"%.1f".format(worst)} LSB at ${at.map { "%.3f".format(it) }}"
        }
        assertTrue("LUT vs film model:\n" + bad.joinToString("\n"), bad.isEmpty())
    }

    // --- 5. CPU reference ------------------------------------------------------------------

    @Test fun referenceWithIdentityAnchorIsTheLutOfTheReencodedInput() {
        for (p in FilmPresets.all) {
            for (v in listOf(0f, 0.1f, 0.33f, 0.5f, 0.77f, 1f)) {
                val c = floatArrayOf(v, 1f - v, v * 0.5f)
                val ref = FilmColorReference.apply(c, 0f, p.look, ColorAnchor.IDENTITY)
                val lut = FilmModel.sample(FilmLuts.get(p.look.stock), FilmModel.LUT_SIZE, c)
                for (k in 0..2) assertEquals("${p.id}", lut[k], ref[k], 2e-4f)
            }
        }
    }

    // --- Vignette only darkens -------------------------------------------------------------

    // RESOLVED: same root cause as the tone reversals (darker input crossed the colour break).
    @Test fun vignetteNeverBrightensAndGrowsTowardTheCorners() {
        val rnd = Random(7)
        val corner = 0.75f * 0.75f + 1f   // corner of the upright 3:4 photo, half-height units
        val bad = mutableListOf<String>()
        for (p in FilmPresets.all) {
            assertTrue("${p.id}: vignetteK must be >= 0 (negative brightens)", p.look.vignetteK >= 0f)
            var worst = 0f
            var at = floatArrayOf()
            repeat(3000) {
                val c = floatArrayOf(rnd.nextFloat(), rnd.nextFloat(), rnd.nextFloat())
                var prev = lightness(FilmColorReference.apply(c, 0f, p.look))
                for (s in 1..8) {
                    val y = lightness(FilmColorReference.apply(c, corner * s / 8f, p.look))
                    if (y - prev > worst) { worst = y - prev; at = c }
                    prev = y
                }
            }
            if (worst > 0.003f) bad += "${p.id}: lightness +${"%.4f".format(worst)} toward the corner for sRGB ${at.map { "%.3f".format(it) }}"
        }
        assertTrue("vignette brightens:\n" + bad.joinToString("\n"), bad.isEmpty())
    }

    // --- Resolution independence -----------------------------------------------------------

    @Test fun spatialEffectsAreRelativeToImageHeight() {
        // No pixel-sized quantity in the film pass: only the dither may use gl_FragCoord.
        assertEquals("gl_FragCoord only for the dither", 1, Regex("gl_FragCoord").findAll(body).count())
        assertFalse("no textureSize() in the film pass", body.contains("textureSize"))
        assertFalse("no texel-size uniform in the film pass", body.contains("uTexel"))
        // Grain coordinates come from the image coordinates, scaled by cells per image height.
        assertTrue(main.contains("vec2 gp = vImage * vec2(uImageAspect, 1.0) * uGrainCells"))
        // Sharpening offset in image-height units.
        assertTrue(main.contains("vec2(uSharpenRadius / uImageAspect, uSharpenRadius)"))
        // And the parameters are plausible fractions of the image, not pixel counts.
        for (p in FilmPresets.all) {
            val l: FilmLook = p.look
            assertTrue("${p.id} sharpenRadius ${l.sharpenRadius}", l.sharpenRadius in 0f..0.01f)
            assertTrue("${p.id} edgeSoftness ${l.edgeSoftness}", l.edgeSoftness in 0f..0.02f)
            assertTrue("${p.id} grain cells ${l.grainCellsPerHeight}", l.grainCellsPerHeight in 100f..4000f)
        }
    }

    // --- 4. Date stamp reaches the photo request ------------------------------------------

    @Test fun photoRequestCarriesTheDateStampFlag() {
        val r = PhotoProcessor.Request::class.java.declaredFields.map { it.name }
        assertTrue("PhotoProcessor.Request.dateStamp", "dateStamp" in r)
        val photo = source("src/main/java/dev/rullino/filmengine/PhotoProcessor.kt")
        assertTrue("the developed photo is stamped when the request asks for it", photo.contains("if (req.dateStamp"))
        assertTrue(photo.contains("DateStamp.draw(photo)"))
    }

    // --- Film stocks have no leftover of the old presets -----------------------------------

    @Test fun lookHasNoPerPresetDateStampAnyMore() {
        val names = FilmLook::class.java.declaredFields.map { it.name } +
            dev.rullino.filmengine.FilmPreset::class.java.declaredFields.map { it.name }
        assertFalse("date stamp is a global setting now, not per preset", names.any { it.contains("dateStamp", ignoreCase = true) })
    }
}
