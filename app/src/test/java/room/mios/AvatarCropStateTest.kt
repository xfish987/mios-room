package room.mios

import org.junit.Assert.*
import org.junit.Test

class AvatarCropStateTest {
    @Test fun portraitAndLandscapeBoundsKeepTheCircleCovered() {
        val wide = AvatarCropState(x = 10f, y = 10f).bounded(1200, 600)
        assertEquals(.5f, wide.x, .0001f); assertEquals(0f, wide.y, .0001f)
        val tall = AvatarCropState(x = -10f, y = -10f).bounded(600, 1200)
        assertEquals(0f, tall.x, .0001f); assertEquals(-.5f, tall.y, .0001f)
    }
    @Test fun zoomKeepsTheChosenFocalPointAndClampsPanning() {
        val zoomed = AvatarCropState().transform(1000, 1000, 2f, pivotX = .2f)
        assertEquals(-.2f, zoomed.x, .0001f)
        val dragged = zoomed.transform(1000, 1000, 1f, dx = 10f, dy = -10f)
        assertEquals(.5f, dragged.x, .0001f); assertEquals(-.5f, dragged.y, .0001f)
        val resetZoom = dragged.transform(1000, 1000, .01f)
        assertEquals(1f, resetZoom.zoom, .0001f); assertEquals(0f, resetZoom.x, .0001f)
    }
}
