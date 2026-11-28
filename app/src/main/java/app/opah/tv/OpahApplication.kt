package app.opah.tv

import android.app.Application
import android.content.Context

class OpahApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this) }

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(LocaleHelper.wrapContextWithSavedPreference(base))
    }

    override fun onCreate() {
        super.onCreate()
        StartupTrace.begin()
        container.playbackPersistenceStartupRecoveryOwner.start()
        container.startPrivacyInitialization()
    }
}
