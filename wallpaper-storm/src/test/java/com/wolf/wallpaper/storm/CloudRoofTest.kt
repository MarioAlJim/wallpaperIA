package com.wolf.wallpaper.storm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class CloudRoofTest {

    @Test
    fun coversTheWholeTopEdge_whateverTheWindAndTheScreen() {
        for (aspect in floatArrayOf(0.45f, 0.75f, 2.2f)) {
            for (wind in floatArrayOf(-0.5f, 0f, 0.5f)) {
                val roof = CloudRoof()
                roof.renew(aspect, true, 12)
                val shift = (0.3f * aspect + 0.12f) * SceneManager.parallaxDepthFactor(0.3f)
                repeat(3000) {
                    roof.update(1f / 30f, aspect, wind, true, 12)
                    for (step in -20..20) {
                        val x = aspect * step / 20f
                        for (moved in floatArrayOf(-shift, 0f, shift)) {
                            assertTrue("Gap at $x", roof.clouds.any {
                                abs(it.positionX + moved - x) <= it.halfWidth * 0.6f && it.positionY + it.scale * 0.5f > 1f
                            })
                        }
                    }
                }
            }
        }
    }

    @Test
    fun cloudsNeverChangeInSight() {
        val aspect = 0.45f
        val roof = CloudRoof()
        roof.renew(aspect, true, 12)
        var before = roof.clouds.associateWith { it.positionX to it.scale }
        repeat(6000) {
            roof.update(1f / 30f, aspect, 0.5f, true, 12)
            for (cloud in roof.clouds) {
                val (x, scale) = before.getValue(cloud)
                if (abs(cloud.positionX - x) > 0.1f) {
                    assertTrue(abs(x) - scale * StormCloud.HALF_WIDTH_PER_SCALE > aspect)
                    assertTrue(abs(cloud.positionX) - cloud.halfWidth > aspect)
                }
            }
            before = roof.clouds.associateWith { it.positionX to it.scale }
        }
    }

    @Test
    fun isThereOnlyWithClouds() {
        val config = SceneManagerTest.MockConfigProvider().apply { mockCloudDensity = 1 }
        val scene = SceneManager(null, config)
        scene.onSurfaceChanged(1080, 2400)
        assertTrue(scene.getRoofClouds().isNotEmpty())
        assertEquals(1, scene.getClouds().size)
        config.mockCloudDensity = 0
        repeat(90) { scene.update(1f / 30f) }
        assertTrue(scene.getRoofClouds().isEmpty())
    }
}
