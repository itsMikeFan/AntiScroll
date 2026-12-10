package io.github.itsmikefan.antiscroll.core

object Versions {
    /** The release workflow tags `v0.1.<versionCode>`, so the code is the last number. */
    fun versionCodeFromTag(tag: String): Int? = tag.substringAfterLast('.').toIntOrNull()
}
