package com.andrewchqng.htop.pty

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class QueuedFdWriterTest {

    @Test
    fun writesPreserveFifoOrderAndDefensiveCopy() {
        val writer = QueuedFdWriter("test-writer-fifo")
        val received = mutableListOf<String>()
        val done = CountDownLatch(3)

        val mutable = "first".toByteArray()
        writer.write(mutable) { bytes ->
            received += String(bytes)
            done.countDown()
        }
        mutable[0] = 'X'.code.toByte()

        writer.write(ByteArray(0)) {
            received += "should-not-run"
        }
        writer.write("second".toByteArray()) { bytes ->
            received += String(bytes)
            done.countDown()
        }
        writer.write("third".toByteArray()) { bytes ->
            received += String(bytes)
            done.countDown()
        }

        assertTrue(done.await(2, TimeUnit.SECONDS))
        writer.shutdown()
        assertEquals(listOf("first", "second", "third"), received)
    }

    @Test
    fun concurrentWriteAndShutdownNowDoNotThrow() {
        val writer = QueuedFdWriter("test-writer-race")
        val payload = "data".toByteArray()
        val threads = List(4) {
            Thread {
                repeat(200) {
                    writer.write(payload) { /* noop */ }
                }
            }.apply { start() }
        }
        Thread.sleep(5)
        writer.shutdownNow()
        threads.forEach { it.join(2000) }
        writer.write(payload) { /* ignored after shutdown */ }
    }
}
