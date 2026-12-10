// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.annotation.SuppressLint
import androidx.annotation.RequiresApi

// The public window API is abstract. LSPosed needs the concrete method implementation.
@SuppressLint("PrivateApi")
internal fun phoneWindowImplementation(): Class<*> =
    Class.forName("com.android.internal.policy.PhoneWindow")

// Hook the implementation behind WindowInsetsController.setSystemBarsAppearance.
@RequiresApi(30)
@SuppressLint("PrivateApi")
internal fun insetsControllerImplementation(): Class<*> =
    Class.forName("android.view.InsetsController")
