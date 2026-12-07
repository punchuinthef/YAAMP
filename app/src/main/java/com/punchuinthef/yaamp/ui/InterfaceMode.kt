package com.punchuinthef.yaamp.ui

import com.punchuinthef.yaamp.BuildConfig

internal enum class InterfaceMode { MOBILE, DESKTOP }

internal fun currentInterfaceMode(): InterfaceMode =
    if (BuildConfig.DESKTOP_EDITION) InterfaceMode.DESKTOP else InterfaceMode.MOBILE
