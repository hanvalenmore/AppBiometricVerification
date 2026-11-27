
package com.example.appbiometricverification

import android.content.Context

class ConsentManager(context: Context) {

    private val preferences = context.getSharedPreferences(
        "consent_data",
        Context.MODE_PRIVATE
    )

    companion object {
        private const val CONSENT_VERSION = 1
    }

    fun hasAccepted(username: String): Boolean {

        val savedVersion = preferences.getInt(
            "version_$username",
            0
        )

        return savedVersion == CONSENT_VERSION
    }

    fun saveAcceptance(username: String) {

        preferences.edit()
            .putInt("version_$username", CONSENT_VERSION)
            .putLong(
                "date_$username",
                System.currentTimeMillis()
            )
            .apply()
    }

    fun revokeAcceptance(username: String) {

        preferences.edit()
            .remove("version_$username")
            .remove("date_$username")
            .apply()
    }

    fun getAcceptanceDate(username: String): Long {

        return preferences.getLong(
            "date_$username",
            0L
        )
    }
}
