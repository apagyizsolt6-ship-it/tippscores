package com.example.tippscores

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.example.tippscores.ui.components.SlipScanPage
import com.example.tippscores.ui.theme.ThemeSettings
import com.example.tippscores.ui.theme.TippScoresTheme

/** Másik appból megosztott szelvény (kép vagy szöveg) fogadása, illetve a Szelvény fülről indított beolvasás. */
class ScanSlipActivity : ComponentActivity() {
    private var start by mutableStateOf<String?>(null)
    private var source by mutableStateOf<Pair<List<Uri>, String?>>(emptyList<Uri>() to null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeSettings.init(this)
        source = read(intent)
        start = intent?.action
        setContent {
            val dark = when (ThemeSettings.mode) {
                ThemeSettings.MODE_LIGHT -> false
                ThemeSettings.MODE_DARK -> true
                else -> isSystemInDarkTheme()
            }
            MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                TippScoresTheme(darkMode = dark) {
                    val base = LocalDensity.current
                    CompositionLocalProvider(LocalDensity provides Density(base.density, base.fontScale * ThemeSettings.fontScale)) {
                        SlipScanPage(source.first, source.second, start, onClose = { finish() }) {
                            startActivity(
                                Intent(this@ScanSlipActivity, MainActivity::class.java)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                            )
                            finish()
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        source = read(intent)
        start = intent.action
    }

    companion object {
        const val CAMERA = "com.example.tippscores.SCAN_CAMERA"
        const val GALLERY = "com.example.tippscores.SCAN_GALLERY"
        const val CHECK = "com.example.tippscores.SCAN_CHECK"
    }

    private fun read(i: Intent?): Pair<List<Uri>, String?> {
        if (i?.action == Intent.ACTION_SEND_MULTIPLE) {
            @Suppress("DEPRECATION")
            val all = i.getParcelableArrayListExtra<android.os.Parcelable>(Intent.EXTRA_STREAM).orEmpty().filterIsInstance<Uri>()
            return all.take(10) to null
        }
        if (i?.action != Intent.ACTION_SEND) return emptyList<Uri>() to null
        @Suppress("DEPRECATION")
        val uri = i.getParcelableExtra<android.os.Parcelable>(Intent.EXTRA_STREAM) as? Uri
        return listOfNotNull(uri) to (if (uri == null) i.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString() else null)
    }
}
