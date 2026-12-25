package app.aaps.core.interfaces.di

import dev.zacsweers.metro.Qualifier

/**
 * autoISF build: multibinding qualifier for the test sensor and the test pump. Only the separate test apps merge this
 * bucket (`-PaapsTestApp`, `-PaapsSensorTest`), so an app a person loops with, and a follower, never offer made up glucose
 * from the test sensor.
 */
@Qualifier
annotation class TestDevices
