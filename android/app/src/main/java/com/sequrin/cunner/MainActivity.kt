package com.sequrin.cunner

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity

// A FragmentActivity (not ComponentActivity) because BiometricPrompt needs one. setContent and dispatchKeyEvent are unchanged.
class MainActivity : FragmentActivity() {
    private lateinit var trigger: Trigger

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val store = (application as CunnerApp).store
        trigger = Trigger(this, store)
        setContent { CunnerUi(store, trigger) }
    }

    /** Every key event passes through here before the UI sees it: the volume keys are the trigger. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        if (trigger.onKey(event)) true else super.dispatchKeyEvent(event)
}
