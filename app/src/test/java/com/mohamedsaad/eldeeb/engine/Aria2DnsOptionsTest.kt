package com.mohamedsaad.eldeeb.engine

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The bug this pins down: on the phone a TikTok host came back from the engine as
 * "Failed to resolve the hostname v16-webapp-prime.tiktok.com, cause: No address associated
 * with hostname" (aria2 error 19) while the same host opened fine in the browser.
 *
 * aria2 bundles c-ares, which reads /etc/resolv.conf - a file Android does not have - and it
 * asks for an IPv6 address first, treating "no AAAA" as a hard failure. The launcher must
 * therefore resolve through the system resolver and stay on IPv4.
 */
class Aria2DnsOptionsTest {

    private fun command(): List<String> = Aria2Launcher.command(
        Aria2LaunchConfig(
            binary = File("/data/app/lib/arm64-v8a/libaria2c.so"),
            port = 6800,
            secret = "secret",
            downloadDir = File("/storage/emulated/0/Download/ElDeeb"),
            sessionFile = java.io.File("/tmp/aria2-session-test.txt"), logFile = File("/data/cache/aria2.log"),
        ),
    )

    @Test
    fun nameResolutionGoesThroughAndroidNotTheBundledResolver() {
        val cmd = command()
        assertTrue(
            "the engine must not use its own c-ares resolver on Android",
            cmd.contains("--async-dns=false"),
        )
        assertTrue(
            "the engine must not fail a download because a name has no AAAA record",
            cmd.contains("--disable-ipv6=true"),
        )
    }

    @Test
    fun theRestOfTheCommandIsUntouched() {
        val cmd = command()
        assertTrue(cmd.contains("--check-certificate=true"))
        assertTrue(cmd.contains("--continue=true"))
        assertTrue(cmd.contains("--enable-rpc=true"))
        assertTrue(cmd.none { it.startsWith("--async-dns-server") })
    }
}
