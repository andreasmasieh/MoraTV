package com.moratv.home

import android.content.Context
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.math.BigInteger
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec

/**
 * Talks to the projector's own network-debugging port (127.0.0.1:5555) so Home can run a shell
 * command like "dumpsys meminfo" with shell rights, without a PC. The first time, the projector
 * shows "Allow network debugging?" once; choose Always allow with the remote.
 */
internal object AdbLocal {
    private const val CNXN = 0x4e584e43
    private const val AUTH = 0x48545541
    private const val OPEN = 0x4e45504f
    private const val OKAY = 0x59414b4f
    private const val CLSE = 0x45534c43
    private const val WRTE = 0x45545257
    private val SHA1_PREFIX = byteArrayOf(
        0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e,
        0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14
    )

    /** Result of the last attempt, for the UI. */
    @Volatile
    var state: String = "idle" // idle, waiting (approval on screen), ok, off (port closed), denied

    @Synchronized
    fun exec(c: Context, cmd: String?): String? {
        val s = Socket()
        try {
            s.connect(InetSocketAddress("127.0.0.1", 5555), 1500)
            s.soTimeout = 10000
            val input = DataInputStream(s.getInputStream())
            val out = s.getOutputStream()
            val kp = keys(c)
            send(out, CNXN, 0x01000001, 256 * 1024, "host::\u0000".toByteArray(StandardCharsets.US_ASCII))
            var sentSig = false
            var sentKey = false
            while (true) {
                val m = read(input)
                if (m.cmd == CNXN) break
                if (m.cmd != AUTH || m.arg0 != 1) continue
                if (!sentSig) {
                    val sig = Signature.getInstance("NONEwithRSA")
                    sig.initSign(kp.private)
                    sig.update(SHA1_PREFIX)
                    sig.update(m.data)
                    send(out, AUTH, 2, 0, sig.sign())
                    sentSig = true
                } else if (!sentKey) {
                    state = "waiting"
                    send(
                        out,
                        AUTH,
                        3,
                        0,
                        (pubKey(kp.public as RSAPublicKey) + " moratv\u0000").toByteArray(StandardCharsets.US_ASCII)
                    )
                    sentKey = true
                    s.soTimeout = 60000 // waiting for "Always allow" on screen
                } else {
                    state = "denied"
                    return null
                }
            }
            s.soTimeout = 15000
            send(out, OPEN, 1, 0, "shell:$cmd\u0000".toByteArray(StandardCharsets.UTF_8))
            val buf = ByteArrayOutputStream()
            var remote = 0
            while (true) {
                val m = read(input)
                if (m.cmd == OKAY) {
                    remote = m.arg0
                    continue
                }
                if (m.cmd == WRTE) {
                    buf.write(m.data)
                    send(out, OKAY, 1, m.arg0, ByteArray(0))
                    continue
                }
                if (m.cmd == CLSE) {
                    send(out, CLSE, 1, remote, ByteArray(0))
                    break
                }
            }
            state = "ok"
            return buf.toString("UTF-8")
        } catch (_: ConnectException) {
            state = "off"
            return null
        } catch (_: SocketTimeoutException) {
            if (state != "waiting") state = "off"
            return null
        } catch (_: Throwable) {
            if (state != "waiting") state = "off"
            return null
        } finally {
            try {
                s.close()
            } catch (_: Throwable) {
            }
        }
    }

    @Throws(Exception::class)
    private fun send(out: OutputStream, cmd: Int, a0: Int, a1: Int, data: ByteArray) {
        val b = ByteBuffer.allocate(24 + data.size).order(ByteOrder.LITTLE_ENDIAN)
        var sum = 0
        for (x in data) sum += x.toInt() and 0xff
        b.putInt(cmd).putInt(a0).putInt(a1).putInt(data.size).putInt(sum).putInt(cmd.inv()).put(data)
        out.write(b.array())
        out.flush()
    }

    @Throws(Exception::class)
    private fun read(input: DataInputStream): Msg {
        val h = ByteArray(24)
        input.readFully(h)
        val b = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN)
        val cmd = b.getInt()
        val arg0 = b.getInt()
        val arg1 = b.getInt()
        val len = b.getInt()
        val data = ByteArray(len)
        input.readFully(data)
        return Msg(cmd, arg0, arg1, data)
    }

    // ---------------------------------------------------------------- keys
    @Throws(Exception::class)
    private fun keys(c: Context): KeyPair {
        val pri = File(c.filesDir, "adbkey")
        val pub = File(c.filesDir, "adbkey.pub")
        val kf = KeyFactory.getInstance("RSA")
        if (pri.exists() && pub.exists()) {
            val p = kf.generatePrivate(PKCS8EncodedKeySpec(readAll(pri)))
            val q = kf.generatePublic(X509EncodedKeySpec(readAll(pub)))
            return KeyPair(q, p)
        }
        val g = KeyPairGenerator.getInstance("RSA")
        g.initialize(2048)
        val kp = g.generateKeyPair()
        writeAll(pri, kp.private.encoded)
        writeAll(pub, kp.public.encoded)
        return kp
    }

    /** Android's adb public key format: words, n0inv, modulus (LE), rr (LE), exponent; base64. */
    private fun pubKey(k: RSAPublicKey): String {
        val n = k.modulus
        val words = 64
        val r32 = BigInteger.ONE.shiftLeft(32)
        val n0inv = n.mod(r32).modInverse(r32).negate().mod(r32)
        val rr = BigInteger.ONE.shiftLeft(words * 32 * 2).mod(n)
        val b = ByteBuffer.allocate(4 + 4 + words * 4 + words * 4 + 4).order(ByteOrder.LITTLE_ENDIAN)
        b.putInt(words).putInt(n0inv.toInt())
        putLE(b, n, words)
        putLE(b, rr, words)
        b.putInt(k.publicExponent.toInt())
        return Base64.encodeToString(b.array(), Base64.NO_WRAP)
    }

    private fun putLE(b: ByteBuffer, v: BigInteger, words: Int) {
        val mask = BigInteger.ONE.shiftLeft(32).subtract(BigInteger.ONE)
        for (i in 0 until words) {
            b.putInt(v.shiftRight(i * 32).and(mask).toInt())
        }
    }

    @Throws(Exception::class)
    private fun readAll(f: File): ByteArray {
        FileInputStream(f).use { input ->
            val d = ByteArray(f.length().toInt())
            DataInputStream(input).readFully(d)
            return d
        }
    }

    @Throws(Exception::class)
    private fun writeAll(f: File, d: ByteArray) {
        FileOutputStream(f).use { o -> o.write(d) }
    }

    private class Msg(val cmd: Int, val arg0: Int, val arg1: Int, val data: ByteArray)
}
