package dev.rullino.filmengine

/**
 * Baked film LUTs, one per stock, shared by the viewfinder, the photo pipeline and the CPU
 * reference. Baking takes a noticeable fraction of a second on a phone, so the app calls
 * [prewarm] off the main thread at start-up; [get] bakes on demand if needed.
 */
object FilmLuts {
    private val cache = HashMap<FilmStock, FloatArray>()

    /** The stock's LUT ([FilmModel.bakeLut] layout, size [FilmModel.LUT_SIZE]). Thread-safe. */
    fun get(stock: FilmStock): FloatArray =
        synchronized(cache) { cache[stock] } ?: FilmModel(stock).bakeLut().also { lut ->
            synchronized(cache) { cache.putIfAbsent(stock, lut) }
        }

    /** Bakes every preset's LUT. Call from a background thread. */
    fun prewarm() {
        for (p in FilmPresets.all) get(p.look.stock)
    }
}
