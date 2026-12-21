package com.personal.sotwidget

import org.json.JSONObject

/** The OTA reader accepts exactly the version and artifact contract of release.yml. */
internal object UpdateReleasePolicy {
    private val versionPattern = Regex("^(0|[1-9][0-9]{0,3})\\.(0|[1-9][0-9]?)\\.(0|[1-9][0-9]?)$")
    private val digestPattern = Regex("^[0-9a-f]{64}$", RegexOption.IGNORE_CASE)
    const val MAX_APK_BYTES = 128L * 1024L * 1024L

    fun versionCode(version: String): Int {
        val match = versionPattern.matchEntire(version)
            ?: error("Release tag must use MAJOR.MINOR.PATCH, for example v2.6.2.")
        val (major, minor, patch) = match.destructured
        return major.toInt() * 10_000 + minor.toInt() * 100 + patch.toInt()
    }

    fun validDigest(digest: String) = digestPattern.matches(digest)

    fun validate(release: AppRelease) {
        require(release.versionName != "2.0.4") { "This release has been quarantined." }
        require(versionCode(release.versionName) == release.versionCode) { "Release version metadata disagrees." }
        require(release.downloadUrl == "https://github.com/2022Brave/SOT-Widget/releases/download/v${release.versionName}/app-release.apk") {
            "Unexpected release APK download address."
        }
        require(release.sizeBytes in 1L..MAX_APK_BYTES) { "Release APK size is missing or outside the supported limit." }
        require(validDigest(release.sha256)) { "The release APK has no valid SHA-256 digest." }
    }

    fun parse(json: JSONObject, installedCode: Int): AppRelease? {
        require(!json.optBoolean("draft") && !json.optBoolean("prerelease")) { "Only published stable releases are supported." }
        val tag = json.optString("tag_name")
        require(tag.startsWith("v")) { "Invalid stable release tag." }
        val version = tag.removePrefix("v")
        val code = versionCode(version)
        if (code <= installedCode) return null
        val assets = json.optJSONArray("assets") ?: error("This release has no APK asset.")
        val apk = (0 until assets.length()).mapNotNull { assets.optJSONObject(it) }
            .filter { it.optString("name") == "app-release.apk" }.singleOrNull()
            ?: error("The latest release must contain exactly one app-release.apk.")
        val digest = apk.optString("digest")
        require(digest.startsWith("sha256:", ignoreCase = true)) { "The release APK has no SHA-256 digest." }
        return AppRelease(version, code, apk.optString("browser_download_url"), apk.optLong("size", 0L),
            json.optString("body", ""), digest.substringAfter(":").lowercase(java.util.Locale.ROOT)).also(::validate)
    }
}
