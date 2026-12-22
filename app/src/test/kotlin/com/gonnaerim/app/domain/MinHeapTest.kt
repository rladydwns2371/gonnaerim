package com.gonnaerim.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

class MinHeapTest {
    @Test fun pollsInPriorityOrder() {
        val r = Random(7)
        val input = List(500) { r.nextDouble(0.0, 1000.0) }
        val h = MinHeap<Int>()
        input.forEachIndexed { i, p -> h.add(p, i) }
        val out = buildList { while (h.isNotEmpty()) add(h.poll().first) }
        assertEquals(input.sorted(), out)
    }
}
