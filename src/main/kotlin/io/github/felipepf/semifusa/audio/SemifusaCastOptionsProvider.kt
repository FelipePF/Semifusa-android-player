package io.github.felipepf.semifusa.audio

import android.content.Context
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.framework.CastOptions
import com.google.android.gms.cast.framework.OptionsProvider
import com.google.android.gms.cast.framework.SessionProvider

import io.github.felipepf.semifusa.BuildConfig

/**
 * Configures the Google Cast SDK.
 * Uses CAST_RECEIVER_APP_ID from app.properties when registered for Semifusa's custom TV Web Receiver
 * (cast-receiver.html), or falls back to Google's Default Media Receiver (CC1AD845) out of the box.
 */
@Suppress("unused")
class SemifusaCastOptionsProvider : OptionsProvider {
    override fun getCastOptions(context: Context): CastOptions {
        val appId = BuildConfig.CAST_RECEIVER_APP_ID.ifBlank {
            CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID
        }
        return CastOptions.Builder()
            .setReceiverApplicationId(appId)
            .build()
    }

    override fun getAdditionalSessionProviders(context: Context): List<SessionProvider>? = null
}
