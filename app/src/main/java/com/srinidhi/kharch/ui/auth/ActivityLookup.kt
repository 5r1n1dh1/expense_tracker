package com.srinidhi.kharch.ui.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper

/** Resolves the hosting [Activity] from a Compose [Context], or `null` in non-Activity contexts. */
tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
