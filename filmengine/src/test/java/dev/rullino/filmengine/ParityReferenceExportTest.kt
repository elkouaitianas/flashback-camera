package dev.rullino.filmengine

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Exports the presets and the CPU reference output for a grid of uniform patches to
 * `build/parity/reference.json`. `tools/shader_preview/parity_check.py` renders the same grid
 * with the real shader on a GPU and compares (GPU/CPU parity, P4.2).
 */
class ParityReferenceExportTest {

    @Test fun exportReference() {
        val cols = PATCH_COLS
        val rows = PATCH_ROWS
        val aspect = cols * PATCH_W / (rows * PATCH_H)   // 3:4 image
        val colours = sampleColours()
        val sb = StringBuilder()
        sb.append("{\n  \"cols\": $cols, \"rows\": $rows, \"aspect\": $aspect,\n")
        sb.append("  \"glow\": {\"workHeight\": ${FilmGlow.WORK_HEIGHT}, \"levels\": ${FilmGlow.LEVELS}},\n")
        sb.append("  \"colours\": [").append(colours.joinToString(",") { arr(it) }).append("],\n")
        sb.append("  \"presets\": [\n")
        // Every preset, plus one case with a non-symmetric anchoring matrix (catches a transposed upload).
        val anchor = floatArrayOf(1.10f, 0.04f, -0.02f, 0.03f, 0.95f, 0.05f, -0.01f, 0.02f, 0.90f)
        val cases = FilmPresets.all.map { Triple(it.id, it, ColorAnchor.IDENTITY) } +
            Triple("usa_e_getta_anchored", FilmPresets.UsaEGetta, anchor)
        cases.forEachIndexed { pi, (id, p, m) ->
            val out = colours.mapIndexed { i, c ->
                val x = (i % cols + 0.5f) / cols
                val y = (i / cols + 0.5f) / rows
                val qx = (x - 0.5f) * aspect * 2f
                val qy = (y - 0.5f) * 2f
                FilmColorReference.apply(c, qx * qx + qy * qy, p.look, m)
            }
            val name = if (m === ColorAnchor.IDENTITY) p.displayName else "${p.displayName} + ancoraggio"
            sb.append("    {\"id\": \"$id\", \"name\": \"$name\", \"look\": ${lookJson(p.look)}, \"anchor\": ${arr(m)},\n")
            sb.append("     \"expected\": [").append(out.joinToString(",") { arr(it) }).append("]}")
            sb.append(if (pi < cases.size - 1) ",\n" else "\n")
        }
        sb.append("  ]\n}\n")
        val f = File("build/parity/reference.json")
        f.parentFile.mkdirs()
        f.writeText(sb.toString())
        assertTrue(f.length() > 0)
    }

    private fun arr(v: FloatArray) = v.joinToString(",", "[", "]")
    private fun rgb(v: Rgb) = "[${v.r},${v.g},${v.b}]"

    private fun lookJson(l: FilmLook) = listOf(
        "chromaticAberration" to "${l.chromaticAberration}", "edgeSoftness" to "${l.edgeSoftness}",
        "vignetteK" to "${l.vignetteK}", "exposureEv" to "${l.exposureEv}", "wbGain" to rgb(l.wbGain),
        "saturation" to "${l.saturation}", "contrast" to "${l.contrast}", "pivot" to rgb(l.pivot),
        "blackLift" to rgb(l.blackLift), "white" to "${l.white}", "shadowTint" to rgb(l.shadowTint),
        "highlightTint" to rgb(l.highlightTint), "grainAmount" to "${l.grainAmount}",
        "grainCellsPerHeight" to "${l.grainCellsPerHeight}", "grainChroma" to "${l.grainChroma}",
        "distortion" to "${l.distortion}", "glowThreshold" to "${l.glowThreshold}",
        "halationAmount" to "${l.halationAmount}", "halationTint" to rgb(l.halationTint),
        "bloomAmount" to "${l.bloomAmount}", "glowRadius" to "${l.glowRadius}",
        "lutSize" to "${ProceduralLut.SIZE}",
        "lut" to (l.lut?.let { r -> ProceduralLut.generate(r).joinToString(",", "[", "]") { (it.toInt() and 255).toString() } } ?: "null"),
    ).joinToString(", ", "{", "}") { "\"${it.first}\": ${it.second}" }

    /** 48 colours: grey ramp, approximate ColorChecker values, deterministic pseudo-random. */
    private fun sampleColours(): List<FloatArray> {
        val list = mutableListOf<FloatArray>()
        for (i in 0 until 12) { val v = i / 11f; list += floatArrayOf(v, v, v) }
        val checker = intArrayOf(
            0x735244, 0xC29682, 0x627A9D, 0x576C43, 0x8580B1, 0x67BDAA, 0xD67E2C, 0x505BA6, 0xC15A63,
            0x5E3C6C, 0x9DBC40, 0xE0A32E, 0x383D96, 0x469449, 0xAF363C, 0xE7C71F, 0xBB5695, 0x0885A1,
        )
        for (c in checker) list += floatArrayOf((c shr 16 and 255) / 255f, (c shr 8 and 255) / 255f, (c and 255) / 255f)
        var s = 12345L
        fun next(): Float { s = (s * 6364136223846793005L + 1442695040888963407L); return ((s ushr 40) and 0xFFFF) / 65535f }
        while (list.size < PATCH_COLS * PATCH_ROWS) list += floatArrayOf(next(), next(), next())
        // Exact 8-bit values, as the GPU check feeds an 8-bit image.
        return list.map { c -> FloatArray(3) { Math.round(c[it] * 255f) / 255f } }
    }

    companion object {
        const val PATCH_COLS = 6
        const val PATCH_ROWS = 8
        const val PATCH_W = 100f
        const val PATCH_H = 100f
    }
}
