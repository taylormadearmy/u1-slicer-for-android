package com.u1.slicer.ui

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption

// NativeMachineProfileValidator and ProjectFilamentImporter normally delete these in finally.
// Everything else, including transient workspaces and AI Paint sources, is out of scope.
private val disposable = Regex("""validation-machine-\d+\.(json|gcode)|project-filaments-\d+\.3mf""")

internal fun clearTemporarySlices(
    cache: File,
    started: Long,
    busy: () -> Boolean,
    remove: (File) -> Boolean = File::delete,
): String {
    var cleared = 0
    var failed = 0
    val files = try { cache.listFiles() } catch (_: SecurityException) { null }
        ?: return "Could not read temporary files."
    for (file in files) {
        if (busy()) return "Cleared $cleared files. Retry after slicing or sending finishes."
        if (!disposable.matches(file.name)) continue
        try {
            if (!Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS)) continue
            if (file.lastModified() !in 1L until started) continue
            if (remove(file)) cleared++ else failed++
        } catch (_: SecurityException) {
            failed++
        }
    }
    return "Cleared $cleared temporary files." + if (failed > 0) " Could not remove $failed." else ""
}
