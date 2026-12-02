package app.athercommunity.patches.shared

import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility

object Constants {
    /**
     * Ather official app (13.6.0, Play build 327).
     * Distributed as XAPK (split APKs) on APKMirror.
     */
    val ATHER_COMPAT = Compatibility(
        name = "Ather",
        packageName = "com.athermobileapp",
        apkFileType = ApkFileType.XAPK,
        appIconColor = 0xFFD400, // Ather yellow
        targets = listOf(
            AppTarget(version = "13.6.0"),
            // Newer releases are expected to work but need re-verification.
            AppTarget(version = null, isExperimental = true)
        )
    )
}
