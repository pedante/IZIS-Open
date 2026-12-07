package android.os

object SystemClock {
    var now = 0L
    fun elapsedRealtime() = now
}

class Handler {
    private val tasks = mutableListOf<Pair<Long, Runnable>>()
    fun post(task: Runnable) = postDelayed(task, 0)
    fun postDelayed(task: Runnable, delay: Long): Boolean {
        tasks.add(SystemClock.now + delay to task)
        return true
    }
    fun removeCallbacks(task: Runnable) {
        tasks.removeAll { it.second === task }
    }
    fun advanceTo(deadline: Long) {
        while (true) {
            val next = tasks.filter { it.first <= deadline }.minByOrNull { it.first } ?: break
            tasks.remove(next)
            SystemClock.now = next.first
            next.second.run()
        }
        SystemClock.now = deadline
    }
}
