package id.sendrift.com

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import id.sendrift.com.core.di.SendriftAndroidContainer
import id.sendrift.com.ui.SendriftApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        SendriftAndroidContainer.start(context = applicationContext)
        val store = SendriftAndroidContainer.getTransferStore()

        setContent {
            SendriftApp(store = store)
        }
    }
}
