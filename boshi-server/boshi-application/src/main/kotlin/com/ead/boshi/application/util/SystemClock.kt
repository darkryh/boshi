package com.ead.boshi.application.util

import com.ead.boshi.application.ports.Clock
import io.github.darkryh.katalyst.core.component.Component

class SystemClock : Clock, Component {
    override fun nowMillis(): Long = System.currentTimeMillis()
}
