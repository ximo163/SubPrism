package app.subprism

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.subprism.data.LinkService
import app.subprism.ui.Root

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { Root(repository, (application as App).linkServer) }
    }

    /** 打开 SubPrism 就开始监听；开关关着时不启动。 */
    override fun onStart() {
        super.onStart()
        LinkService.sync(this, repository.state.value)
    }
}
