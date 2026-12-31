package com.subhashh.lumen.ui.places

import com.subhashh.lumen.data.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The map's pins come from the photos' own coordinates. What must never happen again: a library
 * drawn as one pin because everything was put on a town's middle.
 */
class PhotoPinsTest {
    private fun view(lat: Double, lon: Double) = GlobeView(lat, lon)

    @Test
    fun photosInDifferentStreetsAreDifferentPins() {
        // Two points about a kilometre apart, the globe drawn 400 px across and looking straight at them.
        val centre = GeoPoint(30.0444, 31.2357)
        val near = GeoPoint(30.0534, 31.2357)
        val pins = photoPins(listOf(1L to centre, 2L to near), view(centre.latitude, centre.longitude), radius = 400f, apart = 30f)
        assertEquals("two places a kilometre apart are two pins", 2, pins.size)
        assertTrue("each pin stands for one photo", pins.all { it.count == 1 })
        assertTrue("the pins are not on the same spot", kotlin.math.abs(pins[0].x - pins[1].x) + kotlin.math.abs(pins[0].y - pins[1].y) > 1f)
    }

    @Test
    fun photosOnTheSameSpotAreOneCountedPin() {
        val here = GeoPoint(30.0444, 31.2357)
        val pins = photoPins(listOf(1L to here, 2L to here, 3L to here), view(here.latitude, here.longitude), radius = 400f, apart = 30f)
        assertEquals("the same coordinates are one pin", 1, pins.size)
        assertEquals("and it counts all three", 3, pins.single().count)
        assertEquals("with their ids", listOf(1L, 2L, 3L), pins.single().media)
    }

    @Test
    fun everyPinKeepsItsOwnCoordinates() {
        val a = GeoPoint(30.0444, 31.2357)
        val b = GeoPoint(30.0600, 31.3000)
        val pins = photoPins(listOf(7L to a, 8L to b), view(30.05, 31.26), radius = 600f, apart = 20f)
        assertEquals(setOf(7L, 8L), pins.flatMap { it.media }.toSet())
        assertEquals("a pin carries the point it was made from", setOf(a, b), pins.mapNotNull { it.point }.toSet())
    }

    @Test
    fun theFarSideIsNotDrawn() {
        // Looking at Egypt, a photo in Chile is behind the globe.
        val pins = photoPins(listOf(1L to GeoPoint(-33.45, -70.66)), view(30.0, 31.0), radius = 400f, apart = 30f)
        assertTrue("nothing is drawn on the far side", pins.isEmpty())
    }

    @Test
    fun aPhotoWithNoCoordinatesIsNeverAPin() {
        // What the map is given: only the photos that have a point. None is invented here.
        val pins = photoPins(emptyList(), view(30.0, 31.0), radius = 400f, apart = 30f)
        assertTrue(pins.isEmpty())
    }
}
