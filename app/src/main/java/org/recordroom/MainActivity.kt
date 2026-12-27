package org.recordroom

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import org.recordroom.ui.RecordRoom

class MainActivity : ComponentActivity() {
    private val model by viewModels<PlayerModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { RecordRoom(model) }
    }

    override fun onStop() {
        model.audio?.save()
        super.onStop()
    }
}
