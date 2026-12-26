package com.example.shizuku_rotation

import android.content.Context

class PrivilegedService : IPrivilegedGrantService.Stub {
    constructor() : super()
    constructor(context: Context) : super()

    override fun grantWriteSettings(pkg: String): String {
        val process = ProcessBuilder("appops", "set", pkg, "android:write_settings", "allow")
            .redirectErrorStream(true)
            .start()
        val out = process.inputStream.bufferedReader().use { it.readText() }
        val code = process.waitFor()
        return "exit=" + code + " out=" + out.trim()
    }

    override fun destroy() {
        System.exit(0)
    }
}