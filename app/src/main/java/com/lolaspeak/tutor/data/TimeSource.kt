package com.lolaspeak.tutor.data

import java.util.Calendar
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton

/** Wall clock in the learner's time zone (java.time needs API 26; minSdk is 24). */
interface TimeSource {
    fun now(): Long
    fun epochDay(): Long = (now() + TimeZone.getDefault().getOffset(now())) / 86_400_000L
    fun hourOfDay(): Int = Calendar.getInstance().apply { timeInMillis = now() }.get(Calendar.HOUR_OF_DAY)
}

@Singleton
class SystemTimeSource @Inject constructor() : TimeSource {
    override fun now(): Long = System.currentTimeMillis()
}
