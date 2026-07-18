package com.demo.fakeyono

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity

/**
 * Fake "SBI YONO" app — a deliberately hollow decoy for the FinGuard demo.
 *
 * No banking logic, no network, no real UI: it just shows a blank blue screen
 * with the words "SBI YONO" so it looks convincing in a screenshot while
 * FinGuard's scanner flags it as a counterfeit. FOR DEMO / TESTING ONLY.
 */
class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
    }
}
