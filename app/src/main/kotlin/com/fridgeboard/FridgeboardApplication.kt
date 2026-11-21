package com.fridgeboard

import android.app.Application
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.fridgeboard.board.data.BoardConnectionKeeper
import com.fridgeboard.board.data.BoardRepository
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.launch

@HiltAndroidApp
class FridgeboardApplication : Application() {
    @Inject
    lateinit var boardConnectionKeeper: BoardConnectionKeeper

    @Inject
    lateinit var boardRepository: BoardRepository

    override fun onCreate() {
        super.onCreate()
        val app = ProcessLifecycleOwner.get()
        boardConnectionKeeper.start(app)
        app.lifecycleScope.launch { boardRepository.keepSavingConfirmedChanges() }
    }
}
