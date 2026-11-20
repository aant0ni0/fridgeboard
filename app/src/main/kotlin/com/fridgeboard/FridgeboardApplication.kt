package com.fridgeboard

import android.app.Application
import androidx.lifecycle.ProcessLifecycleOwner
import com.fridgeboard.board.data.BoardConnectionKeeper
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class FridgeboardApplication : Application() {
    @Inject
    lateinit var boardConnectionKeeper: BoardConnectionKeeper

    override fun onCreate() {
        super.onCreate()
        boardConnectionKeeper.start(ProcessLifecycleOwner.get())
    }
}
