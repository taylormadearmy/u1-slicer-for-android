package com.u1.slicer

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NativeTbbSerialShimTest {

    @Test
    fun `both TBB include spellings are intercepted by Android serial shim`() {
        val nativeRoot = locateNativeRoot()
        val cmake = File(nativeRoot, "CMakeLists.txt").readText()
        val legacy = File(nativeRoot, "extern/tbb_serial/tbb/parallel_for.h")
        val oneApi = File(nativeRoot, "extern/tbb_serial/oneapi/tbb/parallel_for.h")
        val printObject = File(nativeRoot, "orcaslicer/src/libslic3r/PrintObject.cpp").readText()

        assertTrue(legacy.isFile)
        assertTrue(oneApi.isFile)
        assertTrue(oneApi.readText().contains("#include <tbb/parallel_for.h>"))
        // EXTERN_DIR may be an external dependency cache. The shim must always
        // come from the same source tree as the Android bridge.
        val shim = cmake.indexOf("include_directories(BEFORE \"\${CMAKE_CURRENT_SOURCE_DIR}/extern/tbb_serial\")")
        val fallback = cmake.indexOf("include_directories(\"\${EXTERN_DIR}/tbb/include\")")
        assertTrue("Missing checkout-local serial shim", shim >= 0)
        assertTrue("Real TBB must follow the shim", fallback > shim)
        val legacyInclude = printObject.indexOf("#include <tbb/parallel_for.h>")
        assertTrue(legacyInclude >= 0)
        assertTrue(printObject.indexOf("#include <oneapi/tbb/parallel_for.h>") > legacyInclude)
    }

    private fun locateNativeRoot(): File {
        var cursor = File(System.getProperty("user.dir")).absoluteFile
        repeat(5) {
            File(cursor, "src/main/cpp/CMakeLists.txt").takeIf(File::isFile)?.let {
                return it.parentFile
            }
            File(cursor, "app/src/main/cpp/CMakeLists.txt").takeIf(File::isFile)?.let {
                return it.parentFile
            }
            cursor = cursor.parentFile ?: return@repeat
        }
        error("Unable to locate app/src/main/cpp")
    }
}
