package com.gonnaerim.app.domain

/** 우선순위가 가장 작은 것부터 꺼내는 이진 힙. java.util.PriorityQueue 대신(멀티플랫폼 대비). */
internal class MinHeap<T> {
    private val keys = ArrayList<Double>()
    private val values = ArrayList<T>()

    fun isNotEmpty() = keys.isNotEmpty()

    fun add(priority: Double, value: T) {
        keys += priority; values += value
        var i = keys.lastIndex
        while (i > 0) {
            val parent = (i - 1) / 2
            if (keys[parent] <= keys[i]) break
            swap(i, parent); i = parent
        }
    }

    operator fun plusAssign(entry: Pair<Double, T>) = add(entry.first, entry.second)

    fun poll(): Pair<Double, T> {
        val top = keys[0] to values[0]
        val last = keys.lastIndex
        swap(0, last); keys.removeAt(last); values.removeAt(last)
        var i = 0
        while (true) {
            val l = 2 * i + 1; val r = l + 1
            var m = i
            if (l < keys.size && keys[l] < keys[m]) m = l
            if (r < keys.size && keys[r] < keys[m]) m = r
            if (m == i) break
            swap(i, m); i = m
        }
        return top
    }

    private fun swap(a: Int, b: Int) {
        val k = keys[a]; keys[a] = keys[b]; keys[b] = k
        val v = values[a]; values[a] = values[b]; values[b] = v
    }
}
