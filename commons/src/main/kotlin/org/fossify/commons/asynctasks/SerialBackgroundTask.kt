package org.fossify.commons.asynctasks

import android.os.Handler
import android.os.Looper
import android.os.Process
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/*
 * Ersatz für das veraltete AsyncTask mit demselben Ablauf:
 * - Hintergrundarbeit nacheinander auf einem gemeinsamen Arbeits-Thread (wie AsyncTask.SERIAL_EXECUTOR),
 * - Ergebnis danach auf dem Haupt-Thread, ausser die Aufgabe wurde inzwischen mit cancel() abgebrochen,
 * - Ausnahmen im Hintergrund werden wie bei AsyncTask nicht verschluckt.
 */
abstract class SerialBackgroundTask<P, R> {
    companion object {
        private val SERIAL_EXECUTOR = ThreadPoolExecutor(1, 1, 30, TimeUnit.SECONDS, LinkedBlockingQueue()).apply {
            allowCoreThreadTimeOut(true)
        }
    }

    private val mStarted = AtomicBoolean(false)
    private val mCancelled = AtomicBoolean(false)
    private val mWorkerLock = Any()
    private var mWorkerThread: Thread? = null
    private val mMainHandler = Handler(Looper.getMainLooper())

    protected abstract fun doInBackground(vararg params: P): R

    protected abstract fun onPostExecute(result: R)

    fun execute(vararg params: P): SerialBackgroundTask<P, R> {
        check(mStarted.compareAndSet(false, true)) { "Cannot execute task: the task has already been executed" }
        SERIAL_EXECUTOR.execute {
            synchronized(mWorkerLock) { mWorkerThread = Thread.currentThread() }
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            val result = try {
                doInBackground(*params)
            } finally {
                synchronized(mWorkerLock) {
                    mWorkerThread = null
                    // Unterbrechung durch cancel(true) nicht an die nächste Aufgabe auf diesem Thread weitergeben
                    Thread.interrupted()
                }
            }
            mMainHandler.post {
                if (!mCancelled.get()) {
                    onPostExecute(result)
                }
            }
        }
        return this
    }

    fun cancel(mayInterruptIfRunning: Boolean): Boolean {
        if (!mCancelled.compareAndSet(false, true)) {
            return false
        }
        if (mayInterruptIfRunning) {
            synchronized(mWorkerLock) { mWorkerThread?.interrupt() }
        }
        return true
    }

    fun isCancelled() = mCancelled.get()
}
