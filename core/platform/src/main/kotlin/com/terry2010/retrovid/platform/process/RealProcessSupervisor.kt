package com.terry2010.retrovid.platform.process

import android.system.Os
import android.system.OsConstants
import com.terry2010.retrovid.model.CaptureBytesResult
import com.terry2010.retrovid.model.CaptureResult
import com.terry2010.retrovid.model.ManagedProcess
import com.terry2010.retrovid.model.ProcessSignal
import com.terry2010.retrovid.model.ProcessSupervisor
import com.terry2010.retrovid.model.RunResult
import com.terry2010.retrovid.model.SpawnSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class RealManagedProcess(
    val process: Process,
    override val pid: Long,
    private val onReaped: (Long) -> Unit = {},
) : ManagedProcess {
    private val reaped = java.util.concurrent.atomic.AtomicBoolean(false)
    override val stdout: InputStream get() = process.inputStream
    override val stderr: InputStream get() = process.errorStream
    override fun waitFor(): Int {
        val code = process.waitFor()
        if (reaped.compareAndSet(false, true) && pid > 0) onReaped(pid)
        return code
    }

    /** Reap bookkeeping without blocking when the process is still alive. */
    fun reapIfExited(): Int? {
        if (process.isAlive) return null
        return try {
            waitFor()
        } catch (_: Exception) {
            null
        }
    }

    override fun exitValueOrNull(): Int? =
        try {
            if (process.isAlive) null else process.exitValue()
        } catch (e: Exception) {
            null
        }

    override fun destroy() {
        process.destroy()
    }

    override fun destroyForcibly() {
        process.destroyForcibly()
    }
}

private object ChildPidRegistry {
    val lock = Any()
    val known: MutableSet<Long> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    fun selfPid(): Int =
        try {
            android.os.Process.myPid()
        } catch (e: Throwable) {
            0
        }

    fun parsePpid(stat: String): Int? {
        val close = stat.lastIndexOf(')')
        if (close < 0 || close + 2 >= stat.length) return null
        val rest = stat.substring(close + 2).trim().split(Regex("\\s+"))
        return if (rest.size >= 2) rest[1].toIntOrNull() else null
    }

    /**
     * Find the child process just created for [executable] by scanning /proc for
     * ppid == self with matching argv[0] and not previously registered. Java's
     * Process on Android exposes no public pid(); /proc is the stable route.
     */
    fun discoverChild(selfPid: Int, executable: String): Long? {
        if (selfPid <= 0) return null
        val procRoot = File("/proc")
        val entries = procRoot.listFiles() ?: return null
        var best: Long? = null
        val target = File(executable).absolutePath
        for (e in entries) {
            val pid = e.name.toLongOrNull() ?: continue
            if (known.contains(pid)) continue
            val stat = try {
                File(e, "stat").readText()
            } catch (ex: Exception) {
                continue
            }
            if (parsePpid(stat) != selfPid) continue
            val cmdline = try {
                File(e, "cmdline").readBytes()
            } catch (ex: Exception) {
                continue
            }
            val argc = cmdline.takeWhile { it != 0.toByte() }.toByteArray()
            val argv0 = String(argc, Charsets.UTF_8)
            if (argv0 == target || argv0 == executable) {
                if (best == null || pid > best) best = pid
            }
        }
        return best
    }

    fun reflectionPid(process: Process): Long {
        try {
            (process.javaClass.getMethod("pid").invoke(process) as? Number)?.let { return it.toLong() }
        } catch (_: Throwable) {
        }
        var cls: Class<*>? = process.javaClass
        while (cls != null) {
            try {
                val f = cls.getDeclaredField("pid")
                f.isAccessible = true
                val v = f.get(process)
                if (v is Number) return v.toLong()
            } catch (_: Throwable) {
            }
            cls = cls.superclass
        }
        return -1L
    }
}

open class RealProcessSupervisor : ProcessSupervisor {
    override fun spawn(spec: SpawnSpec): ManagedProcess {
        synchronized(ChildPidRegistry.lock) {
            val pb = ProcessBuilder(listOf(spec.executable) + spec.args)
            if (spec.cwd != null) pb.directory(File(spec.cwd))
            val env = pb.environment()
            env.clear()
            env.putAll(spec.env)
            if (!env.containsKey("PATH")) env["PATH"] = "/system/bin:/system/xbin"
            val p = pb.redirectErrorStream(false).start()
            try {
                p.outputStream.close()
            } catch (_: Exception) {
            }
            var pid = ChildPidRegistry.discoverChild(ChildPidRegistry.selfPid(), spec.executable) ?: -1L
            if (pid <= 0) pid = ChildPidRegistry.reflectionPid(p)
            if (pid > 0) ChildPidRegistry.known.add(pid)
            return RealManagedProcess(p, pid) { childPid -> ChildPidRegistry.known.remove(childPid) }
        }
    }

    override suspend fun capture(spec: SpawnSpec, timeoutMs: Long, maxBytes: Int): CaptureResult =
        withContext(Dispatchers.IO) {
            val proc = spawn(spec) as RealManagedProcess
            val p = proc.process
            val outBuf = ByteArrayOutputStream()
            val errBuf = ByteArrayOutputStream()
            val outJob = launch(Dispatchers.IO) { drain(proc.stdout, outBuf, maxBytes) }
            val errJob = launch(Dispatchers.IO) { drain(proc.stderr, errBuf, maxBytes) }
            var timedOut = false
            val finished = if (timeoutMs > 0) {
                try {
                    p.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
                } catch (e: Exception) {
                    false
                }
            } else {
                try {
                    p.waitFor()
                    true
                } catch (e: Exception) {
                    false
                }
            }
            if (!finished) {
                timedOut = true
                // Only signal while the child is still unreaped.
                killPid(proc.pid, ProcessSignal.KILL)
                try {
                    p.destroyForcibly()
                } catch (_: Exception) {
                }
                try {
                    p.waitFor(3, TimeUnit.SECONDS)
                } catch (_: Exception) {
                }
            }
            try {
                outJob.join()
                errJob.join()
            } catch (_: Exception) {
            }
            val code = proc.reapIfExited() ?: -1
            CaptureResult(
                exitCode = code,
                stdout = outBuf.toString("UTF-8"),
                stderr = errBuf.toString("UTF-8"),
                timedOut = timedOut,
            )
        }

    override suspend fun captureBytes(spec: SpawnSpec, timeoutMs: Long, maxBytes: Int): CaptureBytesResult =
        withContext(Dispatchers.IO) {
            val proc = spawn(spec) as RealManagedProcess
            val p = proc.process
            val outBuf = ByteArrayOutputStream()
            val errBuf = ByteArrayOutputStream()
            val outJob = launch(Dispatchers.IO) { drain(proc.stdout, outBuf, maxBytes) }
            val errJob = launch(Dispatchers.IO) { drain(proc.stderr, errBuf, maxBytes) }
            var timedOut = false
            val finished = try {
                p.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
            } catch (e: Exception) {
                false
            }
            if (!finished) {
                timedOut = true
                killPid(proc.pid, ProcessSignal.KILL)
                try {
                    p.destroyForcibly()
                } catch (_: Exception) {
                }
                try {
                    p.waitFor(3, TimeUnit.SECONDS)
                } catch (_: Exception) {
                }
            }
            try {
                outJob.join()
                errJob.join()
            } catch (_: Exception) {
            }
            val code = proc.reapIfExited() ?: -1
            CaptureBytesResult(code, outBuf.toByteArray(), errBuf.toString("UTF-8"), timedOut)
        }

    private fun drain(input: InputStream, out: ByteArrayOutputStream, maxBytes: Int) {
        try {
            input.use { s ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = s.read(buf)
                    if (n <= 0) break
                    val room = maxBytes - out.size()
                    if (room > 0) out.write(buf, 0, minOf(n, room))
                }
            }
        } catch (_: Exception) {
        }
    }

    /**
     * Conversion runner: independent watchdog loop checks cancellation / timeout
     * every 50 ms and kills the still-unreaped child. waitFor() is only called
     * after isAlive is false, so no signal can target a reaped/reused pid.
     */
    override suspend fun run(
        spec: SpawnSpec,
        timeoutMs: Long,
        cancel: AtomicBoolean?,
        progress: Boolean,
        onLine: (String) -> Unit,
    ): RunResult = withContext(Dispatchers.IO) {
        val proc = spawn(spec) as RealManagedProcess
        val p = proc.process
        val stderrTail = ArrayDeque<String>()
        val stdoutJob = launch(Dispatchers.IO) {
            try {
                proc.stdout.bufferedReader().use { r ->
                    while (true) {
                        val line = r.readLine() ?: break
                        if (progress) onLine(line)
                    }
                }
            } catch (_: Exception) {
            }
        }
        val stderrJob = launch(Dispatchers.IO) {
            try {
                proc.stderr.bufferedReader().use { r ->
                    while (true) {
                        val line = r.readLine() ?: break
                        synchronized(stderrTail) {
                            if (stderrTail.size >= 60) stderrTail.removeFirst()
                            stderrTail.addLast(line)
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
        var cancelled = false
        var timedOut = false
        val startNs = System.nanoTime()
        while (p.isAlive) {
            if (cancel?.get() == true) {
                cancelled = true
                killPid(proc.pid, ProcessSignal.KILL)
                try {
                    p.destroyForcibly()
                } catch (_: Exception) {
                }
                break
            }
            if (timeoutMs > 0 && System.nanoTime() - startNs > timeoutMs * 1_000_000L) {
                timedOut = true
                killPid(proc.pid, ProcessSignal.KILL)
                try {
                    p.destroyForcibly()
                } catch (_: Exception) {
                }
                break
            }
            delay(50)
        }
        val code = try {
            proc.waitFor()
        } catch (e: Exception) {
            -1
        }
        try {
            stdoutJob.join()
            stderrJob.join()
        } catch (_: Exception) {
        }
        val tail = synchronized(stderrTail) { stderrTail.joinToString("\n") }
        RunResult(
            exitCode = code,
            cancelled = cancelled,
            timedOut = timedOut,
            stderrTail = tail,
        )
    }

    override fun signal(pid: Long, signal: ProcessSignal) {
        killPid(pid, signal)
    }

    private fun killPid(pid: Long, signal: ProcessSignal) {
        if (pid <= 0) return
        val sig = when (signal) {
            ProcessSignal.STOP -> OsConstants.SIGSTOP
            ProcessSignal.CONT -> OsConstants.SIGCONT
            ProcessSignal.KILL -> OsConstants.SIGKILL
            ProcessSignal.TERM -> OsConstants.SIGTERM
        }
        try {
            Os.kill(pid.toInt(), sig)
        } catch (_: Throwable) {
        }
    }
}
