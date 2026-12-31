package dev.nyxia.app.view.main

import android.os.Bundle
import android.util.Log
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import top.niunaijun.blackbox.BlackBoxCore


class ShortcutActivity:AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val pkg = intent.getStringExtra("pkg")
        val userID = intent.getIntExtra("userId",0)

        lifecycleScope.launch {
            try {
                BlackBoxCore.get().launchApk(pkg,userID)
            } catch (e: Exception) {
                Log.e("ShortcutActivity", "Error launching shortcut: ${e.message}")
            } finally {
                finish()
            }
        }
    }
}