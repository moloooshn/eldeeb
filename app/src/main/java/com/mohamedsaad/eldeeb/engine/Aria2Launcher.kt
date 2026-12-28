package com.mohamedsaad.eldeeb.engine

import java.io.File

data class Aria2LaunchConfig(
    val binary: File,
    val port: Int,
    val secret: String,
    val downloadDir: File,
    val logFile: File,
    /** Where the download queue is kept between runs. */
    val sessionFile: File = File(System.getProperty("java.io.tmpdir") ?: ".", "aria2-session.txt"),
    val split: Int = 16,
    val connectionsPerServer: Int = 16,
    /** Path to the packaged CA bundle. Without it aria2 cannot verify any HTTPS server. */
    val caBundle: File? = null,
    val dht: Boolean = true,
    val lpd: Boolean = false,
    val seed: Boolean = false,
    val seedRatio: Float = 1.0f,
)

/** Builds the aria2c command line. Kept free of Android types so tests can use it. */
object Aria2Launcher {

    /** How long a seeding torrent may run: a week, so the ratio is what actually stops it. */
    const val SEED_MINUTES = 10080

    const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14; Mobile) ElDeeb/0.1"

    fun command(config: Aria2LaunchConfig): List<String> = listOf(
        config.binary.absolutePath,
        "--enable-rpc=true",
        "--rpc-listen-all=false",
        "--rpc-listen-port=${config.port}",
        "--rpc-secret=${config.secret}",
        "--dir=${config.downloadDir.absolutePath}",
        "--continue=true",
        "--file-allocation=none",
        "--auto-file-renaming=true",
        "--min-split-size=${Aria2Options.MIN_SPLIT_SIZE}",
        "--split=${config.split}",
        "--max-connection-per-server=${config.connectionsPerServer}",
        "--enable-color=false",
        "--summary-interval=0",
        "--console-log-level=notice",
        "--log=${config.logFile.absolutePath}",
        "--log-level=notice",
        "--disk-cache=16M",
        // The queue is written to disk every few seconds and read back on the next start, so
        // closing the app no longer empties the list. aria2's control files continue each
        // download from the byte it stopped at.
        "--save-session=${config.sessionFile.absolutePath}",
        "--save-session-interval=10",
        "--input-file=${config.sessionFile.absolutePath}",
        "--user-agent=$USER_AGENT",
        "--follow-torrent=mem",
        "--bt-enable-lpd=${config.lpd}",
        "--enable-dht=${config.dht}",
        "--bt-save-metadata=true",
        // Seeding is off unless asked for: seed-time 0 stops aria2 the moment the download
        // completes, which is what a download manager should do by default.
        "--seed-time=${if (config.seed) SEED_MINUTES else 0}",
        "--seed-ratio=${if (config.seed) config.seedRatio else 0.0f}",
        // Certificate verification stays on. We only tell the engine where the CA store is,
        // because its default desktop paths do not exist on Android.
        "--check-certificate=true",
        // Name resolution goes through Android's own resolver, not aria2's bundled c-ares.
        // c-ares reads /etc/resolv.conf, a file Android does not have, so its answers come from
        // nowhere: with async DNS on, a hostname that Chrome resolves fine comes back as
        // "Failed to resolve the hostname ... No address associated with hostname" (error 19).
        // With async DNS off aria2 calls getaddrinfo, which is netd: per-network DNS, private
        // DNS and VPN all work.
        "--async-dns=false",
        // IPv4 only. The engine otherwise asks for an IPv6 address first and treats "this name
        // has no AAAA" as a hard failure instead of falling back to the IPv4 addresses that do
        // exist - the same error 19, on hosts that are perfectly reachable over IPv4.
        "--disable-ipv6=true",
    ) + listOfNotNull(config.caBundle?.let { "--ca-certificate=${it.absolutePath}" })
}
