package de.dergah.tv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import de.dergah.tv.ui.AppState
import de.dergah.tv.ui.DergahApp
import de.dergah.tv.ui.DergahTheme
import de.dergah.tv.ui.ScaledUi

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            DergahTheme {
                ScaledUi {
                    val scope = rememberCoroutineScope()
                    val state = remember { AppState(applicationContext, scope).also { it.start() } }
                    DergahApp(state)
                }
            }
        }
    }
}
