package dev.rullino.filmengine

import org.junit.Assert.assertEquals
import org.junit.Test

class FrameGeometryTest {
    private fun assertPoint(ex: Float, ey: Float, p: Pair<Float, Float>) {
        assertEquals(ex, p.first, 1e-5f)
        assertEquals(ey, p.second, 1e-5f)
    }

    @Test fun portraitPhoneBackCamera() {
        // 4:3 landscape sensor buffer, rotated 90° to portrait 3:4, shown in a 3:4 view.
        val g = FrameGeometry(1440, 1080, 90, 1080, 1440)
        assertEquals(0.75f, g.imageAspect, 1e-6f)
        // Same aspect: the view shows the whole frame (identity).
        assertPoint(0f, 0f, FrameGeometry.transform(g.viewToImage, 0f, 0f))
        assertPoint(1f, 1f, FrameGeometry.transform(g.viewToImage, 1f, 1f))
        // Turning the buffer 90° clockwise makes it upright, so the image top is the buffer's left side.
        assertPoint(0f, 0.5f, FrameGeometry.transform(g.imageToBuffer, 0.5f, 1f))
        assertPoint(0.5f, 0.5f, FrameGeometry.transform(g.imageToBuffer, 0.5f, 0.5f))
    }

    @Test fun streamWithCameraTransformNeedsNoExtraTurnInPortrait() {
        // Back camera, portrait UI: SurfaceTexture already turns the buffer upright.
        // Total rotation 90 (photo is 3:4 portrait), nothing left for the shader.
        val g = FrameGeometry(1440, 1080, 90, 1080, 1440, samplerRotationDegrees = 0)
        assertEquals(0.75f, g.imageAspect, 1e-6f)
        assertPoint(0.5f, 1f, FrameGeometry.transform(g.imageToBuffer, 0.5f, 1f))
        assertPoint(0.2f, 0.3f, FrameGeometry.transform(g.imageToBuffer, 0.2f, 0.3f))
    }

    @Test fun rotationsAreInverseConsistent() {
        // Rotating image→buffer for r and then for (360 - r) gives back the point.
        for (r in listOf(0, 90, 180, 270)) {
            val a = FrameGeometry(4, 3, r, 3, 4).imageToBuffer
            val b = FrameGeometry(4, 3, (360 - r) % 360, 3, 4).imageToBuffer
            val p = FrameGeometry.transform(a, 0.2f, 0.7f)
            assertPoint(0.2f, 0.7f, FrameGeometry.transform(b, p.first, p.second))
        }
    }

    @Test fun narrowViewCropsSidesCentred() {
        // 3:4 image in a 9:16 view: fill crops the sides, keeps full height.
        val g = FrameGeometry(1440, 1080, 90, 900, 1600)
        val left = FrameGeometry.transform(g.viewToImage, 0f, 0f)
        val right = FrameGeometry.transform(g.viewToImage, 1f, 1f)
        assertEquals(1f - right.first, left.first, 1e-5f)
        assertEquals(0f, left.second, 1e-6f)
        assertEquals(1f, right.second, 1e-6f)
        assertEquals((900f / 1600f) / 0.75f, right.first - left.first, 1e-5f)
    }
}
