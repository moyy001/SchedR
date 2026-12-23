package com.aggapp.app.di

import android.content.Context
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.aggapp.app.ui.ExpressViewModel
import com.aggapp.app.ui.MainViewModel
import com.aggapp.app.ui.MineViewModel

/** The only account store belongs to the parcel service. */
object AppGraph {
    @Volatile private var appCtx: Context? = null
    val context: Context get() = requireNotNull(appCtx)
    val ready: Boolean get() = appCtx != null

    fun init(ctx: Context) {
        if (appCtx != null) return
        val app = ctx.applicationContext
        appCtx = app
    }

    fun mainFactory(): ViewModelProvider.Factory = viewModelFactory {
        initializer { MainViewModel(context) }
    }

    fun expressFactory(): ViewModelProvider.Factory = viewModelFactory {
        initializer { ExpressViewModel(context) }
    }

    fun mineFactory(): ViewModelProvider.Factory = viewModelFactory {
        initializer { MineViewModel(context) }
    }
}
