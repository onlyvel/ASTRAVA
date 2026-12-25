package dev.astrava.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

/**
 * Temporary platform bootstrap screen.
 * The dedicated UI implementation is maintained separately and can replace this screen.
 */
class MainActivity : ComponentActivity() {
    private var status by mutableStateOf("Starting ASTRAVA…")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text("ASTRAVA")
                        Text(status)
                    }
                }
            }
        }

        lifecycleScope.launch {
            status = try {
                val response = (application as AstravaApplication).runtime.initialize()
                val data = response.optJSONObject("data")
                val version = data?.optString("core_version")
                    ?.takeIf { !it.isNullOrBlank() }
                if (version != null) {
                    "System Core Ready · v$version"
                } else {
                    "System Core Ready"
                }
            } catch (error: Exception) {
                "Core initialization failed: ${error.message ?: "unknown error"}"
            } catch (error: LinkageError) {
                "Native Core unavailable: ${error.message ?: "library load failed"}"
            }
        }
    }
}
