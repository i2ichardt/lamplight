package app.lamplight.reader

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.lamplight.reader.ui.LamplightApp
import app.lamplight.reader.ui.LamplightTheme
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

class MainActivity : ComponentActivity() {
    private lateinit var speech: ReaderSpeech

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PDFBoxResourceLoader.init(applicationContext)
        speech = ReaderSpeech(this)
        val store = LibraryStore(applicationContext)
        enableEdgeToEdge()
        setContent {
            LamplightTheme {
                LamplightApp(store, speech)
            }
        }
    }

    override fun onDestroy() {
        if (::speech.isInitialized) speech.shutdown()
        super.onDestroy()
    }
}
