package com.gonnaerim.app.domain

import com.gonnaerim.app.domain.SetupStep.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SetupStepTest {
    private val all = SetupStep.entries.toList()

    @Test fun `처음에는 위치부터 차례로 부탁한다`() {
        val done = mutableSetOf<SetupStep>()
        val asked = generateSequence { SetupState(all, done.toSet()).next(emptySet())?.also { done += it } }.toList()
        assertEquals(listOf(LOCATION, ALWAYS, NOTIFICATIONS, OVER_APPS, LOCK_SCREEN), asked)
    }

    @Test fun `거절한 것은 다시 조르지 않고 다음으로 넘어간다`() {
        val s = SetupState(all, setOf(LOCATION))
        assertEquals(NOTIFICATIONS, s.next(setOf(LOCATION, ALWAYS)))
        assertEquals(listOf(ALWAYS, NOTIFICATIONS, OVER_APPS, LOCK_SCREEN), s.missing)
    }

    @Test fun `위치를 거절하면 항상 허용은 묻지 않는다`() =
        assertEquals(NOTIFICATIONS, SetupState(all, emptySet()).next(setOf(LOCATION)))

    @Test fun `이 휴대폰에 없는 항목은 묻지 않는다`() {
        val old = all - LOCK_SCREEN
        assertNull(SetupState(old, old.toSet()).next(emptySet()))
        assertEquals(emptyList<SetupStep>(), SetupState(old, old.toSet()).missing)
    }
}
