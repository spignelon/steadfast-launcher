package app.steadfast.launcher.safeweb

import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.system.StructPollfd
import android.util.Log
import app.steadfast.launcher.safeweb.dns.DnsResponder
import app.steadfast.launcher.safeweb.dns.IpPacket
import app.steadfast.launcher.safeweb.dns.PacketRouter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.FileDescriptor
import java.util.concurrent.atomic.AtomicInteger

/**
 * Reads packets from the VPN's tunnel and answers them. One thread does the reading ([run]); each DNS question is then handled
 * by its own coroutine on [scope] so a slow upstream never holds up the others. At most [MAX_IN_FLIGHT] questions are open at
 * once (the rest are dropped: the app asks again), each for at most [QUESTION_TIMEOUT_MS].
 *
 * The tunnel only carries traffic for the filter's addresses (see SafeWebVpnService), so there is no packet forwarding here:
 * a packet is a DNS question, or it is refused at once.
 */
class DnsTunnel(
    private val tun: FileDescriptor,
    private val responder: DnsResponder,
    private val scope: CoroutineScope,
    private val debug: Boolean,
) {
    private val wake: Array<FileDescriptor> = Os.pipe()
    private val writeLock = Any()
    private val inFlight = AtomicInteger(0)
    private val wakeLock = Any()
    private var wakeClosed = false
    @Volatile private var stopped = false

    /** Blocks until [stop] is called or the tunnel closes. Returns true when it ended because it was told to. */
    fun run(): Boolean {
        val fds = arrayOf(
            StructPollfd().apply { fd = tun; events = OsConstants.POLLIN.toShort() },
            StructPollfd().apply { fd = wake[0]; events = OsConstants.POLLIN.toShort() },
        )
        val buf = ByteArray(BUFFER)
        try {
            while (!stopped) {
                fds[0].revents = 0; fds[1].revents = 0
                try { Os.poll(fds, -1) } catch (e: ErrnoException) { if (e.errno == OsConstants.EINTR) continue else break }
                if (fds[1].revents.toInt() != 0) break
                val ev = fds[0].revents.toInt()
                if (ev and (OsConstants.POLLERR or OsConstants.POLLHUP or OsConstants.POLLNVAL) != 0) break
                if (ev and OsConstants.POLLIN == 0) continue
                val n = try { Os.read(tun, buf, 0, buf.size) } catch (e: ErrnoException) {
                    if (e.errno == OsConstants.EAGAIN || e.errno == OsConstants.EINTR) continue else break
                }
                if (n > 0) handle(buf, n)
            }
        } finally {
            // Closed under the lock stop() uses, so stop() can never write to a descriptor number that was already reused.
            synchronized(wakeLock) { wakeClosed = true; runCatching { Os.close(wake[0]) }; runCatching { Os.close(wake[1]) } }
        }
        return stopped
    }

    fun stop() {
        stopped = true
        synchronized(wakeLock) { if (!wakeClosed) runCatching { Os.write(wake[1], byteArrayOf(1), 0, 1) } }
    }

    private fun handle(buf: ByteArray, n: Int) {
        val packet = IpPacket.parse(buf, n)
        when (val out = PacketRouter.route(packet)) {
            is PacketRouter.Out.None -> {}
            is PacketRouter.Out.Reply -> write(out.bytes)
            is PacketRouter.Out.Query -> {
                if (inFlight.incrementAndGet() > MAX_IN_FLIGHT) { inFlight.decrementAndGet(); return }
                scope.launch {
                    try {
                        val reply = withTimeoutOrNull(QUESTION_TIMEOUT_MS) { responder.answer(out.packet) }
                        if (reply != null) write(reply)
                    } catch (e: Exception) {
                        if (debug) Log.w(TAG, "question failed: ${e.javaClass.simpleName}")
                    } finally {
                        inFlight.decrementAndGet()
                    }
                }
            }
        }
    }

    private fun write(bytes: ByteArray) {
        synchronized(writeLock) {
            var tries = 0
            while (true) {
                try { Os.write(tun, bytes, 0, bytes.size); return } catch (e: ErrnoException) {
                    // the tunnel's queue is full for a moment: wait a little, then give up on this one packet
                    if (e.errno == OsConstants.EAGAIN && ++tries < 5) { try { Thread.sleep(3) } catch (_: InterruptedException) { return } } else return
                }
            }
        }
    }

    companion object {
        const val TAG = "SteadfastSafeWeb"
        const val MAX_IN_FLIGHT = 64
        const val QUESTION_TIMEOUT_MS = 7_000L
        private const val BUFFER = 4096
    }
}
