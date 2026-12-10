package io.github.itsmikefan.antiscroll.core

object Versions {
    /** True when release tag "v1.2.3" is newer than installed version name "1.2.2" (suffixes ignored). */
    fun isNewer(tag: String, installed: String): Boolean {
        val a = parts(tag) ?: return false
        val b = parts(installed) ?: return true
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    private fun parts(v: String): List<Int>? =
        Regex("""^v?(\d+(?:\.\d+)*)""").find(v.trim())?.groupValues?.get(1)?.split('.')?.map { it.toInt() }
}
