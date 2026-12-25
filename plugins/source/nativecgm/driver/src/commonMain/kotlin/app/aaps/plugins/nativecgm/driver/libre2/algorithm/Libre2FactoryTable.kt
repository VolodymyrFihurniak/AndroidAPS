/*
 * Ported to Kotlin from Juggluco (libre2_imp/processing), as changed by Glucy 1.3.4-Alpha.
 * Copyright (C) 2021 Jaap Korthals Altes <jaapkorthalsaltes@gmail.com>, GPL-3.0-or-later.
 * What was taken from where: plugins/source/nativecgm/driver/NOTICE.
 */
package app.aaps.plugins.nativecgm.driver.libre2.algorithm

/** The factory calibration table: for the 1023 indexes a sensor can carry, its sensitivity and its offset step. */
internal object Libre2FactoryTable {

    private class Run(val sensitivity: Float, val firstBias: Int)

    /** One sensitivity for a run of indexes, as the bits of a float, so no digit is lost. */
    private val sensitivityBits = intArrayOf(
        0x3d1a99aa, 0x3d1c2580, 0x3d1db538, 0x3d1f48eb, 0x3d20e0b6, 0x3d227c97, 0x3d241c90, 0x3d25c09f,
        0x3d2768fb, 0x3d291588, 0x3d2ac662, 0x3d2c7b89, 0x3d2e3517, 0x3d2ff328, 0x3d31b585, 0x3d337c7f,
        0x3d3547fb, 0x3d371815, 0x3d38eccb, 0x3d3ac61f, 0x3d3ca446, 0x3d3e873f, 0x3d406ef0, 0x3d425b8f,
        0x3d444d37, 0x3d4643b1, 0x3d483f34, 0x3d4a3fda, 0x3d4c45a3, 0x3d4e5090, 0x3d5060bb, 0x3d52763f,
        0x3d549101, 0x3d56b11c, 0x3d58d6c6, 0x3d5b01e4, 0x3d5d3290, 0x3d5f68cc, 0x3d61a4b0, 0x3d63e659,
        0x3d662dc7, 0x3d687b14, 0x3d6ace40, 0x3d6d274b, 0x3d6f866b, 0x3d71eba0, 0x3d7456ea, 0x3d76c864,
        0x3d794028, 0x3d7bbe37, 0x3d7e42c6, 0x3d8066d0, 0x3d81af8b, 0x3d82fb85, 0x3d844adb, 0x3d859d7e,
        0x3d86f38a, 0x3d884d0b, 0x3d89a9f5, 0x3d8b0a62, 0x3d8c6e53, 0x3d8dd5d4, 0x3d8f40f3, 0x3d90afa3,
        0x3d92220c, 0x3d93982e, 0x3d9511fb, 0x3d968f9c, 0x3d981111, 0x3d999659, 0x3d9b1f83, 0x3d9caca9,
        0x3d9e3dbe, 0x3d9fd2ce, 0x3da16bf6, 0x3da30934, 0x3da4aa97, 0x3da6501e, 0x3da7f9e4, 0x3da9a7ea,
        0x3dab5a3c, 0x3dad10e8, 0x3daecbee, 0x3db08b68, 0x3db24f66, 0x3db417d8, 0x3db5e4e7, 0x3db7b685,
        0x3db98cdc, 0x3dbb67dd, 0x3dbd4797, 0x3dbf2c30, 0x3dc1158f, 0x3dc303db, 0x3dc4f715, 0x3dc6ef58,
        0x3dc8ec96, 0x3dcaeef7, 0x3dccf67b, 0x3dcf0330, 0x3dd11523, 0x3dd32c62, 0x3dd548fa, 0x3dd76b06,
        0x3dd99278, 0x3ddbbf79, 0x3dddf209, 0x3de02a35, 0x3de2680a, 0x3de4aba4, 0x3de6f50f, 0x3de9444c,
        0x3deb9976, 0x3dedf49a, 0x3df055c6, 0x3df2bd07, 0x3df52a77, 0x3df79e17, 0x3dfa17f4, 0x3dfc9837,
        0x3dff1edf, 0x3e00d5fd, 0x3e021fcb, 0x3e036ced
    )

    private val runs: List<Run> = buildList {
        sensitivityBits.forEachIndexed { i, bits ->
            val length = if (i in 64..86 || i >= 116) 9 else 8
            repeat(length) { add(Run(Float.fromBits(bits), (if (i < 87) 3 else 4) + it)) }
        }
    }

    val size: Int get() = runs.size

    fun sensitivity(index: Int): Float = runs[index - 1].sensitivity
    fun bias(index: Int): Int = runs[index - 1].firstBias
}
